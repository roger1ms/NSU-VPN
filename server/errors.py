class ServiceError(Exception):
    """An application operation was rejected or could not finish."""


class InvalidInput(ServiceError):
    """The request violates a business rule."""


class InvalidCredentials(ServiceError):
    """The username or password was rejected."""


class SessionExpired(ServiceError):
    """The session has expired or been revoked."""


class Forbidden(ServiceError):
    """The user is not allowed to perform this operation."""


class NotFound(ServiceError):
    """The requested resource does not exist."""


class Conflict(ServiceError):
    """The operation conflicts with current state."""


class VpnUnavailable(ServiceError):
    """The VPN could not perform the requested operation."""
