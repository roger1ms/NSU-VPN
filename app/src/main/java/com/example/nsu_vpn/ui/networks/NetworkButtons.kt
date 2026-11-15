package com.example.nsu_vpn.ui.networks

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.ui.theme.Orbitron

/**
 * Кнопка под кнопкой включения: «CONNECT»
 * и «CREATE NETWORK».
 *
 * @param primary true - синяя, false - темная
 */
@Composable
fun PillButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val frameResource = remember {
        context.resources.getIdentifier("star_vpn_button", "drawable", context.packageName)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth(0.82f)
            .height(62.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Color(0xFF062C36).copy(alpha = 0.72f)
            )
            .border(
                width = 2.dp,
                color = Color(0xFFFFD99A).copy(alpha = if (primary) 0.95f else 0.78f),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (frameResource != 0) {
            androidx.compose.foundation.Image(
                painter = painterResource(frameResource),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text("✦", color = Color(0xFFFFD99A), fontSize = 17.sp)
            Spacer(modifier = Modifier.width(13.dp))
            Text(
                text = text.lowercase(),
                style = TextStyle(
                    fontFamily = Orbitron,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFFFFF1D2),
                    letterSpacing = 0.5.sp
                )
            )
            Spacer(modifier = Modifier.width(13.dp))
            Text("✦", color = Color(0xFFFFD99A), fontSize = 17.sp)
        }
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
