package com.example.nsu_vpn.ui.networks

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.model.Device
import com.example.nsu_vpn.model.VpnNetwork
import com.example.nsu_vpn.ui.components.SpaceBackground
import com.example.nsu_vpn.ui.theme.Orbitron

/** Presentation only: render state and forward user actions. */
@Composable
fun NetworksScreen(
    username: String,
    state: NetworksUiState,
    onOpenProfile: () -> Unit,
    onConnect: (Int) -> Unit,
    onDisconnect: () -> Unit,
    onSelectNetwork: (Int) -> Unit,
    onExpandNetwork: (Int?) -> Unit,
    onCreateNetwork: (String) -> Unit,
    onJoinNetwork: (String) -> Unit,
    onRemoveNetwork: (VpnNetwork, Boolean) -> Unit,
    onShowInvitation: (VpnNetwork) -> Unit,
    onDismissInvitation: () -> Unit,
    onPing: (Device) -> Unit
) {
    val context = LocalContext.current
    val networks = state.networks
    val selectedNetworkId = state.selectedNetworkId
    val expandedNetwork = state.expandedNetworkId
    val isConnected = state.isConnected
    val isConnecting = state.isConnecting
    val busy = state.busy
    val hasNetworks = networks.isNotEmpty()
    val isPowerLocked = selectedNetworkId == null
    var showNameDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var networkToDelete by remember { mutableStateOf<VpnNetwork?>(null) }
    val allMembers = networks.flatMap { it.members }.groupBy { it.id }
    val onlineCount = allMembers.values.count { appearances -> appearances.any { it.isOnline } }
    val totalUsers = allMembers.size
    val logoResource = remember {
        context.resources.getIdentifier("star_vpn_logo", "drawable", context.packageName)
    }

    fun shareLink(link: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, link)
        }
        context.startActivity(Intent.createChooser(intent, "Поделиться ссылкой"))
    }

    fun copyLink(link: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("NSU VPN", link))
        Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
    }
    Box(modifier = Modifier.fillMaxSize()) {
        SpaceBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            // Верхняя панель: аватар (ведёт в профиль) + имя пользователя
            if (hasNetworks) {
                TopPanel(
                    username = username,
                    onProfile = onOpenProfile
                )
            }

            Spacer(modifier = Modifier.height(if (hasNetworks) 20.dp else 82.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!hasNetworks) {
                    if (logoResource != 0) {
                        androidx.compose.foundation.Image(
                            painter = painterResource(logoResource),
                            contentDescription = "Star VPN",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth(0.82f)
                                .height(112.dp)
                        )
                    } else {
                        Text(
                            text = "star vpn",
                            style = TextStyle(
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                                fontSize = 42.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFF1D2),
                                letterSpacing = 1.sp
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(38.dp))
                } else {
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
                }

                if (hasNetworks) {
                    Spacer(modifier = Modifier.height(16.dp))

                    ConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        isLocked = isPowerLocked,
                        onClick = {
                            when {
                                busy -> Unit
                                isPowerLocked -> Toast.makeText(
                                    context,
                                    "Сначала выберите сеть",
                                    Toast.LENGTH_SHORT
                                ).show()
                                isConnected -> onDisconnect()
                                !isConnecting -> onConnect(selectedNetworkId!!)
                            }
                        }
                    )
                }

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
                            onClick = { if (!busy) showJoinDialog = true }
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    PillButton(
                        text = "CREATE NETWORK",
                        primary = !hasNetworks,
                        onClick = { if (!busy) showNameDialog = true }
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
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFFF1D2).copy(alpha = 0.78f),
                            letterSpacing = 0.4.sp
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
                            text = "$onlineCount / $totalUsers ONLINE",
                            style = TextStyle(
                                fontFamily = Orbitron,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        AddCircleButton(
                            onClick = { if (!busy) showJoinDialog = true }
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
                            onSelect = { onSelectNetwork(network.id) },
                            onToggle = {
                                onExpandNetwork(if (expandedNetwork == network.id) null else network.id)
                            },
                            pingResults = emptyMap(),
                            onPing = onPing,
                            // Свою сеть можно удалить (с подтверждением) или пригласить в неё,
                            // чужую — только покинуть.
                            onDelete = { if (!busy) networkToDelete = network },
                            onLeave = { onRemoveNetwork(network, false) },
                            onShare = { onShowInvitation(network) }
                        )
                    }

                    // Кнопка «+» в самом конце списка сетей.
                    item(key = "__add_network__") {
                        AddNetworkRow(
                            onClick = { if (!busy) showJoinDialog = true }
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
                    onCreateNetwork(name)
                }
            )
        }

        // Диалог подключения к чужой сети по ссылке-приглашению.
        if (showJoinDialog) {
            JoinNetworkDialog(
                onDismiss = { showJoinDialog = false },
                onConfirm = { link ->
                    showJoinDialog = false
                    onJoinNetwork(link)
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
                    onRemoveNetwork(network, true)
                }
            )
        }

        // Ссылка-приглашение в свою сеть.
        state.invitation?.let { invitation ->
            val network = invitation.network
            val invitationLink = invitation.link
            ShareNetworkDialog(
                networkName = network.name,
                link = invitationLink,
                onShare = { shareLink(invitationLink) },
                onCopy = { copyLink(invitationLink) },
                onDismiss = onDismissInvitation
            )
        }
    }
}
