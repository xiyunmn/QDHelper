package com.xiyunmn.qdhelper.capability.freecopy

import android.app.Activity
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import com.xiyunmn.qdhelper.shared.compose.ModuleComposeTheme
import com.xiyunmn.qdhelper.shared.compose.ModuleDialogCard

internal fun copyAnnotatedText(content: CharSequence): AnnotatedString {
    val result = AnnotatedString.Builder(content.toString())
    if (content is Spanned) {
        content.getSpans(0, content.length, Any::class.java).forEach { span ->
            val start = content.getSpanStart(span).coerceIn(0, content.length)
            val end = content.getSpanEnd(span).coerceIn(start, content.length)
            val style = when (span) {
                is StyleSpan -> SpanStyle(
                    fontWeight = if (span.style and Typeface.BOLD != 0) FontWeight.Bold else null,
                    fontStyle = if (span.style and Typeface.ITALIC != 0) FontStyle.Italic else null,
                )
                is RelativeSizeSpan -> SpanStyle(fontSize = span.sizeChange.em)
                is UnderlineSpan -> SpanStyle(textDecoration = TextDecoration.Underline)
                else -> null
            }
            if (style != null && end > start) result.addStyle(style, start, end)
        }
    }
    return result.toAnnotatedString()
}

@Composable
internal fun CopyDialogContent(
    activity: Activity,
    content: CharSequence,
    title: String,
    active: Boolean,
    dismiss: () -> Unit,
    copyAll: () -> Unit,
    installSelectionClear: (() -> Unit) -> Unit,
) {
    val selection = rememberSelectionState()
    DisposableEffect(selection) {
        installSelectionClear { selection.clear() }
        onDispose { selection.clear() }
    }
    val text = remember(content) { copyAnnotatedText(content) }
    val scroll = rememberScrollState()
    ModuleComposeTheme(activity = activity, isVisible = { active }) {
        val colors = MaterialTheme.colorScheme
        val night = LocalModuleNightMode.current
        // Window constraints, rather than physical display size, also cover split-screen/rotation.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            ModuleDialogCard(
                modifier = Modifier.heightIn(max = maxHeight * .74f).clearCopySelectionOnTap(selection),
                maxWidth = 520.dp,
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = dismiss, colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)) { Text("关闭") }
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = if (scroll.canScrollBackward) .45f else .22f))
                SelectionContainer(state = selection, modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    Text(
                        text, fontSize = 15.sp, lineHeight = 23.sp, color = colors.onSurface,
                        modifier = Modifier.fillMaxWidth().verticalScroll(scroll)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = if (scroll.canScrollForward) .45f else .22f))
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("长按选择文字", Modifier.weight(1f), fontSize = 12.sp, color = colors.onSurfaceVariant)
                    FilledTonalButton(
                        onClick = copyAll,
                        modifier = Modifier.heightIn(min = 42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(.8.dp, colors.primary.copy(alpha = if (night) .40f else .34f)),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.primary.copy(alpha = if (night) .18f else .10f),
                            contentColor = colors.primary,
                        ),
                    ) {
                        Text("复制全文", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

/** Observe an existing selection only; never consume taps, scrolling or handle dragging. */
private fun Modifier.clearCopySelectionOnTap(selection: SelectionState): Modifier = pointerInput(selection) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
        if (selection.selectedTexts.isEmpty()) return@awaitEachGesture
        var moved = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            if (event.changes.size != 1) moved = true
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
            if (!change.pressed) {
                if (!moved && change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) selection.clear()
                break
            }
        }
    }
}
