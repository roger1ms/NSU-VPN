import time

from .core import get_db


def create_user(username, *, password_hash):
    connection = get_db()
    try:
        cursor = connection.execute("""INSERT INTO users (username, password_hash, created_at)
                                       SELECT ?, ?, ?
                                       WHERE NOT EXISTS (SELECT 1 FROM users WHERE username = ?)""",
                                    (username, password_hash, int(time.time()), username))
        connection.commit()
        return cursor.lastrowid if cursor.rowcount == 1 else None
    finally:
        connection.close()


def get_user_credentials(username):
    connection = get_db()
    try:
        return connection.execute("""SELECT id, password_hash FROM users
                                     WHERE username = ?""", (username,)).fetchone()
    finally:
        connection.close()


def store_session(user_id, *, token_hash, expires_at, now):
    connection = get_db()
    try:
        connection.execute("DELETE FROM sessions WHERE expires_at <= ?", (now,))
        connection.execute("INSERT INTO sessions (token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                           (token_hash, user_id, expires_at))
        connection.commit()
    finally:
        connection.close()


def find_session_user(token_hash, *, now):
    connection = get_db()
    try:
        row = connection.execute("SELECT user_id FROM sessions WHERE token_hash = ? AND expires_at > ?",
                                 (token_hash, now)).fetchone()
        return row["user_id"] if row else None
    finally:
        connection.close()


def delete_session(token_hash):
    connection = get_db()
    try:
        connection.execute("DELETE FROM sessions WHERE token_hash = ?", (token_hash,))
        connection.commit()
    finally:
        connection.close()
