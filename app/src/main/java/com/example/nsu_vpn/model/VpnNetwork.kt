package com.example.nsu_vpn.model



data class VpnNetwork(
    val id: Int,
    val name: String,
    val subnet: String,
    val members: List<NetworkMember>,
    val isMine: Boolean = true
) {
    val devices: List<Device> get() = members.flatMap { it.devices }
}
