package com.example.nsu_vpn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

val Orbitron = FontFamily(
    Font(R.font.orbitron_regular, FontWeight.Normal),
    Font(R.font.orbitron_medium, FontWeight.Medium),
    Font(R.font.orbitron_semibold, FontWeight.SemiBold),
    Font(R.font.orbitron_bold, FontWeight.Bold),
    Font(R.font.orbitron_extrabold, FontWeight.ExtraBold),
    Font(R.font.orbitron_black, FontWeight.Black)
)

@Composable
fun SpaceVpnScreen(
    username: String,
    onOpenProfile: () -> Unit,
    requestVpnPermission: ((() -> Unit) -> Unit),
    onStartVpn: () -> Unit,
    onStopVpn: () -> Unit
) {

    val isConnected = VpnConnectionState.isConnected
    var isConnecting by remember { mutableStateOf(false) }

    val context = LocalContext.current

    val hasNetworks = VpnNetworksState.hasNetworks
    val selectedNetworkId = VpnNetworksState.selectedNetworkId

    val scope = rememberCoroutineScope()

    // Список сетей. Пустой, пока не загрузили с сервера.
    var networks by remember { mutableStateOf<List<VpnNetwork>>(emptyList()) }

    // Какая сеть сейчас раскрыта. null - все свёрнуты.
    var expandedNetwork by remember { mutableStateOf<Int?>(null) }

    // Открыт диалог ввода имени новой сети.
    var showNameDialog by remember { mutableStateOf(false) }

    // Открыт диалог подключения к чужой сети (по ссылке/коду).
    var showJoinDialog by remember { mutableStateOf(false) }

    // Сеть, которую пользователь собирается удалить (нужна для подтверждения).
    var networkToDelete by remember { mutableStateOf<VpnNetwork?>(null) }

    // Сеть, чью ссылку-приглашение показываем (только свои сети).
    var networkToShare by remember { mutableStateOf<VpnNetwork?>(null) }

    // Результаты пинга по IP: null - ещё не пинговали.
    val pingResults = remember { mutableStateMapOf<String, Int>() }

    // Кнопка включения заблокирована, пока не выбрана сеть.
    val isPowerLocked = selectedNetworkId == null

    // Сколько устройств сейчас онлайн - для статуса сети в верхней панели.
    val onlineCount = networks.sumOf { network -> network.devices.count { it.isOnline } }
    val totalDevices = networks.sumOf { it.devices.size }

    LaunchedEffect(isConnecting) {
        if (isConnecting) {
            delay(15_000)
            isConnecting = false
        }
    }

    LaunchedEffect(isConnected) {
        if (isConnected) isConnecting = false
    }

    // Собирает список сетей: свои + чужие, куда подключились. По каждой тянет устройства.
    suspend fun loadNetworks(): List<VpnNetwork> {
        val userId = VpnNetworksState.userId ?: return emptyList()
        val list = RegistrationClient.listNetworks(userId, VpnNetworksState.devicePublicKey)
        return list.map { net ->
            val peers = try {
                RegistrationClient.listPeers(net.id, VpnNetworksState.devicePublicKey)
            } catch (e: Exception) {
                emptyList()
            }
            VpnNetwork(
                id = net.id,
                name = net.name,
                subnet = net.subnet,
                devices = peers.map { Device(it.name, it.ip, it.isOnline, "📱") },
                isMine = net.mine
            )
        }
    }

    // Пока экран открыт, раз в 10 секунд тянем сети с сервера:
    // так подтягиваются новые устройства и меняется статус online/offline.
    LaunchedEffect(VpnNetworksState.userId) {
        while (true) {
            try {
                val loaded = loadNetworks()
                networks = loaded
                VpnNetworksState.hasNetworks = loaded.isNotEmpty()
            } catch (e: Exception) {
                // Сервер недоступен — оставляем прошлый список, не рушим экран.
            }
            delay(10_000)
        }
    }

    // Регистрирует устройство в выбранной сети и поднимает туннель.
    fun connect(networkId: Int) {
        isConnecting = true
        scope.launch {
            try {
                // В списке устройств сеть показывает это имя — подписываемся логином.
                val deviceName = VpnNetworksState.username.ifBlank { "NSU VPN" }
                val result = RegistrationClient.register(
                    networkId, deviceName, VpnNetworksState.devicePublicKey
                )
                VpnNetworksState.registration = result
                // Сеть могла быть чужой: после регистрации она появится в нашем списке.
                networks = loadNetworks()
                VpnNetworksState.hasNetworks = networks.isNotEmpty()
                // Разрешение и запуск сервиса; туннель поднимет NsuVpnService.
                requestVpnPermission { onStartVpn() }
            } catch (e: Exception) {
                Toast.makeText(context, "Сервер недоступен: ${e.message}", Toast.LENGTH_LONG).show()
                isConnecting = false
            }
        }
    }

    // Подключение к сети по ссылке-приглашению: узнаём имя и подключаемся.
    fun joinNetwork(link: String) {
        val networkId = parseJoinId(link)
        if (networkId == null) {
            Toast.makeText(context, "Неверная ссылка-приглашение", Toast.LENGTH_LONG).show()
            return
        }

        scope.launch {
            try {
                // Спрашиваем у сервера имя — чтобы человек видел, к чему подключается.
                val info = RegistrationClient.getNetwork(networkId)
                if (isConnected) {
                    onStopVpn()
                    isConnecting = false
                }
                VpnNetworksState.selectedNetworkId = info.id
                connect(info.id)
            } catch (e: Exception) {
                Toast.makeText(context, "Сеть не найдена: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Создаёт сеть с именем, которое ввёл пользователь.
    fun createNetwork(name: String, connect: Boolean) {
        val userId = VpnNetworksState.userId ?: return
        scope.launch {
            try {
                val net = RegistrationClient.createNetwork(userId, name)
                VpnNetworksState.selectedNetworkId = net.id
                VpnNetworksState.hasNetworks = true
                networks = loadNetworks()
                if (connect) connect(net.id)
            } catch (e: Exception) {
                Toast.makeText(context, "Не удалось создать сеть: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Удаляет сеть вместе с её устройствами.
    fun deleteNetwork(network: VpnNetwork) {
        scope.launch {
            try {
                RegistrationClient.deleteNetwork(network.id)

                // Удаляем выбранную сеть — сначала гасим туннель и снимаем выбор,
                // иначе замок «застрянет» на несуществующей сети.
                if (VpnNetworksState.selectedNetworkId == network.id) {
                    if (isConnected) {
                        onStopVpn()
                        isConnecting = false
                    }
                    VpnNetworksState.selectedNetworkId = null
                }
                if (expandedNetwork == network.id) expandedNetwork = null

                networks = loadNetworks()
                VpnNetworksState.hasNetworks = networks.isNotEmpty()
            } catch (e: Exception) {
                Toast.makeText(context, "Не удалось удалить сеть: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Выходит из чужой сети: убирает своё устройство, но сеть остаётся у владельца.
    fun leaveNetwork(network: VpnNetwork) {
        scope.launch {
            try {
                RegistrationClient.leave(VpnNetworksState.devicePublicKey)

                // Покидаем сеть, к которой подключены — сначала гасим туннель.
                if (VpnNetworksState.selectedNetworkId == network.id) {
                    if (isConnected) {
                        onStopVpn()
                        isConnecting = false
                    }
                    VpnNetworksState.selectedNetworkId = null
                }
                if (expandedNetwork == network.id) expandedNetwork = null

                networks = loadNetworks()
                VpnNetworksState.hasNetworks = networks.isNotEmpty()
            } catch (e: Exception) {
                Toast.makeText(context, "Не удалось выйти из сети: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Открывает системную шторку «Поделиться» со ссылкой-приглашением.
    fun shareLink(network: VpnNetwork) {
        val link = buildJoinLink(network.id)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, link)
        }
        context.startActivity(Intent.createChooser(intent, "Поделиться ссылкой"))
    }

    // Копирует ссылку-приглашение в буфер обмена.
    fun copyLink(network: VpnNetwork) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("NSU VPN", buildJoinLink(network.id)))
        Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
    }

    fun selectNetwork(id: Int) {
        if (VpnNetworksState.selectedNetworkId == id) return

        if (isConnected) {
            onStopVpn()
            isConnecting = false
        }

        VpnNetworksState.selectedNetworkId = id
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SpaceBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Верхняя панель: аватар (ведёт в профиль) + имя пользователя
            TopPanel(
                username = username,
                onProfile = onOpenProfile
            )

            Spacer(modifier = Modifier.height(20.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "NSU VPN",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = when {
                        isConnecting -> "CONNECTING..."
                        isConnected -> "CONNECTED"
                        isPowerLocked -> "SELECT A NETWORK"
                        else -> "DISCONNECTED"
                    },
                    style = TextStyle(
                        fontFamily = Orbitron,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                ConnectButton(
                    isConnected = isConnected,
                    isConnecting = isConnecting,
                    isLocked = isPowerLocked,
                    onClick = {
                        when {
                            isPowerLocked -> {
                                // Заблокировано: сначала нужна выбранная сеть.
                                Toast.makeText(
                                    context,
                                    "Сначала выберите сеть",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }

                            isConnected -> {
                                // флаг соединения сбросит NsuVpnService
                                onStopVpn()
                            }

                            !isConnecting -> {
                                // Сеть уже выбрана (иначе кнопка заблокирована).
                                connect(selectedNetworkId!!)
                            }
                        }
                    }
                )

                // Пока VPN не включён - предлагаем подключиться
                // или создать свою сеть.
                if (!isConnected) {
                    Spacer(modifier = Modifier.height(16.dp))

                    // «CONNECT» нужен только  на старте. Когда сети уже есть, кнопка убирается - остаётся
                    // CREATE NETWORK, список MY NETWORKS и ADD NETWORK.
                    if (!hasNetworks) {
                        PillButton(
                            text = "CONNECT",
                            primary = true,
                            onClick = { showJoinDialog = true }
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    PillButton(
                        text = "CREATE NETWORK",
                        primary = !hasNetworks,
                        onClick = { showNameDialog = true }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (!hasNetworks) {
                // Сетей ещё нет: список скрыт, показываем подсказку.
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Text(
                        text = "CONNECT OR CREATE A NETWORK TO START",
                        modifier = Modifier.padding(top = 8.dp),
                        style = TextStyle(
                            fontFamily = Orbitron,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.45f)
                        )
                    )
                }
            } else {
                // Заголовок списка сетей + счётчик онлайн справа
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "MY NETWORKS",
                        style = TextStyle(
                            fontFamily = Orbitron,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (onlineCount > 0) Color(0xFF4ADE80)
                                    else Color(0xFF9AA4B2)
                                )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$onlineCount / $totalDevices ONLINE",
                            style = TextStyle(
                                fontFamily = Orbitron,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        AddCircleButton(
                            onClick = { showJoinDialog = true }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Список сетей: тап по сети выбирает её и раскрывает устройства.
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(networks, key = { it.id }) { network ->
                        NetworkCard(
                            network = network,
                            isSelected = selectedNetworkId == network.id,
                            isExpanded = expandedNetwork == network.id,
                            onSelect = { selectNetwork(network.id) },
                            onToggle = {
                                expandedNetwork =
                                    if (expandedNetwork == network.id) null else network.id
                            },
                            pingResults = pingResults,
                            onPing = { device ->
                                // Заглушка пинга: считаем задержку и сохраняем результат.
                                // Позже здесь будет реальный ICMP-пинг
                                val fakePing = (20..80).random()
                                pingResults[device.ip] = fakePing
                                Log.d("UI", "Ping ${device.ip} -> ${fakePing} ms")
                            },
                            // Свою сеть можно удалить (с подтверждением) или пригласить в неё,
                            // чужую — только покинуть.
                            onDelete = { networkToDelete = network },
                            onLeave = { leaveNetwork(network) },
                            onShare = { networkToShare = network }
                        )
                    }

                    // Кнопка «+» в самом конце списка сетей.
                    item(key = "__add_network__") {
                        AddNetworkRow(
                            onClick = { showJoinDialog = true }
                        )
                    }
                }
            }
        }

        // Диалог ввода имени новой сети.
        if (showNameDialog) {
            NameNetworkDialog(
                onDismiss = { showNameDialog = false },
                onConfirm = { name ->
                    showNameDialog = false
                    createNetwork(name, connect = false)
                }
            )
        }

        // Диалог подключения к чужой сети по ссылке-приглашению.
        if (showJoinDialog) {
            JoinNetworkDialog(
                onDismiss = { showJoinDialog = false },
                onConfirm = { link ->
                    showJoinDialog = false
                    joinNetwork(link)
                }
            )
        }

        // Подтверждение удаления сети.
        networkToDelete?.let { network ->
            DeleteNetworkDialog(
                networkName = network.name,
                deviceCount = network.devices.size,
                onDismiss = { networkToDelete = null },
                onConfirm = {
                    networkToDelete = null
                    deleteNetwork(network)
                }
            )
        }

        // Ссылка-приглашение в свою сеть.
        networkToShare?.let { network ->
            ShareNetworkDialog(
                networkName = network.name,
                link = buildJoinLink(network.id),
                onShare = { shareLink(network) },
                onCopy = { copyLink(network) },
                onDismiss = { networkToShare = null }
            )
        }
    }
}

/**
 * Кнопка под кнопкой включения: «CONNECT»
 * и «CREATE NETWORK». Пока обе - заглушки.
 *
 * @param primary true - синяя, false - темная
 */
@Composable
fun PillButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                if (primary) Color(0xFF4A90E2).copy(alpha = 0.85f)
                else Color.White.copy(alpha = 0.10f)
            )
            .border(
                width = 1.dp,
                color = if (primary) Color(0xFF4A90E2) else Color.White.copy(alpha = 0.20f),
                shape = RoundedCornerShape(24.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = Orbitron,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
        )
    }
}

/** Кнопка «+» в заголовке списка сетей. */
@Composable
fun AddCircleButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(0xFF4A90E2).copy(alpha = 0.25f))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = "Add network",
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Строка «+ ADD NETWORK» в конце списка сетей. */
@Composable
fun AddNetworkRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = 1.dp,
                color = Color(0xFF4A90E2).copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = "Add network",
            tint = Color(0xFF4A90E2),
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "ADD NETWORK",
            style = TextStyle(
                fontFamily = Orbitron,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF4A90E2)
            )
        )
    }
}

/**
 * Карточка VPN-сети: тап по заголовку выбирает сеть
 * и раскрывает/сворачивает список устройств этой сети (карточки DeviceItem).
 *
 * @param isSelected сеть выбрана - кнопка включения разблокирована
 */
@Composable
fun NetworkCard(
    network: VpnNetwork,
    isSelected: Boolean,
    isExpanded: Boolean,
    onSelect: () -> Unit,
    onToggle: () -> Unit,
    pingResults: Map<String, Int>,
    onPing: (Device) -> Unit,
    /// Удалить сеть (только для своих сетей).
    onDelete: () -> Unit,
    /// Выйти из чужой сети: сеть остаётся, но твоё устройство из неё исчезает.
    onLeave: () -> Unit,
    /// Показать ссылку-приглашение (только для своих сетей).
    onShare: () -> Unit
) {
    val onlineInNetwork = network.devices.count { it.isOnline }

    //кручение стрелки при раскрытии
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 90f else 0f,
        animationSpec = tween(220),
        label = "arrow"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 1.5.dp,
                            color = Color(0xFF4A90E2),
                            shape = RoundedCornerShape(16.dp)
                        )
                    } else {
                        Modifier
                    }
                )
                .clickable {
                    // Выбор сети разблокирует включение; повторный тап сворачивает
                    if (isSelected) onToggle() else onSelect()
                },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isSelected) Color(0xFF4A90E2).copy(alpha = 0.22f)
                else Color.White.copy(alpha = 0.10f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelected) {
                    Text(
                        text = "●",
                        modifier = Modifier.padding(end = 8.dp),
                        style = TextStyle(
                            fontFamily = Orbitron,
                            fontSize = 12.sp,
                            color = Color(0xFF4ADE80)
                        )
                    )
                }

                Text(
                    text = network.name,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                )

                // Чужая сеть: помечаем, чтобы было видно, что она не наша.
                if (!network.isMine) {
                    Text(
                        text = "SHARED",
                        modifier = Modifier.padding(end = 8.dp),
                        style = TextStyle(
                            fontFamily = Orbitron,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF9AA4B2)
                        )
                    )
                }

                Text(
                    text = "$onlineInNetwork / ${network.devices.size}",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                )

                Spacer(modifier = Modifier.width(10.dp))

                // Своя сеть — пригласить (звено) и удалить (корзина). Чужая — только выйти.
                if (network.isMine) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = "Share network link",
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete network",
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    IconButton(
                        onClick = onLeave,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Leave network",
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Text(
                    text = "›",
                    modifier = Modifier.rotate(arrowRotation),
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4A90E2)
                    )
                )
            }
        }

        // Раскрытая сеть: список устройств
        if (isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, bottom = 4.dp)
            ) {
                network.devices.forEach { device ->
                    DeviceItem(
                        device = device,
                        pingMs = pingResults[device.ip],
                        onPing = { onPing(device) },
                        onClick = {}
                    )
                }
            }
        }
    }
}


