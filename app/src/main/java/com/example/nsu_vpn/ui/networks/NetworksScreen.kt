package com.example.nsu_vpn.ui.networks

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import com.example.nsu_vpn.R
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.model.Device
import com.example.nsu_vpn.model.NetworkMember
import com.example.nsu_vpn.model.VpnNetwork
import com.example.nsu_vpn.ui.components.SpaceBackground
import com.example.nsu_vpn.ui.components.TwinklingStars
import com.example.nsu_vpn.ui.theme.Orbitron
import com.example.nsu_vpn.vpn.PingResult

/** Presentation only: render state and forward user actions. */
@Composable
fun NetworksScreen(
    username: String,
    viewerId: Int?,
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
    onRotateInvitation: () -> Unit,
    onDismissInvitation: () -> Unit,
    onRemoveMember: (networkId: Int, memberId: Int) -> Unit,
    onRenameDevice: (deviceId: Int, name: String) -> Unit,
    onPing: (Int, Device) -> Unit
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
    var memberToRemove by remember { mutableStateOf<Pair<VpnNetwork, NetworkMember>?>(null) }
    var deviceToRename by remember { mutableStateOf<Device?>(null) }
    val allMembers = networks.flatMap { it.members }.groupBy { it.id }
    val onlineCount = allMembers.values.count { appearances -> appearances.any { it.isOnline } }
    val totalUsers = allMembers.size


    fun shareLink(link: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, link)
        }
        context.startActivity(Intent.createChooser(intent, "Share invite link"))
    }

    fun copyLink(link: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("NSU VPN", link))
        Toast.makeText(context, "Invite link copied", Toast.LENGTH_SHORT).show()
    }
    Box(modifier = Modifier.fillMaxSize()) {
        if (hasNetworks) {
            Image(
                painter = painterResource(R.drawable.star_vpn_bg_default),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            SpaceBackground()
        }
        TwinklingStars()

        if (!hasNetworks) {
            WelcomeScreen(
                onConnect = { if (!busy) showJoinDialog = true },
                onCreateNetwork = { if (!busy) showNameDialog = true }
            )
        } else Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            val networkFrame = rememberTrimmedImage(R.drawable.platform)
            val createNetworkFrame = rememberTrimmedImage(R.drawable.new_platform)

            // Верхняя панель: аватар (ведёт в профиль) + имя пользователя
            if (hasNetworks) {
                TopPanel(
                    username = username,
                    onProfile = onOpenProfile
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                run {
                    // The original PNG includes transparent margins around the logo.
                    Box(Modifier.fillMaxWidth().height(86.dp), contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(R.drawable.star_vpn_logo),
                            contentDescription = "Star VPN",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.width(242.dp).requiredHeight(181.5.dp)
                        )
                    }

                    Text(
                        text = when {
                            isConnecting -> "connecting..."
                            isConnected -> "connected"
                            isPowerLocked -> "select a network"
                            else -> "disconnected"
                        },
                        style = TextStyle(
                            fontFamily = Orbitron,
                            color = Color(0xFFFFF1D2),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                }

                if (hasNetworks) {
                    Spacer(modifier = Modifier.height(8.dp))

                    ConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        isLocked = isPowerLocked,
                        onClick = {
                            when {
                                busy -> Unit
                                isPowerLocked -> Toast.makeText(
                                    context,
                                    "Select a network first",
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
                if (!isConnected && !isConnecting) {
                    Spacer(modifier = Modifier.height(20.dp))

                    WelcomeButton(
                        text = "create network",
                        fontSize = 21.5f,
                        modifier = Modifier.fillMaxWidth(0.9f).height(50.dp),
                        frame = createNetworkFrame,
                        textColor = Color(0xFFFFF1D2),
                        fontFamily = Orbitron,
                        fontWeight = FontWeight.ExtraBold,
                        onClick = { if (!busy) showNameDialog = true }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            run {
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
                            frame = networkFrame,
                            viewerId = viewerId,
                            isSelected = selectedNetworkId == network.id,
                            isExpanded = expandedNetwork == network.id,
                            onSelect = { onSelectNetwork(network.id) },
                            onToggle = {
                                onExpandNetwork(if (expandedNetwork == network.id) null else network.id)
                            },
                            pingSourceIp = state.localVpnIp.takeIf { state.activeNetworkId == network.id },
                            pingResults = if (state.activeNetworkId == network.id) state.pingResults else emptyMap(),
                            canPing = !busy && PingResult.Running !in state.pingResults.values,
                            onPing = { onPing(network.id, it) },
                            // Свою сеть можно удалить (с подтверждением) или пригласить в неё,
                            // чужую — только покинуть.
                            onDelete = { if (!busy) networkToDelete = network },
                            onLeave = { onRemoveNetwork(network, false) },
                            onShare = { onShowInvitation(network) },
                            onRemoveMember = { member -> if (!busy) memberToRemove = network to member },
                            onRenameDevice = { device -> if (!busy) deviceToRename = device }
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

        memberToRemove?.let { (network, member) ->
            NetworkActionDialog(
                title = "Remove member?",
                message = "Remove “${member.name}” from “${network.name}” and disconnect their devices?",
                action = "Remove",
                enabled = !busy,
                onDismiss = { memberToRemove = null },
                onConfirm = {
                    memberToRemove = null
                    onRemoveMember(network.id, member.id)
                }
            )
        }

        deviceToRename?.let { device ->
            device.id?.let { id ->
                RenameDeviceDialog(
                    currentName = device.name,
                    enabled = !busy,
                    onDismiss = { deviceToRename = null },
                    onConfirm = { name ->
                        deviceToRename = null
                        onRenameDevice(id, name)
                    }
                )
            }
        }

        // Ссылка-приглашение в свою сеть.
        state.invitation?.let { invitation ->
            val network = invitation.network
            val invitationLink = invitation.link
            ShareNetworkDialog(
                networkName = network.name,
                link = invitationLink,
                enabled = !busy,
                onShare = { shareLink(invitationLink) },
                onCopy = { copyLink(invitationLink) },
                onRotate = onRotateInvitation,
                onDismiss = onDismissInvitation
            )
        }
    }
}

/** Coordinates follow the 720 × 1280 welcome artwork. */
@Composable
private fun WelcomeScreen(onConnect: () -> Unit, onCreateNetwork: () -> Unit) {
    val frame = rememberTrimmedImage(R.drawable.star_vpn_button)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val artworkWidth = minOf(maxWidth, maxHeight * (720f / 1280f))
        val artworkHeight = artworkWidth * (1280f / 720f)
        val scale = artworkWidth.value / 720f

        Box(Modifier.size(artworkWidth, artworkHeight)) {
            Image(
                painter = painterResource(R.drawable.star_vpn_logo),
                contentDescription = "Star VPN",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = artworkHeight * 0.10f)
                    .width(artworkWidth * 0.88f)
                    .aspectRatio(1448f / 1086f)
            )

            WelcomeButton(
                text = "connect",
                fontSize = 52f * scale,
                fontWeight = FontWeight.Normal,
                frame = frame,
                modifier = Modifier.align(Alignment.TopCenter)
                    .offset(y = artworkHeight * 0.575f)
                    .width(artworkWidth * 0.74f)
                    .height(artworkHeight * 0.078f),
                onClick = onConnect
            )
            WelcomeButton(
                text = "create network",
                fontSize = 43f * scale,
                fontWeight = FontWeight.Normal,
                frame = frame,
                modifier = Modifier.align(Alignment.TopCenter)
                    .offset(y = artworkHeight * 0.677f)
                    .width(artworkWidth * 0.76f)
                    .height(artworkHeight * 0.078f),
                onClick = onCreateNetwork
            )
            Text(
                text = "CONNECT OR CREATE A NETWORK TO START",
                color = Color(0xFFD9DFDA),
                fontSize = (20f * scale).sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopCenter)
                    .offset(y = artworkHeight * 0.768f)
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WelcomeButton(
    text: String,
    fontSize: Float,
    modifier: Modifier,
    frame: ImageBitmap?,
    textColor: Color = Color(0xFFF1D4A0),
    fontFamily: FontFamily = Orbitron,
    fontWeight: FontWeight = FontWeight.ExtraBold,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF111D2A))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (frame != null) {
            Image(
                bitmap = frame,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.matchParentSize()
            )
        }
        Text(
            text = text,
            color = textColor,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            fontSize = fontSize.sp,
            maxLines = 1
        )
    }
}
