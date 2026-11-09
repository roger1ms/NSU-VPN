package com.example.nsu_vpn

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Состояние сессии: кто вошёл и что выбрано.
 * Вход (id и имя) сохраняется на диск через [Session] и переживает перезапуск;
 * выбранная сеть и ответ регистрации живут только в памяти.
 */
object VpnNetworksState {

    /** id вошедшего пользователя. null — никто не вошёл. */
    var userId by mutableStateOf<Int?>(null)

    /** Имя вошедшего пользователя — показывается в верхней панели. */
    var username by mutableStateOf("")

    /** id выбранной сети. null — ничего не выбрано, кнопка включения заблокирована. */
    var selectedNetworkId by mutableStateOf<Int?>(null)

    /** true — у пользователя есть хотя бы одна сеть, список показываем. */
    var hasNetworks by mutableStateOf(false)

    /** Ответ сервера на последнюю регистрацию устройства. Понадобится движку туннеля. */
    var registration by mutableStateOf<RegistrationResult?>(null)

    /** Публичный ключ устройства — по нему сервер узнаёт нас среди устройств сети. */
    var devicePublicKey by mutableStateOf("")

    /** Приватный ключ устройства — из него собирается конфиг туннеля. */
    var devicePrivateKey by mutableStateOf("")

    /** Сбросить сессию при выходе. */
    fun reset() {
        userId = null
        username = ""
        selectedNetworkId = null
        hasNetworks = false
        registration = null
    }
}
