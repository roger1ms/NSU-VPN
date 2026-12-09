import secrets
import time
from dataclasses import dataclass

if __package__:
    from . import errors, vpn_service
    from .db import devices, networks as network_store, vpn_state
    from .vpn import wireguard
else:
    import errors
    import vpn_service
    from db import devices, networks as network_store, vpn_state
    from vpn import wireguard


ONLINE_TIMEOUT = 90


@dataclass(frozen=True)
class VpnRegistration:
    ip: str
    server_public_key: str
    endpoint: str
    obfuscation: dict[str, int]


def require_member(network_id, user_id):
    info = network_store.get_network(network_id)
    if info is None:
        raise errors.NotFound("Network not found")
    if not network_store.is_member(network_id, user_id):
        raise errors.Forbidden("Network membership required")
    return info


def require_device(public_key, user_id):
    device = devices.get_device(public_key)
    if device is None or device["user_id"] != user_id:
        raise errors.Forbidden("Device does not belong to this account")
    return device


def _online_since():
    return int(time.time()) - ONLINE_TIMEOUT


def networks(user_id):
    return network_store.list_user_networks(user_id, online_since=_online_since())


def network(network_id: int, user_id):
    info = require_member(network_id, user_id)
    return {"id": info["id"], "name": info["name"], "subnet": str(devices.VPN_POOL),
            "owner_id": info["user_id"]}


def _generate_invite_token():
    return secrets.token_urlsafe(32)


def create_network(user_id, name):
    invite_token = _generate_invite_token()
    return network_store.create_network(user_id, name, invite_token=invite_token)


def delete_network(network_id: int, user_id):
    with vpn_service.vpn_lock:
        info = require_member(network_id, user_id)
        if info["user_id"] != user_id:
            raise errors.Forbidden("Only the owner can delete this network")
        keys = vpn_state.active_keys(network_id)
        with vpn_service.vpn_change(keys):
            for key in keys:
                wireguard.drop_peer(key)
            wireguard.save_peers()
            if not network_store.remove_network(network_id):
                raise RuntimeError("Network disappeared during deletion")


def delete_member(network_id: int, target_user_id: int, user_id):
    with vpn_service.vpn_lock:
        info = require_member(network_id, user_id)
        if info["user_id"] != user_id:
            raise errors.Forbidden("Only the owner can delete other users from network")
        if user_id == target_user_id:
            raise errors.Forbidden("Owner must delete the network instead")
        if not network_store.is_member(network_id, target_user_id):
            raise errors.NotFound("There is no such user in this network")
        keys = vpn_state.active_keys(network_id, target_user_id)
        with vpn_service.vpn_change(keys):
            for key in keys:
                wireguard.drop_peer(key)
            wireguard.save_peers()
            if not network_store.leave_network(network_id, target_user_id):
                raise RuntimeError("Network membership disappeared during removal")


def invite(network_id: int, user_id):
    token = network_store.get_invite_token(network_id, user_id)
    if token is None:
        raise errors.Forbidden("Only the owner can get the invitation")
    return token


def rotate_invite(network_id: int, user_id):
    token = network_store.rotate_invite_token(network_id, user_id, new_invite_token=_generate_invite_token())
    if token is None:
        raise errors.Forbidden("Only the owner can rotate the invitation")
    return token


def join(user_id, invite_token):
    with vpn_service.vpn_lock:
        network = network_store.join_network(invite_token, user_id)
        if network is None:
            raise errors.NotFound("Invalid invitation")
    return network


def members(network_id: int, user_id):
    require_member(network_id, user_id)
    return network_store.list_network_members(network_id, online_since=_online_since())


def leave(network_id: int, user_id):
    with vpn_service.vpn_lock:
        info = require_member(network_id, user_id)
        if info["user_id"] == user_id:
            raise errors.Forbidden("Owner must delete the network instead")
        keys = vpn_state.active_keys(network_id, user_id)
        with vpn_service.vpn_change(keys):
            for key in keys:
                wireguard.drop_peer(key)
            wireguard.save_peers()
            network_store.leave_network(network_id, user_id)


def register(user_id, network_id, public_key, name) -> VpnRegistration:
    with vpn_service.vpn_lock:
        require_member(network_id, user_id)
        try:
            device_id = devices.register_device(user_id, name, public_key)
        except devices.AddressPoolExhausted:
            raise errors.Conflict("No free device address left") from None
        if device_id is None:
            raise errors.Forbidden("Device belongs to another account")
        ip = vpn_state.register_network_device(network_id, device_id)
        if ip is None:
            raise errors.Forbidden("Network membership required")
        with vpn_service.vpn_change([public_key]):
            wireguard.add_peer(public_key, ip)
            wireguard.save_peers()
            vpn_state.activate_device(network_id, device_id)
    parameters = vpn_service.connection_parameters()
    return VpnRegistration(
        ip=ip,
        server_public_key=parameters["server_public_key"],
        endpoint=parameters["endpoint"],
        obfuscation=parameters["obfuscation"].copy(),
    )


def update_device_name(device_id, user_id, name):
    if not devices.update_device_name(device_id, user_id, name):
        raise errors.NotFound("Device not found")


def heartbeat(user_id, network_id, public_key, source_ip):
    with vpn_service.vpn_lock:
        require_member(network_id, user_id)
        require_device(public_key, user_id)
        vpn_service.ensure_vpn_ready()
        if not vpn_state.heartbeat(network_id, public_key, source_ip):
            raise errors.Forbidden("Heartbeat must originate from the active VPN address")


def disconnect(user_id, network_id, public_key):
    with vpn_service.vpn_lock:
        require_device(public_key, user_id)
        if vpn_state.active_device(network_id, public_key) is None:
            return
        with vpn_service.vpn_change([public_key]):
            wireguard.drop_peer(public_key)
            wireguard.save_peers()
            vpn_state.deactivate_device(network_id, public_key)
