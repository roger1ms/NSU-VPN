package com.example.nsu_vpn.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class Star(
    val x: Float,
    val y: Float,
    val radius: Float,
    val phase: Float,
    val twinkleSpeed: Float,
    val driftX: Float,
    val driftY: Float
)

private data class Comet(
    val startX: Float, val startY: Float,
    val endX: Float, val endY: Float,
    val delay: Float, val size: Float
)

@Composable
fun SpaceBackground() {
    val context = LocalContext.current
    val backgroundResource = remember {
        context.resources.getIdentifier(
            "star_vpn_bg_default",
            "drawable",
            context.packageName
        )
    }
    val stars = remember {
        List(350) {
            // Направление — случайный угол 0..360°: равновероятны любые,
            // включая чистые вертикаль, горизонталь и диагонали.
            val angle = Random.nextFloat() * 6.2832f
            // Скорость — от «почти стоит» до заметного дрейфа.
            val speed = Random.nextFloat() * 0.013f + 0.001f

            Star(
                x = Random.nextFloat(),
                y = Random.nextFloat(),
                radius = Random.nextFloat() * 2.2f + 0.3f,
                phase = Random.nextFloat() * 6.28f,
                twinkleSpeed = Random.nextFloat() * 0.25f + 0.12f,
                driftX = cos(angle) * speed,
                driftY = sin(angle) * speed
            )
        }
    }

    val comets = remember {
        listOf(
            Comet(-0.1f, 0.15f, 1.1f, 0.45f, 0f, 1f),
            Comet(1.1f, 0.1f, -0.1f, 0.55f, 0.35f, 0.7f),
            Comet(-0.1f, 0.7f, 1.1f, 0.95f, 0.65f, 0.9f),
            Comet(1.1f, 0.8f, -0.1f, 0.6f, 0.85f, 0.6f),
        )
    }

    // Монотонно растущее время движения
    var driftTime by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastFrame = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastFrame != 0L) {
                    driftTime += (now - lastFrame) / 1_000_000_000f
                }
                lastFrame = now
            }
        }
    }

    // Периодическое время для мерцания и комет
    val infiniteTransition = rememberInfiniteTransition(label = "space")
    val loopTime by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "loop"
    )

    if (backgroundResource != 0) {
        Image(
            painter = painterResource(backgroundResource),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .alpha(if (backgroundResource == 0) 1f else 0f)
    ) {
        val w = size.width
        val h = size.height

        // Туманности
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF6A5ACD).copy(alpha = 0.25f),
                    Color(0xFF6A5ACD).copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(w * 0.85f, h * 0.15f),
                radius = w * 0.7f
            ),
            radius = w * 0.7f,
            center = Offset(w * 0.85f, h * 0.15f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE85A9C).copy(alpha = 0.18f),
                    Color(0xFFE85A9C).copy(alpha = 0.05f),
                    Color.Transparent
                ),
                center = Offset(w * 0.1f, h * 0.85f),
                radius = w * 0.6f
            ),
            radius = w * 0.6f,
            center = Offset(w * 0.1f, h * 0.85f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF3E8EDE).copy(alpha = 0.15f),
                    Color.Transparent
                ),
                center = Offset(w * 0.5f, h * 0.55f),
                radius = w * 0.5f
            ),
            radius = w * 0.5f,
            center = Offset(w * 0.5f, h * 0.55f)
        )

        // Звёзды — дрейф через driftTime, мерцание через loopTime
        stars.forEach { star ->
            var sx = star.x + star.driftX * driftTime
            var sy = star.y + star.driftY * driftTime

            sx = ((sx % 1f) + 1f) % 1f
            sy = ((sy % 1f) + 1f) % 1f

            // параметр времени - driftTime, а не loopTime, т.к. каждые 8 сек loopTime сбрасывается
            // соответственно разрыв функции каждые 8 сек
            val twinkle = 0.5f + 0.5f * sin(driftTime * 6.28f * star.twinkleSpeed + star.phase)

            drawCircle(
                color = Color.White.copy(alpha = 0.2f + 0.8f * twinkle),
                radius = star.radius,
                center = Offset(sx * w, sy * h)
            )
        }

        // Кометы — ядро + кома + два хвоста
        comets.forEach { comet ->
            val progress = (loopTime - comet.delay + 1f) % 1f
            val fade = if (progress < 0.1f) progress / 0.1f
            else if (progress > 0.9f) (1f - progress) / 0.1f
            else 1f
            if (fade <= 0.01f) return@forEach

            val x = comet.startX + (comet.endX - comet.startX) * progress
            val y = comet.startY + (comet.endY - comet.startY) * progress
            val head = Offset(x * w, y * h)

            // Единичный вектор движения и перпендикуляр к нему (в пикселях)
            val dx = (comet.endX - comet.startX) * w
            val dy = (comet.endY - comet.startY) * h
            val len = kotlin.math.sqrt(dx * dx + dy * dy)
            val ux = dx / len
            val uy = dy / len
            val px = -uy
            val py = ux

            fun back(dist: Float) = Offset(head.x - ux * dist, head.y - uy * dist)

            val dustLen = w * 0.16f * comet.size
            val dustHalf = 7f * comet.size
            val dustTip = back(dustLen)

            val dustMid = back(dustLen * 0.5f)
            val curve = 10f * comet.size + 4f
            val dustPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(head.x + px * dustHalf, head.y + py * dustHalf)
                quadraticTo(
                    dustMid.x + px * (dustHalf * 0.8f + curve),
                    dustMid.y + py * (dustHalf * 0.8f + curve),
                    dustTip.x, dustTip.y
                )
                quadraticTo(
                    dustMid.x - px * (dustHalf * 0.8f - curve),
                    dustMid.y - py * (dustHalf * 0.8f - curve),
                    head.x - px * dustHalf, head.y - py * dustHalf
                )
                close()
            }
            drawPath(
                path = dustPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFF4E0).copy(alpha = 0.55f * fade),
                        Color(0xFFFFE9C8).copy(alpha = 0.22f * fade),
                        Color.Transparent
                    ),
                    start = head,
                    end = dustTip
                )
            )

            val ionLen = w * 0.32f * comet.size
            val ionHalf = 3.6f * comet.size
            val ionTip = back(ionLen)
            val ionPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(head.x + px * ionHalf, head.y + py * ionHalf)
                lineTo(ionTip.x, ionTip.y)
                lineTo(head.x - px * ionHalf, head.y - py * ionHalf)
                close()
            }
            drawPath(
                path = ionPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFEAF8FF).copy(alpha = 0.95f * fade),
                        Color(0xFF9BD9FF).copy(alpha = 0.55f * fade),
                        Color(0xFF5FB6FF).copy(alpha = 0.22f * fade),
                        Color.Transparent
                    ),
                    start = head,
                    end = ionTip
                )
            )

            val comaR = 22f * comet.size
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFEAF8FF).copy(alpha = 0.75f * fade),
                        Color(0xFF9BD9FF).copy(alpha = 0.35f * fade),
                        Color(0xFF5FB6FF).copy(alpha = 0.10f * fade),
                        Color.Transparent
                    ),
                    center = head,
                    radius = comaR
                ),
                radius = comaR,
                center = head
            )

            drawCircle(
                color = Color.White.copy(alpha = fade),
                radius = 2.6f * comet.size + 0.8f,
                center = head
            )
        }

    }
}
