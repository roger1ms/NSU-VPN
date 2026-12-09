import asyncio
import base64
import json
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from subprocess import CalledProcessError, CompletedProcess
from tempfile import TemporaryDirectory
from unittest.mock import call, patch

from pydantic import ValidationError

from server import auth, main, services, vpn_service
from server.api import routes, schemas
from server.api.rate_limit import RateLimiter
from server.db import accounts, core, devices, vpn_state
from server.vpn import firewall, system_commands


TEST_PASSWORD = "test-passphrase"


class RegisterResponseTests(unittest.TestCase):
    def test_register_response_checks_vpn_fields(self):
        response = {
            "ip": "10.9.0.2",
            "server_public_key": base64.b64encode(b"\x01" * 32).decode(),
            "endpoint": "192.0.2.10:51820",
            "obfuscation": {"jc": 4},
        }
        self.assertEqual(schemas.RegisterResponse.model_validate(response).model_dump(mode="json"), response)

        invalid_fields = (
            ("ip", "999.9.0.2"),
            ("server_public_key", "invalid-key"),
            ("endpoint", "vpn.example:0"),
            ("endpoint", "vpn.example:65536"),
            ("endpoint", "https://vpn.example:51820"),
            ("obfuscation", {"jc": "4"}),
        )
        for field, value in invalid_fields:
            with self.subTest(field=field, value=value):
                with self.assertRaises(ValidationError) as error:
                    schemas.RegisterResponse.model_validate({**response, field: value})
                self.assertEqual(error.exception.errors()[0]["loc"][0], field)


async def request(method, path, *, token=None, body=None, source_ip="192.0.2.10", response_headers=None):
    """Make an HTTP request to the ASGI app in process, without a server socket."""
    headers = []
    if token is not None:
        headers.append((b"authorization", f"Bearer {token}".encode()))
    payload = b""
    if body is not None:
        payload = json.dumps(body).encode()
        headers.append((b"content-type", b"application/json"))

    scope = {
        "type": "http",
        "asgi": {"version": "3.0", "spec_version": "2.4"},
        "http_version": "1.1",
        "method": method,
        "scheme": "http",
        "path": path,
        "raw_path": path.encode(),
        "query_string": b"",
        "headers": headers,
        "client": (source_ip, 12345),
        "server": ("test", 8000),
    }
    delivered = False
    response_done = asyncio.Event()
    messages = []

    async def receive():
        nonlocal delivered
        if not delivered:
            delivered = True
            return {"type": "http.request", "body": payload, "more_body": False}
        await response_done.wait()
        return {"type": "http.disconnect"}

    async def send(message):
        messages.append(message)
        if message["type"] == "http.response.body" and not message.get("more_body", False):
            response_done.set()

    await main.app(scope, receive, send)
    if response_headers is not None:
        start = next(message for message in messages if message["type"] == "http.response.start")
        response_headers.update({key.decode(): value.decode() for key, value in start["headers"]})
    status = next(message["status"] for message in messages if message["type"] == "http.response.start")
    response = b"".join(message.get("body", b"") for message in messages if message["type"] == "http.response.body")
    return status, json.loads(response)


