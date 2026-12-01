import base64
import binascii
import logging
import sqlite3
import subprocess
from collections import defaultdict
from contextlib import asynccontextmanager, contextmanager
from threading import Lock

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, ConfigDict, Field, field_validator

if __package__:
    from . import db
    from .rate_limit import RateLimiter
else:
    import db
    from rate_limit import RateLimiter

WG_INTERFACE = "wg0"
WG_CONFIG = f"/etc/amnezia/amneziawg/{WG_INTERFACE}.conf"
WG_PUBKEY_FILE = "/etc/amnezia/amneziawg/server_public.key"
SERVER_IP = "168.113.158.99"
NFT_TABLE = "inet nsuvpn_isolation"
WANTED = {"jc", "jmin", "jmax", "s1", "s2", "h1", "h2", "h3", "h4"}
COMMAND_TIMEOUT = 10
MIN_USERNAME_LENGTH = 3
MIN_PASSWORD_LENGTH = 7
logger = logging.getLogger(__name__)
vpn_lock = Lock()
vpn_ready = False

firewall_network_sizes = {}
OBFUSCATION = {}
ENDPOINT = ""
SERVER_PUBLIC_KEY = ""
login_limiter = RateLimiter(limit=10, window_seconds=60)
signup_limiter = RateLimiter(limit=5, window_seconds=60 * 60)


def load_config():
    config = {}
    with open(WG_CONFIG) as source:
        for line in source:
            key, sep, value = line.strip().partition("=")
            if sep and not key.startswith("#"):
                config[key.strip().lower()] = value.strip()
    return config


def run_command(args, *, script=None):
    return subprocess.run(args, input=script, check=True, capture_output=True, text=True, timeout=COMMAND_TIMEOUT)


def add_peer(public_key, ip):
    run_command(["awg", "set", WG_INTERFACE, "peer", public_key, "allowed-ips", f"{ip}/32"])


def drop_peer(public_key):
    run_command(["awg", "set", WG_INTERFACE, "peer", public_key, "remove"])


def save_peers():
    run_command(["awg-quick", "save", WG_INTERFACE])


def restore_peers(keys, expected):
    for key in keys:
        if key in expected:
            ip, _ = expected[key]
            add_peer(key, ip)
        else:
            drop_peer(key)
    save_peers()


def group_peer_addresses(peers):
    networks = defaultdict(list)
    for address, network_id in peers.values():
        networks[network_id].append(address)
    return networks


def create_network_rules(network_id):
    return [
        f"add set {NFT_TABLE} members_{network_id} {{ type ipv4_addr; }}",
        f"add chain {NFT_TABLE} network_{network_id}",
        f"add rule {NFT_TABLE} network_{network_id} ip daddr @members_{network_id} accept",
    ]


def run_nft_batch(rules):
    run_command(["nft", "-f", "-"], script="\n".join(rules) + "\n")


def set_peer_networks(peers):
    """Rebuild the VPN isolation table at startup or when recovering from a failure."""
    networks = group_peer_addresses(peers)

    rules = [
        f"destroy table {NFT_TABLE}",
        f"add table {NFT_TABLE}",
        f"add chain {NFT_TABLE} forward {{ type filter hook forward priority -5; policy accept; }}",
        f"add chain {NFT_TABLE} peers",
        f"add map {NFT_TABLE} network_by_source {{ type ipv4_addr : verdict; }}",
        f'add rule {NFT_TABLE} forward iifname "{WG_INTERFACE}" oifname "{WG_INTERFACE}" jump peers',
        f"add rule {NFT_TABLE} peers ip saddr vmap @network_by_source",
        f"add rule {NFT_TABLE} peers counter drop",
    ]
    for network_id, addresses in networks.items():
        address_list = ", ".join(addresses)
        sources = ", ".join(f"{ip} : jump network_{network_id}" for ip in addresses)
        rules.extend(create_network_rules(network_id))
        rules.extend([
            f"add element {NFT_TABLE} members_{network_id} {{ {address_list} }}",
            f"add element {NFT_TABLE} network_by_source {{ {sources} }}",
        ])

    run_nft_batch(rules)
    firewall_network_sizes.clear()
    firewall_network_sizes.update({network_id: len(addresses) for network_id, addresses in networks.items()})


