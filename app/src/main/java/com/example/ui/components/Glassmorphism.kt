package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassMedium

/**
 * Modifier for Glassmorphism effect.
 * Note: Real backdrop blur is limited on Android without complex render effects or libraries.
 * We simulate it with semi-transparent backgrounds and borders over our blurred background image.
 */
fun Modifier.glassmorphism(
    shape: Shape = RoundedCornerShape(12.dp),
    backgroundColor: Color = GlassMedium,
    borderColor: Color = GlassBorder,
    borderWidth: Dp = 1.dp
): Modifier = this
    .clip(shape)
    .background(backgroundColor)
    .border(width = borderWidth, color = borderColor, shape = shape)

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    backgroundColor: Color = GlassMedium,
    borderColor: Color = GlassBorder,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier.glassmorphism(
            shape = shape,
            backgroundColor = backgroundColor,
            borderColor = borderColor
        )
    ) {
        content()
    }
}
