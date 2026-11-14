package com.example.nsu_vpn.session

import android.content.Context
import android.content.Intent
import com.example.nsu_vpn.data.repository.AuthRepository
import com.example.nsu_vpn.model.AuthSession
import com.example.nsu_vpn.vpn.NsuVpnService
import com.example.nsu_vpn.vpn.VpnConnectionState

/** Сессия аккаунта сохраняется отдельно от ключей его устройств. */
object Session {
    private const val PREFS = "session"
    private var appContext: Context? = null

    fun start(context: Context, auth: AuthSession, username: String) {
        appContext = context.applicationContext
        VpnConnectionState.selectedNetworkId = null
        VpnConnectionState.pendingConnection = null
        SessionState.reset()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("user_id", auth.id).putString("username", username)
            .putString("token", auth.token).putLong("expires_at", auth.expiresAt).apply()
        val pair = DeviceKeys.loadOrCreate(context, auth.id)
        SessionState.username = username
        SessionState.authToken = auth.token
        SessionState.expiresAt = auth.expiresAt
        SessionState.devicePublicKey = pair.publicKey.toBase64()
        SessionState.devicePrivateKey = pair.privateKey.toBase64()
        SessionState.userId = auth.id
    }

    fun restore(context: Context): Boolean {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getInt("user_id", -1)
        val token = prefs.getString("token", "").orEmpty()
        val expiry = prefs.getLong("expires_at", 0)
        if (id < 0 || token.isEmpty() || expiry <= System.currentTimeMillis() / 1000) {
            clear(context)
            return false
        }
        // При повороте экрана сохраняем данные уже работающего туннеля.
        if (SessionState.authToken != token) {
            start(context, AuthSession(id, token, expiry), prefs.getString("username", "").orEmpty())
        }
        return true
    }

    fun clear(context: Context) {
        context.stopService(Intent(context, NsuVpnService::class.java))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        VpnConnectionState.selectedNetworkId = null
        VpnConnectionState.pendingConnection = null
        SessionState.reset()
    }

    /** Stop this device before revoking only the captured session. Local logout always completes. */
    suspend fun signOut(context: Context, auth: AuthRepository, token: String) {
        try {
            NsuVpnService.stop(context)
            auth.signOut(token)
        } finally {
            if (SessionState.authToken == token) clear(context)
        }
    }

    /** Запоздалый ответ старой сессии не должен завершать новый вход. Вызывается на main. */
    fun invalidate(token: String) {
        if (SessionState.authToken != token) return
        appContext?.let {
            clear(it)
        }
    }
}
