package com.example.nsu_vpn.data.remote

import com.example.nsu_vpn.model.AuthSession
import com.example.nsu_vpn.model.Device
import com.example.nsu_vpn.model.DeviceRegistration
import com.example.nsu_vpn.model.NetworkInfo
import com.example.nsu_vpn.model.NetworkMember
import java.net.ProtocolException
import org.json.JSONArray
import org.json.JSONObject

/** Endpoint paths and JSON mapping. Authentication is explicit on every protected call. */
class BackendApi(private val transport: ApiTransport) {
    suspend fun signup(username: String, password: String): AuthSession =
        authenticate("/signup", username, password)

    suspend fun login(username: String, password: String): AuthSession =
        authenticate("/login", username, password)

    private suspend fun authenticate(path: String, username: String, password: String): AuthSession {
        val health = JSONObject(transport.request("/health", token = ""))
        if (health.optInt("api_version", 0) != 2) {
            throw ProtocolException("Server update required. Please try again after the server is updated.")
        }
        val json = JSONObject(transport.request(path, "POST", JSONObject().put("username", username).put("password", password), token = ""))
        val token = json.opt("token") as? String
        val id = json.optInt("id", -1)
        val expiresAt = json.optLong("expires_at", 0)
        if (id < 0 || token.isNullOrBlank() || expiresAt <= System.currentTimeMillis() / 1000) {
            val message = if (path == "/signup")
                "Account was created, but the server returned an invalid session. Use SIGN IN after the server is fixed."
            else "Server returned an invalid session. A server update may be required."
            throw ProtocolException(message)
        }
        return AuthSession(id, token, expiresAt)
    }

    suspend fun logout(token: String) { transport.request("/logout", "POST", token = token) }

    suspend fun createNetwork(name: String, token: String): NetworkInfo =
        parseNetwork(JSONObject(transport.request("/networks", "POST", JSONObject().put("name", name), token)))

    suspend fun listNetworks(token: String): List<NetworkInfo> {
        val array = JSONArray(transport.request("/networks", token = token))
        return (0 until array.length()).map { parseNetwork(array.getJSONObject(it)) }
    }

    suspend fun join(inviteToken: String, token: String): NetworkInfo = parseNetwork(JSONObject(
        transport.request("/join", "POST", JSONObject().put("invite_token", inviteToken), token)))

    suspend fun inviteLink(networkId: Int, token: String): String =
        JSONObject(transport.request("/networks/$networkId/invite", token = token)).getString("link")

    suspend fun rotateInvite(networkId: Int, token: String): String =
        JSONObject(transport.request("/networks/$networkId/invite/rotate", "POST", token = token)).getString("link")

    suspend fun deleteNetwork(networkId: Int, token: String) { transport.request("/networks/$networkId", "DELETE", token = token) }

    suspend fun leave(networkId: Int, token: String) { transport.request("/networks/$networkId/leave", "POST", token = token) }

    suspend fun removeMember(networkId: Int, userId: Int, token: String) {
        transport.request("/networks/$networkId/members/$userId", "DELETE", token = token)
    }

    suspend fun renameDevice(deviceId: Int, name: String, token: String) {
        transport.request("/devices/$deviceId", "PATCH", JSONObject().put("name", name), token)
    }

    suspend fun registerDevice(networkId: Int, name: String, publicKey: String, token: String): DeviceRegistration {
        val body = JSONObject().put("network_id", networkId).put("name", name).put("public_key", publicKey)
        val json = JSONObject(transport.request("/register", "POST", body, token))
        val obf = json.getJSONObject("obfuscation")
        return DeviceRegistration(json.getString("ip"), json.getString("server_public_key"),
            json.getString("endpoint"), obf.keys().asSequence().associateWith { obf.getInt(it) })
    }

    suspend fun heartbeat(networkId: Int, publicKey: String, token: String) {
        transport.request("/heartbeat", "POST", deviceBody(networkId, publicKey), token, throughVpn = true)
    }

    suspend fun disconnect(networkId: Int, publicKey: String, token: String) {
        transport.request("/disconnect", "POST", deviceBody(networkId, publicKey), token)
    }

    suspend fun listMembers(networkId: Int, token: String): List<NetworkMember> {
        val array = JSONArray(transport.request("/networks/$networkId/members", token = token))
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val devices = item.getJSONArray("devices")
            NetworkMember(item.getInt("id"), item.getString("name"), item.getString("status") == "online",
                (0 until devices.length()).map { deviceIndex ->
                    val device = devices.getJSONObject(deviceIndex)
                    Device(
                        name = device.getString("name"),
                        ip = device.getString("ip"),
                        isOnline = device.getString("status") == "online",
                        icon = "📱",
                        id = device.optInt("id", 0).takeIf { it > 0 }
                    )
                })
        }
    }

    private fun deviceBody(networkId: Int, publicKey: String) =
        JSONObject().put("network_id", networkId).put("public_key", publicKey)

    private fun parseNetwork(json: JSONObject) = NetworkInfo(
        json.getInt("id"), json.getString("name"), json.getString("subnet"), json.optBoolean("mine", true))

}