class BackendTests(unittest.IsolatedAsyncioTestCase):
    device_key = base64.b64encode(bytes(range(32))).decode()
    server_key = base64.b64encode(b"\x01" * 32).decode()

    def setUp(self):
        directory = self.enterContext(TemporaryDirectory(dir=Path(__file__).resolve().parent))
        self.enterContext(patch.object(core, "DB_PATH", Path(directory) / "test.db"))
        self.enterContext(patch.object(vpn_service, "vpn_ready", True))
        self.enterContext(patch.object(vpn_service, "_server_public_key", self.server_key))
        self.enterContext(patch.object(vpn_service, "_endpoint", "192.0.2.10:51820"))
        self.enterContext(patch.object(firewall, "_network_sizes", {}))
        self.enterContext(patch.object(system_commands, "run_command", side_effect=self.fake_awg))
        self.enterContext(patch.object(routes, "login_limiter", RateLimiter(10, 60)))
        self.enterContext(patch.object(routes, "signup_limiter", RateLimiter(5, 3600)))
        self.peers = {}
        self.firewall_batches = []
        self.fail_next_save = False
        core.init_db()

    def fake_awg(self, args, *, script=None):
        match args:
            case ["awg", "set", "wg0", "peer", key, "allowed-ips", address]:
                self.peers[key] = address
            case ["awg", "set", "wg0", "peer", key, "remove"]:
                self.peers.pop(key, None)
            case ["awg-quick", "save", "wg0"]:
                if self.fail_next_save:
                    self.fail_next_save = False
                    raise CalledProcessError(1, args)
            case ["nft", "-f", "-"]:
                self.firewall_batches.append(script)
            case _:
                self.fail(f"Unexpected VPN command in test: {args}")
        return CompletedProcess(args, 0, "", "")

    async def call(self, method, path, *, status=200, **kwargs):
        actual_status, body = await request(method, path, **kwargs)
        self.assertEqual(actual_status, status, f"{method} {path}: {body}")
        return body

    async def sign_up(self, username):
        return await self.call("POST", "/signup", body={"username": username, "password": TEST_PASSWORD})

    async def create_network(self, token, name):
        return await self.call("POST", "/networks", token=token, body={"name": name})

    async def invite_token(self, owner_token, network_id):
        result = await self.call("GET", f"/networks/{network_id}/invite", token=owner_token)
        self.assertTrue(result["link"].startswith("nsuvpn://join/"))
        return result["link"].removeprefix("nsuvpn://join/")

    def device_body(self, network_id):
        return {"network_id": network_id, "public_key": self.device_key}

    async def register_device(self, token, network_id, *, status=200, public_key=None):
        return await self.call("POST", "/register", token=token, status=status,
                               body={"network_id": network_id, "public_key": public_key or self.device_key,
                                     "name": "Test phone"})

    async def device_in_network(self, token, network_id):
        members = await self.call("GET", f"/networks/{network_id}/members", token=token)
        devices = [device for member in members for device in member["devices"]]
        self.assertEqual(len(devices), 1)
        return devices[0]

    async def test_logout_revokes_only_the_current_session(self):
        phone = await self.sign_up("owner")
        laptop = await self.call("POST", "/login", body={"username": "owner", "password": TEST_PASSWORD})
        self.assertEqual(phone["id"], laptop["id"])
        self.assertNotEqual(phone["token"], laptop["token"])
        network = await self.create_network(phone["token"], "Shared between sessions")
        await self.call("POST", "/logout", token=laptop["token"])
        await self.call("GET", "/networks", token=laptop["token"], status=401)
        networks = await self.call("GET", "/networks", token=phone["token"])
        self.assertEqual([item["id"] for item in networks], [network["id"]])

    async def test_session_expires_at_its_deadline(self):
        with patch.object(auth, "time") as clock:
            clock.time.return_value = 1000
            session = await self.sign_up("owner")
            clock.time.return_value = session["expires_at"] - 1
            await self.call("GET", "/networks", token=session["token"])
            clock.time.return_value = session["expires_at"]
            headers = {}
            error = await self.call("GET", "/networks", token=session["token"],
                                    status=401, response_headers=headers)

        self.assertEqual(error, {"detail": "Session expired or revoked"})
        self.assertEqual(headers["www-authenticate"], "Bearer")

    async def test_signup_checks_minimum_lengths_before_creating_user(self):
        for username in ("ab", " a "):
            error = await self.call("POST", "/signup", status=422,
                                    body={"username": username, "password": TEST_PASSWORD})
            self.assertEqual(error, {"detail": "Username must be at least 3 characters"})

        too_short = {"username": "abc", "password": "pass12"}
        error = await self.call("POST", "/signup", status=422, body=too_short)
        self.assertEqual(error, {"detail": "Password must be at least 7 characters"})
        await self.call("POST", "/login", status=401, body=too_short)

        result = await self.call("POST", "/signup", body={"username": "abc", "password": "pass123"})
        self.assertIn("token", result)

    async def test_existing_account_can_log_in_with_short_credentials(self):
        # A stored password hash from before auth.py was introduced.
        password_hash = (
            "000102030405060708090a0b0c0d0e0f$"
            "b70829bbd54c4a8fc393fe23690bd9cea186f9a283c5cf2533b65a21fae823de"
        )
        user_id = accounts.create_user("ab", password_hash=password_hash)
        result = await self.call("POST", "/login", body={"username": "ab", "password": "old-pw"})
        self.assertEqual(result["id"], user_id)

    async def test_device_rename_requires_ownership_and_preserves_vpn(self):
        owner = await self.sign_up("owner")
        guest = await self.sign_up("guest")
        token = owner["token"]
        first_id = (await self.create_network(token, "First"))["id"]
        second_id = (await self.create_network(token, "Second"))["id"]
        await self.register_device(token, first_id)
        registration = await self.register_device(token, second_id)
        await self.call("POST", "/heartbeat", token=token, body=self.device_body(second_id),
                        source_ip=registration["ip"])
        device_id = devices.get_device(self.device_key)["id"]
        path = f"/devices/{device_id}"
        peers_before = dict(self.peers)
        await self.call("PATCH", path, body={"name": "Phone"}, status=401)
        await self.call("PATCH", path, token=guest["token"], body={"name": "Stolen"}, status=404)
        await self.call("PATCH", "/devices/99999", token=token, body={"name": "Missing"}, status=404)
        for body in ({"name": "   "}, {"name": ""}, {"name": "x" * 101}, {},
                     {"name": "Phone", "network_id": first_id}):
            await self.call("PATCH", path, token=token, body=body, status=422)
        self.assertEqual((await self.device_in_network(token, first_id))["name"], "Test phone")
        result = await self.call("PATCH", path, token=token, body={"name": "  My laptop  "})
        self.assertEqual(result, {"status": "ok"})
        for network_id in (first_id, second_id):
            self.assertEqual((await self.device_in_network(token, network_id))["name"], "My laptop")
        self.assertEqual((await self.device_in_network(token, second_id))["status"], "online")
        self.assertEqual(self.peers, peers_before)
        reconnected = await self.register_device(token, second_id)
        self.assertEqual(reconnected["ip"], registration["ip"])
        self.assertEqual((await self.device_in_network(token, second_id))["name"], "My laptop")

    async def test_login_limit_blocks_before_password_check_and_expires(self):
        await self.sign_up("owner")
        credentials = {"username": "owner", "password": "wrong"}
        with patch("server.api.rate_limit.monotonic", return_value=1000) as clock:
            for _ in range(10):
                await self.call("POST", "/login", body=credentials, status=401)
            headers = {}
            with patch.object(auth, "login") as login:
                await self.call("POST", "/login", body=credentials, status=429, response_headers=headers)
                login.assert_not_called()
            self.assertEqual(headers["retry-after"], "60")
            # A different address has an independent quota.
            await self.call("POST", "/login", body=credentials, source_ip="192.0.2.11", status=401)
            clock.return_value = 1059.5
            await self.call("POST", "/login", body=credentials, status=429, response_headers=headers)
            self.assertEqual(headers["retry-after"], "1")
            clock.return_value = 1060
            result = await self.call("POST", "/login",
                                     body={"username": "owner", "password": TEST_PASSWORD})
            self.assertIn("token", result)

    async def test_signup_limit_counts_conflicts_and_keeps_login_independent(self):
        with patch("server.api.rate_limit.monotonic", return_value=1000) as clock:
            await self.sign_up("owner")
            credentials = {"username": "owner", "password": TEST_PASSWORD}
            for _ in range(4):
                await self.call("POST", "/signup", body=credentials, status=409)
            headers = {}
            with patch.object(auth, "signup") as signup:
                await self.call("POST", "/signup", body={"username": "blocked", "password": TEST_PASSWORD},
                                status=429, response_headers=headers)
                signup.assert_not_called()
            self.assertEqual(headers["retry-after"], "3600")
            await self.call("POST", "/login", body=credentials)
            clock.return_value = 4600
            await self.sign_up("after-timeout")

    async def test_network_counts_include_members_without_devices_and_deduplicate_users(self):
        owner = await self.sign_up("owner")
        guest = await self.sign_up("guest")
        outsider = await self.sign_up("outsider")
        token = owner["token"]
        first_id = (await self.create_network(token, "First"))["id"]
        second_id = (await self.create_network(token, "Second"))["id"]

        async def counts():
            networks = await self.call("GET", "/networks", token=token)
            for network in networks:
                members = await self.call("GET", f"/networks/{network['id']}/members", token=token)
                self.assertEqual(network["members_count"], len(members))
                self.assertEqual(network["online_count"], sum(m["status"] == "online" for m in members))
            return {n["id"]: (n["online_count"], n["members_count"]) for n in networks}

        self.assertEqual(await counts(), {first_id: (0, 1), second_id: (0, 1)})
        invite = await self.invite_token(token, first_id)
        await self.call("POST", "/join", token=guest["token"], body={"invite_token": invite})
        self.assertEqual(await counts(), {first_id: (0, 2), second_id: (0, 1)})
        self.assertEqual(await self.call("GET", "/networks", token=outsider["token"]), [])
        guest_networks = await self.call("GET", "/networks", token=guest["token"])
        self.assertEqual([n["id"] for n in guest_networks], [first_id])

        with patch.object(services.time, "time", return_value=int(services.time.time())) as clock:
            for key in (self.device_key, base64.b64encode(bytes(reversed(range(32)))).decode()):
                registration = await self.register_device(token, first_id, public_key=key)
                await self.call("POST", "/heartbeat", token=token,
                                body={"network_id": first_id, "public_key": key}, source_ip=registration["ip"])
            self.assertEqual(await counts(), {first_id: (1, 2), second_id: (0, 1)})
            guest_key = base64.b64encode(b"g" * 32).decode()
            registration = await self.register_device(guest["token"], first_id, public_key=guest_key)
            await self.call("POST", "/heartbeat", token=guest["token"],
                            body={"network_id": first_id, "public_key": guest_key}, source_ip=registration["ip"])
            self.assertEqual(await counts(), {first_id: (2, 2), second_id: (0, 1)})
            clock.return_value += services.ONLINE_TIMEOUT - 1
            self.assertEqual(await counts(), {first_id: (2, 2), second_id: (0, 1)})
            clock.return_value += 1
            self.assertEqual(await counts(), {first_id: (0, 2), second_id: (0, 1)})
            await self.call("POST", f"/networks/{first_id}/leave", token=guest["token"])
            self.assertEqual(await counts(), {first_id: (0, 1), second_id: (0, 1)})

    async def test_outsider_cannot_read_network_or_register_a_device(self):
        owner = await self.sign_up("owner")
        outsider = await self.sign_up("outsider")
        network_id = (await self.create_network(owner["token"], "Private"))["id"]
        await self.call("GET", f"/networks/{network_id}/members", token=outsider["token"], status=403)
        await self.register_device(outsider["token"], network_id, status=403)
        self.assertEqual(self.peers, {})
        self.assertIsNone(devices.get_device(self.device_key))

    async def test_invitation_grants_membership_but_not_owner_permissions(self):
        owner = await self.sign_up("owner")
        guest = await self.sign_up("guest")
        network_id = (await self.create_network(owner["token"], "Private"))["id"]
        invite = await self.invite_token(owner["token"], network_id)
        await self.call("POST", "/join", token=guest["token"], body={"invite_token": "9"}, status=422)
        joined = await self.call("POST", "/join", token=guest["token"], body={"invite_token": invite})
        self.assertEqual(joined["id"], network_id)
        self.assertFalse(joined["mine"])
        await self.call("GET", f"/networks/{network_id}/invite", token=guest["token"], status=403)
        await self.call("DELETE", f"/networks/{network_id}", token=guest["token"], status=403)
        members = await self.call("GET", f"/networks/{network_id}/members", token=guest["token"])
        self.assertEqual({member["id"] for member in members}, {owner["id"], guest["id"]})

    async def test_owner_can_remove_a_guest_but_can_only_leave_by_deleting_the_network(self):
        owner = await self.sign_up("owner")
        guest = await self.sign_up("guest")
        token = owner["token"]
        network_id = (await self.create_network(token, "Private"))["id"]
        invite = await self.invite_token(token, network_id)
        await self.call("POST", "/join", token=guest["token"], body={"invite_token": invite})
        await self.register_device(token, network_id)
        guest_key = base64.b64encode(bytes(reversed(range(32)))).decode()
        await self.register_device(guest["token"], network_id, public_key=guest_key)
        peers_before = dict(self.peers)
        path = f"/networks/{network_id}/members"

        await self.call("DELETE", f"{path}/{owner['id']}", token=token, status=403)
        await self.call("DELETE", f"{path}/{guest['id']}", token=guest["token"], status=403)
        self.assertEqual(self.peers, peers_before)

        await self.call("DELETE", f"{path}/{guest['id']}", token=token)
        self.assertNotIn(guest_key, self.peers)
        self.assertEqual(self.peers[self.device_key], peers_before[self.device_key])
        await self.call("GET", path, token=guest["token"], status=403)
        members = await self.call("GET", path, token=token)
        self.assertEqual([member["id"] for member in members], [owner["id"]])

        await self.call("DELETE", f"/networks/{network_id}", token=token)
        self.assertEqual(self.peers, {})
        self.assertEqual(await self.call("GET", "/networks", token=token), [])

    async def test_invite_rotation_revokes_old_link_and_keeps_existing_members(self):
        owner = await self.sign_up("owner")
        guest = await self.sign_up("guest")
        newcomer = await self.sign_up("newcomer")
        network_id = (await self.create_network(owner["token"], "Private"))["id"]
        old_token = await self.invite_token(owner["token"], network_id)
        await self.call("POST", "/join", token=guest["token"], body={"invite_token": old_token})

        rotate_path = f"/networks/{network_id}/invite/rotate"
        await self.call("POST", rotate_path, status=401)
        await self.call("POST", rotate_path, token=guest["token"], status=403)
        self.assertEqual(await self.invite_token(owner["token"], network_id), old_token)

        result = await self.call("POST", rotate_path, token=owner["token"])
        new_token = await self.invite_token(owner["token"], network_id)
        self.assertEqual(result["link"], f"nsuvpn://join/{new_token}")
        self.assertNotEqual(new_token, old_token)
        await self.call("POST", "/join", token=newcomer["token"], body={"invite_token": old_token}, status=404)
        joined = await self.call("POST", "/join", token=newcomer["token"], body={"invite_token": new_token})
        self.assertEqual(joined["id"], network_id)
        await self.call("GET", f"/networks/{network_id}/members", token=guest["token"])

    async def test_heartbeat_requires_active_tunnel_address(self):
        token = (await self.sign_up("owner"))["token"]
        network_id = (await self.create_network(token, "Private"))["id"]
        registration = await self.register_device(token, network_id)
        await self.call("POST", "/heartbeat", token=token, body=self.device_body(network_id), status=403)
        self.assertEqual((await self.device_in_network(token, network_id))["status"], "offline")
        await self.call("POST", "/heartbeat", token=token, body=self.device_body(network_id), source_ip=registration["ip"])
        self.assertEqual((await self.device_in_network(token, network_id))["status"], "online")

    async def test_switch_preserves_old_registration_and_ignores_stale_disconnect(self):
        token = (await self.sign_up("owner"))["token"]
        first_id = (await self.create_network(token, "First"))["id"]
        second_id = (await self.create_network(token, "Second"))["id"]
        first = await self.register_device(token, first_id)
        await self.call("POST", "/heartbeat", token=token, body=self.device_body(first_id), source_ip=first["ip"])
        second = await self.register_device(token, second_id)
        self.assertEqual(first["ip"], second["ip"])
        await self.call("POST", "/disconnect", token=token, body=self.device_body(first_id))
        await self.call("POST", "/heartbeat", token=token, body=self.device_body(first_id), source_ip=first["ip"], status=403)
        await self.call("POST", "/heartbeat", token=token, body=self.device_body(second_id), source_ip=second["ip"])

        old_device = await self.device_in_network(token, first_id)
        new_device = await self.device_in_network(token, second_id)
        self.assertEqual(old_device["id"], new_device["id"])
        self.assertEqual(old_device["ip"], first["ip"])
        self.assertEqual(old_device["status"], "offline")
        self.assertEqual(new_device["status"], "online")
        self.assertEqual(self.peers, {self.device_key: f"{second['ip']}/32"})
        networks = await self.call("GET", "/networks", token=token)
        self.assertEqual({n["id"]: n["online_count"] for n in networks}, {first_id: 0, second_id: 1})
        self.assertTrue(all("destroy table" not in batch for batch in self.firewall_batches))
        self.assertEqual(firewall._network_sizes, {second_id: 1})

        await self.call("POST", "/disconnect", token=token, body=self.device_body(second_id))
        self.assertEqual(self.peers, {})
        self.assertEqual((await self.device_in_network(token, second_id))["status"], "offline")
        networks = await self.call("GET", "/networks", token=token)
        self.assertTrue(all(n["online_count"] == 0 and n["members_count"] == 1 for n in networks))
        self.assertEqual((await self.register_device(token, first_id))["ip"], first["ip"])

    async def test_failed_vpn_save_restores_the_previous_peer(self):
        token = (await self.sign_up("owner"))["token"]
        first_id = (await self.create_network(token, "First"))["id"]
        second_id = (await self.create_network(token, "Second"))["id"]
        other_key = base64.b64encode(bytes(reversed(range(32)))).decode()
        other = await self.register_device(token, second_id, public_key=other_key)

        with patch.object(vpn_state, "active_peers", wraps=vpn_state.active_peers) as active_peers:
            first = await self.register_device(token, first_id)
            self.assertEqual(active_peers.call_args_list, [call({self.device_key}), call({self.device_key})])
            active_peers.reset_mock()
            self.fail_next_save = True
            with self.assertLogs(vpn_service.logger, level="ERROR"):
                await self.register_device(token, second_id, status=503)
            self.assertEqual(active_peers.call_args_list, [call({self.device_key}), call()])

        self.assertEqual(vpn_state.active_peers([self.device_key]), {self.device_key: (first["ip"], first_id)})
        self.assertEqual(vpn_state.active_peers([]), {})
        self.assertEqual(vpn_state.active_peers(), {self.device_key: (first["ip"], first_id), other_key: (other["ip"], second_id)})
        self.assertEqual(self.peers, {self.device_key: f"{first['ip']}/32", other_key: f"{other['ip']}/32"})
        await self.call("GET", "/health")


