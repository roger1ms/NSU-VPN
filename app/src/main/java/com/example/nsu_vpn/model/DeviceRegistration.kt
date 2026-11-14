package com.example.nsu_vpn.model



data class DeviceRegistration(
    val ip: String,
    val serverPublicKey: String,
    val endpoint: String,
    val obfuscation: Map<String, Int>
)
