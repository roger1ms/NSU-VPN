package com.example.nsu_vpn.model



/** Участник и его устройства, зарегистрированные именно в этой сети. */
data class NetworkMember(val id: Int, val name: String, val isOnline: Boolean, val devices: List<Device>)
