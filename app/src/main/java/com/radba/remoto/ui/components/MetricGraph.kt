package com.radba.remoto.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

private const val GRAPH_SAMPLES = 40

/**
 * Gráfico de métrica: barra vertical arredondada à esquerda, grade em 25/50/75
 * e linha de histórico com preenchimento translúcido.
 */
@Composable
fun MetricGraph(value: Float?, history: List<Float>, accent: Color, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier = modifier.fillMaxWidth().height(96.dp)) {
        val w = size.width
        val h = size.height
        if (w > 0f && h > 0f) {
            val topPad = 4.dp.toPx()
            val bottomPad = 4.dp.toPx()
            val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)
            val yFor: (Float) -> Float = { pct -> topPad + plotH * (1f - pct.coerceIn(0f, 100f) / 100f) }

            val barWidth = 10.dp.toPx().coerceAtMost(w * 0.12f).coerceAtLeast(4f)
            val gap = 8.dp.toPx()
            val graphLeft = (barWidth + gap).coerceAtMost(w * 0.35f)
            val graphWidth = (w - graphLeft).coerceAtLeast(0f)

            for (tick in listOf(25f, 50f, 75f)) {
                val y = yFor(tick)
                drawLine(
                    color = gridColor,
                    start = Offset(graphLeft, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            drawLine(
                color = gridColor,
                start = Offset(0f, h - bottomPad),
                end = Offset(w, h - bottomPad),
                strokeWidth = 1.dp.toPx(),
            )

            val radiusValue = (barWidth / 2f).coerceAtMost(6.dp.toPx())
            val radius = CornerRadius(radiusValue, radiusValue)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, topPad),
                size = Size(barWidth, plotH),
                cornerRadius = radius,
            )
            val barH = plotH * (value ?: 0f).coerceIn(0f, 100f) / 100f
            if (barH > 0f) {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, topPad + plotH - barH),
                    size = Size(barWidth, barH),
                    cornerRadius = radius,
                )
            }

            val samples = history.takeLast(GRAPH_SAMPLES).map { it.coerceIn(0f, 100f) }
            if (samples.size >= 2 && graphWidth > 0f) {
                val step = graphWidth / (GRAPH_SAMPLES - 1)
                val startX = w - step * (samples.size - 1)
                val points = samples.mapIndexed { index, pct ->
                    Offset(startX + index * step, yFor(pct))
                }
                val area = Path().apply {
                    moveTo(points.first().x, topPad + plotH)
                    points.forEach { lineTo(it.x, it.y) }
                    lineTo(points.last().x, topPad + plotH)
                    close()
                }
                drawPath(path = area, color = accent.copy(alpha = 0.12f))
                val line = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(
                    path = line,
                    color = accent,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}