/**
 * Верхняя панель: аватар пользователя (клик ведёт в профиль) и его имя.
 */
@Composable
fun TopPanel(
    username: String,
    onProfile: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White.copy(alpha = 0.08f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Аватар - переход в профиль.
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF4A90E2), Color(0xFF6A5ACD))
                        )
                    )
                    .clickable { onProfile() },
                contentAlignment = Alignment.Center
            ) {
                Text("👤", fontSize = 24.sp)
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = username,
                    style = TextStyle(
                        fontFamily = Orbitron,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                )
            }
        }
    }
}

/**
 * Кнопка включения туннеля.
 *
 * @param isLocked сеть не выбрана - кнопка заблокирована (с замком)
 */
@Composable
fun ConnectButton(
    isConnected: Boolean,
    isConnecting: Boolean,
    isLocked: Boolean,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )

    // Вращение кольца-спиннера в состоянии подключения.
    val spin by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )

    val glowScale by animateFloatAsState(
        targetValue = if (isConnected) 1.2f else 1f,
        animationSpec = tween(500),
        label = "glow"
    )

    val innerSize by animateDpAsState(
        targetValue = if (isConnected) 90.dp else 84.dp,
        animationSpec = tween(400),
        label = "innerSize"
    )

    val baseColor = when {
        isConnecting -> Color(0xFFFBBF24)
        isConnected -> Color(0xFF22C55E)
        else -> Color(0xFF556074)
    }

    // Заблокированная кнопка не светится и не пульсирует
    val glowAlpha = when {
        isConnected -> 0.45f
        isLocked -> 0.06f
        else -> 0.12f
    }

    Box(
        modifier = Modifier.size(180.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(180.dp)
                .scale(glowScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            baseColor.copy(alpha = glowAlpha),
                            Color.Transparent
                        )
                    )
                )
        )

        // Во время подключения показываем бегущую волну — иначе кнопка выглядит «замершей».
        if (isConnecting) {
            Box(
                modifier = Modifier
                    .size(150.dp)
                    .scale(0.9f + pulse * 0.35f)
                    .clip(CircleShape)
                    .background(baseColor.copy(alpha = (1f - pulse) * 0.45f))
            )
        }

        if (isConnected) {
            Box(
                modifier = Modifier
                    .size(150.dp)
                    .scale(0.9f + pulse * 0.35f)
                    .clip(CircleShape)
                    .background(baseColor.copy(alpha = (1f - pulse) * 0.45f))
            )
        }

        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = if (isConnected) {
                            listOf(Color(0xFF22C55E), Color(0xFF15803D))
                        } else if (isConnecting) {
                            listOf(Color(0xFFFBBF24), Color(0xFFD97706))
                        } else {
                            listOf(Color(0xFF3A4152), Color(0xFF232838))
                        }
                    )
                )
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            // Кольцо-спиннер из точек: крутится, пока идёт подключение.
            if (isConnecting) {
                val dotRadius = 60.dp
                Canvas(modifier = Modifier.size(126.dp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = dotRadius.toPx()
                    repeat(8) { index ->
                        val angle = (spin + index * 45f) * (Math.PI / 180f).toFloat()
                        val dotAlpha = 0.25f + 0.75f * (index / 7f)
                        drawCircle(
                            color = Color.White.copy(alpha = dotAlpha),
                            radius = 3.5.dp.toPx(),
                            center = Offset(
                                x = center.x + radius * kotlin.math.cos(angle),
                                y = center.y + radius * kotlin.math.sin(angle)
                            )
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(innerSize)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = when {
                                isConnected -> listOf(
                                    Color(0xFFA5D6A7),
                                    Color(0xFF66BB6A),
                                    Color(0xFF4CAF50)
                                )

                                isConnecting -> listOf(
                                    Color(0xFFFCD34D),
                                    Color(0xFFFBBF24),
                                    Color(0xFFD97706)
                                )

                                else -> listOf(
                                    Color(0xFF4A5060),
                                    Color(0xFF3A4152),
                                    Color(0xFF2A2F3C)
                                )
                            }
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Пока сеть не выбрана - на кнопке висит замок
                if (isLocked && !isConnecting) {
                    Text("🔒", fontSize = 26.sp)
                }
            }
        }
    }
}

/**
 * Диалог ввода имени новой сети.
 *
 * @param onConfirm получает введённое имя (уже без лишних пробелов)
 */
@Composable
fun NameNetworkDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    val canCreate = name.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15121F),
        title = {
            Text(
                text = "НОВАЯ СЕТЬ",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )
        },
        text = {
            TextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("Название сети") },
                modifier = Modifier.fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.10f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color(0xFF4A90E2)
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = canCreate
            ) {
                Text(
                    text = "CREATE",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (canCreate) Color(0xFF4A90E2) else Color.White.copy(alpha = 0.3f)
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CANCEL",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        }
    )
}

