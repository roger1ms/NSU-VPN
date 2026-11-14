package com.example.nsu_vpn.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/** In-memory authentication and the current account's device keys. Persisted by [Session]. */
object SessionState {

    /** id вошедшего пользователя. null — никто не вошёл. */
    var userId by mutableStateOf<Int?>(null)

    var authToken by mutableStateOf("")
    var expiresAt by mutableLongStateOf(0L)

    /** Имя вошедшего пользователя — показывается в верхней панели. */
    var username by mutableStateOf("")
    /** Публичный ключ устройства — по нему сервер узнаёт нас среди устройств сети. */
    var devicePublicKey by mutableStateOf("")

    /** Приватный ключ устройства — из него собирается конфиг туннеля. */
    var devicePrivateKey by mutableStateOf("")

    /** Сбросить сессию при выходе. */
    fun reset() {
        userId = null
        username = ""
        authToken = ""
        expiresAt = 0L
        devicePublicKey = ""
        devicePrivateKey = ""
    }
}
