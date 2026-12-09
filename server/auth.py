import hashlib
import hmac
import secrets
import time

if __package__:
    from . import errors
    from .db import accounts
else:
    import errors
    from db import accounts


MIN_USERNAME_LENGTH = 3
MIN_PASSWORD_LENGTH = 7
PBKDF2_ITERATIONS = 100_000
SESSION_TTL = 30 * 24 * 60 * 60


def _hash_password(password):
    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, PBKDF2_ITERATIONS)
    return salt.hex() + "$" + digest.hex()


def _verify_password(password, stored):
    try:
        salt_hex, digest_hex = stored.split("$")
        salt = bytes.fromhex(salt_hex)
        expected = bytes.fromhex(digest_hex)
    except (ValueError, AttributeError):
        return False

    actual = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, PBKDF2_ITERATIONS)
    return hmac.compare_digest(actual, expected)


def _hash_token(token):
    return hashlib.sha256(token.encode()).hexdigest()


def _create_session(user_id):
    token = secrets.token_urlsafe(32)
    now = int(time.time())
    expires_at = now + SESSION_TTL
    accounts.store_session(user_id, token_hash=_hash_token(token), expires_at=expires_at, now=now)
    return {"id": user_id, "token": token, "expires_at": expires_at}


def signup(username, password):
    if len(username.strip()) < MIN_USERNAME_LENGTH:
        raise errors.InvalidInput(f"Username must be at least {MIN_USERNAME_LENGTH} characters")
    if len(password) < MIN_PASSWORD_LENGTH:
        raise errors.InvalidInput(f"Password must be at least {MIN_PASSWORD_LENGTH} characters")
    user_id = accounts.create_user(username, password_hash=_hash_password(password))
    if user_id is None:
        raise errors.Conflict("The name is taken")
    return _create_session(user_id)


def login(username, password):
    user = accounts.get_user_credentials(username)
    if user is None or not _verify_password(password, user["password_hash"]):
        raise errors.InvalidCredentials("Incorrect login or password")
    return _create_session(user["id"])


def session_user(token: str) -> int:
    user_id = accounts.find_session_user(_hash_token(token), now=int(time.time()))
    if user_id is None:
        raise errors.SessionExpired("Session expired or revoked")
    return user_id


def logout(token):
    accounts.delete_session(_hash_token(token))
