package com.example.nsu_vpn.ui.profile

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.ui.components.Avatar
import com.example.nsu_vpn.ui.components.DestructiveButtonTint
import com.example.nsu_vpn.ui.components.GlassButton
import com.example.nsu_vpn.ui.components.SpaceBackground
import com.example.nsu_vpn.ui.components.TwinklingStars
import com.example.nsu_vpn.ui.components.glassButton
import com.example.nsu_vpn.ui.theme.AppFontFamily

@Composable
fun ProfileScreen(
    username: String,
    avatar: Bitmap?,
    savingAvatar: Boolean,
    onAvatarSelected: (Uri) -> Unit,
    onBack: () -> Unit,
    onLogout: () -> Unit
) {
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(onAvatarSelected)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SpaceBackground()
        TwinklingStars()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Кнопка назад
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .glassButton(onClick = onBack, shape = CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Большой аватар по центру
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Avatar(
                    photo = avatar,
                    description = "User avatar",
                    modifier = Modifier.size(110.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Имя пользователя
            Text(
                text = username,
                style = TextStyle(
                    fontFamily = AppFontFamily,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White
                ),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Spacer(modifier = Modifier.height(12.dp))

            GlassButton(
                onClick = { pickAvatar.launch("image/png") },
                modifier = Modifier.align(Alignment.CenterHorizontally),
                enabled = !savingAvatar
            ) {
                Text(
                    text = if (avatar == null) "Choose PNG photo" else "Change photo",
                    color = Color.White.copy(alpha = if (savingAvatar) 0.45f else 1f),
                    fontFamily = AppFontFamily
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Кнопка выхода
            GlassButton(
                onClick = onLogout,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                tint = DestructiveButtonTint
            ) {
                Text(
                    text = "LOG OUT",
                    style = TextStyle(
                        fontFamily = AppFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
