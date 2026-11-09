package com.example.nsu_vpn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Цвета статуса: зелёный - онлайн, серый - оффлайн.
private val StatusOnline = Color(0xFF4ADE80)
private val StatusOffline = Color(0xFF9AA4B2)

/**
 * Карточка устройства в VPN-сети.
 *
 * @param device    данные устройства (иконка, имя, IP, статус)
 * @param pingMs    результат последнего пинга, если он уже был (иначе null)
 * @param onPing    нажатие на кнопку пинга (доступно только для онлайн-устройств)
 * @param onClick   нажатие на саму карточку
 */
@Composable
fun DeviceItem(
    device: Device,
    pingMs: Int?,
    onPing: () -> Unit,
    onClick: () -> Unit
) {
    val statusColor = if (device.isOnline) StatusOnline else StatusOffline
    val statusText = if (device.isOnline) "ONLINE" else "OFFLINE"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            // Онлайн-устройства чуть заметнее на фоне.
            containerColor = if (device.isOnline)
                Color.White.copy(alpha = 0.10f)
            else
                Color.White.copy(alpha = 0.06f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Круглая иконка типа устройства.
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.15f))
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.18f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(text = device.icon, fontSize = 22.sp)
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Имя и внутренний IP.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Точка-индикатор статуса.
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = device.ip,
                        style = TextStyle(
                            fontFamily = Orbitron,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.75f)
                        )
                    )
                }
            }

            // Статус справа: текст + результат пинга.
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = statusText,
                    style = TextStyle(
                        fontFamily = Orbitron,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                )

                Spacer(modifier = Modifier.height(4.dp))

                if (device.isOnline) {
                    // Кнопка «PING» — работает только для онлайн-устройств.
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF4A90E2).copy(alpha = 0.25f))
                            .clickable { onPing() }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = pingMs?.let { "$it ms" } ?: "PING",
                            style = TextStyle(
                                fontFamily = Orbitron,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (pingMs != null) StatusOnline else Color.White
                            )
                        )
                    }
                } else {
                    // Для оффлайн-устройства пинг недоступен.
                    Text(
                        text = "—",
                        style = TextStyle(
                            fontFamily = Orbitron,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.35f)
                        )
                    )
                }
            }
        }
    }
}
