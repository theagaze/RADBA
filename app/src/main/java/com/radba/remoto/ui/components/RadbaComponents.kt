package com.radba.remoto.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.radba.remoto.ui.theme.LocalRadbaExtra

enum class RadbaButtonStyle { Filled, Tonal, Outlined, Danger }

@Composable
fun RadbaCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    corner: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    outlined: Boolean = false,
    glass: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val animatedCorner by animateDpAsState(
        targetValue = if (pressed && onClick != null) (corner - 5.dp).coerceAtLeast(14.dp) else corner,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "cardCorner",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.982f else 1f,
        animationSpec = RadbaMotion.SnappySpring,
        label = "cardScale",
    )
    val shape = RoundedCornerShape(animatedCorner)
    val shadowColor = if (dark) Color.Black.copy(alpha = 0.45f) else scheme.primary.copy(alpha = 0.08f)

    val cardModifier = modifier
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .then(
            if (glass) {
                Modifier.liquidGlass(
                    shape = shape,
                    elevation = if (outlined) 6.dp else 12.dp,
                    tint = if (containerColor == Color.Transparent) null else containerColor,
                )
            } else {
                val rim = if (dark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.75f)
                val borderBrush = if (outlined) {
                    Brush.linearGradient(
                        listOf(
                            scheme.outlineVariant.copy(alpha = 0.7f),
                            scheme.outlineVariant.copy(alpha = 0.35f),
                        ),
                    )
                } else {
                    Brush.linearGradient(
                        listOf(rim, scheme.outlineVariant.copy(alpha = 0.18f)),
                        start = Offset.Zero,
                        end = Offset(300f, 300f),
                    )
                }
                Modifier
                    .shadow(
                        elevation = if (outlined) 2.dp else 8.dp,
                        shape = shape,
                        ambientColor = shadowColor,
                        spotColor = shadowColor,
                    )
                    .clip(shape)
                    .background(containerColor, shape)
                    .border(1.dp, borderBrush, shape)
            },
        )
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = interaction,
                    indication = androidx.compose.material3.ripple(),
                    onClick = onClick,
                )
            } else {
                Modifier
            },
        )

    Box(modifier = cardModifier) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun RadbaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: RadbaButtonStyle = RadbaButtonStyle.Filled,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = RadbaMotion.BouncySpring,
        label = "btnScale",
    )
    val corner by animateDpAsState(
        targetValue = if (pressed) 14.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "btnCorner",
    )
    val shape = RoundedCornerShape(corner)
    val buttonModifier = modifier
        .heightIn(min = 48.dp)
        .graphicsLayer { scaleX = scale; scaleY = scale }
    val elevation = ButtonDefaults.buttonElevation(
        defaultElevation = 2.dp,
        pressedElevation = 6.dp,
        focusedElevation = 3.dp,
    )
    val wrappedClick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
    when (style) {
        RadbaButtonStyle.Filled -> Button(
            onClick = wrappedClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            elevation = elevation,
            interactionSource = interaction,
        ) {
            FitText(text = text, style = MaterialTheme.typography.labelLarge)
        }
        RadbaButtonStyle.Tonal -> FilledTonalButton(
            onClick = wrappedClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            elevation = elevation,
            interactionSource = interaction,
        ) {
            FitText(text = text, style = MaterialTheme.typography.labelLarge)
        }
        RadbaButtonStyle.Outlined -> OutlinedButton(
            onClick = wrappedClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
            interactionSource = interaction,
        ) {
            FitText(text = text, style = MaterialTheme.typography.labelLarge)
        }
        RadbaButtonStyle.Danger -> Button(
            onClick = wrappedClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            elevation = elevation,
            interactionSource = interaction,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) {
            FitText(text = text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

enum class StatusKind { Connected, Connecting, Disconnected, Ok, Warning, Error, Neutral }

@Composable
fun StatusChip(text: String, kind: StatusKind, modifier: Modifier = Modifier) {
    val extra = LocalRadbaExtra.current
    val colors = MaterialTheme.colorScheme
    val icon = when (kind) {
        StatusKind.Connected, StatusKind.Ok -> Icons.Filled.CheckCircle
        StatusKind.Connecting -> Icons.Filled.Refresh
        StatusKind.Disconnected, StatusKind.Warning, StatusKind.Error -> Icons.Filled.Warning
        StatusKind.Neutral -> Icons.Filled.Info
    }
    val containerColor = when (kind) {
        StatusKind.Connected, StatusKind.Ok -> extra.successContainer
        StatusKind.Connecting -> colors.secondaryContainer
        StatusKind.Disconnected, StatusKind.Error -> colors.errorContainer
        StatusKind.Warning -> extra.warningContainer
        StatusKind.Neutral -> colors.surfaceContainerHighest
    }
    val contentColor = when (kind) {
        StatusKind.Connected, StatusKind.Ok -> extra.onSuccessContainer
        StatusKind.Connecting -> colors.onSecondaryContainer
        StatusKind.Disconnected, StatusKind.Error -> colors.onErrorContainer
        StatusKind.Warning -> extra.onWarningContainer
        StatusKind.Neutral -> colors.onSurfaceVariant
    }

    val pulse = if (kind == StatusKind.Connecting || kind == StatusKind.Connected) {
        val inf = rememberInfiniteTransition(label = "chipPulse")
        val alpha by inf.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (kind == StatusKind.Connecting) 650 else 1600),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dotAlpha",
        )
        alpha
    } else {
        1f
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor.copy(alpha = 0.92f),
        contentColor = contentColor,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.14f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (kind == StatusKind.Connected || kind == StatusKind.Connecting) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(contentColor.copy(alpha = pulse)),
                )
            } else {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.width(7.dp))
            FitText(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp).padding(bottom = 4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(84.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(text = title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        message?.let {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(18.dp))
            RadbaButton(text = actionLabel, onClick = onAction)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadbaSheet(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 8.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            subtitle?.let {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
