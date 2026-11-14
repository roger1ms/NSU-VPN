package com.example.nsu_vpn.data.remote

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class HttpApiTransport : ApiTransport {
    override suspend fun request(
        path: String, method: String, body: JSONObject?, token: String, throughVpn: Boolean
    ): String {
        val serverUrl = if (throughVpn) ApiConfig.VPN_SERVER_URL else ApiConfig.SERVER_URL
        return withContext(Dispatchers.IO) {
            val connection = (URL("$serverUrl$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 8000

                readTimeout = if (path == "/register" || path == "/disconnect" ||
                    method == "DELETE" || path.endsWith("/leave")) 60_000 else 8000
                instanceFollowRedirects = false
                if (token.isNotEmpty()) setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
            }
            try {
                body?.let { data -> connection.outputStream.use { it.write(data.toString().toByteArray(Charsets.UTF_8)) } }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    val detail = runCatching { JSONObject(response).opt("detail") as? String }.getOrNull().orEmpty()
                    throw ApiException(code, if (detail.isNotBlank()) "HTTP $code: $detail" else "HTTP $code")
                }
                response
            } finally {
                connection.disconnect()
            }
        }
    }
}
