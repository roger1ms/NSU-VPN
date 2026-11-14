package com.example.nsu_vpn.vpn

import android.content.Context
import android.util.Log
import com.example.nsu_vpn.model.DeviceRegistration
import java.io.ByteArrayInputStream
import org.amnezia.awg.backend.GoBackend
import org.amnezia.awg.backend.Tunnel
import org.amnezia.awg.config.Config

/**
 * Обёртка над движком AmneziaWG (userspace-библиотека go).
 *
 * Библиотека сама поднимает свой системный VpnService и создаёт tun-интерфейс,
 * поэтому всё, что нужно от нас, — отдать ей текст конфига и команду UP/DOWN.
 */
class AmneziaManager(context: Context) {

    private val backend = GoBackend(context.applicationContext)

    /** Поднять туннель по тексту конфига в формате awg-quick. */
    fun up(config: String) {
        val parsed = Config.parse(ByteArrayInputStream(config.toByteArray()))
        backend.setState(TUNNEL, Tunnel.State.UP, parsed)
    }

    /** Погасить туннель. */
    fun down() {
        backend.setState(TUNNEL, Tunnel.State.DOWN, null)
    }

    companion object {
        private const val TAG = "AmneziaManager"

        // Обфускация, которую сервер отдаёт словарём. Порядок не важен, регистр тоже.
        private val OBFUSCATION_KEYS =
            listOf("jc", "jmin", "jmax", "s1", "s2", "h1", "h2", "h3", "h4")

        /** Имя туннеля: библиотека требует 1..15 символов из [a-zA-Z0-9_=+.-]. */
        private val TUNNEL = object : Tunnel {
            override fun getName() = "nsuvpn"

            override fun onStateChange(newState: Tunnel.State) {
                Log.d(TAG, "Состояние туннеля: $newState")
            }
        }

        /**
         * Собирает текст конфига AmneziaWG из ответа сервера на регистрацию.
         *
         * @param registration ответ сервера (ip, ключ сервера, endpoint, обфускация)
         * @param privateKey   приватный ключ устройства в base64
         */
        fun buildConfig(registration: DeviceRegistration, privateKey: String): String {
            val config = StringBuilder()

            config.append("[Interface]\n")
            config.append("PrivateKey = ").append(privateKey).append('\n')
            config.append("Address = ").append(registration.ip).append("/32\n")
            config.append("DNS = 1.1.1.1\n")

            // Обфускация: на сервере ключи в нижнем регистре, в конфиге — с заглавной.
            for (key in OBFUSCATION_KEYS) {
                val value = registration.obfuscation[key] ?: continue
                val name = key.replaceFirstChar { it.uppercase() }
                config.append(name).append(" = ").append(value).append('\n')
            }

            config.append("\n[Peer]\n")
            config.append("PublicKey = ").append(registration.serverPublicKey).append('\n')
            config.append("AllowedIPs = 0.0.0.0/0\n")
            config.append("Endpoint = ").append(registration.endpoint).append('\n')
            config.append("PersistentKeepalive = 25\n")

            return config.toString()
        }
    }
}
