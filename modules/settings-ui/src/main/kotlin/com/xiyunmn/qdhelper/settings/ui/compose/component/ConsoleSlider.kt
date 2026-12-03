package com.xiyunmn.qdhelper.settings.ui.compose.component

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class ConsoleSliderTickMode {
    /** Full ticks when discrete intervals fit cleanly; otherwise major anchor ticks if provided, else clean track. */
    Auto,
    Full,
    Major,
    None,
}

/**
 * Shared Material 3 Expressive slider that decouples visual tick rendering from discrete step precision.
 * Keeps native drag, click, quantization, accessibility, disabled styling, and endpoints unchanged.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConsoleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
    tickMode: ConsoleSliderTickMode = ConsoleSliderTickMode.Auto,
    majorTickValues: List<Float> = emptyList(),
) {
    val safeSteps = steps.coerceAtLeast(0)
    val intervals = safeSteps + 1
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val majorFractions = majorTickValues
        .map { ((it - valueRange.start) / span) }
        .filter { it > 0.001f && it < 0.999f }

    BoxWithConstraints(modifier) {
        val usableWidth = (maxWidth - 16.dp).coerceAtLeast(1.dp)
        val intervalSpacing = usableWidth / intervals.coerceAtLeast(1)
        val resolvedMode = when (tickMode) {
            ConsoleSliderTickMode.Auto -> when {
                safeSteps == 0 -> ConsoleSliderTickMode.None
                intervals <= 16 && intervalSpacing >= 16.dp -> ConsoleSliderTickMode.Full
                majorFractions.isNotEmpty() -> ConsoleSliderTickMode.Major
                else -> ConsoleSliderTickMode.None
            }
            else -> tickMode
        }

        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            valueRange = valueRange,
            steps = safeSteps,
            onValueChangeFinished = onValueChangeFinished,
            colors = colors,
            track = { sliderState ->
                when (resolvedMode) {
                    ConsoleSliderTickMode.Full -> SliderDefaults.Track(
                        sliderState = sliderState,
                        enabled = enabled,
                        colors = colors,
                    )
                    ConsoleSliderTickMode.None -> SliderDefaults.Track(
                        sliderState = sliderState,
                        enabled = enabled,
                        colors = colors,
                        drawTick = { _, _ -> },
                    )
                    ConsoleSliderTickMode.Major -> SliderDefaults.Track(
                        sliderState = sliderState,
                        enabled = enabled,
                        colors = colors,
                        drawTick = { offset, tickColor ->
                            val inset = size.height / 2f
                            val trackLen = (size.width - inset * 2f).coerceAtLeast(1f)
                            val tolerance = (trackLen / intervals.coerceAtLeast(1)) * 0.48f
                            val isAnchor = majorFractions.any { fraction ->
                                val targetX = inset + trackLen * fraction
                                abs(offset.x - targetX) <= tolerance
                            }
                            if (isAnchor) {
                                val halfHeight = (size.height * 0.28f).coerceIn(3.5.dp.toPx(), 5.dp.toPx())
                                drawLine(
                                    color = tickColor,
                                    start = Offset(offset.x, offset.y - halfHeight),
                                    end = Offset(offset.x, offset.y + halfHeight),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }
                        },
                    )
                    ConsoleSliderTickMode.Auto -> SliderDefaults.Track(
                        sliderState = sliderState,
                        enabled = enabled,
                        colors = colors,
                    )
                }
            },
        )
    }
}

/**
 * Inserts zero-width break opportunities after `_`, `.`, `/`, and `-` strictly for visual wrapping.
 * Never feed this output into clipboard copy, report export, or search indices.
 */
internal fun formatTechnicalBreakable(raw: String): String {
    if (raw.length < 10) return raw
    val out = StringBuilder(raw.length + 12)
    for (i in raw.indices) {
        val ch = raw[i]
        out.append(ch)
        if ((ch == '_' || ch == '.' || ch == '/' || ch == '-') && i < raw.lastIndex) {
            val next = raw[i + 1]
            if (next != '_' && next != '.' && next != '/' && next != '-' && !next.isWhitespace()) {
                out.append('\u200B')
            }
        }
    }
    return out.toString()
}

internal fun sliderMajorAnchorForRow(rowId: String, minValue: Double, maxValue: Double, defaultValue: Double): List<Float> {
    if (rowId == "glass-bars.surface-opacity" || rowId.endsWith(".bottom-gap")) return emptyList()
    val span = maxValue - minValue
    if (span <= 0.0) return emptyList()
    val fraction = (defaultValue - minValue) / span
    return if (fraction > 0.02 && fraction < 0.98) listOf(defaultValue.toFloat()) else emptyList()
}

internal fun discreteSliderSteps(minValue: Double, maxValue: Double, step: Double): Int =
    (((maxValue - minValue) / step).roundToInt() - 1).coerceAtLeast(0)
