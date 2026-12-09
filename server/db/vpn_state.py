import time
from ipaddress import AddressValueError, IPv4Address

from .core import get_db


def active_peers(keys=None):
    query = """SELECT d.public_key, d.ip, a.network_id
        FROM active_devices a JOIN devices d ON d.id = a.device_id"""
    if keys is not None:
        keys = tuple(keys)
        if not keys:
            return {}

    connection = get_db()
    try:
        if keys is None:
            rows = connection.execute(query).fetchall()
        else:
            rows = []
            connection.execute("BEGIN")
            for start in range(0, len(keys), 500):
                batch = keys[start:start + 500]
                placeholders = ", ".join("?" for _ in batch)
                rows.extend(connection.execute(f"{query} WHERE d.public_key IN ({placeholders})", batch))
        return {r["public_key"]: (str(IPv4Address(r["ip"])), r["network_id"]) for r in rows}
    finally:
        connection.close()


def reset_online():
    connection = get_db()
    try:
        connection.execute("UPDATE network_devices SET last_seen = NULL")
        connection.commit()
    finally:
        connection.close()


def register_network_device(network_id, device_id):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("""SELECT d.ip FROM devices d
                                    JOIN network_members m ON m.user_id = d.user_id
                                    WHERE m.network_id = ? AND d.id = ?""", (network_id, device_id)).fetchone()
        if row is None:
            return None
        connection.execute("""INSERT OR IGNORE INTO network_devices (network_id, device_id)
                              VALUES (?, ?)""", (network_id, device_id))
        connection.commit()
        return str(IPv4Address(row["ip"]))
    finally:
        connection.close()


def activate_device(network_id, device_id):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        connection.execute("UPDATE network_devices SET last_seen = NULL WHERE device_id = ?", (device_id,))
        connection.execute("""INSERT INTO active_devices (device_id, network_id) VALUES (?, ?)
                              ON CONFLICT(device_id) DO UPDATE SET network_id = excluded.network_id""",
                           (device_id, network_id))
        connection.commit()
    finally:
        connection.close()


def active_device(network_id, public_key):
    connection = get_db()
    try:
        return connection.execute("""SELECT d.id, d.public_key, d.user_id FROM devices d
            JOIN active_devices a ON a.device_id = d.id
            WHERE a.network_id = ? AND d.public_key = ?""", (network_id, public_key)).fetchone()
    finally:
        connection.close()


def heartbeat(network_id, public_key, source_ip):
    try:
        source_address = int(IPv4Address(source_ip))
    except AddressValueError:
        return False
    connection = get_db()
    try:
        cursor = connection.execute("""UPDATE network_devices SET last_seen = ?
            WHERE network_id = ? AND device_id IN (
                SELECT d.id FROM devices d JOIN active_devices a ON a.device_id = d.id
                WHERE d.ip = ? AND d.public_key = ? AND a.network_id = ?
            )""", (int(time.time()), network_id, source_address, public_key, network_id))
        connection.commit()
        return cursor.rowcount == 1
    finally:
        connection.close()


def deactivate_device(network_id, public_key):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("""SELECT d.id FROM devices d JOIN active_devices a ON a.device_id = d.id
                                    WHERE a.network_id = ? AND d.public_key = ?""", (network_id, public_key)).fetchone()
        if row is None:
            return False
        connection.execute("DELETE FROM active_devices WHERE device_id = ?", (row["id"],))
        connection.execute("UPDATE network_devices SET last_seen = NULL WHERE device_id = ? AND network_id = ?",
                           (row["id"], network_id))
        connection.commit()
        return True
    finally:
        connection.close()


def active_keys(network_id, user_id=None):
    connection = get_db()
    try:
        return [r["public_key"] for r in connection.execute("""SELECT d.public_key FROM devices d
            JOIN active_devices a ON a.device_id = d.id
            WHERE a.network_id = ? AND (? IS NULL OR d.user_id = ?)""",
            (network_id, user_id, user_id)).fetchall()]
    finally:
        connection.close()