def update_peer_elements(peers, *, add):
    """Update only the peer addresses and groups involved in the current change."""
    if not peers:
        return

    rules = []
    new_sizes = {}
    operation = "add" if add else "delete"
    for network_id, addresses in group_peer_addresses(peers).items():
        old_size = firewall_network_sizes.get(network_id, 0)
        new_size = old_size + len(addresses) if add else old_size - len(addresses)
        if new_size < 0:
            raise RuntimeError("Firewall peer count is out of sync")

        if old_size == 0:
            rules.extend(create_network_rules(network_id))
        address_list = ", ".join(addresses)
        sources = ", ".join(f"{ip} : jump network_{network_id}" for ip in addresses) if add else address_list
        rules.extend([
            f"{operation} element {NFT_TABLE} network_by_source {{ {sources} }}",
            f"{operation} element {NFT_TABLE} members_{network_id} {{ {address_list} }}",
        ])
        if new_size == 0:
            rules.extend([
                f"flush chain {NFT_TABLE} network_{network_id}",
                f"delete chain {NFT_TABLE} network_{network_id}",
                f"delete set {NFT_TABLE} members_{network_id}",
            ])
        new_sizes[network_id] = new_size

    run_nft_batch(rules)
    for network_id, size in new_sizes.items():
        if size:
            firewall_network_sizes[network_id] = size
        else:
            firewall_network_sizes.pop(network_id)


@contextmanager
def vpn_change(keys):
    global vpn_ready
    if not vpn_ready:
        raise HTTPException(status_code=503, detail="VPN state requires recovery")
    keys = set(keys)
    try:
        update_peer_elements(db.active_peers(keys), add=False)
        yield
        update_peer_elements(db.active_peers(keys), add=True)
    except Exception:
        logger.exception("Не удалось завершить изменение VPN")
        try:
            expected = db.active_peers()
            restore_peers(keys, expected)
            set_peer_networks(expected)
        except Exception:
            vpn_ready = False
            logger.exception("Не удалось восстановить VPN; изменения заблокированы до перезапуска")
        raise HTTPException(status_code=503, detail="Could not update VPN; retry later") from None


@asynccontextmanager
async def lifespan(app):
    global OBFUSCATION, ENDPOINT, SERVER_PUBLIC_KEY, vpn_ready
    vpn_ready = False
    db.init_db()
    config = load_config()
    OBFUSCATION = {key: int(config[key]) for key in WANTED if key in config}
    ENDPOINT = f"{SERVER_IP}:{int(config['listenport'])}"
    with open(WG_PUBKEY_FILE) as source:
        SERVER_PUBLIC_KEY = source.read().strip()

    with vpn_lock:
        set_peer_networks({})
        actual = set(run_command(["awg", "show", WG_INTERFACE, "peers"]).stdout.split())
        expected = db.active_peers()
        restore_peers(actual | expected.keys(), expected)
        db.reset_online()
        set_peer_networks(expected)
        vpn_ready = True
    yield
    vpn_ready = False


app = FastAPI(title="NSU VPN Coordinator", lifespan=lifespan)


@app.exception_handler(sqlite3.Error)
async def database_error(request, error):
    logger.error("Ошибка базы данных", exc_info=(type(error), error, error.__traceback__))
    return JSONResponse(status_code=503, content={"detail": "Database unavailable; retry later"})


class ApiModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class NetworkRequest(ApiModel):
    name: str = Field(min_length=1, max_length=100)

    @field_validator("name")
    @classmethod
    def valid_name(cls, value):
        value = value.strip()
        if not value:
            raise ValueError("Name must not be blank")
        return value


class LoginRequest(ApiModel):
    username: str = Field(min_length=1, max_length=100)
    password: str = Field(min_length=1, max_length=1024)


class InviteRequest(ApiModel):
    invite_token: str = Field(pattern=r"^[A-Za-z0-9_-]{43}$")


class DeviceRequest(ApiModel):
    network_id: int = Field(gt=0)
    public_key: str

    @field_validator("public_key")
    @classmethod
    def valid_key(cls, value):
        try:
            key = base64.b64decode(value, validate=True)
            if len(key) != 32 or base64.b64encode(key).decode() != value:
                raise ValueError()
        except (ValueError, binascii.Error):
            raise ValueError("Invalid public key") from None
        return value


class RegisterRequest(DeviceRequest):
    name: str = Field(min_length=1, max_length=100)


