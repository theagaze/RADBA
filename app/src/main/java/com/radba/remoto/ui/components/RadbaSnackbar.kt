package com.radba.remoto.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.radba.remoto.data.ToastKind
import com.radba.remoto.data.ToastMessage
import com.radba.remoto.ui.theme.LocalRadbaExtra
import kotlinx.coroutines.flow.Flow

private data class RadbaSnackbarVisuals(
    override val message: String,
    val toastKind: ToastKind,
    override val duration: SnackbarDuration,
    override val actionLabel: String? = null,
    override val withDismissAction: Boolean = false,
) : SnackbarVisuals

@Composable
fun RadbaSnackbarHost(toasts: Flow<ToastMessage>, modifier: Modifier = Modifier) {
    val hostState = remember { SnackbarHostState() }
    LaunchedEffect(toasts) {
        toasts.collect { message ->
            hostState.showSnackbar(
                RadbaSnackbarVisuals(
                    message = message.text,
                    toastKind = message.kind,
                    duration = if (message.kind == ToastKind.ERROR) {
                        SnackbarDuration.Long
                    } else {
                        SnackbarDuration.Short
                    },
                ),
            )
        }
    }
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val extra = LocalRadbaExtra.current
        val colors = MaterialTheme.colorScheme
        val kind = (data.visuals as? RadbaSnackbarVisuals)?.toastKind ?: ToastKind.INFO
        val containerColor = when (kind) {
            ToastKind.OK -> extra.successContainer
            ToastKind.ERROR -> colors.errorContainer
            ToastKind.INFO -> colors.inverseSurface
        }
        val contentColor = when (kind) {
            ToastKind.OK -> extra.onSuccessContainer
            ToastKind.ERROR -> colors.onErrorContainer
            ToastKind.INFO -> colors.inverseOnSurface
        }
        val icon = when (kind) {
            ToastKind.OK -> Icons.Filled.CheckCircle
            ToastKind.ERROR -> Icons.Filled.Warning
            ToastKind.INFO -> Icons.Filled.Info
        }
        Surface(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            shape = RoundedCornerShape(999.dp),
            color = containerColor.copy(alpha = 0.94f),
            contentColor = contentColor,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, contentColor.copy(alpha = 0.14f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                FitText(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}
