import time
from ipaddress import IPv4Network

from .core import get_db


VPN_POOL = IPv4Network("10.9.0.0/16")
FIRST_DEVICE_IP = int(VPN_POOL.network_address) + 2 
LAST_DEVICE_IP = int(VPN_POOL.broadcast_address) - 1


class AddressPoolExhausted(Exception):
    pass


def get_device(public_key):
    connection = get_db()
    try:
        return connection.execute("SELECT id, user_id FROM devices WHERE public_key = ?", (public_key,)).fetchone()
    finally:
        connection.close()


def update_device_name(device_id, user_id, name):
    connection = get_db()
    try:
        cursor = connection.execute("UPDATE devices SET name = ? WHERE id = ? AND user_id = ?",
                                    (name, device_id, user_id))
        connection.commit()
        return cursor.rowcount == 1
    finally:
        connection.close()


def next_device_ip(connection):
    last_ip = connection.execute("SELECT MAX(ip) FROM devices").fetchone()[0]
    ip = FIRST_DEVICE_IP if last_ip is None else last_ip + 1
    if ip <= LAST_DEVICE_IP:
        return ip

    ip = FIRST_DEVICE_IP
    for row in connection.execute("SELECT ip FROM devices ORDER BY ip"):
        if row["ip"] > ip:
            return ip
        ip = row["ip"] + 1
    raise AddressPoolExhausted()


def register_device(user_id, name, public_key):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("SELECT id, user_id FROM devices WHERE public_key = ?", (public_key,)).fetchone()
        if row:
            return row["id"] if row["user_id"] == user_id else None
        if connection.execute("SELECT id FROM users WHERE id = ?", (user_id,)).fetchone() is None:
            return None
        ip = next_device_ip(connection)
        cursor = connection.execute("""INSERT INTO devices (user_id, name, public_key, ip, created_at)
                                       VALUES (?, ?, ?, ?, ?)""", (user_id, name, public_key, ip, int(time.time())))
        connection.commit()
        return cursor.lastrowid
    finally:
        connection.close()
