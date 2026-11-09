import subprocess

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel

import db

WG_CONFIG = "/etc/amnezia/amneziawg/wg0.conf"
WG_PUBKEY_FILE = "/etc/amnezia/amneziawg/server_public.key"

SERVER_IP = "168.113.158.99"

WANTED = {"jc", "jmin", "jmax", "s1", "s2", "h1", "h2", "h3", "h4"}


def load_config():
    config = {}
    for line in open(WG_CONFIG):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        key, sep, value = line.partition("=")
        if not sep:
            continue
        config[key.strip().lower()] = value.strip()
    return config


CONFIG = load_config()
OBFUSCATION = {key: int(CONFIG[key]) for key in WANTED if key in CONFIG}
LISTEN_PORT = int(CONFIG["listenport"])
ENDPOINT = f"{SERVER_IP}:{LISTEN_PORT}"
SERVER_PUBLIC_KEY = open(WG_PUBKEY_FILE).read().strip()

app = FastAPI(title="NSU VPN Coordinator")

db.init_db()


class RegisterRequest(BaseModel):
    network_id: int
    name: str
    public_key: str


class NetworkRequest(BaseModel):
    user_id: int
    name: str


class LoginRequest(BaseModel):
    username: str
    password: str


class SignupRequest(BaseModel):
    username: str
    password: str


class LeaveRequest(BaseModel):
    public_key: str


def add_peer(public_key, ip):
    subprocess.run(
        ["awg", "set", "wg0", "peer", public_key, "allowed-ips", f"{ip}/32"],
        check=True,
    )
    subprocess.run(["awg-quick", "save", "wg0"], check=True)


def drop_peer(public_key):
    # Пир мог уже отсутствовать в туннеле: удаление тогда просто ничего не делает.
    subprocess.run(["awg", "set", "wg0", "peer", public_key, "remove"],
                   check=False, capture_output=True)
    subprocess.run(["awg-quick", "save", "wg0"], check=False, capture_output=True)


@app.get("/health")
def health():
    return {"status": "ok"}


@app.post("/signup")
def signup(body: SignupRequest):
    user_id = db.create_user(body.username, body.password)
    if user_id is None:
        raise HTTPException(status_code=409, detail="The name is taken")
    return {"id": user_id}


@app.post("/login")
def login(body: LoginRequest):
    user_id = db.authenticate(body.username, body.password)
    if user_id is None:
        raise HTTPException(status_code=401, detail="Incorrect login or password")
    return {"id": user_id}


@app.get("/networks")
def networks(user_id: int, public_key: str = None):
    return db.list_networks(user_id, public_key)


@app.get("/networks/{network_id}")
def network(network_id: int):
    info = db.get_network(network_id)
    if info is None:
        raise HTTPException(status_code=404, detail="There is no such network")
    return {"id": info["id"], "name": info["name"], "subnet": info["subnet"]}


@app.post("/networks")
def create_network(body: NetworkRequest):
    network_info = db.create_network(body.user_id, body.name)
    if network_info is None:
        raise HTTPException(status_code=409, detail="There is no free subnet left")
    return network_info


@app.delete("/networks/{network_id}")
def delete_network(network_id: int):
    keys = db.remove_network(network_id)
    if keys is None:
        raise HTTPException(status_code=404, detail="There is no such network")
    for key in keys:
        drop_peer(key)
    return {"status": "ok"}


@app.post("/register")
def register(body: RegisterRequest):
    ip = db.register_peer(body.network_id, body.name, body.public_key)
    if ip is None:
        raise HTTPException(status_code=409,
                            detail="There is no such network or all addresses are in use")

    add_peer(body.public_key, ip)

    return {
        "ip": ip,
        "server_public_key": SERVER_PUBLIC_KEY,
        "endpoint": ENDPOINT,
        "obfuscation": OBFUSCATION,
    }


@app.post("/leave")
def leave(body: LeaveRequest):
    # Выход из сети: устройство пропадает из неё у всех, сама сеть остаётся.
    ip = db.remove_peer(body.public_key)
    if ip is None:
        raise HTTPException(status_code=404,
                            detail="This device is not connected to any network")
    drop_peer(body.public_key)
    return {"status": "ok"}


@app.get("/peers")
def peers(network_id: int, public_key: str):
    db.touch_peer(public_key)
    return db.list_peers(network_id)
