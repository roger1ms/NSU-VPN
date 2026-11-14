package com.example.nsu_vpn.vpn

import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.nsu_vpn.data.repository.VpnDeviceRepository
import com.example.nsu_vpn.model.VpnConnection
import com.example.nsu_vpn.session.Session
import com.example.nsu_vpn.session.SessionState
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Coordinates registration and the foreground service; contains no screen UI. */
class VpnController(context: Context, private val devices: VpnDeviceRepository) {
    private val context = context.applicationContext

    suspend fun connect(networkId: Int) {
        val token = SessionState.authToken
        val publicKey = SessionState.devicePublicKey
        val privateKey = SessionState.devicePrivateKey
        check(token.isNotEmpty() && publicKey.isNotEmpty() && privateKey.isNotEmpty()) { "Sign in first" }
        var registrationAttempted = false
        var started = false
        try {
            stopAndWait()
            currentCoroutineContext().ensureActive()
            check(SessionState.authToken == token) { "Session changed" }
            registrationAttempted = true
            val registration = devices.register(networkId, Build.MODEL.ifBlank { "Android device" }, publicKey, token)
            currentCoroutineContext().ensureActive()
            check(SessionState.authToken == token && VpnConnectionState.selectedNetworkId == networkId) {
                "Session or selected network changed"
            }
            VpnConnectionState.pendingConnection = VpnConnection(networkId, publicKey, privateKey, token, registration)
            VpnConnectionState.isConnecting = true
            val intent = Intent(context, NsuVpnService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
            started = true
        } finally {
            if (!started && SessionState.authToken == token) {
                VpnConnectionState.pendingConnection = null
                VpnConnectionState.isConnecting = false
            }
            if (registrationAttempted && !started) {
                withContext(NonCancellable) { runCatching { devices.disconnect(networkId, publicKey, token) } }
            }
        }
    }

    fun disconnect() {
        context.stopService(Intent(context, NsuVpnService::class.java))
    }

    suspend fun stopAndWait(): Boolean = NsuVpnService.stop(context)
}
