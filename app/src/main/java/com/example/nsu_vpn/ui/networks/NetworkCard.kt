package com.example.nsu_vpn.ui.networks

import androidx.compose.animation.core.*
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.model.Device
import com.example.nsu_vpn.R
import com.example.nsu_vpn.model.VpnNetwork
import com.example.nsu_vpn.ui.theme.Orbitron
import com.example.nsu_vpn.vpn.PingResult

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
    pingSourceIp: String?,
    pingResults: Map<String, PingResult>,
    canPing: Boolean,
    onPing: (Device) -> Unit,
    /// Удалить сеть (только для своих сетей).
    onDelete: () -> Unit,
    /// Аккаунт покидает чужую сеть вместе со всеми своими устройствами.
    onLeave: () -> Unit,
    /// Показать ссылку-приглашение (только для своих сетей).
    onShare: () -> Unit
) {
    val onlineInNetwork = network.members.count { it.isOnline }

    //кручение стрелки при раскрытии
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 90f else 0f,
        animationSpec = tween(220),
        label = "arrow"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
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
                .clipToBounds()
                .clickable {
                    // Выбор сети разблокирует включение; повторный тап сворачивает
                    if (isSelected) onToggle() else onSelect()
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.platform),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                // Enlarge vertically to compensate for the PNG's transparent margins.
                modifier = Modifier.matchParentSize().graphicsLayer { scaleY = 1.8f }
            )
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
                    text = "$onlineInNetwork / ${network.members.size}",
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
                network.members.forEach { member ->
                    MemberItem(member, pingSourceIp, pingResults, canPing, onPing)
                }
            }
        }
    }
}
