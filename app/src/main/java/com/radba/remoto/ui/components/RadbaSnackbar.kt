package com.radba.remoto.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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

/** Overlay global de avisos vindos do ViewModel, com cores conforme o tipo de mensagem. */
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
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(16.dp),
            containerColor = containerColor,
            contentColor = contentColor,
        )
    }
}
