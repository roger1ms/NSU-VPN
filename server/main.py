import base64
import binascii
import logging
import sqlite3
import subprocess
from contextlib import asynccontextmanager, contextmanager
from threading import Lock

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, ConfigDict, Field, field_validator

if __package__:
    from . import db
else:
    import db

WG_CONFIG = "/etc/amnezia/amneziawg/wg0.conf"
WG_PUBKEY_FILE = "/etc/amnezia/amneziawg/server_public.key"
SERVER_IP = "168.113.158.99"
WANTED = {"jc", "jmin", "jmax", "s1", "s2", "h1", "h2", "h3", "h4"}
COMMAND_TIMEOUT = 10
logger = logging.getLogger(__name__)
vpn_lock = Lock()
vpn_ready = False
OBFUSCATION = {}
ENDPOINT = ""
SERVER_PUBLIC_KEY = ""


def load_config():
    config = {}
    with open(WG_CONFIG) as source:
        for line in source:
            key, sep, value = line.strip().partition("=")
            if sep and not key.startswith("#"):
                config[key.strip().lower()] = value.strip()
    return config


def run_command(args):
    return subprocess.run(args, check=True, capture_output=True, text=True, timeout=COMMAND_TIMEOUT)


def add_peer(public_key, ip):
    run_command(["awg", "set", "wg0", "peer", public_key, "allowed-ips", f"{ip}/32"])


def drop_peer(public_key):
    run_command(["awg", "set", "wg0", "peer", public_key, "remove"])


def save_peers():
    run_command(["awg-quick", "save", "wg0"])


def restore_peers(keys):
    expected = db.active_peers()
    for key in keys:
        if key in expected:
            add_peer(key, expected[key])
        else:
            drop_peer(key)
    save_peers()


@contextmanager
def vpn_change(keys):
    global vpn_ready
    if not vpn_ready:
        raise HTTPException(status_code=503, detail="VPN state requires recovery")
    try:
        yield
    except Exception:
        logger.exception("Не удалось завершить изменение VPN")
        try:
            restore_peers(keys)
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
        actual = set(run_command(["awg", "show", "wg0", "peers"]).stdout.split())
        restore_peers(actual | set(db.active_peers()))
        db.reset_online()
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


@app.post("/signup")
def signup(body: LoginRequest):
    try:
        user_id = db.create_user(body.username, body.password)
    except sqlite3.IntegrityError:
        user_id = None
    if user_id is None:
        raise HTTPException(status_code=409, detail="The name is taken")
    return db.create_session(user_id)


@app.post("/login")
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
    return {"id": info["id"], "name": info["name"], "subnet": info["subnet"], "owner_id": info["user_id"]}


@app.post("/networks")
def create_network(body: NetworkRequest, user_id=Depends(current_user)):
    info = db.create_network(user_id, body.name)
    if info is None:
        raise HTTPException(status_code=409, detail="No free subnet left")
    return info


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
            db.remove_network(network_id)
    return {"status": "ok"}


@app.get("/networks/{network_id}/invite")
def invite(network_id: int, user_id=Depends(current_user)):
    token = db.get_invite_token(network_id, user_id)
    if token is None:
        raise HTTPException(status_code=403, detail="Only the owner can get the invitation")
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
        device_id = db.register_device(user_id, body.name, body.public_key)
        if device_id is None:
            raise HTTPException(status_code=403, detail="Device belongs to another account")
        ip = db.register_network_device(body.network_id, device_id)
        if ip is None:
            raise HTTPException(status_code=409, detail="No address available")
        with vpn_change([body.public_key]):
            add_peer(body.public_key, ip)
            save_peers()
            db.activate_device(body.network_id, device_id)
    return {"ip": ip, "server_public_key": SERVER_PUBLIC_KEY,
            "endpoint": ENDPOINT, "obfuscation": OBFUSCATION}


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
