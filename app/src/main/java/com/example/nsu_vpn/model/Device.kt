package com.example.nsu_vpn.model



/**
 * Устройство в сети пользователя.
 *
 * @param name     имя, например "Pixel 6"
 * @param ip       внутренний IP устройства в сети, например "10.9.9.3"
 * @param isOnline статус: true - устройство в сети, false - оффлайн
 * @param icon     эмодзи-иконка типа устройства (Android-смартфоны: "📱")
 */
data class Device(
    val name: String,
    val ip: String,
    val isOnline: Boolean,
    val icon: String,
    val id: Int? = null
)
