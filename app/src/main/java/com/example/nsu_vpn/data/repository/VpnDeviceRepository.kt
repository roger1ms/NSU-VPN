package com.example.nsu_vpn.data.repository

import com.example.nsu_vpn.data.remote.BackendApi
import com.example.nsu_vpn.model.Device

/** Device registration and presence. Token is captured for the particular connection. */
class VpnDeviceRepository(private val api: BackendApi) {
    suspend fun register(networkId: Int, name: String, publicKey: String, token: String) =
        api.registerDevice(networkId, name, publicKey, token)

    suspend fun heartbeat(networkId: Int, publicKey: String, token: String) =
        api.heartbeat(networkId, publicKey, token)

    suspend fun disconnect(networkId: Int, publicKey: String, token: String) =
        api.disconnect(networkId, publicKey, token)
}
