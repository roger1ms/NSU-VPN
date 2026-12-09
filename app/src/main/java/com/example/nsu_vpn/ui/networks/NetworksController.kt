package com.example.nsu_vpn.ui.networks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import com.example.nsu_vpn.data.repository.NetworksRepository
import com.example.nsu_vpn.model.Device
import com.example.nsu_vpn.model.VpnConnection
import com.example.nsu_vpn.model.VpnNetwork
import com.example.nsu_vpn.session.SessionState
import com.example.nsu_vpn.vpn.PingResult
import com.example.nsu_vpn.vpn.VpnConnectionState
import com.example.nsu_vpn.vpn.VpnController
import com.example.nsu_vpn.vpn.VpnPing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Network screen state and workflows. Its scope is cancelled when its route leaves composition. */
class NetworksController(
    private val repository: NetworksRepository,//источник данных
    private val vpn: VpnController,//управление туннелем
    private val token: String,//токен текущей сесси для проверки актуальности
    private val scope: CoroutineScope,
    private val requestVpnPermission: (((Boolean) -> Unit) -> Unit),
    private val notify: (String) -> Unit
) {
    var networks by mutableStateOf<List<VpnNetwork>>(emptyList())
        private set
    var expandedNetworkId by mutableStateOf<Int?>(null)//id раскрытой сети
    var invitation by mutableStateOf<NetworkInvitation?>(null)//текущеее пригоашенпе
        private set
    private var preparingConnection by mutableStateOf(false)
    private var switchingNetwork by mutableStateOf(false)
    private var editing by mutableStateOf(false)
    private val refreshMutex = Mutex()
    private var pingResults by mutableStateOf<Map<String, PingResult>>(emptyMap())
    private var pingConnection by mutableStateOf<VpnConnection?>(null, referentialEqualityPolicy())
    private var pingJob: Job? = null

    private val isCurrentSession get() = SessionState.authToken == token
    private val connecting get() = switchingNetwork || preparingConnection || VpnConnectionState.isConnecting
    private val busy get() = connecting || editing || VpnConnectionState.isStopping

    val state: NetworksUiState
        get() {
            val connection = VpnConnectionState.activeConnection?.takeIf { it.token == token }
            return NetworksUiState(
                networks, VpnConnectionState.selectedNetworkId, expandedNetworkId,
                connection != null, connecting, busy, invitation,
                connection?.networkId, connection?.registration?.ip,
                if (connection === pingConnection) pingResults else emptyMap()
            )
        }

    fun clearPingsForPreviousConnection() {
        if (pingConnection === VpnConnectionState.activeConnection) return
        pingJob?.cancel()
        pingJob = null
        pingResults = emptyMap()
        pingConnection = null
    }

    fun ping(networkId: Int, device: Device) {
        val connection = VpnConnectionState.activeConnection ?: return
        if (busy || !isCurrentSession || connection.token != token || connection.networkId != networkId) return
        val network = networks.firstOrNull { it.id == networkId } ?: return
        if (network.devices.none { it.ip == device.ip && it.isOnline }) return
        val source = connection.registration.ip
        if (!VpnPing.canPing(source, device.ip)) return

        clearPingsForPreviousConnection()
        if (pingJob?.isActive == true) return
        pingConnection = connection
        pingResults = pingResults + (device.ip to PingResult.Running)
        pingJob = scope.launch {
            val result = VpnPing.measure(source, device.ip)
            if (isCurrentSession && VpnConnectionState.activeConnection === connection) {
                pingResults = pingResults + (device.ip to result)
            }
        }
    }

    private suspend fun refresh(selectNetworkId: Int? = null) = refreshMutex.withLock {
        if (!isCurrentSession) return@withLock
        val loaded = repository.load()//грузим сети с сервера
        currentCoroutineContext().ensureActive()
        if (!isCurrentSession) return@withLock
        networks = loaded
        if (selectNetworkId != null && loaded.any { it.id == selectNetworkId }) {//просили выбрать сеть и она ксть
            VpnConnectionState.selectedNetworkId = selectNetworkId
            expandedNetworkId = selectNetworkId
        }
        if (VpnConnectionState.selectedNetworkId != null && loaded.none { it.id == VpnConnectionState.selectedNetworkId }) {//выбранной сети больше нет
            vpn.disconnect()
            VpnConnectionState.selectedNetworkId = null
        }
    }

    suspend fun refreshLoop() {//цикл автообновления
        while (currentCoroutineContext().isActive && isCurrentSession) {
            try {
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the previous complete list when a poll fails.
            }
            delay(10_000)
        }
    }

    fun connect(networkId: Int) {
        if (busy || !isCurrentSession) return
        preparingConnection = true
        requestVpnPermission { granted ->
            if (!granted || !scope.isActive || !isCurrentSession || VpnConnectionState.selectedNetworkId != networkId) {
                preparingConnection = false
            } else scope.launch {//запускаем корутину
                try {
                    vpn.connect(networkId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    notify("Could not connect: ${e.message}")
                } finally {
                    preparingConnection = false
                }
            }
        }
    }

    fun disconnect() {
        if (!busy && isCurrentSession) vpn.disconnect()
    }

    fun selectNetwork(id: Int) {
        if (VpnConnectionState.selectedNetworkId == id) return
        val reconnect = VpnConnectionState.activeConnection?.token == token
        edit("Could not switch network", after = { target -> target?.let(::connect) }) {
            switchingNetwork = reconnect
            try {
                val stopped = vpn.stopAndWait()
                if (!isCurrentSession) return@edit null
                check(!reconnect || stopped) { "Could not stop the previous connection" }
                check(networks.any { it.id == id }) { "Network is no longer available" }
                VpnConnectionState.selectedNetworkId = id
                expandedNetworkId = id
                id.takeIf { reconnect }
            } finally {
                switchingNetwork = false
            }
        }
    }

    fun createNetwork(name: String) = edit("Could not create network") {
        val id = repository.create(name)
        selectCreatedNetwork(id)
    }

    fun joinNetwork(link: String) = edit("Could not add network", after = { id -> id?.let(::connect) }) {
        val id = repository.join(link)
        selectCreatedNetwork(id)
        id
    }

    private suspend fun selectCreatedNetwork(id: Int) {
        vpn.stopAndWait()//останавливаем текущий туннель
        if (isCurrentSession) {
            refresh(selectNetworkId = id)
        }
    }

    fun removeNetwork(network: VpnNetwork, delete: Boolean) = edit("Could not update network") {
        if (delete) repository.delete(network.id) else repository.leave(network.id)
        if (isCurrentSession && VpnConnectionState.selectedNetworkId == network.id) {
            vpn.stopAndWait()
            if (isCurrentSession) VpnConnectionState.selectedNetworkId = null
        }
        if (expandedNetworkId == network.id) expandedNetworkId = null
        refresh()
    }

    fun showInvitation(network: VpnNetwork) = edit("Could not load invitation") {
        val link = repository.invitation(network.id)
        if (isCurrentSession) invitation = NetworkInvitation(network, link)
    }

    fun rotateInvitation() {
        val current = invitation ?: return
        edit("Could not generate a new link") {
            val link = repository.rotateInvitation(current.network.id)
            if (isCurrentSession && invitation === current) {
                invitation = current.copy(link = link)
            }
        }
    }

    fun removeMember(networkId: Int, userId: Int) = edit("Could not remove member") {
        repository.removeMember(networkId, userId)
        refresh()
    }

    fun renameDevice(deviceId: Int, name: String) = edit("Could not rename device") {
        repository.renameDevice(deviceId, name)
        refresh()
    }

    fun dismissInvitation() { invitation = null }

    private fun <T> edit(message: String, after: (T?) -> Unit = {}, action: suspend () -> T) {//обертка для изменяющихся операций
        if (busy || !isCurrentSession) return
        editing = true
        scope.launch {
            var result: T? = null
            try {
                result = action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify("$message: ${e.message}")
            } finally {
                editing = false
            }
            if (isCurrentSession) after(result)
        }
    }
}
