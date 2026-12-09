package com.example.nsu_vpn.ui.networks

import com.example.nsu_vpn.model.VpnNetwork
import com.example.nsu_vpn.vpn.PingResult

data class NetworkInvitation(val network: VpnNetwork, val link: String)//приглашение сеть + ссылка

data class NetworksUiState(
    val networks: List<VpnNetwork>,//список сетей
    val selectedNetworkId: Int?,
    val expandedNetworkId: Int?,
    val isConnected: Boolean,
    val isConnecting: Boolean,
    val busy: Boolean,
    val invitation: NetworkInvitation?,
    val activeNetworkId: Int?,
    val localVpnIp: String?,
    val pingResults: Map<String, PingResult>
)
