from collections import defaultdict

from . import system_commands
from .wireguard import WG_INTERFACE


NFT_TABLE = "inet nsuvpn_isolation"
_network_sizes = {}


def _group_peer_addresses(peers):
    networks = defaultdict(list)
    for address, network_id in peers.values():
        networks[network_id].append(address)
    return networks


def _create_network_rules(network_id):
    return [
        f"add set {NFT_TABLE} members_{network_id} {{ type ipv4_addr; }}",
        f"add chain {NFT_TABLE} network_{network_id}",
        f"add rule {NFT_TABLE} network_{network_id} ip daddr @members_{network_id} accept",
    ]


def _run_nft_batch(rules):
    system_commands.run_command(["nft", "-f", "-"], script="\n".join(rules) + "\n")


def set_peer_networks(peers):
    """Rebuild the VPN isolation table at startup or when recovering from a failure."""
    networks = _group_peer_addresses(peers)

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
        rules.extend(_create_network_rules(network_id))
        rules.extend([
            f"add element {NFT_TABLE} members_{network_id} {{ {address_list} }}",
            f"add element {NFT_TABLE} network_by_source {{ {sources} }}",
        ])

    _run_nft_batch(rules)
    _network_sizes.clear()
    _network_sizes.update({network_id: len(addresses) for network_id, addresses in networks.items()})


def update_peer_elements(peers, *, add):
    """Update only the peer addresses and groups involved in the current change."""
    if not peers:
        return

    rules = []
    new_sizes = {}
    operation = "add" if add else "delete"
    for network_id, addresses in _group_peer_addresses(peers).items():
        old_size = _network_sizes.get(network_id, 0)
        new_size = old_size + len(addresses) if add else old_size - len(addresses)
        if new_size < 0:
            raise RuntimeError("Firewall peer count is out of sync")

        if old_size == 0:
            rules.extend(_create_network_rules(network_id))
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

    _run_nft_batch(rules)
    for network_id, size in new_sizes.items():
        if size:
            _network_sizes[network_id] = size
        else:
            _network_sizes.pop(network_id)