/**
 * Диалог подключения к чужой сети по ссылке-приглашению.
 *
 * @param onConfirm получает введённую строку (ссылка или голый id)
 */
@Composable
fun JoinNetworkDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var link by remember { mutableStateOf("") }
    val canJoin = parseJoinId(link) != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15121F),
        title = {
            Text(
                text = "ПОДКЛЮЧИТЬСЯ",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )
        },
        text = {
            Column {
                Text(
                    text = "Вставь ссылку-приглашение, которую прислал владелец сети.",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                TextField(
                    value = link,
                    onValueChange = { link = it },
                    singleLine = true,
                    placeholder = { Text("nsuvpn://join/3") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.10f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = Color(0xFF4A90E2)
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(link.trim()) },
                enabled = canJoin
            ) {
                Text(
                    text = "JOIN",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (canJoin) Color(0xFF4A90E2) else Color.White.copy(alpha = 0.3f)
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CANCEL",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        }
    )
}

/**
 * Достаёт id сети из ссылки-приглашения.
 * Понимает и полную ссылку `nsuvpn://join/3`, и голый id `3`.
 *
 * @return id сети или null, если строку разобрать не удалось
 */
fun parseJoinId(link: String): Int? {
    val trimmed = link.trim()
    if (trimmed.isEmpty()) return null

    // Полная ссылка: берём хвост после последнего «/».
    val idPart = if (trimmed.contains("://")) {
        trimmed.substringAfterLast('/')
    } else {
        trimmed
    }

    return idPart.toIntOrNull()
}

/**
 * Собирает ссылку-приглашение для сети. Владелец сети пересылает её тем,
 * кого приглашает подключиться.
 */
fun buildJoinLink(networkId: Int): String = "nsuvpn://join/$networkId"

/**
 * Диалог со ссылкой-приглашением в свою сеть: её можно скопировать
 * или отправить через системную шторку «Поделиться».
 *
 * @param link готовая ссылка вида nsuvpn://join/3
 */
@Composable
fun ShareNetworkDialog(
    networkName: String,
    link: String,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15121F),
        title = {
            Text(
                text = "ПРИГЛАСИТЬ В СЕТЬ",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )
        },
        text = {
            Column {
                Text(
                    text = "Отправь эту ссылку тому, кого приглашаешь в «$networkName».",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Ссылка только для чтения — чтобы её нельзя было случайно стереть.
                TextField(
                    value = link,
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.10f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                        focusedTextColor = Color(0xFF4ADE80),
                        unfocusedTextColor = Color(0xFF4ADE80),
                        cursorColor = Color(0xFF4ADE80)
                    )
                )

                Spacer(modifier = Modifier.height(4.dp))

                TextButton(onClick = onCopy) {
                    Text(
                        text = "COPY",
                        style = TextStyle(
                            fontFamily = Orbitron,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF4A90E2)
                        )
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onShare) {
                Text(
                    text = "SHARE",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF4ADE80)
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CLOSE",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        }
    )
}

/**
 * Подтверждение удаления сети. Действие разрушительное:
 * вместе с сетью пропадут все её устройства.
 *
 * @param deviceCount сколько устройств сейчас в сети — чтобы предупредить
 */
@Composable
fun DeleteNetworkDialog(
    networkName: String,
    deviceCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15121F),
        title = {
            Text(
                text = "УДАЛИТЬ СЕТЬ?",
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )
        },
        text = {
            Text(
                text = if (deviceCount > 0) {
                    "Сеть «$networkName» и все её устройства ($deviceCount) будут удалены. Отменить это нельзя."
                } else {
                    "Сеть «$networkName» будет удалена. Отменить это нельзя."
                },
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.8f)
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = "DELETE",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFF87171)
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CANCEL",
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        }
    )
}
