package com.example.nsu_vpn.model



/** Неизменяемые данные конкретного подключения, включая сессию его владельца. */
data class VpnConnection(
    val networkId: Int,
    val publicKey: String,
    val privateKey: String,
    val token: String,
    val registration: DeviceRegistration
)
