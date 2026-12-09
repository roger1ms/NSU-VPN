package com.example.nsu_vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private val ButtonShape = RoundedCornerShape(percent = 50)
val PrimaryButtonTint = Color(0xFF82B7FF)
val DestructiveButtonTint = Color(0xFFF87171)

fun Modifier.glassButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = Color.White,
    shape: Shape = ButtonShape
): Modifier = clip(shape)
    .background(tint.copy(alpha = if (enabled) 0.13f else 0.06f))
    .border(1.dp, tint.copy(alpha = if (enabled) 0.32f else 0.14f), shape)
    .clickable(enabled = enabled, role = Role.Button, onClick = onClick)

@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.White,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .glassButton(onClick, enabled, tint)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
