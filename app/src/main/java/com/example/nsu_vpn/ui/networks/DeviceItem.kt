package com.example.nsu_vpn.ui.networks

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.R
import com.example.nsu_vpn.model.Device
import com.example.nsu_vpn.ui.components.PrimaryButtonTint
import com.example.nsu_vpn.ui.components.glassButton
import com.example.nsu_vpn.ui.theme.AppFontFamily
import com.example.nsu_vpn.vpn.PingResult

// Цвета статуса: зелёный - онлайн, серый - оффлайн.
private val StatusOnline = Color(0xFF4ADE80)
private val StatusOffline = Color(0xFF9AA4B2)
private val LocalDeviceAccent = Color(0xFF9CC5FF)

/**
 * Карточка устройства в VPN-сети.
 *
 * @param device    данные устройства (иконка, имя, IP, статус)
 */
@Composable
fun DeviceItem(
    device: Device,
    isLocalDevice: Boolean,
    pingResult: PingResult?,
    showPing: Boolean,
    pingEnabled: Boolean,
    onPing: () -> Unit,
    onRename: (() -> Unit)?
) {
    val context = LocalContext.current
    val statusColor = if (device.isOnline) StatusOnline else StatusOffline
    val statusText = if (device.isOnline) "ONLINE" else "OFFLINE"
    val localDeviceDescription = if (isLocalDevice) stringResource(R.string.this_device) else null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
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
                    .background(
                        if (isLocalDevice) LocalDeviceAccent.copy(alpha = 0.24f)
                        else Color.White.copy(alpha = 0.15f)
                    )
                    .border(
                        width = if (isLocalDevice) 2.dp else 1.dp,
                        color = if (isLocalDevice) LocalDeviceAccent else Color.White.copy(alpha = 0.18f),
                        shape = CircleShape
                    )
                    .semantics(mergeDescendants = isLocalDevice) {
                        if (localDeviceDescription != null) stateDescription = localDeviceDescription
                    },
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
                        fontFamily = AppFontFamily,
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
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(
                                onClickLabel = stringResource(R.string.copy_vpn_ip),
                                role = Role.Button
                            ) {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                if (clipboard != null) {
                                    clipboard.setPrimaryClip(ClipData.newPlainText("VPN-IP", device.ip))
                                    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                                        Toast.makeText(context, R.string.vpn_ip_copied, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .heightIn(min = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            tint = Color(0xFF9CC5FF),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = device.ip,
                            style = TextStyle(
                                fontFamily = AppFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        )
                    }
                }
            }

            // Статус справа: текст + результат пинга.
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = statusText,
                    style = TextStyle(
                        fontFamily = AppFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                )

                Spacer(modifier = Modifier.height(4.dp))

                if (device.isOnline && showPing) {
                    Box(
                        modifier = Modifier
                            .glassButton(onClick = onPing, enabled = pingEnabled, tint = PrimaryButtonTint)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = when (pingResult) {
                                null -> "PING"
                                PingResult.Running -> "PINGING…"
                                is PingResult.Reply -> "${pingResult.milliseconds} ms"
                                PingResult.NoReply -> "NO REPLY"
                                PingResult.Unavailable -> "PING UNAVAILABLE"
                            },
                            style = TextStyle(
                                fontFamily = AppFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (pingResult is PingResult.Reply) StatusOnline else Color.White
                            )
                        )
                    }
                } else if (onRename == null) {
                    Text(
                        text = "—",
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.35f)
                        )
                    )
                }
                if (onRename != null) {
                    Box(
                        modifier = Modifier.size(40.dp).glassButton(onClick = onRename),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Rename device",
                            tint = Color(0xFF9CC5FF),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
