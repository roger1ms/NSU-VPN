import hashlib
import hmac
import secrets
import sqlite3 as sql
import time
from pathlib import Path

DB_PATH = Path(__file__).parent / "vpn.db"
PBKDF2_ITERATIONS = 100_000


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
                created_at INTEGER NOT NULL
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS peers (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                network_id INTEGER NOT NULL REFERENCES networks(id),
                name TEXT NOT NULL,
                public_key TEXT UNIQUE NOT NULL,
                ip TEXT,
                last_seen INTEGER NOT NULL,
                created_at INTEGER NOT NULL
            )
        """)

        connection.commit()
    finally:
        connection.close()

# Пароли ------------------------
def hash_password(password):
    "salt делает хеши разных пользоватлей с одинаковыми паролями отличными"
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


# Сети --------------------------
def create_network(user_id, name):
    connection = get_db()
    try:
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
        cursor.execute("""INSERT INTO networks (user_id, name, subnet, created_at)
                          VALUES (?, ?, ?, ?)""",
                       (user_id, name, subnet, int(time.time())))
        network_id = cursor.lastrowid
        connection.commit()

        return {"id": network_id, "name": name, "subnet": subnet}
    finally:
        connection.close()


def list_networks(user_id, public_key=None):
    connection = get_db()
    try:
        rows = connection.execute("""SELECT DISTINCT n.id, n.name, n.subnet, n.user_id
                                     FROM networks n
                                     LEFT JOIN peers p ON p.network_id = n.id
                                     WHERE n.user_id = ? OR p.public_key = ?
                                     ORDER BY n.id""",
                                  (user_id, public_key)).fetchall()
        return [{"id": row["id"], "name": row["name"], "subnet": row["subnet"],
                 "mine": row["user_id"] == user_id}
                for row in rows]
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
        row = connection.execute("""SELECT id FROM networks WHERE id = ?""",
                                 (network_id,)).fetchone()
        if row is None:
            return None
        keys = [r["public_key"] for r in connection.execute(
            """SELECT public_key FROM peers WHERE network_id = ?""",
            (network_id,)).fetchall()]
        connection.execute("""DELETE FROM peers WHERE network_id = ?""", (network_id,))
        connection.execute("""DELETE FROM networks WHERE id = ?""", (network_id,))
        connection.commit()
        return keys
    finally:
        connection.close()

# Устройства ---------------------------------
def register_peer(network_id, name, public_key):
    connection = get_db()
    try:
        cursor = connection.cursor()

        row = cursor.execute("""SELECT id, network_id, ip FROM peers WHERE public_key = ?""",
                             (public_key,)).fetchone()
        if row:
            if row["network_id"] == network_id:
                cursor.execute("""UPDATE peers SET name = ? WHERE id = ?""",
                               (name, row["id"]))
                connection.commit()
                return row["ip"]
            cursor.execute("""DELETE FROM peers WHERE id = ?""", (row["id"],))

        subnet = cursor.execute("""SELECT subnet FROM networks WHERE id = ?""",
                                (network_id,)).fetchone()
        if subnet is None:
            return None
        octet = int(subnet["subnet"].split(".")[2])

        last = cursor.execute("""SELECT ip FROM peers WHERE network_id = ?
                                 ORDER BY LENGTH(ip) DESC, ip DESC LIMIT 1""",
                              (network_id,)).fetchone()
        if last is None:
            host = 2
        else:
            host = int(last["ip"].rsplit(".", 1)[1]) + 1

        if host > 254:
            return None
        ip = f"10.9.{octet}.{host}"

        now = int(time.time())
        cursor.execute("""INSERT INTO peers
                          (network_id, name, public_key, ip, last_seen, created_at)
                          VALUES (?, ?, ?, ?, ?, ?)""",
                       (network_id, name, public_key, ip, now, now))
        connection.commit()
        return ip
    finally:
        connection.close()


def touch_peer(public_key):
    connection = get_db()
    try:
        connection.execute("""UPDATE peers SET last_seen = ? WHERE public_key = ?""",
                           (int(time.time()), public_key))
        connection.commit()
    finally:
        connection.close()

def list_peers(network_id):
    connection = get_db()
    try:
        rows = connection.execute("""SELECT name, ip, last_seen FROM peers
                                     WHERE network_id = ? ORDER BY id""",
                                  (network_id,)).fetchall()
        now = int(time.time())
        
        "Выведет онлайн или нет"
        return [
            {
                "name": row["name"],
                "ip": row["ip"],
                "status": "online" if now - row["last_seen"] < 60 else "offline",
            }
            for row in rows
        ]
    finally:
        connection.close()

def remove_peer(public_key):
    connection = get_db()
    try:
        row = connection.execute("""SELECT ip FROM peers WHERE public_key = ?""",
                                 (public_key,)).fetchone()
        if row is None:
            return None
        connection.execute("""DELETE FROM peers WHERE public_key = ?""", (public_key,))
        connection.commit()
        return row["ip"]
    finally:
        connection.close()


if __name__ == "__main__":
    init_db()
    print("Base ready:", DB_PATH)

    uid = create_user("olegt", "secret123")
    print("user id:", uid)
    print("dup user (ожидаем None):", create_user("olegt", "other"))
    print("auth ok  :", authenticate("olegt", "secret123"))
    print("auth bad :", authenticate("olegt", "wrong"))

    net = create_network(uid, "Home")
    print("network:", net)

    ip = register_peer(net["id"], "Pixel 6", "pubkey-abc")
    print("peer ip:", ip)
    print("repeat  :", register_peer(net["id"], "Pixel 6", "pubkey-abc"))

    touch_peer("pubkey-abc")
    print("peers:", list_peers(net["id"]))
    print("networks of user:", list_networks(uid))
    print("remove peer ->", remove_peer("pubkey-abc"))
