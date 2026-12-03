package com.xiyunmn.qdhelper.settings.ui.compose.component

import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.ceil

/** A stable document frame with optional header, soft-wrap-aligned line gutter, and caret-aware scrolling. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ConsoleDocumentField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    showLineNumbers: Boolean = false,
    applyInnerImePadding: Boolean = true,
    scrollState: ScrollState = rememberScrollState(),
    syntax: VisualTransformation = VisualTransformation.None,
    onTextLayoutChanged: ((TextLayoutResult) -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val infoColor = semanticColor(SemanticTone.Info)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    var viewportHeight by remember { mutableIntStateOf(0) }
    var textLayout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    var lastLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val imeTargetBottom = WindowInsets.imeAnimationTarget.getBottom(density)
    val margin = with(density) { 24.dp.roundToPx() }
    val text = state.text.toString()
    val selection = state.selection
    val styled = remember(text, syntax) { syntax.filter(AnnotatedString(text)).text }
    val output = remember(styled) {
        OutputTransformation {
            // YAML highlighting only adds spans: text and selection offsets never change.
            if (asCharSequence().toString() == styled.text) {
                styled.spanStyles.forEach { addStyle(it.item, it.start, it.end) }
            }
        }
    }
    val logicalLineStarts = remember(text, showLineNumbers) {
        if (!showLineNumbers) IntArray(0) else computeLogicalLineStarts(text)
    }

    LaunchedEffect(focused, imeBottom, imeTargetBottom, viewportHeight, selection, text) {
        if (focused && imeBottom > 0 && imeTargetBottom > 0 && viewportHeight > 0) {
            delay(100)
            withFrameNanos { }
            val layout = textLayout?.invoke() ?: return@LaunchedEffect
            val caret = layout.getCursorRect(state.selection.end.coerceIn(0, layout.layoutInput.text.length))
            val target = documentCaretScrollTarget(caret.top, caret.bottom, viewportHeight, scrollState.value, scrollState.maxValue, margin)
            if (target != scrollState.value) scrollState.animateScrollTo(target, tween(180))
        }
    }

    val shape = RoundedCornerShape(16.dp)
    val container = if (enabled) colors.surfaceContainerLowest else colors.surfaceContainerHigh.copy(alpha = .25f)
    val gutterBg = colors.surfaceContainer.copy(alpha = .55f)
    val gutterDivider = colors.outlineVariant.copy(alpha = .4f)
    val gutterTextColor = colors.onSurfaceVariant.copy(alpha = .72f)
    val gutterMeasurer = rememberTextMeasurer()
    val gutterStyle = remember(gutterTextColor) {
        TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = gutterTextColor)
    }
    val codeStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.5.sp,
        lineHeight = 20.sp,
        color = colors.onSurface,
    )
    val borderThickness = if (focused || isError) 1.4.dp else 1.dp

    Column(
        modifier
            .clip(shape)
            .background(container)
            .border(borderThickness, consoleInputBorder(focused, enabled, isError), shape),
    ) {
        if (header != null) {
            header()
            HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant.copy(alpha = .4f))
        }
        val innerPaddingModifier = if (applyInnerImePadding) {
            Modifier.fillMaxSize().recalculateWindowInsets().imePadding()
        } else {
            Modifier.fillMaxSize()
        }
        Row(innerPaddingModifier) {
            if (showLineNumbers) {
                val rightPadPx = with(density) { 7.dp.toPx() }
                val bottomPad = if (applyInnerImePadding && imeBottom > 0) 0.dp else 12.dp
                Box(
                    Modifier
                        .width(36.dp)
                        .fillMaxHeight()
                        .background(gutterBg),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawLine(
                            color = gutterDivider,
                            start = Offset(size.width - .5.dp.toPx(), 0f),
                            end = Offset(size.width - .5.dp.toPx(), size.height),
                            strokeWidth = .5.dp.toPx(),
                        )
                    }
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .padding(top = 12.dp, bottom = bottomPad)
                            .clipToBounds(),
                    ) {
                        val layout = lastLayout ?: return@Canvas
                        val maxOffset = layout.layoutInput.text.length
                        val scrollY = scrollState.value.toFloat()
                        val minVisibleY = scrollY - 40f
                        val maxVisibleY = scrollY + size.height + 40f
                        for (lineIdx in logicalLineStarts.indices) {
                            val charOffset = logicalLineStarts[lineIdx].coerceIn(0, maxOffset)
                            val visualLine = layout.getLineForOffset(charOffset)
                            val lineTop = layout.getLineTop(visualLine)
                            if (lineTop < minVisibleY) continue
                            if (lineTop > maxVisibleY) break
                            val label = (lineIdx + 1).toString()
                            val measured = gutterMeasurer.measure(label, gutterStyle)
                            val x = (size.width - rightPadPx - measured.size.width).coerceAtLeast(2f)
                            val y = lineTop - scrollY + ((layout.getLineBottom(visualLine) - layout.getLineTop(visualLine)) - measured.size.height) / 2f
                            drawText(measured, topLeft = Offset(x, y))
                        }
                    }
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        start = if (showLineNumbers) 12.dp else 16.dp,
                        top = 12.dp,
                        end = 14.dp,
                        bottom = if (applyInnerImePadding && imeBottom > 0) 0.dp else 12.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (header == null && !showLineNumbers) {
                    Text("YAML", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                BasicTextField(
                    state = state,
                    modifier = Modifier.fillMaxWidth().weight(1f).onSizeChanged { viewportHeight = it.height },
                    enabled = enabled,
                    textStyle = codeStyle,
                    interactionSource = interactions,
                    cursorBrush = SolidColor(infoColor),
                    outputTransformation = output,
                    scrollState = scrollState,
                    onTextLayout = { getResult ->
                        textLayout = getResult
                        getResult()?.let { result ->
                            lastLayout = result
                            onTextLayoutChanged?.invoke(result)
                        }
                    },
                )
            }
        }
    }
}

private fun computeLogicalLineStarts(text: String): IntArray {
    if (text.isEmpty()) return intArrayOf(0)
    var count = 1
    for (i in 0 until text.length) {
        if (text[i] == '\n') count++
    }
    val starts = IntArray(count)
    starts[0] = 0
    var cursor = 1
    for (i in 0 until text.length) {
        if (text[i] == '\n' && cursor < count) {
            starts[cursor++] = i + 1
        }
    }
    return starts
}

/** Smallest scroll adjustment that leaves breathing room around the caret. */
internal fun documentCaretScrollTarget(top: Float, bottom: Float, viewport: Int, current: Int, maximum: Int, requestedMargin: Int): Int {
    if (viewport <= 0) return current
    val margin = requestedMargin.coerceIn(0, viewport / 4)
    val target = when {
        top < current + margin -> top - margin
        bottom > current + viewport - margin -> bottom - viewport + margin
        else -> current.toFloat()
    }
    return ceil(target.toDouble()).toInt().coerceIn(0, maximum.coerceAtLeast(0))
}
