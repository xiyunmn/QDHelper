package com.xiyunmn.qdhelper.settings.ui.compose.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import com.xiyunmn.qdhelper.shared.compose.ModuleSemanticTone
import com.xiyunmn.qdhelper.shared.compose.moduleSemanticColor

internal enum class SemanticTone { Info, Success, Warning, Error, Accent }

@Composable
internal fun semanticColor(tone: SemanticTone): Color {
    val shared = when (tone) {
        SemanticTone.Info -> ModuleSemanticTone.Info
        SemanticTone.Success -> ModuleSemanticTone.Success
        SemanticTone.Warning -> ModuleSemanticTone.Warning
        SemanticTone.Error -> ModuleSemanticTone.Error
        SemanticTone.Accent -> ModuleSemanticTone.Accent
    }
    return moduleSemanticColor(shared)
}

private val labelPattern = Regex("(?m)^(?=[^\\n:：]*[\\p{L}_])[^\\n:：]{1,22}[：:]")
private val timePattern = Regex("(?<![\\d:])(?:\\d{4}-[01]\\d-[0-3]\\d[ \\t]+)?(?:[01]?\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d(?:\\.\\d{1,3})?)?(?![\\d:])")
private val durationPattern = Regex("(?<![\\d.])\\d+(?:\\.\\d+)?[ \\t]*(?:小时|分钟|毫秒|分|秒|ms)(?:[ \\t]*\\d+(?:\\.\\d+)?[ \\t]*(?:小时|分钟|毫秒|分|秒|ms))*(?![A-Za-z])")
private val metricPattern = Regex("\\d+(?:\\.\\d+)?[ \\t]*(?:条|本|个|次|KB|MB|%|倍|×)(?![A-Za-z])")
private val successPattern = Regex("(?m)^(?:已解析|已执行预热|成功|已保存|已启用)(?=\\s|[：:·]|$)")
private val warningPattern = Regex("(?m)^(?:未解析|尚未预热|未启用|未保存|草稿未保存|已取消|待核验)(?=\\s|[：:·]|$)")
private val errorPattern = Regex("(?m)^(?:失败|解析失败|读取失败|保存失败|错误|不可用)(?=\\s|[：:·]|$)")