class UpdateDeviceRequest(ApiModel):
    name: str = Field(min_length=1, max_length=100)

    @field_validator("name")
    @classmethod
    def valid_name(cls, value):
        value = value.strip()
        if not value:
            raise ValueError("Name must not be blank")
        return value


def check_rate_limit(request, limiter):
    client = request.client.host if request.client else "unknown"
    retry_after = limiter.retry_after(client)
    if retry_after:
        raise HTTPException(status_code=429, detail="Too many attempts; retry later",
                            headers={"Retry-After": str(retry_after)})


def limit_login(request: Request):
    check_rate_limit(request, login_limiter)


def limit_signup(request: Request):
    check_rate_limit(request, signup_limiter)


def current_session(authorization: str | None = Header(default=None)):
    scheme, _, token = (authorization or "").partition(" ")
    if scheme.lower() != "bearer" or not token or len(token) > 256:
        raise HTTPException(status_code=401, detail="Login required", headers={"WWW-Authenticate": "Bearer"})
    user_id = db.session_user(token)
    if user_id is None:
        raise HTTPException(status_code=401, detail="Session expired or revoked", headers={"WWW-Authenticate": "Bearer"})
    return user_id, token


def current_user(session=Depends(current_session)):
    return session[0]


def require_member(network_id, user_id):
    info = db.get_network(network_id)
    if info is None:
        raise HTTPException(status_code=404, detail="Network not found")
    if not db.is_member(network_id, user_id):
        raise HTTPException(status_code=403, detail="Network membership required")
    return info


def require_device(public_key, user_id):
    device = db.get_device(public_key)
    if device is None or device["user_id"] != user_id:
        raise HTTPException(status_code=403, detail="Device does not belong to this account")
    return device


@app.get("/health")
def health():
    if not vpn_ready:
        raise HTTPException(status_code=503, detail="VPN state requires recovery")
    return {"status": "ok", "api_version": 2}


@app.post("/signup", dependencies=[Depends(limit_signup)])
def signup(body: LoginRequest):
    if len(body.username.strip()) < MIN_USERNAME_LENGTH:
        raise HTTPException(status_code=422, detail=f"Username must be at least {MIN_USERNAME_LENGTH} characters")
    if len(body.password) < MIN_PASSWORD_LENGTH:
        raise HTTPException(status_code=422, detail=f"Password must be at least {MIN_PASSWORD_LENGTH} characters")
    try:
        user_id = db.create_user(body.username, body.password)
    except sqlite3.IntegrityError:
        user_id = None
    if user_id is None:
        raise HTTPException(status_code=409, detail="The name is taken")
    return db.create_session(user_id)


@app.post("/login", dependencies=[Depends(limit_login)])
def login(body: LoginRequest):
    user_id = db.authenticate(body.username, body.password)
    if user_id is None:
        raise HTTPException(status_code=401, detail="Incorrect login or password")
    return db.create_session(user_id)


@app.post("/logout")
def logout(session=Depends(current_session)):
    db.revoke_session(session[1])
    return {"status": "ok"}


@app.get("/networks")
def networks(user_id=Depends(current_user)):
    return db.list_user_networks(user_id)


@app.get("/networks/{network_id}")
def network(network_id: int, user_id=Depends(current_user)):
    info = require_member(network_id, user_id)
    return {"id": info["id"], "name": info["name"], "subnet": str(db.VPN_POOL),
            "owner_id": info["user_id"]}


@app.post("/networks")
def create_network(body: NetworkRequest, user_id=Depends(current_user)):
    return db.create_network(user_id, body.name)


@app.delete("/networks/{network_id}")
def delete_network(network_id: int, user_id=Depends(current_user)):
    with vpn_lock:
        info = require_member(network_id, user_id)
        if info["user_id"] != user_id:
            raise HTTPException(status_code=403, detail="Only the owner can delete this network")
        keys = db.active_keys(network_id)
        with vpn_change(keys):
            for key in keys:
                drop_peer(key)
            save_peers()
            if not db.remove_network(network_id):
                raise RuntimeError("Network disappeared during deletion")
    return {"status": "ok"}


