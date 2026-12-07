package com.radba.remoto.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.radba.remoto.R
import kotlinx.coroutines.delay

/** Fundo fixo da splash: sempre escuro, independente do tema. */
private val SplashBg = Color(0xFF0B1220)

/**
 * Splash de abertura: logo em escala/alfa, nome em fade+deslize e barra de
 * progresso; após 1300 ms chama [onFinished]. Com reduced motion
 * (escala de duração do sistema zerada) começa já no estado final visível e
 * termina sem atraso, sem animar a partir de valores ocultos.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var show by remember { mutableStateOf(reduceMotion) }

    LaunchedEffect(Unit) {
        show = true
        delay(if (reduceMotion) 0L else 1300L)
        onFinished()
    }

    val logoScale by animateFloatAsState(
        if (show) 1f else 0.6f,
        spring(dampingRatio = 0.55f, stiffness = 220f),
    )
    val logoAlpha by animateFloatAsState(
        if (show) 1f else 0f,
        tween(350),
    )
    val nameAlpha by animateFloatAsState(
        if (show) 1f else 0f,
        tween(500, delayMillis = 180),
    )
    val progress by animateFloatAsState(
        if (show) 1f else 0f,
        tween(1050, delayMillis = 150),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SplashBg),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier
                    .graphicsLayer {
                        val s = logoScale
                        scaleX = s
                        scaleY = s
                        alpha = logoAlpha
                    }
                    .size(132.dp),
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = Color(0xFFF2F7FF),
                modifier = Modifier.graphicsLayer {
                    alpha = nameAlpha
                    translationY = (1f - nameAlpha) * 28.dp.toPx()
                },
            )
            Spacer(Modifier.height(28.dp))
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.15f)),
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = progress
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .fillMaxSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF5EA9FF)),
                )
            }
        }
    }
}
