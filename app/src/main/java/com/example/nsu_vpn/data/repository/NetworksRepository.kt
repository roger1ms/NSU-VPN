package com.example.nsu_vpn.data.repository

import com.example.nsu_vpn.data.remote.BackendApi
import com.example.nsu_vpn.model.VpnNetwork
import com.example.nsu_vpn.model.parseJoinToken

/** One repository instance belongs to one session. Never reads a mutable global token. */
class NetworksRepository(private val api: BackendApi, private val token: String) {
    suspend fun load(): List<VpnNetwork> = api.listNetworks(token).map { network ->
        VpnNetwork(network.id, network.name, network.subnet, api.listMembers(network.id, token), network.mine)
    }

    suspend fun create(name: String): Int = api.createNetwork(name, token).id

    suspend fun join(link: String): Int {
        val inviteToken = requireNotNull(parseJoinToken(link)) { "Invalid invitation link" }
        return api.join(inviteToken, token).id
    }

    suspend fun invitation(networkId: Int): String = api.inviteLink(networkId, token)
    suspend fun delete(networkId: Int) = api.deleteNetwork(networkId, token)
    suspend fun leave(networkId: Int) = api.leave(networkId, token)
}
