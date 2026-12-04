package com.xiyunmn.qdhelper.settings.ui.compose.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.settings.api.*
import com.xiyunmn.qdhelper.settings.ui.compose.component.*
import com.xiyunmn.qdhelper.settings.ui.compose.navigation.LocalSettingsEntry
import com.xiyunmn.qdhelper.settings.ui.compose.state.SettingsController
import com.xiyunmn.qdhelper.settings.ui.compose.state.SettingsResultSink
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import com.xiyunmn.qdhelper.shared.compose.ModuleDialogCard
import com.xiyunmn.qdhelper.shared.compose.ModuleFloatingDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun BookShieldStatsScreen(
    tool: SettingsBookShieldStatsController,
    controller: SettingsController,
) {
    val entry = LocalSettingsEntry.current
    val colors = MaterialTheme.colorScheme
    val infoColor = semanticColor(SemanticTone.Info)
    val accentColor = semanticColor(SemanticTone.Accent)
    val warningColor = semanticColor(SemanticTone.Warning)
    val successColor = semanticColor(SemanticTone.Success)

    var state by remember(tool) { mutableStateOf(tool.statsState(controller.appContext)) }
    var busy by remember { mutableStateOf(false) }
    var query by remember(tool) { mutableStateOf("") }
    var selectedReason by remember(tool) { mutableStateOf<String?>(null) }
    var expandedEventId by remember(tool) { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    val sink = remember { SettingsResultSink<SettingsToolResult>() }
    var request by remember { mutableStateOf<AutoCloseable?>(null) }

    fun copyText(label: String, text: String, @Suppress("UNUSED_PARAMETER") toast: String) {
        val clipboard = controller.activity.getSystemService(ClipboardManager::class.java)
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        } else {
            controller.notify("无法访问剪贴板")
        }
    }

    fun clearStats() {
        busy = true
        request?.close()
        request = runCatching {
            tool.execute(controller.activity, "clear", emptyMap(), sink::deliver)
        }.getOrElse {
            busy = false
            controller.notify("操作未完成：${it.javaClass.simpleName}")
            null
        }
    }

    DisposableEffect(tool) {
        sink.consumer = { result ->
            busy = false
            state = tool.statsState(controller.appContext)
            selectedReason = null
            expandedEventId = null
            if (result.message.isNotBlank()) controller.notify(result.message)
            controller.refreshValues()
        }
        onDispose { sink.close(); request?.close(); request = null }
    }

    LaunchedEffect(tool, busy) {
        if (tool.refreshIntervalMillis > 0 && !busy) {
            while (true) {
                delay(tool.refreshIntervalMillis)
                val updated = withContext(Dispatchers.IO) {
                    runCatching { tool.statsState(controller.appContext) }.getOrNull()
                }
                if (updated != null) state = updated
            }
        }
    }

    LaunchedEffect(state.reasonCounts, selectedReason) {
        val current = selectedReason
        if (current != null && state.reasonCounts.none { it.key == current }) {
            selectedReason = null
        }
    }

    val filteredEvents = remember(state.events, selectedReason, query) {
        val kw = query.trim().lowercase()
        state.events.filter { item ->
            if (selectedReason != null && item.reasonKindKey != selectedReason) return@filter false
            if (kw.isEmpty()) return@filter true
            item.title.lowercase().contains(kw) ||
                item.reasonText.lowercase().contains(kw) ||
                item.locationLabel.lowercase().contains(kw) ||
                item.locationKey.lowercase().contains(kw) ||
                (item.author?.lowercase()?.contains(kw) == true) ||
                (item.category?.lowercase()?.contains(kw) == true) ||
                (item.bookId?.toString()?.contains(kw) == true)
        }
    }

    val startShort = remember(state.sessionStartLabel) {
        state.sessionStartLabel?.substringAfter(' ') ?: state.sessionStartLabel
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Box(Modifier.fillMaxWidth().height(3.dp)) {
            if (busy) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().height(3.dp),
                    color = infoColor,
                    trackColor = infoColor.copy(alpha = .14f),
                )
            }
        }

        ScrollToTopContainer(entry.scroll, Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = entry.scroll,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 1. Overview Card (S1)
                item("overview") {
                    ConsoleSurface {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "本次运行累计屏蔽",
                                        fontSize = 11.5.sp,
                                        color = colors.onSurfaceVariant,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            "${state.totalRemoved}",
                                            fontSize = 26.sp,
                                            lineHeight = 30.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (state.totalRemoved > 0L) infoColor else colors.onSurfaceVariant,
                                        )
                                        Text(
                                            buildString {
                                                append("本 · 明细保留 ${state.retained} / ${state.maxRetained}")
                                                if (state.dropped > 0L) append("（已滚动 ${state.dropped}）")
                                            },
                                            Modifier.padding(bottom = 3.dp),
                                            fontSize = 12.sp,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (!startShort.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = colors.surfaceContainer,
                                    ) {
                                        Text(
                                            "起 $startShort",
                                            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            if (state.locationCounts.isNotEmpty() || state.reasonCounts.isNotEmpty()) {
                                HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant.copy(alpha = .45f))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (state.locationCounts.isNotEmpty()) {
                                        ShieldBreakdownLine(
                                            label = "主要位置",
                                            summary = state.locationCounts.joinToString(" · ") { "${it.label} ×${it.count}" },
                                        )
                                    }
                                    if (state.reasonCounts.isNotEmpty()) {
                                        ShieldBreakdownLine(
                                            label = "命中原因",
                                            summary = state.reasonCounts.joinToString(" · ") { "${it.label} ×${it.count}" },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Search & Reason Filter Chips
                if (state.events.isNotEmpty()) {
                    item("search") {
                        ConsoleTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("筛选书名、作者、命中规则或书号…", fontSize = 13.sp) },
                            singleLine = true,
                            leadingIcon = { ConsoleIcon("search", Modifier.size(18.dp), colors.onSurfaceVariant) },
                            trailingIcon = if (query.isEmpty()) null else ({
                                IconButton(onClick = { query = "" }, modifier = Modifier.size(32.dp)) {
                                    ConsoleIcon("close", Modifier.size(16.dp), colors.onSurfaceVariant)
                                }
                            }),
                        )
                    }

                    if (state.reasonCounts.isNotEmpty()) {
                        item("filters") {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ShieldFilterChip(
                                    label = "全部 ${state.events.size}",
                                    selected = selectedReason == null,
                                    accent = infoColor,
                                    onClick = { selectedReason = null },
                                )
                                state.reasonCounts.forEach { reason ->
                                    ShieldFilterChip(
                                        label = "${reason.label} ${reason.count}",
                                        selected = selectedReason == reason.key,
                                        accent = shieldReasonColor(reason.key, infoColor, accentColor, warningColor, successColor),
                                        onClick = {
                                            selectedReason = if (selectedReason == reason.key) null else reason.key
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Shielded Book Event Cards
                if (filteredEvents.isEmpty()) {
                    item("empty") {
                        ConsoleSurface {
                            Column(
                                Modifier.fillMaxWidth().padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    if (state.events.isEmpty()) "本次运行暂无屏蔽记录" else "没有匹配的屏蔽记录",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    if (state.events.isEmpty()) {
                                        "命中屏蔽规则并过滤书籍后，位置、原因与明细会实时显示在这里。"
                                    } else {
                                        "可清空搜索词或切换筛选条件查看全部记录。"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(filteredEvents, key = { "shield:${it.id}" }) { item ->
                        val expanded = expandedEventId == item.id
                        val reasonColor = shieldReasonColor(item.reasonKindKey, infoColor, accentColor, warningColor, successColor)
                        val metaSummary = remember(item) {
                            buildList {
                                item.author?.let(::add)
                                item.wordsLabel?.let(::add)
                                item.category?.let(::add)
                            }.joinToString(" · ")
                        }
                        ConsoleSurface {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clickable { expandedEventId = if (expanded) null else item.id }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        item.title,
                                        Modifier.weight(1f),
                                        fontSize = 14.5.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        maxLines = if (expanded) 4 else 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        item.timeLabel,
                                        Modifier.padding(top = 2.dp),
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = colors.onSurfaceVariant,
                                    )
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = reasonColor.copy(alpha = .11f),
                                        border = BorderStroke(.5.dp, reasonColor.copy(alpha = .28f)),
                                    ) {
                                        Text(
                                            item.reasonText,
                                            Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = reasonColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = colors.surfaceContainer,
                                    ) {
                                        Text(
                                            item.locationLabel,
                                            Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                                            fontSize = 11.5.sp,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                if (metaSummary.isNotEmpty() || item.bookId != null) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            metaSummary.ifEmpty { "书号" },
                                            Modifier.weight(1f),
                                            fontSize = 12.sp,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        item.bookId?.let { id ->
                                            Text(
                                                "#$id",
                                                fontSize = 11.5.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }

                                if (expanded) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = colors.surfaceContainer,
                                        border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .35f)),
                                    ) {
                                        SettingsSelectionContainer {
                                            Column(
                                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(7.dp),
                                            ) {
                                                ShieldTechRow("位置键", formatTechnicalBreakable(item.locationKey), mono = true)
                                                if (item.source.isNotEmpty()) {
                                                    ShieldTechRow("来源入口", formatTechnicalBreakable(item.source), mono = true)
                                                }
                                                item.tags?.let { tags ->
                                                    ShieldTechRow("标签", tags, mono = false)
                                                }
                                                item.bookId?.let { id ->
                                                    HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant.copy(alpha = .45f))
                                                    Row(
                                                        Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Text("书号", fontSize = 11.5.sp, color = colors.onSurfaceVariant)
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Text(
                                                                id.toString(),
                                                                fontSize = 11.5.sp,
                                                                fontFamily = FontFamily.Monospace,
                                                                color = colors.onSurface,
                                                            )
                                                            Text(
                                                                "复制书号",
                                                                Modifier.clip(RoundedCornerShape(6.dp))
                                                                    .clickable { copyText("书号", id.toString(), "已复制书号 $id") }
                                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = infoColor,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Floating Action Dock (consistent with DexKit / Cookie)
        Surface(
            color = colors.surfaceContainerLow,
            shadowElevation = 4.dp,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant.copy(alpha = .45f))
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    ConsoleActionGrid(2) { index, modifier ->
                        if (index == 0) {
                            ConsoleActionButton(
                                label = "导出报告",
                                onClick = { showExportDialog = true },
                                modifier = modifier.heightIn(min = 44.dp),
                                enabled = !busy && state.exportText.isNotBlank(),
                                style = ConsoleButtonStyle.Tool,
                            )
                        } else {
                            ConsoleActionButton(
                                label = "清空统计",
                                onClick = { confirmClear = true },
                                modifier = modifier.heightIn(min = 44.dp),
                                enabled = !busy && state.totalRemoved > 0L,
                                style = ConsoleButtonStyle.Destructive,
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        ConsoleConfirmationDialog(
            title = "清空统计",
            text = "只清空本次运行统计，不修改屏蔽规则。",
            confirmLabel = "清空统计",
            onConfirm = { confirmClear = false; clearStats() },
            onDismiss = { confirmClear = false },
            tone = SemanticTone.Error,
        )
    }

    if (showExportDialog) {
        val night = LocalModuleNightMode.current
        val neutralBg = if (night) Color(0xFF2A2E38) else Color(0xFFEBF0F6)
        val neutralFg = if (night) Color(0xFFE2E8F0) else Color(0xFF334155)
        val neutralBorder = BorderStroke(
            .8.dp,
            if (night) Color(0xFF94A3B8).copy(alpha = .36f) else Color(0xFF475569).copy(alpha = .25f),
        )
        ModuleFloatingDialog(onDismissRequest = { showExportDialog = false }) {
            Box(Modifier.padding(8.dp)) {
                ModuleDialogCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("导出屏蔽统计", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                        Text(
                            "可将本次运行屏蔽统计保存为 .txt 文件，或直接复制到剪贴板。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = colors.onSurfaceVariant,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConsoleActionButton(
                                label = "导出为文本文件 (.txt)",
                                onClick = {
                                    showExportDialog = false
                                    tool.exportReport(controller.activity, state.exportText)
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                style = ConsoleButtonStyle.Tool,
                            )
                            ConsoleActionButton(
                                label = "复制到剪贴板",
                                onClick = {
                                    showExportDialog = false
                                    copyText("QDHelper 屏蔽统计", state.exportText, "已复制屏蔽统计")
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                style = ConsoleButtonStyle.Secondary,
                            )
                            FilledTonalButton(
                                onClick = { showExportDialog = false },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = neutralBorder,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = neutralBg,
                                    contentColor = neutralFg,
                                ),
                            ) {
                                Text("取消", fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldBreakdownLine(label: String, summary: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = colors.onSurfaceVariant,
        )
        Text(
            summary,
            Modifier.weight(1f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun ShieldTechRow(label: String, value: String, mono: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            fontSize = 11.5.sp,
            color = colors.onSurfaceVariant,
        )
        Text(
            value,
            Modifier.weight(1f),
            fontSize = 11.5.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            textAlign = TextAlign.End,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun ShieldFilterChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accent.copy(alpha = .13f) else colors.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.dp else .5.dp,
            color = if (selected) accent.copy(alpha = .45f) else colors.outlineVariant.copy(alpha = .45f),
        ),
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) accent else colors.onSurfaceVariant,
        )
    }
}

private fun shieldReasonColor(
    kindKey: String,
    infoColor: Color,
    accentColor: Color,
    warningColor: Color,
    successColor: Color,
): Color = when (kindKey) {
    "KEYWORD" -> accentColor
    "FULL_TITLE", "BOOK_ID" -> infoColor
    "AUTHOR", "TYPE" -> warningColor
    "WORDS_TOO_SHORT", "WORDS_TOO_LONG" -> successColor
    else -> infoColor
}
