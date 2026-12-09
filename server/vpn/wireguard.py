import base64
import re
from ipaddress import IPv4Address, IPv6Address

from . import system_commands


WG_INTERFACE = "wg0"
WG_CONFIG = f"/etc/amnezia/amneziawg/{WG_INTERFACE}.conf"
WG_PUBKEY_FILE = "/etc/amnezia/amneziawg/server_public.key"
SERVER_IP = "168.113.158.99"
WANTED = {"jc", "jmin", "jmax", "s1", "s2", "h1", "h2", "h3", "h4"}
_DNS_LABEL = re.compile(r"[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")


def validate_public_key(value: str) -> str:
    try:
        key = base64.b64decode(value, validate=True)
    except ValueError:
        raise ValueError("Invalid public key") from None
    if len(key) != 32 or base64.b64encode(key).decode() != value:
        raise ValueError("Invalid public key")
    return value


def validate_endpoint(value: str) -> str:
    host, _, port = value.rpartition(":")
    if re.fullmatch(r"[0-9]{1,5}", port) is None or not 1 <= int(port) <= 65535:
        raise ValueError("Endpoint must have a port between 1 and 65535")

    if host.startswith("[") and host.endswith("]"):
        IPv6Address(host[1:-1])
    elif re.fullmatch(r"[0-9.]+", host):
        IPv4Address(host)
    else:
        hostname = host.removesuffix(".")
        if len(hostname) > 253 or not all(_DNS_LABEL.fullmatch(label) for label in hostname.split(".")):
            raise ValueError("Endpoint must have a valid host")
    return value


def _load_config():
    config = {}
    with open(WG_CONFIG) as source:
        for line in source:
            key, sep, value = line.strip().partition("=")
            if sep and not key.startswith("#"):
                config[key.strip().lower()] = value.strip()
    return config


def load_connection_parameters():
    config = _load_config()
    obfuscation = {key: int(config[key]) for key in WANTED if key in config}
    endpoint = validate_endpoint(f"{SERVER_IP}:{int(config['listenport'])}")
    with open(WG_PUBKEY_FILE) as source:
        public_key = validate_public_key(source.read().strip())
    return obfuscation, endpoint, public_key


def list_peers():
    result = system_commands.run_command(["awg", "show", WG_INTERFACE, "peers"])
    return set(result.stdout.split())


def add_peer(public_key, ip):
    system_commands.run_command(["awg", "set", WG_INTERFACE, "peer", public_key, "allowed-ips", f"{ip}/32"])


def drop_peer(public_key):
    system_commands.run_command(["awg", "set", WG_INTERFACE, "peer", public_key, "remove"])


def save_peers():
    system_commands.run_command(["awg-quick", "save", WG_INTERFACE])


def restore_peers(keys, expected):
    for key in keys:
        if key in expected:
            ip, _ = expected[key]
            add_peer(key, ip)
        else:
            drop_peer(key)
    save_peers()
