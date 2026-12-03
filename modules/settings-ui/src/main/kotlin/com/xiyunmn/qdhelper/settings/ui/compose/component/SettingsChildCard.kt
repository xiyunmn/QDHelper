package com.xiyunmn.qdhelper.settings.ui.compose.component

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SettingsChildSurface(checked: Boolean = false, bottomPadding: Dp = 12.dp, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accentBar = if (checked) semanticColor(SemanticTone.Info) else colors.onSurfaceVariant.copy(alpha = .24f)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = bottomPadding),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainer,
    ) {
        Box(
            Modifier.fillMaxWidth()
                .drawWithContent {
                    drawContent()
                    drawRect(
                        color = accentBar,
                        topLeft = Offset.Zero,
                        size = Size(3.dp.toPx(), size.height),
                    )
                }
                .padding(start = 3.dp),
        ) {
            content()
        }
    }
}

@Composable
internal fun SettingsChildDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp),
        thickness = .5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .50f),
    )
}

/** One child-switch presentation, with optional controls beneath the switch row. */
@Composable
internal fun ChildToggleSetting(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    summary: String? = null,
    badge: String? = null,
    badgeColor: Color? = null,
    embedded: Boolean = false,
    footer: @Composable (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val body: @Composable () -> Unit = {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else .46f)
                    .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                    .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, Modifier.weight(1f, fill = false), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
                        if (!badge.isNullOrBlank()) Surface(
                            color = (badgeColor ?: colors.onSurfaceVariant).copy(alpha = .12f),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(badge, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = badgeColor ?: colors.onSurfaceVariant)
                        }
                    }
                    if (!summary.isNullOrBlank()) Text(summary, fontSize = 12.sp, lineHeight = 17.sp, color = colors.onSurfaceVariant)
                }
                Switch(checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.scale(0.86f))
            }
            footer?.invoke()
        }
    }
    if (embedded) body() else SettingsChildSurface(checked = enabled) { body() }
}
