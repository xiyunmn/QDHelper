package com.xiyunmn.qdhelper.settings.ui.compose.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.painterResource
import com.composables.icons.lucide.R as Lucide
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode

@Composable
internal fun SettingLine(
    title: String, summary: String? = null, enabled: Boolean = true,
    badge: String? = null, onClick: (() -> Unit)? = null,
    badgeColor: Color? = null,
    semanticSummary: Boolean = false,
    leading: @Composable (() -> Unit)? = null,
    compact: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else .46f)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .heightIn(min = if (compact) 52.dp else 64.dp)
            .padding(horizontal = if (compact) 14.dp else 16.dp, vertical = if (compact) 8.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(title, Modifier.weight(1f, fill = false), fontSize = if (compact) 14.sp else 16.sp, fontWeight = FontWeight.Medium)
                if (!badge.isNullOrEmpty()) Surface(color = badgeColor?.copy(alpha = .12f) ?: MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(6.dp)) {
                    Text(badge, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = badgeColor ?: MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!summary.isNullOrBlank()) {
                if (semanticSummary) SemanticText(summary)
                else Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium)
}


@Composable
internal fun Modifier.settingsFocusHighlight(focused: Boolean): Modifier {
    val colors = MaterialTheme.colorScheme
    val tint = colors.primary
    val night = LocalModuleNightMode.current
    val opacity = animateFloatAsState(
        targetValue = if (focused) (if (night) .07f else .035f) else 0f,
        animationSpec = tween(if (focused) 140 else 420, easing = LinearOutSlowInEasing),
        label = "setting-focus-opacity",
    )
    // Keep the underlying surface and tint unchanged. Interpolating an opaque surface
    // to transparent black produces a dark intermediate frame, perceived as a flash.
    // Read animation state during drawing so rows are not recomposed every frame.
    return drawBehind { drawRect(tint.copy(alpha = opacity.value)) }
}

@Composable
internal fun ConsoleSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .3f)), content = content)
}

@Composable
internal fun IconTile(id: String, modifier: Modifier = Modifier) {
    val accent = categoryAccent(id)
    Surface(modifier.size(38.dp), color = accent.copy(alpha = .12f), shape = RoundedCornerShape(11.dp)) {
        Box(contentAlignment = Alignment.Center) { ConsoleIcon(id, color = accent) }
    }
}

@Composable
internal fun Chevron() { ConsoleIcon("next", Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant) }

/** Packaged Lucide vectors. One dedicated icon per category, group, and action. */
@Composable
internal fun ConsoleIcon(id: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val drawable = when (id) {
        "back" -> Lucide.drawable.lucide_ic_arrow_left
        "next" -> Lucide.drawable.lucide_ic_chevron_right
        "down" -> Lucide.drawable.lucide_ic_chevron_down
        "up" -> Lucide.drawable.lucide_ic_chevron_up
        "top" -> Lucide.drawable.lucide_ic_arrow_up_to_line
        "drag" -> Lucide.drawable.lucide_ic_grip_vertical
        "copy" -> Lucide.drawable.lucide_ic_copy
        "delete" -> Lucide.drawable.lucide_ic_trash_2
        "reveal" -> Lucide.drawable.lucide_ic_eye
        "mask" -> Lucide.drawable.lucide_ic_eye_off
        "search" -> Lucide.drawable.lucide_ic_search
        "close" -> Lucide.drawable.lucide_ic_x
        "more" -> Lucide.drawable.lucide_ic_ellipsis_vertical
        "restart" -> Lucide.drawable.lucide_ic_rotate_cw
        "reset-page" -> Lucide.drawable.lucide_ic_rotate_ccw
        "reset-all" -> Lucide.drawable.lucide_ic_archive_restore
        // Top-level categories & dedicated destinations
        "power" -> Lucide.drawable.lucide_ic_power
        "reading" -> Lucide.drawable.lucide_ic_book_open
        "interface", "mine", "selection", "detail-layout" -> Lucide.drawable.lucide_ic_panels_top_left
        "content" -> Lucide.drawable.lucide_ic_list_filter
        "account" -> Lucide.drawable.lucide_ic_workflow
        "privacy" -> Lucide.drawable.lucide_ic_shield
        "tools" -> Lucide.drawable.lucide_ic_wrench
        "shield" -> Lucide.drawable.lucide_ic_book_x
        "shield-yaml" -> Lucide.drawable.lucide_ic_file_code
        "book-shield.stats" -> Lucide.drawable.lucide_ic_chart_column
        "page-customization" -> Lucide.drawable.lucide_ic_layout_template
        "glass" -> Lucide.drawable.lucide_ic_rectangle_horizontal
        "fonts" -> Lucide.drawable.lucide_ic_type
        "font-library" -> Lucide.drawable.lucide_ic_book_type
        "font-effects" -> Lucide.drawable.lucide_ic_sliders_horizontal
        "backup" -> Lucide.drawable.lucide_ic_file_output
        "probes" -> Lucide.drawable.lucide_ic_file_search
        "cookie" -> Lucide.drawable.lucide_ic_key_round
        "resolver" -> Lucide.drawable.lucide_ic_scan_line
        "about" -> Lucide.drawable.lucide_ic_info
        "about.repository" -> Lucide.drawable.lucide_ic_github
        "about.author" -> Lucide.drawable.lucide_ic_user_round
        // Dedicated section-group icons (also used by search result tiles)
        "group:reader-clean", "reader-clean" -> Lucide.drawable.lucide_ic_sparkles
        "group:copy" -> Lucide.drawable.lucide_ic_copy
        "group:background", "background" -> Lucide.drawable.lucide_ic_palette
        "group:fonts" -> Lucide.drawable.lucide_ic_type
        "group:splash", "splash" -> Lucide.drawable.lucide_ic_wallpaper
        "group:bookshelf", "bookshelf" -> Lucide.drawable.lucide_ic_library_big
        "group:navigation", "navigation" -> Lucide.drawable.lucide_ic_panel_bottom
        "group:detail-tools", "detail-tools" -> Lucide.drawable.lucide_ic_book_open_text
        "group:profile", "profile" -> Lucide.drawable.lucide_ic_contact_round
        "group:images", "images" -> Lucide.drawable.lucide_ic_images
        "group:cards", "cards" -> Lucide.drawable.lucide_ic_swatch_book
        "group:media-export", "media-export" -> Lucide.drawable.lucide_ic_download
        "group:automation", "automation" -> Lucide.drawable.lucide_ic_calendar_check
        "group:read-time", "read-time" -> Lucide.drawable.lucide_ic_clock
        "group:welfare", "welfare" -> Lucide.drawable.lucide_ic_gift
        "group:lookup", "lookup" -> Lucide.drawable.lucide_ic_user_search
        "group:reports", "reports" -> Lucide.drawable.lucide_ic_radar
        "group:dns", "dns" -> Lucide.drawable.lucide_ic_globe
        "group:dialogs", "dialogs" -> Lucide.drawable.lucide_ic_bell_off
        "group:probes" -> Lucide.drawable.lucide_ic_file_search
        "maintenance:clear", "maintenance" -> Lucide.drawable.lucide_ic_brush_cleaning
        else -> Lucide.drawable.lucide_ic_settings_2
    }
    Icon(painterResource(drawable), contentDescription = null, modifier = modifier.size(24.dp), tint = color)
}

@Composable
internal fun ConsoleIconButton(id: String, label: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.semantics { contentDescription = label }) { ConsoleIcon(id, color = MaterialTheme.colorScheme.onSurface) }
}
