package com.example.nsu_vpn.ui.networks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.model.Device
import com.example.nsu_vpn.model.NetworkMember
import com.example.nsu_vpn.ui.components.DestructiveButtonTint
import com.example.nsu_vpn.ui.components.glassButton
import com.example.nsu_vpn.ui.theme.AppFontFamily
import com.example.nsu_vpn.vpn.PingResult
import com.example.nsu_vpn.vpn.VpnPing

/** Участник раскрывается в список его устройств, зарегистрированных в этой сети. */
@Composable
fun MemberItem(
    member: NetworkMember,
    pingSourceIp: String?,
    pingResults: Map<String, PingResult>,
    canPing: Boolean,
    onPing: (Device) -> Unit,
    onRemove: (() -> Unit)?,
    onRenameDevice: ((Device) -> Unit)?
) {
    var expanded by remember(member.id) { mutableStateOf(false) }
    val statusColor = if (member.isOnline) Color(0xFF4ADE80) else Color(0xFF9AA4B2)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(12.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(member.name, color = Color.White, fontFamily = AppFontFamily, fontSize = 14.sp)
                Text("${member.devices.size} DEVICES", color = Color.White.copy(alpha = 0.5f),
                    fontFamily = AppFontFamily, fontSize = 10.sp)
            }
            Text(if (member.isOnline) "ONLINE" else "OFFLINE", color = statusColor,
                fontFamily = AppFontFamily, fontSize = 10.sp)
            if (onRemove != null) {
                Box(
                    modifier = Modifier.size(40.dp).glassButton(onClick = onRemove, tint = DestructiveButtonTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PersonRemove,
                        contentDescription = "Remove member",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(if (expanded) "⌄" else "›", color = Color(0xFF4A90E2),
                modifier = Modifier.padding(start = 12.dp), fontSize = 22.sp)
        }
        if (expanded) {
            Column(Modifier.padding(start = 12.dp)) {
                if (member.devices.isEmpty()) {
                    Text("NO DEVICES IN THIS NETWORK", color = Color.White.copy(alpha = 0.5f),
                        fontFamily = AppFontFamily, fontSize = 10.sp, modifier = Modifier.padding(12.dp))
                }
                member.devices.forEach { device ->
                    val isPingTarget = pingSourceIp != null && VpnPing.canPing(pingSourceIp, device.ip)
                    DeviceItem(
                        device = device,
                        isLocalDevice = device.ip == pingSourceIp,
                        pingResult = pingResults[device.ip],
                        showPing = isPingTarget,
                        pingEnabled = canPing,
                        onPing = { onPing(device) },
                        onRename = onRenameDevice?.takeIf { device.id != null }?.let { rename ->
                            { rename(device) }
                        }
                    )
                }
            }
        }
    }
}
