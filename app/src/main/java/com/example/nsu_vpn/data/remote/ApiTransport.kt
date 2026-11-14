package com.example.nsu_vpn.data.remote

import org.json.JSONObject

interface ApiTransport {
    suspend fun request(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        token: String = "",
        throughVpn: Boolean = false
    ): String
}
