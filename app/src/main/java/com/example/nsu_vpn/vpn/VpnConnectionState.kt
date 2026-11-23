package com.example.nsu_vpn.vpn

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.nsu_vpn.model.VpnConnection

object VpnConnectionState {
    /** Selection is local to this app process; networks themselves belong to the account. */
    var selectedNetworkId by mutableStateOf<Int?>(null)
    var pendingConnection: VpnConnection? = null


    /** true — сервер подтвердил heartbeat через поднятый туннель. */
    var activeConnection by mutableStateOf<VpnConnection?>(null)
        private set

    val isConnected get() = activeConnection != null

    var isConnecting by mutableStateOf(false)
    var isStopping by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    fun update(connection: VpnConnection?) {
        activeConnection = connection
    }
}
