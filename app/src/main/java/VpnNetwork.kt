package com.example.nsu_vpn

/**
 * VPN-сеть пользователя
 *
 * @param id      идентификатор сети на сервере (по нему создаются и удаляются устройства)
 * @param name    название сети, например "Home Network"
 * @param subnet  подсеть в туннеле, например "10.9.1.0/24"
 * @param devices устройства, подключённые к этой сети
 * @param isMine  true — сеть создана этим пользователем, false — чужая (подключились по ссылке)
 */
data class VpnNetwork(
    val id: Int,
    val name: String,
    val subnet: String,
    val devices: List<Device>,
    val isMine: Boolean = true
)
