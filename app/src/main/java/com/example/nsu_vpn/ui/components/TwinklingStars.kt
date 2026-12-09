package com.example.nsu_vpn.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random

private data class TwinklingStar(
    val x: Float,
    val y: Float,
    val radius: Float,
    val phase: Float,
    val cycles: Int
)

@Composable
fun TwinklingStars() {
    val stars = remember {
        List(15) { index ->
            // Spread points across the screen and keep positions stable between frames.
            TwinklingStar(
                x = (index % 3 + Random.nextFloat() * 0.8f + 0.1f) / 3f,
                // index % 3 — колонка 0..2
// Random*0.8 + 0.1 — смещение 0.1..0.9 внутри ячейки
// / 3f — нормировка в 0..1
// x — итоговая X
                y = (index / 3 + Random.nextFloat() * 0.8f + 0.1f) / 5f,
                radius = 1.8f + Random.nextFloat() * 0.9f,
                phase = Random.nextFloat() * (2 * PI).toFloat(),
                cycles = Random.nextInt(3, 6)
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "backgroundStars")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "twinkle"
    )
    Canvas(Modifier.fillMaxSize()) {
        stars.forEach { star ->
            val wave = (0.5f - 0.5f * cos(progress * star.cycles + star.phase))//Тот же приём, что с sin в звёздах, только чере \cosи со знаком минус — чтобы wave начинался с 0 (тёмная звезда) и нарастал
            val alpha = wave * wave * 0.95f
            val point = Offset(star.x * size.width, star.y * size.height)//x, y хранятся в 0..1(нормализованные). Умножаем на размер холста → получаем пиксели
            val glowRadius = (star.radius * (4f + wave * 3f)).dp.toPx()//коэффициент 4..7. Умножаем на базовый радиус → свечение в 4..7 раз больше ядра. Чем ярче звезда (wave), тем больше ореол
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE8B5).copy(alpha = alpha * 0.85f),
                        Color(0xFFFFD18A).copy(alpha = alpha * 0.25f),
                        Color.Transparent
                    ),
                    center = point,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = point
            )
            drawCircle(
                color = Color(0xFFFFF1D2).copy(alpha = alpha),
                radius = (star.radius * (0.6f + wave * 0.4f)).dp.toPx(),//Ядро пульсирует от 60% до 100% базового радиуса в такт яркости.
                center = point
            )
        }
    }
}