@app.delete("/networks/{network_id}/members/{target_user_id}")
def delete_member(network_id: int, target_user_id: int, user_id=Depends(current_user)):
    with vpn_lock:
        info = require_member(network_id, user_id)
        if info["user_id"] != user_id:
            raise HTTPException(status_code=403, detail="Only the owner can delete other users from network")
        if user_id == target_user_id:
            raise HTTPException(status_code=403, detail="Owner must delete the network instead")
        if not db.is_member(network_id, target_user_id):
            raise HTTPException(status_code=404, detail="There is no such user in this network")
        keys = db.active_keys(network_id, target_user_id)
        with vpn_change(keys):
            for key in keys:
                drop_peer(key)
            save_peers()
            if not db.leave_network(network_id, target_user_id):
                raise RuntimeError("Network membership disappeared during removal")
    return {"status": "ok"}


@app.get("/networks/{network_id}/invite")
def invite(network_id: int, user_id=Depends(current_user)):
    token = db.get_invite_token(network_id, user_id)
    if token is None:
        raise HTTPException(status_code=403, detail="Only the owner can get the invitation")
    return {"link": f"nsuvpn://join/{token}"}


@app.post("/networks/{network_id}/invite/rotate")
def rotate_invite(network_id: int, user_id=Depends(current_user)):
    token = db.rotate_invite_token(network_id, user_id)
    if token is None:
        raise HTTPException(status_code=403, detail="Only the owner can rotate the invitation")
    return {"link": f"nsuvpn://join/{token}"}


@app.post("/join")
def join(body: InviteRequest, user_id=Depends(current_user)):
    with vpn_lock:
        network = db.join_network(body.invite_token, user_id)
        if network is None:
            raise HTTPException(status_code=404, detail="Invalid invitation")
    return network


@app.get("/networks/{network_id}/members")
def members(network_id: int, user_id=Depends(current_user)):
    require_member(network_id, user_id)
    return db.list_network_members(network_id)


@app.post("/networks/{network_id}/leave")
def leave(network_id: int, user_id=Depends(current_user)):
    with vpn_lock:
        info = require_member(network_id, user_id)
        if info["user_id"] == user_id:
            raise HTTPException(status_code=403, detail="Owner must delete the network instead")
        keys = db.active_keys(network_id, user_id)
        with vpn_change(keys):
            for key in keys:
                drop_peer(key)
            save_peers()
            db.leave_network(network_id, user_id)
    return {"status": "ok"}


@app.post("/register")
def register(body: RegisterRequest, user_id=Depends(current_user)):
    with vpn_lock:
        require_member(body.network_id, user_id)
        try:
            device_id = db.register_device(user_id, body.name, body.public_key)
        except db.AddressPoolExhausted:
            raise HTTPException(status_code=409, detail="No free device address left") from None
        if device_id is None:
            raise HTTPException(status_code=403, detail="Device belongs to another account")
        ip = db.register_network_device(body.network_id, device_id)
        if ip is None:
            raise HTTPException(status_code=403, detail="Network membership required")
        with vpn_change([body.public_key]):
            add_peer(body.public_key, ip)
            save_peers()
            db.activate_device(body.network_id, device_id)
    return {"ip": ip, "server_public_key": SERVER_PUBLIC_KEY,
            "endpoint": ENDPOINT, "obfuscation": OBFUSCATION}


@app.patch("/devices/{device_id}")
def update_device_name(body: UpdateDeviceRequest, device_id: int, user_id=Depends(current_user)):
    if not db.update_device_name(device_id, user_id, body.name):
        raise HTTPException(status_code=404, detail="Device not found")
    return {"status": "ok"}


@app.post("/heartbeat")
def heartbeat(body: DeviceRequest, request: Request, user_id=Depends(current_user)):
    with vpn_lock:
        require_member(body.network_id, user_id)
        require_device(body.public_key, user_id)
        if not vpn_ready:
            raise HTTPException(status_code=503, detail="VPN state requires recovery")
        source_ip = request.client.host if request.client else ""
        if not db.heartbeat(body.network_id, body.public_key, source_ip):
            raise HTTPException(status_code=403, detail="Heartbeat must originate from the active VPN address")
    return {"status": "ok"}


@app.post("/disconnect")
def disconnect(body: DeviceRequest, user_id=Depends(current_user)):
    with vpn_lock:
        require_device(body.public_key, user_id)
        if db.active_device(body.network_id, body.public_key) is None:
            return {"status": "ok"}
        with vpn_change([body.public_key]):
            drop_peer(body.public_key)
            save_peers()
            db.deactivate_device(body.network_id, body.public_key)
    return {"status": "ok"}
