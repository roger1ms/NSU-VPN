import time
from ipaddress import IPv4Address

from .core import get_db
from .devices import VPN_POOL


def is_member(network_id, user_id):
    connection = get_db()
    try:
        return connection.execute("SELECT 1 FROM network_members WHERE network_id = ? AND user_id = ?",
                                  (network_id, user_id)).fetchone() is not None
    finally:
        connection.close()


def create_network(user_id, name, *, invite_token):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        cursor = connection.cursor()

        cursor.execute("""INSERT INTO networks (user_id, name, invite_token, created_at)
                          VALUES (?, ?, ?, ?)""",
                       (user_id, name, invite_token, int(time.time())))
        network_id = cursor.lastrowid
        cursor.execute("""INSERT INTO network_members (network_id, user_id, joined_at)
                          VALUES (?, ?, ?)""", (network_id, user_id, int(time.time())))
        connection.commit()

        return {"id": network_id, "name": name, "subnet": str(VPN_POOL)}
    finally:
        connection.close()


def get_invite_token(network_id, user_id):
    connection = get_db()
    try:
        row = connection.execute("SELECT invite_token FROM networks WHERE id = ? AND user_id = ?",
                                 (network_id, user_id)).fetchone()
        return row["invite_token"] if row else None
    finally:
        connection.close()


def rotate_invite_token(network_id, user_id, *, new_invite_token):
    connection = get_db()
    try:
        cursor = connection.execute(
            "UPDATE networks SET invite_token = ? WHERE id = ? AND user_id = ?",
            (new_invite_token, network_id, user_id),
        )
        if cursor.rowcount != 1:
            return None
        connection.commit()
        return new_invite_token
    finally:
        connection.close()


def join_network(invite_token, user_id):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        network = connection.execute("SELECT id, name, user_id FROM networks WHERE invite_token = ?", (invite_token,)).fetchone()
        user = connection.execute("SELECT id FROM users WHERE id = ?", (user_id,)).fetchone()
        if network is None or user is None:
            return None
        network_id = network["id"]
        connection.execute("""INSERT OR IGNORE INTO network_members (network_id, user_id, joined_at)
                              VALUES (?, ?, ?)""", (network_id, user_id, int(time.time())))
        connection.commit()
        return {"id": network_id, "name": network["name"], "subnet": str(VPN_POOL),
                "mine": network["user_id"] == user_id}
    finally:
        connection.close()


def list_user_networks(user_id, *, online_since):
    connection = get_db()
    try:
        rows = connection.execute("""
            SELECT n.id, n.name, n.user_id,
                   COUNT(DISTINCT member.user_id) AS members_count,
                   COUNT(DISTINCT CASE WHEN nd.last_seen > ? THEN member.user_id END) AS online_count
            FROM networks n
            JOIN network_members mine ON mine.network_id = n.id AND mine.user_id = ?
            JOIN network_members member ON member.network_id = n.id
            LEFT JOIN devices d ON d.user_id = member.user_id
            LEFT JOIN network_devices nd ON nd.network_id = n.id AND nd.device_id = d.id
            GROUP BY n.id
            ORDER BY n.id
        """, (online_since, user_id)).fetchall()
        return [{"id": r["id"], "name": r["name"], "subnet": str(VPN_POOL),
                 "mine": r["user_id"] == user_id, "members_count": r["members_count"],
                 "online_count": r["online_count"]} for r in rows]
    finally:
        connection.close()


def list_network_members(network_id, *, online_since):
    connection = get_db()
    try:
        users = connection.execute("""SELECT u.id, u.username FROM users u
                                      JOIN network_members m ON m.user_id = u.id
                                      WHERE m.network_id = ? ORDER BY u.id""", (network_id,)).fetchall()
        rows = connection.execute("""SELECT d.id, d.user_id, d.name, d.ip, nd.last_seen
                                     FROM network_devices nd JOIN devices d ON d.id = nd.device_id
                                     WHERE nd.network_id = ? ORDER BY d.id""", (network_id,)).fetchall()
        result = []
        for user in users:
            devices = [{"id": r["id"], "name": r["name"], "ip": str(IPv4Address(r["ip"])),
                        "status": "online" if r["last_seen"] is not None and r["last_seen"] > online_since else "offline"}
                       for r in rows if r["user_id"] == user["id"]]
            result.append({"id": user["id"], "name": user["username"], "devices": devices,
                           "status": "online" if any(d["status"] == "online" for d in devices) else "offline"})
        return result
    finally:
        connection.close()


def leave_network(network_id, user_id):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("""SELECT n.user_id FROM networks n JOIN network_members m ON m.network_id = n.id
                                    WHERE n.id = ? AND m.user_id = ?""", (network_id, user_id)).fetchone()
        if row is None or row["user_id"] == user_id:
            return False
        connection.execute("""DELETE FROM active_devices WHERE network_id = ? AND device_id IN
                              (SELECT id FROM devices WHERE user_id = ?)""", (network_id, user_id))
        connection.execute("""DELETE FROM network_devices WHERE network_id = ? AND device_id IN
                              (SELECT id FROM devices WHERE user_id = ?)""", (network_id, user_id))
        connection.execute("DELETE FROM network_members WHERE network_id = ? AND user_id = ?", (network_id, user_id))
        connection.commit()
        return True
    finally:
        connection.close()


def get_network(network_id):
    connection = get_db()
    try:
        row = connection.execute("""SELECT id, user_id, name FROM networks
                                    WHERE id = ?""", (network_id,)).fetchone()
        if row is None:
            return None
        return {"id": row["id"], "user_id": row["user_id"],
                "name": row["name"]}
    finally:
        connection.close()


def remove_network(network_id):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("""SELECT id FROM networks WHERE id = ?""",
                                 (network_id,)).fetchone()
        if row is None:
            return False
        connection.execute("DELETE FROM active_devices WHERE network_id = ?", (network_id,))
        connection.execute("DELETE FROM network_devices WHERE network_id = ?", (network_id,))
        connection.execute("DELETE FROM network_members WHERE network_id = ?", (network_id,))
        connection.execute("""DELETE FROM networks WHERE id = ?""", (network_id,))
        connection.commit()
        return True
    finally:
        connection.close()
