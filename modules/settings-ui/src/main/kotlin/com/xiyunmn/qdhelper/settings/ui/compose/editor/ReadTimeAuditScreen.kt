package com.xiyunmn.qdhelper.settings.ui.compose.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
internal fun ReadTimeAuditScreen(tool: SettingsReadTimeAuditController, controller: SettingsController) {
    val entry = LocalSettingsEntry.current
    val appContext = controller.appContext
    var state by remember(tool) { mutableStateOf(tool.auditState(appContext)) }
    var busy by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var statScope by remember(entry) { mutableStateOf("today") }
    val sink = remember { SettingsResultSink<SettingsToolResult>() }
    var request by remember { mutableStateOf<AutoCloseable?>(null) }

    fun execute(command: String) {
        if (busy) return
        busy = true
        probing = command == "query" || command == "auto-query"
        request?.close()
        request = runCatching {
            tool.execute(controller.activity, command, emptyMap(), sink::deliver)
        }.getOrElse {
            busy = false
            probing = false
            controller.notify("操作未完成：${it.javaClass.simpleName}")
            null
        }
    }

    fun copyAll() {
        val clipboard = controller.activity.getSystemService(ClipboardManager::class.java)
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("QDHelper 上报记录", state.copyText))
        } else {
            controller.notify("无法访问剪贴板")
        }
    }

    DisposableEffect(tool) {
        sink.consumer = { result ->
            busy = false
            probing = false
            state = tool.auditState(appContext)
            if (result.message.isNotBlank()) controller.notify(result.message)
            controller.refreshValues()
        }
        onDispose { sink.close(); request?.close(); request = null }
    }

    LaunchedEffect(tool) {
        tool.initialCommand?.let(::execute)
    }

    LaunchedEffect(tool, busy) {
        if (tool.refreshIntervalMillis > 0 && !busy) {
            while (true) {
                delay(tool.refreshIntervalMillis)
                val updated = withContext(Dispatchers.IO) { runCatching { tool.auditState(appContext) }.getOrNull() }
                if (updated != null) state = updated
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    val infoColor = semanticColor(SemanticTone.Info)

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(3.dp)) {
            if (probing) LinearProgressIndicator(Modifier.fillMaxWidth(), color = infoColor)
        }
        ScrollToTopContainer(entry.scroll, Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = entry.scroll,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 1. Merged Cloud & Local Comparison + Multiplier Verification
                item("overview") {
                    ConsoleSurface {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("时长与云端对照", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "账号 ${state.accountLabel} · 仅统计当前账号",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                Surface(
                                    onClick = { execute("query") },
                                    enabled = !busy,
                                    shape = RoundedCornerShape(999.dp),
                                    color = infoColor.copy(alpha = .11f),
                                    border = BorderStroke(.8.dp, infoColor.copy(alpha = .28f)),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        ConsoleIcon("restart", Modifier.size(14.dp), color = infoColor)
                                        Text(
                                            if (probing) "刷新中…" else "刷新云端",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = infoColor,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AuditStatTile(
                                    label = "服务端 · 今日",
                                    value = state.cloudToday,
                                    sub = "本周 ${state.cloudWeek}",
                                    highlight = true,
                                    modifier = Modifier.weight(1f),
                                )
                                AuditStatTile(
                                    label = "本地原始 · 今日",
                                    labelTrailing = state.localTodayMeta,
                                    value = state.localToday,
                                    sub = state.localWeekMeta,
                                    highlight = false,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            state.cloudHint?.takeIf(String::isNotBlank)?.let { hint ->
                                Text(hint, style = MaterialTheme.typography.bodySmall, color = semanticColor(SemanticTone.Warning))
                            }

                            // V1 Multiplier Verification Box
                            Surface(
                                Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceContainer,
                                border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .4f)),
                            ) {
                                Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("倍率折损检测", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                                        SemanticBadge(state.verificationBadge, state.verificationStatus.auditTone())
                                    }
                                    if (state.verificationMetrics.isNotEmpty()) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            state.verificationMetrics.forEach { metric ->
                                                Surface(
                                                    Modifier.weight(1f),
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = colors.surfaceContainerLow,
                                                    border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .35f)),
                                                ) {
                                                    Column(Modifier.padding(horizontal = 8.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Text(metric.label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
                                                        Text(
                                                            metric.value,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = FontWeight.Bold,
                                                            color = when (metric.status) {
                                                                SettingsToolStatus.Success -> infoColor
                                                                SettingsToolStatus.Warning -> semanticColor(SemanticTone.Warning)
                                                                SettingsToolStatus.Error -> semanticColor(SemanticTone.Error)
                                                                SettingsToolStatus.Neutral -> colors.onSurface
                                                            },
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (state.verificationSummary.isNotBlank()) {
                                        Text(
                                            state.verificationSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (state.verificationStatus == SettingsToolStatus.Warning && state.verificationMetrics.isNotEmpty()) {
                                                semanticColor(SemanticTone.Warning)
                                            } else {
                                                colors.onSurfaceVariant
                                            },
                                        )
                                    }
                                    HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant.copy(alpha = .4f))
                                    val footerMeta = buildList {
                                        state.verificationNote?.let(::add)
                                        add("当前倍率：${state.multiplierSummary}")
                                        add("本地显示：${state.localDisplaySummary}")
                                    }.joinToString(" · ")
                                    Text(footerMeta, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                // 2. Local Report Counters (Today / Session toggle)
                item("counters") {
                    val activeCounter = if (statScope == "today") state.today else state.session
                    ConsoleSurface {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("本地上报统计", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("today" to "今日", "session" to "本次启动").forEach { (id, label) ->
                                        val selected = statScope == id
                                        FilterChip(
                                            selected = selected,
                                            onClick = { statScope = id },
                                            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                            colors = consoleFilterChipColors(),
                                            border = consoleFilterChipBorder(true, selected),
                                        )
                                    }
                                }
                            }
                            AuditKvRow("已上报 / 本地写入", activeCounter.reportedSummary)
                            AuditKvRow("原始阅读时长", activeCounter.originalDuration)
                            AuditKvRow("实际提交时长", "${activeCounter.reportedDuration}（差值 ${activeCounter.extraDuration}）", highlight = true)
                            AuditKvRow("倍率与上限", activeCounter.multiplierSummary)
                            state.retentionHint?.let { hint ->
                                Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }

                // 3. Event list
                if (state.events.isEmpty()) {
                    item("empty") {
                        ConsoleSurface {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("暂无本地上报记录", style = MaterialTheme.typography.titleSmall)
                                Text("正常阅读或听书后，宿主每次写入与上报记录都会显示在这里。", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    items(state.events, key = { "audit:${it.id}" }) { item ->
                        val expandedKey = "audit-tech:${item.id}"
                        val techExpanded = entry.expanded[expandedKey] == true
                        val hasAbnormal = item.abnormalLines.isNotEmpty()
                        val hasTechnical = item.technicalLines.isNotEmpty()
                        val errorColor = semanticColor(SemanticTone.Error)
                        val warnColor = semanticColor(SemanticTone.Warning)
                        ConsoleSurface {
                            SettingsSelectionContainer {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            item.title,
                                            Modifier.weight(1f),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        SemanticBadge(item.statusLabel, item.status.auditTone())
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        SemanticBadge(item.bookTypeLabel, if (item.isAudio) SemanticTone.Accent else SemanticTone.Info)
                                        Text(item.timeLabel, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                                    }
                                    SemanticText(item.durationSummary)
                                    if (item.primaryLines.isNotEmpty()) {
                                        item.primaryLines.forEach { line ->
                                            Text(line, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                        }
                                    } else {
                                        Text(item.processSummary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                        item.detailLines.forEach { line ->
                                            Text(line, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                        }
                                    }
                                    if (hasAbnormal) {
                                        val alertTone = if (item.status == SettingsToolStatus.Error) errorColor else warnColor
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(10.dp),
                                            color = alertTone.copy(alpha = .10f),
                                            border = BorderStroke(.6.dp, alertTone.copy(alpha = .32f)),
                                        ) {
                                            Text(
                                                item.abnormalLines.joinToString(" · "),
                                                Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = alertTone,
                                            )
                                        }
                                    }
                                    if (hasTechnical) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { entry.expanded[expandedKey] = !techExpanded },
                                            shape = RoundedCornerShape(10.dp),
                                            color = colors.surfaceContainer,
                                            border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .35f)),
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    "技术明细",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = colors.onSurfaceVariant,
                                                )
                                                ConsoleIcon(
                                                    if (techExpanded) "up" else "down",
                                                    Modifier.size(16.dp),
                                                    colors.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (techExpanded) {
                                            Surface(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(10.dp),
                                                color = colors.surfaceContainer,
                                            ) {
                                                Column(
                                                    Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    item.technicalLines.forEach { line ->
                                                        val isJson = line.startsWith("来源：") || line.startsWith("扩展：")
                                                        Text(
                                                            line,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontFamily = if (isJson) FontFamily.Monospace else FontFamily.Default,
                                                            fontSize = if (isJson) 11.sp else 12.sp,
                                                            lineHeight = 16.sp,
                                                            color = colors.onSurfaceVariant,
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

        // Bottom Floating Action Dock (consistent with DexKit / Cookie / BookShieldStats)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors.surfaceContainerLow,
            shadowElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant.copy(alpha = .45f))
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    ConsoleActionGrid(2) { index, modifier ->
                        if (index == 0) {
                            ConsoleActionButton(
                                label = "导出报告",
                                onClick = { showExportDialog = true },
                                modifier = modifier.heightIn(min = 42.dp),
                                enabled = !busy && state.copyText.isNotBlank(),
                                style = ConsoleButtonStyle.Tool,
                            )
                        } else {
                            ConsoleActionButton(
                                label = "清空记录",
                                onClick = { confirmClear = true },
                                modifier = modifier.heightIn(min = 42.dp),
                                enabled = !busy,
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
            title = "清空记录",
            text = "清除本账号的上报明细和核验对照基准，不影响宿主原始阅读记录与自动倍率上限。",
            confirmLabel = "清空记录",
            onConfirm = { confirmClear = false; execute("clear") },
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
                        Text("导出上报记录", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                        Text(
                            "可将当前账号的云端对照、本地上报统计与近期明细保存为 .txt 文件，或直接复制到剪贴板。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = colors.onSurfaceVariant,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConsoleActionButton(
                                label = "导出为文本文件 (.txt)",
                                onClick = {
                                    showExportDialog = false
                                    tool.exportReport(controller.activity, state.copyText)
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                style = ConsoleButtonStyle.Tool,
                            )
                            ConsoleActionButton(
                                label = "复制到剪贴板",
                                onClick = {
                                    showExportDialog = false
                                    copyAll()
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
private fun AuditStatTile(
    label: String,
    value: String,
    sub: String,
    highlight: Boolean,
    modifier: Modifier = Modifier,
    labelTrailing: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .4f)),
    ) {
        Column(Modifier.padding(horizontal = 11.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
                if (!labelTrailing.isNullOrBlank()) {
                    Text(labelTrailing, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
                }
            }
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (highlight) semanticColor(SemanticTone.Info) else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AuditKvRow(label: String, value: String, highlight: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = if (highlight) semanticColor(SemanticTone.Info) else colors.onSurface,
        )
    }
}

private fun SettingsToolStatus.auditTone(): SemanticTone = when (this) {
    SettingsToolStatus.Success -> SemanticTone.Success
    SettingsToolStatus.Warning -> SemanticTone.Warning
    SettingsToolStatus.Error -> SemanticTone.Error
    SettingsToolStatus.Neutral -> SemanticTone.Info
}
