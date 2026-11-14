import hashlib
import hmac
import secrets
import sqlite3 as sql
import time
from pathlib import Path

DB_PATH = Path(__file__).parent / "vpn.db"
PBKDF2_ITERATIONS = 100_000
SESSION_TTL = 30 * 24 * 60 * 60


def get_db():
    connection = sql.connect(DB_PATH, timeout=10)
    connection.row_factory = sql.Row
    connection.execute("PRAGMA foreign_keys = ON")
    return connection


def init_db():
    connection = get_db()
    try:
        connection.execute("PRAGMA journal_mode = WAL")

        connection.execute("""
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT UNIQUE NOT NULL,
                password_hash TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS networks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER NOT NULL REFERENCES users(id),
                name TEXT NOT NULL,
                subnet TEXT NOT NULL,
                invite_token TEXT UNIQUE NOT NULL,
                created_at INTEGER NOT NULL
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS sessions (
                token_hash TEXT PRIMARY KEY,
                user_id INTEGER NOT NULL REFERENCES users(id),
                expires_at INTEGER NOT NULL
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS network_members (
                network_id INTEGER NOT NULL REFERENCES networks(id),
                user_id INTEGER NOT NULL REFERENCES users(id),
                joined_at INTEGER NOT NULL,
                PRIMARY KEY (network_id, user_id)
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS devices (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER NOT NULL REFERENCES users(id),
                name TEXT NOT NULL,
                public_key TEXT UNIQUE NOT NULL,
                created_at INTEGER NOT NULL
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS network_devices (
                network_id INTEGER NOT NULL REFERENCES networks(id),
                device_id INTEGER NOT NULL REFERENCES devices(id),
                ip TEXT NOT NULL,
                last_seen INTEGER,
                PRIMARY KEY (network_id, device_id),
                UNIQUE (network_id, ip)
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS active_devices (
                device_id INTEGER PRIMARY KEY,
                network_id INTEGER NOT NULL,
                FOREIGN KEY (network_id, device_id) REFERENCES network_devices(network_id, device_id)
            )
        """)

        connection.execute("""
            INSERT OR IGNORE INTO network_members (network_id, user_id, joined_at)
            SELECT id, user_id, created_at FROM networks
        """)

        connection.commit()
    finally:
        connection.close()

# Пароли ------------------------
def hash_password(password):
    "salt делает хеши разных пользователей с одинаковыми паролями отличными"
    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, PBKDF2_ITERATIONS)
    return salt.hex() + "$" + digest.hex()


def verify_password(password, stored):
    try:
        salt_hex, digest_hex = stored.split("$")
        salt = bytes.fromhex(salt_hex)
        expected = bytes.fromhex(digest_hex)
    except (ValueError, AttributeError):
        return False

    actual = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, PBKDF2_ITERATIONS)
    return hmac.compare_digest(actual, expected)

# Пользователи ------------------
def create_user(username, password):
    connection = get_db()
    try:
        cursor = connection.cursor()

        row = cursor.execute("""SELECT id FROM users WHERE username = ?""",
                             (username,)).fetchone()
        if row:
            return None

        cursor.execute("""INSERT INTO users (username, password_hash, created_at)
                          VALUES (?, ?, ?)""",
                       (username, hash_password(password), int(time.time())))
        connection.commit()
        return cursor.lastrowid
    finally:
        connection.close()


def authenticate(username, password):
    connection = get_db()
    try:
        row = connection.execute("""SELECT id, password_hash FROM users
                                    WHERE username = ?""", (username,)).fetchone()
        if row is None:
            return None
        if not verify_password(password, row["password_hash"]):
            return None
        return row["id"]
    finally:
        connection.close()


