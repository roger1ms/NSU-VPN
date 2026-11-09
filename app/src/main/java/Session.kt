package com.example.nsu_vpn

import android.content.Context

/**
 * Вход в приложение, сохраняемый между запусками.
 *
 * Без этого после каждого перезапуска приходилось бы логиниться заново:
 * id и имя пользователя жили только в памяти процесса.
 */
object Session {

    private const val PREFS = "session"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_USERNAME = "username"

    /**
     * Запоминает пользователя и подгружает ключи устройства.
     * Вызывается после успешного входа.
     */
    fun start(context: Context, userId: Int, username: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_USER_ID, userId)
            .putString(KEY_USERNAME, username)
            .apply()

        VpnNetworksState.userId = userId
        VpnNetworksState.username = username

        // Ключи устройства генерируются один раз и живут до переустановки.
        val pair = DeviceKeys.loadOrCreate(context)
        VpnNetworksState.devicePublicKey = pair.publicKey.toBase64()
        VpnNetworksState.devicePrivateKey = pair.privateKey.toBase64()
    }

    /**
     * Восстанавливает вход при запуске приложения.
     *
     * @return true — сессия была и восстановлена, false — нужно показать экран входа
     */
    fun restore(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val userId = prefs.getInt(KEY_USER_ID, -1)
        if (userId < 0) return false

        start(context, userId, prefs.getString(KEY_USERNAME, "") ?: "")
        return true
    }

    /** Забывает вход при выходе. */
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