/** Annotates existing text without changing its selectable/copyable content. */
@Composable
internal fun SemanticText(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodySmall, emphasizedText: String? = null) {
    val info = semanticColor(SemanticTone.Info)
    val success = semanticColor(SemanticTone.Success)
    val warning = semanticColor(SemanticTone.Warning)
    val error = semanticColor(SemanticTone.Error)
    val accent = semanticColor(SemanticTone.Accent)
    val annotated = remember(text, info, success, warning, error, accent, emphasizedText) {
        buildAnnotatedString {
            append(text)
            // Large identity/diagnostic dumps remain plain text beyond this prefix.
            val prefix = text.take(32_768)
            fun mark(pattern: Regex, color: Color) {
                pattern.findAll(prefix).forEach { match ->
                    addStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold), match.range.first, match.range.last + 1)
                }
            }
            mark(labelPattern, info)
            mark(metricPattern, info)
            mark(durationPattern, info)
            mark(timePattern, info)
            mark(successPattern, success)
            mark(warningPattern, warning)
            mark(errorPattern, error)
            if (!emphasizedText.isNullOrEmpty()) {
                val start = prefix.indexOf(emphasizedText)
                if (start >= 0) addStyle(
                    SpanStyle(color = accent, fontWeight = FontWeight.SemiBold),
                    start, start + emphasizedText.length,
                )
            }
        }
    }
    Text(annotated, modifier, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun SemanticBadge(label: String, tone: SemanticTone) {
    val color = semanticColor(tone)
    Surface(color = color.copy(alpha = .12f), shape = RoundedCornerShape(6.dp)) {
        Text(label, Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
    }
}

internal enum class ConsoleButtonStyle {
    Primary,
    Tool,
    Secondary,
    Neutral,
    Caution,
    Destructive,
    DestructiveConfirm,
}

@Composable
internal fun ConsoleActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: SemanticTone? = null,
    style: ConsoleButtonStyle? = null,
    icon: String? = null,
    trailingIcon: String? = null,
    busy: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val night = LocalModuleNightMode.current
    val resolvedStyle = style ?: when (tone) {
        SemanticTone.Error -> ConsoleButtonStyle.Destructive
        SemanticTone.Warning -> ConsoleButtonStyle.Caution
        SemanticTone.Info -> ConsoleButtonStyle.Tool
        SemanticTone.Accent -> ConsoleButtonStyle.Secondary
        SemanticTone.Success -> ConsoleButtonStyle.Tool
        null -> ConsoleButtonStyle.Primary
    }
    val (container, content, border) = when (resolvedStyle) {
        ConsoleButtonStyle.Primary -> Triple(
            colors.primary.copy(alpha = if (night) .18f else .10f),
            colors.primary,
            BorderStroke(.8.dp, colors.primary.copy(alpha = if (night) .40f else .34f)),
        )
        ConsoleButtonStyle.Tool -> {
            val accent = semanticColor(SemanticTone.Info)
            Triple(
                accent.copy(alpha = if (night) .17f else .10f),
                accent,
                BorderStroke(.8.dp, accent.copy(alpha = if (night) .40f else .34f)),
            )
        }
        ConsoleButtonStyle.Secondary -> {
            val accent = if (night) Color(0xFF818CF8) else Color(0xFF4F46E5)
            Triple(
                accent.copy(alpha = if (night) .17f else .10f),
                accent,
                BorderStroke(.8.dp, accent.copy(alpha = if (night) .40f else .32f)),
            )
        }
        ConsoleButtonStyle.Neutral -> Triple(
            if (night) Color(0xFF2A2E38) else Color(0xFFEBF0F6),
            if (night) Color(0xFFE2E8F0) else Color(0xFF334155),
            BorderStroke(.8.dp, if (night) Color(0xFF94A3B8).copy(alpha = .36f) else Color(0xFF475569).copy(alpha = .25f)),
        )
        ConsoleButtonStyle.Caution -> {
            val accent = semanticColor(SemanticTone.Warning)
            Triple(
                accent.copy(alpha = if (night) .16f else .12f),
                accent,
                BorderStroke(.8.dp, accent.copy(alpha = if (night) .38f else .34f)),
            )
        }
        ConsoleButtonStyle.Destructive -> {
            val accent = semanticColor(SemanticTone.Error)
            Triple(
                accent.copy(alpha = if (night) .17f else .10f),
                accent,
                BorderStroke(.8.dp, accent.copy(alpha = if (night) .40f else .34f)),
            )
        }
        ConsoleButtonStyle.DestructiveConfirm -> Triple(
            semanticColor(SemanticTone.Error),
            Color.White,
            BorderStroke(.8.dp, semanticColor(SemanticTone.Error)),
        )
    }
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = border?.takeIf { enabled },
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = container,
            contentColor = content,
        ),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
            Spacer(Modifier.width(6.dp))
        } else if (icon != null) {
            ConsoleIcon(icon, Modifier.size(18.dp), LocalContentColor.current)
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        if (trailingIcon != null) {
            Spacer(Modifier.width(6.dp))
            ConsoleIcon(trailingIcon, Modifier.size(16.dp), LocalContentColor.current)
        }
    }
}

@Composable
internal fun consoleFilterChipColors(): SelectableChipColors {
    val colors = MaterialTheme.colorScheme
    val night = LocalModuleNightMode.current
    val blue = semanticColor(SemanticTone.Info)
    return FilterChipDefaults.filterChipColors(
        selectedContainerColor = blue.copy(alpha = if (night) .16f else .10f),
        selectedLabelColor = blue,
        selectedLeadingIconColor = blue,
        labelColor = colors.onSurfaceVariant,
    )
}

@Composable
internal fun consoleFilterChipBorder(enabled: Boolean, selected: Boolean): BorderStroke {
    val colors = MaterialTheme.colorScheme
    val night = LocalModuleNightMode.current
    val blue = semanticColor(SemanticTone.Info)
    return FilterChipDefaults.filterChipBorder(
        enabled = enabled,
        selected = selected,
        borderColor = colors.outlineVariant.copy(alpha = if (night) .65f else .85f),
        selectedBorderColor = blue.copy(alpha = if (night) .42f else .38f),
        selectedBorderWidth = .8.dp,
    )
}
