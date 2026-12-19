package com.radba.remoto.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * Single-line text that always stays whole: it shrinks the font until the text
 * fits the available width and, if it still does not fit at [minFontSize], it
 * scrolls (marquee) instead of being clipped or ellipsized.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    minFontSize: TextUnit = 9.sp,
    marquee: Boolean = true,
) {
    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = constraints.maxWidth
        val measurer = rememberTextMeasurer()
        val base = style.merge(
            TextStyle(
                color = color,
                fontWeight = fontWeight,
            ),
        ).let { if (textAlign != null) it.copy(textAlign = textAlign) else it }
        val fitted = remember(text, base, maxWidthPx, minFontSize, marquee) {
            fitSingleLine(
                text = text,
                base = base,
                maxWidthPx = maxWidthPx,
                minFontSize = minFontSize,
                measure = { candidate ->
                    measurer.measure(
                        text = AnnotatedString(text),
                        style = candidate,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        constraints = Constraints(maxWidth = maxWidthPx),
                    ).hasVisualOverflow
                },
            )
        }
        Text(
            text = text,
            style = fitted.style,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = textAlign,
            modifier = if (fitted.overflowed && marquee) {
                Modifier.basicMarquee()
            } else {
                Modifier
            },
        )
    }
}

private data class FittedText(val style: TextStyle, val overflowed: Boolean)

private inline fun fitSingleLine(
    text: String,
    base: TextStyle,
    maxWidthPx: Int,
    minFontSize: TextUnit,
    measure: (TextStyle) -> Boolean,
): FittedText {
    if (text.isBlank() || maxWidthPx <= 0 || maxWidthPx == Constraints.Infinity) {
        return FittedText(base, overflowed = false)
    }
    var size = base.fontSize
    val minSize = if (minFontSize.isSpecified) minFontSize else 9.sp
    if (!size.isSpecified) size = 14.sp
    while (true) {
        val candidate = base.copy(
            fontSize = size,
            lineHeight = if (size.value > 0f) (size.value * 1.25f).sp else base.lineHeight,
        )
        if (!measure(candidate)) return FittedText(candidate, overflowed = false)
        if (size.value <= minSize.value) return FittedText(candidate, overflowed = true)
        size = (size.value - 0.5f).sp
    }
}
