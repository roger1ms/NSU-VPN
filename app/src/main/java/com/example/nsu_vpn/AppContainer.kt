package com.example.nsu_vpn

import com.example.nsu_vpn.data.remote.BackendApi
import com.example.nsu_vpn.data.remote.HttpApiTransport
import com.example.nsu_vpn.data.remote.SessionApiTransport
import com.example.nsu_vpn.data.repository.AuthRepository
import com.example.nsu_vpn.data.repository.NetworksRepository
import com.example.nsu_vpn.data.repository.VpnDeviceRepository
import com.example.nsu_vpn.session.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Application wiring: the data layer receives a callback, not access to UI/session globals. */
object AppContainer {
    private val api = BackendApi(SessionApiTransport(HttpApiTransport()) { rejectedToken ->
        withContext(Dispatchers.Main) { Session.invalidate(rejectedToken) }
    })
    val auth = AuthRepository(api)
    val vpnDevices = VpnDeviceRepository(api)
    fun networks(token: String) = NetworksRepository(api, token)
}
