package com.example.nsu_vpn.data.remote

import org.json.JSONObject

/** Carries the rejected request's token, so a late 401 cannot revoke a newer session. */
class SessionApiTransport(
    private val delegate: ApiTransport,
    private val onUnauthorized: suspend (String) -> Unit
) : ApiTransport {
    override suspend fun request(
        path: String, method: String, body: JSONObject?, token: String, throughVpn: Boolean
    ): String = try {
        delegate.request(path, method, body, token, throughVpn)
    } catch (e: ApiException) {
        if (e.statusCode == 401 && token.isNotEmpty()) onUnauthorized(token)
        throw e
    }
}