def create_session(user_id):
    token = secrets.token_urlsafe(32)
    expires_at = int(time.time()) + SESSION_TTL
    connection = get_db()
    try:
        connection.execute("DELETE FROM sessions WHERE expires_at <= ?", (int(time.time()),))
        connection.execute("INSERT INTO sessions (token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                           (hashlib.sha256(token.encode()).hexdigest(), user_id, expires_at))
        connection.commit()
        return {"id": user_id, "token": token, "expires_at": expires_at}
    finally:
        connection.close()


def session_user(token):
    connection = get_db()
    try:
        row = connection.execute("SELECT user_id FROM sessions WHERE token_hash = ? AND expires_at > ?",
                                 (hashlib.sha256(token.encode()).hexdigest(), int(time.time()))).fetchone()
        return row["user_id"] if row else None
    finally:
        connection.close()


def revoke_session(token):
    connection = get_db()
    try:
        connection.execute("DELETE FROM sessions WHERE token_hash = ?", (hashlib.sha256(token.encode()).hexdigest(),))
        connection.commit()
    finally:
        connection.close()


def is_member(network_id, user_id):
    connection = get_db()
    try:
        return connection.execute("SELECT 1 FROM network_members WHERE network_id = ? AND user_id = ?",
                                  (network_id, user_id)).fetchone() is not None
    finally:
        connection.close()


def get_device(public_key):
    connection = get_db()
    try:
        return connection.execute("SELECT id, user_id FROM devices WHERE public_key = ?", (public_key,)).fetchone()
    finally:
        connection.close()


def active_peers():
    connection = get_db()
    try:
        rows = connection.execute("""SELECT d.public_key, nd.ip FROM active_devices a
            JOIN devices d ON d.id = a.device_id
            JOIN network_devices nd ON nd.device_id = a.device_id AND nd.network_id = a.network_id""").fetchall()
        return {r["public_key"]: r["ip"] for r in rows}
    finally:
        connection.close()


def reset_online():
    connection = get_db()
    try:
        connection.execute("UPDATE network_devices SET last_seen = NULL")
        connection.commit()
    finally:
        connection.close()


# Сети --------------------------
def create_network(user_id, name):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        cursor = connection.cursor()

        used = cursor.execute("""SELECT subnet FROM networks""").fetchall()
        taken = {int(row["subnet"].split(".")[2]) for row in used}

        octet = None
        for candidate in range(1, 256):
            if candidate not in taken:
                octet = candidate
                break
        if octet is None:
            return None

        subnet = f"10.9.{octet}.0/24"
        cursor.execute("""INSERT INTO networks (user_id, name, subnet, invite_token, created_at)
                          VALUES (?, ?, ?, ?, ?)""",
                       (user_id, name, subnet, secrets.token_urlsafe(32), int(time.time())))
        network_id = cursor.lastrowid
        cursor.execute("""INSERT INTO network_members (network_id, user_id, joined_at)
                          VALUES (?, ?, ?)""", (network_id, user_id, int(time.time())))
        connection.commit()

        return {"id": network_id, "name": name, "subnet": subnet}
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


def join_network(invite_token, user_id):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        network = connection.execute("SELECT id, name, subnet, user_id FROM networks WHERE invite_token = ?", (invite_token,)).fetchone()
        user = connection.execute("SELECT id FROM users WHERE id = ?", (user_id,)).fetchone()
        if network is None or user is None:
            return None
        network_id = network["id"]
        connection.execute("""INSERT OR IGNORE INTO network_members (network_id, user_id, joined_at)
                              VALUES (?, ?, ?)""", (network_id, user_id, int(time.time())))
        connection.commit()
        return {"id": network_id, "name": network["name"], "subnet": network["subnet"],
                "mine": network["user_id"] == user_id}
    finally:
        connection.close()


def list_user_networks(user_id):
    connection = get_db()
    try:
        rows = connection.execute("""SELECT n.id, n.name, n.subnet, n.user_id
                                     FROM networks n JOIN network_members m ON m.network_id = n.id
                                     WHERE m.user_id = ? ORDER BY n.id""", (user_id,)).fetchall()
        return [{"id": r["id"], "name": r["name"], "subnet": r["subnet"],
                 "mine": r["user_id"] == user_id} for r in rows]
    finally:
        connection.close()


def register_device(user_id, name, public_key):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("SELECT id, user_id FROM devices WHERE public_key = ?", (public_key,)).fetchone()
        if row:
            if row["user_id"] != user_id:
                return None
            connection.execute("UPDATE devices SET name = ? WHERE id = ?", (name, row["id"]))
            device_id = row["id"]
        else:
            if connection.execute("SELECT id FROM users WHERE id = ?", (user_id,)).fetchone() is None:
                return None
            cursor = connection.execute("""INSERT INTO devices (user_id, name, public_key, created_at)
                                           VALUES (?, ?, ?, ?)""", (user_id, name, public_key, int(time.time())))
            device_id = cursor.lastrowid
        connection.commit()
        return device_id
    finally:
        connection.close()


def register_network_device(network_id, device_id):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("""SELECT n.subnet FROM networks n
                                    JOIN network_members m ON m.network_id = n.id
                                    JOIN devices d ON d.user_id = m.user_id
                                    WHERE n.id = ? AND d.id = ?""", (network_id, device_id)).fetchone()
        if row is None:
            return None
        existing = connection.execute("""SELECT ip FROM network_devices
                                         WHERE network_id = ? AND device_id = ?""",
                                      (network_id, device_id)).fetchone()
        if existing:
            return existing["ip"]
        used = {r["ip"] for r in connection.execute("SELECT ip FROM network_devices WHERE network_id = ?", (network_id,))}
        prefix = row["subnet"].split(".")[:3]
        for host in range(2, 255):
            ip = ".".join(prefix + [str(host)])
            if ip not in used:
                connection.execute("INSERT INTO network_devices (network_id, device_id, ip) VALUES (?, ?, ?)",
                                   (network_id, device_id, ip))
                connection.commit()
                return ip
        return None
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
        return connection.execute("""SELECT d.id, d.public_key, d.user_id, nd.ip FROM devices d
            JOIN active_devices a ON a.device_id = d.id
            JOIN network_devices nd ON nd.device_id = d.id AND nd.network_id = a.network_id
            WHERE a.network_id = ? AND d.public_key = ?""", (network_id, public_key)).fetchone()
    finally:
        connection.close()


def heartbeat(network_id, public_key, source_ip):
    connection = get_db()
    try:
        cursor = connection.execute("""UPDATE network_devices SET last_seen = ?
            WHERE network_id = ? AND ip = ? AND device_id IN (
                SELECT d.id FROM devices d JOIN active_devices a ON a.device_id = d.id
                WHERE d.public_key = ? AND a.network_id = ?
            )""", (int(time.time()), network_id, source_ip, public_key, network_id))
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


def list_network_members(network_id):
    connection = get_db()
    try:
        users = connection.execute("""SELECT u.id, u.username FROM users u
                                      JOIN network_members m ON m.user_id = u.id
                                      WHERE m.network_id = ? ORDER BY u.id""", (network_id,)).fetchall()
        rows = connection.execute("""SELECT d.id, d.user_id, d.name, nd.ip, nd.last_seen
                                     FROM network_devices nd JOIN devices d ON d.id = nd.device_id
                                     WHERE nd.network_id = ? ORDER BY d.id""", (network_id,)).fetchall()
        now = int(time.time())
        result = []
        for user in users:
            devices = [{"id": r["id"], "name": r["name"], "ip": r["ip"],
                        "status": "online" if r["last_seen"] is not None and now - r["last_seen"] < 90 else "offline"}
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
        row = connection.execute("""SELECT id, user_id, name, subnet FROM networks
                                    WHERE id = ?""", (network_id,)).fetchone()
        if row is None:
            return None
        return {"id": row["id"], "user_id": row["user_id"],
                "name": row["name"], "subnet": row["subnet"]}
    finally:
        connection.close()

def remove_network(network_id):
    connection = get_db()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("""SELECT id FROM networks WHERE id = ?""",
                                 (network_id,)).fetchone()
        if row is None:
            return None
        keys = [r["public_key"] for r in connection.execute(
            """SELECT d.public_key FROM devices d JOIN active_devices a ON a.device_id = d.id
               WHERE a.network_id = ?""", (network_id,)).fetchall()]
        connection.execute("DELETE FROM active_devices WHERE network_id = ?", (network_id,))
        connection.execute("DELETE FROM network_devices WHERE network_id = ?", (network_id,))
        connection.execute("DELETE FROM network_members WHERE network_id = ?", (network_id,))
        connection.execute("""DELETE FROM networks WHERE id = ?""", (network_id,))
        connection.commit()
        return keys
    finally:
        connection.close()
