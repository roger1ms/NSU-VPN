package com.example.nsu_vpn

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object VpnConnectionState {

    /** true — туннель поднят и сервис работает. */
    var isConnected by mutableStateOf(false)
        private set

    fun update(connected: Boolean) {
        isConnected = connected
    }
}
