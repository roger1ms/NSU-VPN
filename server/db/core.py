import sqlite3 as sql
from pathlib import Path


DB_PATH = Path(__file__).parent.parent / "vpn.db"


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
                ip INTEGER UNIQUE NOT NULL,
                created_at INTEGER NOT NULL
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS network_devices (
                network_id INTEGER NOT NULL REFERENCES networks(id),
                device_id INTEGER NOT NULL REFERENCES devices(id),
                last_seen INTEGER,
                PRIMARY KEY (network_id, device_id)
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
