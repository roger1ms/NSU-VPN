from dataclasses import dataclass, field

from fastapi import APIRouter, Depends, Header, HTTPException, Request
from fastapi.responses import JSONResponse

if __package__ == "api":
    import auth
    import errors
    import services
    import vpn_service
else:
    from .. import auth, errors, services, vpn_service

from . import schemas
from .rate_limit import RateLimiter


router = APIRouter()
login_limiter = RateLimiter(limit=10, window_seconds=60)
signup_limiter = RateLimiter(limit=5, window_seconds=60 * 60)

_ERROR_STATUS = {
    errors.InvalidInput: 422,
    errors.InvalidCredentials: 401,
    errors.SessionExpired: 401,
    errors.Forbidden: 403,
    errors.NotFound: 404,
    errors.Conflict: 409,
    errors.VpnUnavailable: 503,
}


async def handle_service_error(request, error):
    headers = {"WWW-Authenticate": "Bearer"} if isinstance(error, errors.SessionExpired) else None
    return JSONResponse(status_code=_ERROR_STATUS[type(error)], content={"detail": str(error)}, headers=headers)


def check_rate_limit(request, limiter):
    client = request.client.host if request.client else "unknown"
    retry_after = limiter.retry_after(client)
    if retry_after:
        raise HTTPException(status_code=429, detail="Too many attempts; retry later",
                            headers={"Retry-After": str(retry_after)})


def limit_login(request: Request):
    check_rate_limit(request, login_limiter)


def limit_signup(request: Request):
    check_rate_limit(request, signup_limiter)


@dataclass(frozen=True)
class AuthenticatedSession:
    user_id: int
    token: str = field(repr=False)


def current_session(authorization: str | None = Header(default=None)) -> AuthenticatedSession:
    scheme, _, token = (authorization or "").partition(" ")
    if scheme.lower() != "bearer" or not token or len(token) > 256:
        raise HTTPException(status_code=401, detail="Login required", headers={"WWW-Authenticate": "Bearer"})
    return AuthenticatedSession(user_id=auth.session_user(token), token=token)


def current_user(session: AuthenticatedSession = Depends(current_session)) -> int:
    return session.user_id


@router.get("/health", response_model=schemas.HealthResponse)
def health():
    vpn_service.ensure_vpn_ready()
    return {"status": "ok", "api_version": 2}


@router.post("/signup", response_model=schemas.SessionResponse, dependencies=[Depends(limit_signup)])
def signup(body: schemas.LoginRequest):
    return auth.signup(body.username, body.password)


@router.post("/login", response_model=schemas.SessionResponse, dependencies=[Depends(limit_login)])
def login(body: schemas.LoginRequest):
    return auth.login(body.username, body.password)


@router.post("/logout", response_model=schemas.StatusResponse)
def logout(session: AuthenticatedSession = Depends(current_session)):
    auth.logout(session.token)
    return {"status": "ok"}


@router.get("/networks", response_model=list[schemas.NetworkSummaryResponse])
def networks(user_id=Depends(current_user)):
    return services.networks(user_id)


@router.get("/networks/{network_id}", response_model=schemas.NetworkDetailResponse)
def network(network_id: int, user_id=Depends(current_user)):
    return services.network(network_id, user_id)


@router.post("/networks", response_model=schemas.NetworkResponse)
def create_network(body: schemas.NetworkRequest, user_id=Depends(current_user)):
    return services.create_network(user_id, body.name)


@router.delete("/networks/{network_id}", response_model=schemas.StatusResponse)
def delete_network(network_id: int, user_id=Depends(current_user)):
    services.delete_network(network_id, user_id)
    return {"status": "ok"}


@router.delete("/networks/{network_id}/members/{target_user_id}", response_model=schemas.StatusResponse)
def delete_member(network_id: int, target_user_id: int, user_id=Depends(current_user)):
    services.delete_member(network_id, target_user_id, user_id)
    return {"status": "ok"}


@router.get("/networks/{network_id}/invite", response_model=schemas.InviteResponse)
def invite(network_id: int, user_id=Depends(current_user)):
    token = services.invite(network_id, user_id)
    return {"link": f"nsuvpn://join/{token}"}


@router.post("/networks/{network_id}/invite/rotate", response_model=schemas.InviteResponse)
def rotate_invite(network_id: int, user_id=Depends(current_user)):
    token = services.rotate_invite(network_id, user_id)
    return {"link": f"nsuvpn://join/{token}"}


@router.post("/join", response_model=schemas.JoinedNetworkResponse)
def join(body: schemas.InviteRequest, user_id=Depends(current_user)):
    return services.join(user_id, body.invite_token)


@router.get("/networks/{network_id}/members", response_model=list[schemas.NetworkMemberResponse])
def members(network_id: int, user_id=Depends(current_user)):
    return services.members(network_id, user_id)


@router.post("/networks/{network_id}/leave", response_model=schemas.StatusResponse)
def leave(network_id: int, user_id=Depends(current_user)):
    services.leave(network_id, user_id)
    return {"status": "ok"}


@router.post("/register", response_model=schemas.RegisterResponse)
def register(body: schemas.RegisterRequest, user_id=Depends(current_user)) -> services.VpnRegistration:
    return services.register(user_id, body.network_id, body.public_key, body.name)


@router.patch("/devices/{device_id}", response_model=schemas.StatusResponse)
def update_device_name(body: schemas.UpdateDeviceRequest, device_id: int, user_id=Depends(current_user)):
    services.update_device_name(device_id, user_id, body.name)
    return {"status": "ok"}


@router.post("/heartbeat", response_model=schemas.StatusResponse)
def heartbeat(body: schemas.DeviceRequest, request: Request, user_id=Depends(current_user)):
    source_ip = request.client.host if request.client else ""
    services.heartbeat(user_id, body.network_id, body.public_key, source_ip)
    return {"status": "ok"}


@router.post("/disconnect", response_model=schemas.StatusResponse)
def disconnect(body: schemas.DeviceRequest, user_id=Depends(current_user)):
    services.disconnect(user_id, body.network_id, body.public_key)
    return {"status": "ok"}
