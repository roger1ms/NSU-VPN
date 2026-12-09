package com.example.nsu_vpn.ui.networks

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.ui.components.Avatar
import com.example.nsu_vpn.ui.theme.AppFontFamily

private val AvatarSize = 52.dp
private val PanelPadding = 16.dp
internal val TopPanelHeight = AvatarSize + PanelPadding * 2

/**
 * Верхняя панель: аватар пользователя (клик ведёт в профиль) и его имя.
 */
@Composable
fun TopPanel(
    username: String,
    avatar: Bitmap?,
    onProfile: () -> Unit//прееход в профиль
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
                .padding(PanelPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Аватар - переход в профиль.
            Avatar(
                photo = avatar,
                description = "Open profile",
                modifier = Modifier.size(AvatarSize).clickable(role = Role.Button, onClick = onProfile)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = username,
                    style = TextStyle(
                        fontFamily = AppFontFamily,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                )
            }
        }
    }
}
