package com.radba.remoto.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val LocalUiBlur = compositionLocalOf { true }

object RadbaMotion {
    val SnappySpring = spring<Float>(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium)
    val FluidSpring = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
    val BouncySpring = spring<Float>(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow)
}

@Composable
fun rememberPressInteraction(): MutableInteractionSource = remember { MutableInteractionSource() }

fun Modifier.pressPop(pressed: Boolean, pressedScale: Float = 0.96f): Modifier = composed {
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = RadbaMotion.BouncySpring,
        label = "pressScale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun morphCorner(pressed: Boolean, idle: Dp = 20.dp, pressedCorner: Dp = 14.dp): Dp {
    val corner by animateDpAsState(
        targetValue = if (pressed) pressedCorner else idle,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "morphCorner",
    )
    return corner
}

/**
 * Liquid Glass surface: soft ambient shadow, translucent frosted gradient, and
 * a subtle specular rim highlight that gives depth without obscuring content.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    elevation: Dp = 10.dp,
    tint: Color? = null,
    alpha: Float = 0.74f,
    borderWidth: Dp = 1.dp,
): Modifier = composed {
    val dark = isSystemInDarkTheme()
    val blurEnabled = LocalUiBlur.current
    val scheme = MaterialTheme.colorScheme
    val baseColor = tint ?: if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest

    val effectiveAlpha = if (blurEnabled) alpha else 0.96f
    val topColor = if (dark) {
        baseColor.copy(alpha = (effectiveAlpha + 0.08f).coerceAtMost(0.98f))
    } else {
        Color.White.copy(alpha = (effectiveAlpha + 0.14f).coerceAtMost(0.98f))
    }
    val bottomColor = baseColor.copy(alpha = effectiveAlpha)

    val rimStart = if (dark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.85f)
    val rimMid = scheme.outlineVariant.copy(alpha = if (dark) 0.25f else 0.35f)
    val rimEnd = if (dark) Color.White.copy(alpha = 0.06f) else scheme.outlineVariant.copy(alpha = 0.18f)

    val shadowColor = if (dark) Color.Black.copy(alpha = 0.55f) else scheme.primary.copy(alpha = 0.12f)

    this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = shadowColor,
            spotColor = shadowColor,
        )
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(colors = listOf(topColor, bottomColor)),
            shape = shape,
        )
        .border(
            width = borderWidth,
            brush = Brush.linearGradient(
                colors = listOf(rimStart, rimMid, rimEnd),
                start = Offset.Zero,
                end = Offset(400f, 400f),
            ),
            shape = shape,
        )
}
