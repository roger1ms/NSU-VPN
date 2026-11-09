package com.example.nsu_vpn

import android.content.Context
import org.amnezia.awg.crypto.Key
import org.amnezia.awg.crypto.KeyPair

/**
 * Ключи устройства. Генерируются один раз и сохраняются, чтобы сервер
 * не создавал новое устройство при каждом подключении.
 */
object DeviceKeys {

    private const val PREFS = "device_keys"
    private const val KEY_PRIVATE = "private_key"

    /** Возвращает сохранённую пару ключей, а при первом запуске — создаёт её. */
    fun loadOrCreate(context: Context): KeyPair {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_PRIVATE, null)

        if (stored != null) {
            try {
                return KeyPair(Key.fromBase64(stored))
            } catch (e: Exception) {
                // Ключ повреждён — просто создадим новый ниже.
            }
        }

        val pair = KeyPair()
        prefs.edit().putString(KEY_PRIVATE, pair.privateKey.toBase64()).apply()
        return pair
    }
}
