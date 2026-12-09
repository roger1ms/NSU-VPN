import logging
from contextlib import contextmanager
from threading import Lock

if __package__:
    from . import errors
    from .db import core, vpn_state
    from .vpn import firewall, wireguard
else:
    import errors
    from db import core, vpn_state
    from vpn import firewall, wireguard


logger = logging.getLogger(__name__)
vpn_lock = Lock()
vpn_ready = False

_obfuscation = {}
_endpoint = ""
_server_public_key = ""


@contextmanager
def vpn_change(keys):
    global vpn_ready
    ensure_vpn_ready()
    keys = set(keys)
    try:
        firewall.update_peer_elements(vpn_state.active_peers(keys), add=False)
        yield
        firewall.update_peer_elements(vpn_state.active_peers(keys), add=True)
    except Exception:
        logger.exception("Не удалось завершить изменение VPN")
        try:
            expected = vpn_state.active_peers()
            wireguard.restore_peers(keys, expected)
            firewall.set_peer_networks(expected)
        except Exception:
            vpn_ready = False
            logger.exception("Не удалось восстановить VPN; изменения заблокированы до перезапуска")
        raise errors.VpnUnavailable("Could not update VPN; retry later") from None


def start_vpn():
    global _obfuscation, _endpoint, _server_public_key, vpn_ready
    vpn_ready = False
    core.init_db()
    _obfuscation, _endpoint, _server_public_key = wireguard.load_connection_parameters()

    with vpn_lock:
        firewall.set_peer_networks({})
        actual = wireguard.list_peers()
        expected = vpn_state.active_peers()
        wireguard.restore_peers(actual | expected.keys(), expected)
        vpn_state.reset_online()
        firewall.set_peer_networks(expected)
        vpn_ready = True


def stop_vpn():
    global vpn_ready
    vpn_ready = False


def ensure_vpn_ready():
    if not vpn_ready:
        raise errors.VpnUnavailable("VPN state requires recovery")


def connection_parameters():
    return {"server_public_key": _server_public_key, "endpoint": _endpoint, "obfuscation": _obfuscation}