class DeviceAddressTests(unittest.TestCase):
    def test_existing_device_keeps_highest_address_and_new_device_uses_gap(self):
        directory = self.enterContext(TemporaryDirectory())
        self.enterContext(patch.object(core, "DB_PATH", Path(directory) / "test.db"))
        core.init_db()
        owner = auth.signup("owner", TEST_PASSWORD)["id"]
        network_id = services.create_network(owner, "Private")["id"]
        device_id = devices.register_device(owner, "Phone", "active")

        connection = core.get_db()
        try:
            connection.execute("UPDATE devices SET ip = ? WHERE id = ?", (devices.LAST_DEVICE_IP, device_id))
            connection.commit()
        finally:
            connection.close()

        vpn_state.register_network_device(network_id, device_id)
        vpn_state.activate_device(network_id, device_id)
        core.init_db()
        self.assertEqual(vpn_state.active_peers(), {"active": ("10.9.255.254", network_id)})
        new_device_id = devices.register_device(owner, "Laptop", "new")
        self.assertEqual(vpn_state.register_network_device(network_id, new_device_id), "10.9.0.2")


class RateLimiterTests(unittest.TestCase):
    def test_parallel_requests_cannot_exceed_quota(self):
        limiter = RateLimiter(10, 60)
        with patch("server.api.rate_limit.monotonic", return_value=1000):
            with ThreadPoolExecutor(max_workers=8) as executor:
                results = list(executor.map(limiter.retry_after, ["same-ip"] * 50))
        self.assertEqual(results.count(0), 10)
        self.assertEqual(results.count(60), 40)

    def test_full_capacity_keeps_limits_and_reclaims_expired_clients(self):
        limiter = RateLimiter(1, 60, max_clients=2)
        with patch("server.api.rate_limit.monotonic", return_value=1000) as clock:
            self.assertEqual(limiter.retry_after("first"), 0)
            clock.return_value = 1010
            self.assertEqual(limiter.retry_after("second"), 0)
            self.assertEqual(limiter.retry_after("third"), 50)
            self.assertEqual(limiter.retry_after("first"), 50)
            clock.return_value = 1060
            self.assertEqual(limiter.retry_after("third"), 0)
            self.assertEqual(limiter.retry_after("second"), 10)


if __name__ == "__main__":
    unittest.main()
