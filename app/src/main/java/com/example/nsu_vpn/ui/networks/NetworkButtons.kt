package com.example.nsu_vpn.ui.networks

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nsu_vpn.R
import com.example.nsu_vpn.ui.theme.Orbitron
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val resources = LocalContext.current.resources
    val statusImages = remember(resources) { mutableStateMapOf<Int, ImageBitmap>() }
    LaunchedEffect(resources) {
        for (resource in listOf(R.drawable.disconnect, R.drawable.connecting, R.drawable.connected)) {
            val image = withContext(Dispatchers.Default) {
                loadTrimmedImage(resources, resource)
            }
            if (image != null) statusImages[resource] = image
        }
    }

    if (isConnecting) {
        val transition = rememberInfiniteTransition(label = "connectingPlanet")
        val pulse by transition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(1000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "connectingPulse"
        )
        Box(
            modifier = Modifier.size(152.dp),
            contentAlignment = Alignment.Center
        ) {
            VpnStatusImage(
                bitmap = statusImages[R.drawable.connecting],
                description = "Connecting",
                modifier = Modifier.size(148.dp).scale(pulse),
                connecting = true
            )
        }
        return
    }

    val resource = if (isConnected) R.drawable.connected
        else R.drawable.disconnect
    var planetScale = 1f
    var orbitAngle = 0f
    if (isConnected) {
        val transition = rememberInfiniteTransition(label = "connectedPlanet")
        val pulse by transition.animateFloat(
            initialValue = 0.97f,
            targetValue = 1.03f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "planetPulse"
        )
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "satelliteOrbit"
        )
        planetScale = pulse
        orbitAngle = angle
    }
    Box(Modifier.size(152.dp), contentAlignment = Alignment.Center) {
        VpnStatusImage(
            bitmap = statusImages[resource],
            description = when {
                isConnected -> "Disconnect VPN"
                isLocked -> "Select a network"
                else -> "Connect VPN"
            },
            modifier = Modifier.size(148.dp)
                .scale(planetScale)
                .clickable(onClick = onClick)
        )
        if (isConnected) {
            Canvas(Modifier.matchParentSize()) {
                val radius = size.minDimension * 0.47f
                val point = Offset(
                    x = center.x + cos(orbitAngle) * radius,
                    y = center.y + sin(orbitAngle) * radius
                )
                val glowRadius = 10.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFF1D2).copy(alpha = 0.95f),
                            Color(0xFFFFB44C).copy(alpha = 0.5f),
                            Color.Transparent
                        ),
                        center = point,
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = point
                )
                drawCircle(Color(0xFFFFF8E8), radius = 2.5.dp.toPx(), center = point)
            }
        }
        if (isLocked && !isConnected) {
            Text("🔒", fontSize = 26.sp)
        }
    }
}

@Composable
private fun VpnStatusImage(
    bitmap: ImageBitmap?,
    description: String,
    modifier: Modifier,
    connecting: Boolean = false
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap,
                contentDescription = description,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            connecting -> CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = Color.White,
                strokeWidth = 2.dp
            )
            else -> Icon(
                imageVector = Icons.Filled.PowerSettingsNew,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

/** Share a cropped background across the buttons or cards on this screen. */
@Composable
internal fun rememberTrimmedImage(resource: Int): ImageBitmap? {
    val resources = LocalContext.current.resources
    val image = remember(resources, resource) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(resources, resource) {
        image.value = withContext(Dispatchers.Default) { loadTrimmedImage(resources, resource) }
    }
    return image.value
}

/** Crop transparent margins before Compose scales the artwork. */
private fun loadTrimmedImage(resources: Resources, resource: Int): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inScaled = false }
    val bitmap = BitmapFactory.decodeResource(resources, resource, options) ?: return null
    val pixels = IntArray(bitmap.width)
    var left = bitmap.width
    var top = bitmap.height
    var right = -1
    var bottom = -1
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(pixels, 0, bitmap.width, 0, y, bitmap.width, 1)
        for (x in pixels.indices) {
            if ((pixels[x] ushr 24) > 20) {
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x)
                bottom = maxOf(bottom, y)
            }
        }
    }
    if (right < left) return bitmap.asImageBitmap()
    return Bitmap.createBitmap(bitmap, left, top, right - left + 1, bottom - top + 1)
        .asImageBitmap()
}
