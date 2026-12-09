from ipaddress import IPv4Address
from typing import Annotated, Literal

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, StrictInt, field_validator

if __package__ == "api":
    from vpn.wireguard import validate_endpoint, validate_public_key
else:
    from ..vpn.wireguard import validate_endpoint, validate_public_key


WireGuardPublicKey = Annotated[str, AfterValidator(validate_public_key)]
WireGuardEndpoint = Annotated[str, AfterValidator(validate_endpoint)]


class ApiModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class NetworkRequest(ApiModel):
    name: str = Field(min_length=1, max_length=100)

    @field_validator("name")
    @classmethod
    def valid_name(cls, value):
        value = value.strip()
        if not value:
            raise ValueError("Name must not be blank")
        return value


class LoginRequest(ApiModel):
    username: str = Field(min_length=1, max_length=100)
    password: str = Field(min_length=1, max_length=1024)


class InviteRequest(ApiModel):
    invite_token: str = Field(pattern=r"^[A-Za-z0-9_-]{43}$")


class DeviceRequest(ApiModel):
    network_id: int = Field(gt=0)
    public_key: WireGuardPublicKey


class RegisterRequest(DeviceRequest):
    name: str = Field(min_length=1, max_length=100)


class UpdateDeviceRequest(ApiModel):
    name: str = Field(min_length=1, max_length=100)

    @field_validator("name")
    @classmethod
    def valid_name(cls, value):
        value = value.strip()
        if not value:
            raise ValueError("Name must not be blank")
        return value


class StatusResponse(BaseModel):
    status: Literal["ok"]


class HealthResponse(StatusResponse):
    api_version: int


class SessionResponse(BaseModel):
    id: int
    token: str
    expires_at: int


class NetworkResponse(BaseModel):
    id: int
    name: str
    subnet: str


class NetworkDetailResponse(NetworkResponse):
    owner_id: int


class JoinedNetworkResponse(NetworkResponse):
    mine: bool


class NetworkSummaryResponse(JoinedNetworkResponse):
    members_count: int
    online_count: int


class InviteResponse(BaseModel):
    link: str


class NetworkDeviceResponse(BaseModel):
    id: int
    name: str
    ip: str
    status: Literal["online", "offline"]


class NetworkMemberResponse(BaseModel):
    id: int
    name: str
    devices: list[NetworkDeviceResponse]
    status: Literal["online", "offline"]


class RegisterResponse(BaseModel):
    ip: IPv4Address
    server_public_key: WireGuardPublicKey
    endpoint: WireGuardEndpoint
    obfuscation: dict[str, StrictInt]
