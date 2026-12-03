package com.xiyunmn.qdhelper.settings.ui.compose.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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

private enum class RiskSeverity(val sortRank: Int) {
    High(0),    // Root / BL unlock / Xposed / LSPosed / Zygisk / Inline Hook / Frida / suspicious dylib
    Medium(1),  // Multi-box / Emulator / VMOS / Automation / Scrcpy
    Info(2),    // Routine environment toggles (Accessibility, ADB, OEM unlock toggle) — never false-alarmed
    Clear(3),   // Negative / normal (0 / false)
}

private data class DiagKvItem(
    val key: String,
    val displayLabel: String = key,
    val value: String,
    val isFlag: Boolean = false,
    val severity: RiskSeverity = RiskSeverity.Clear,
    val isMultiline: Boolean = false,
)

private data class DiagCardGroup(
    val id: String,
    val title: String,
    val badgeText: String,
    val badgeTone: SemanticTone,
    val defaultExpanded: Boolean,
    val items: List<DiagKvItem>,
    val flagItems: List<DiagKvItem> = emptyList(),
    val rawBlocks: List<Pair<String, String>> = emptyList(),
)

private data class ParsedCookieDiagnostics(
    val userId: String,
    val hasCookie: Boolean,
    val rootSummary: String?,
    val rootHit: Boolean,
    val bootloaderSummary: String?,
    val bootloaderUnlocked: Boolean,
    val highRiskCount: Int,
    val mediumRiskCount: Int,
    val routineActiveLabels: List<String>,
    val riskFlagCount: Int,
    val groups: List<DiagCardGroup>,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CookieFingerprintScreen(
    tool: SettingsToolController,
    controller: SettingsController,
) {
    val entry = LocalSettingsEntry.current
    val colors = MaterialTheme.colorScheme
    val infoColor = semanticColor(SemanticTone.Info)
    val successColor = semanticColor(SemanticTone.Success)
    val warningColor = semanticColor(SemanticTone.Warning)
    val errorColor = semanticColor(SemanticTone.Error)

    var state by remember(tool) { mutableStateOf(tool.read(controller.activity.applicationContext)) }
    var busy by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    val groupToggles = remember { mutableStateMapOf<String, Boolean>() }
    val sink = remember { SettingsResultSink<SettingsToolResult>() }
    var request by remember { mutableStateOf<AutoCloseable?>(null) }

    fun copyText(label: String, text: String, @Suppress("UNUSED_PARAMETER") toast: String) {
        controller.activity.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, text))
            ?: controller.notify("无法访问剪贴板")
    }

    fun load() {
        busy = true
        request?.close()
        request = runCatching { tool.execute(controller.activity, tool.initialCommand ?: "load", emptyMap(), sink::deliver) }.getOrElse {
            busy = false
            controller.notify("读取未完成：${it.javaClass.simpleName}")
            null
        }
    }

    DisposableEffect(tool) {
        sink.consumer = { result ->
            busy = false
            state = result.state ?: tool.read(controller.activity.applicationContext)
            if (result.message.isNotBlank()) controller.notify(result.message)
        }
        onDispose { sink.close(); request?.close(); request = null }
    }

    LaunchedEffect(tool) {
        if (tool.initialCommand != null) load()
    }

    val activeText = if (full) state.fullText.orEmpty().ifBlank { state.text } else state.text
    val parsed = remember(activeText) { parseCookieDiagnostics(activeText) }
    val isReady = state.fullText != null || parsed.groups.isNotEmpty()

    Column(Modifier.fillMaxSize()) {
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.error?.let { err ->
                    item("error") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = errorColor.copy(alpha = .10f),
                            border = BorderStroke(.6.dp, errorColor.copy(alpha = .32f)),
                        ) {
                            Text(err, Modifier.padding(14.dp), fontSize = 13.sp, color = errorColor)
                        }
                    }
                }

                if (!isReady) {
                    item("loading") {
                        ConsoleSurface {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = infoColor)
                                Text(
                                    activeText.ifBlank { "正在读取账号、设备身份与宿主诊断…" },
                                    fontSize = 13.sp,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    // 1. Health Overview Card (C1 with evidence-based risk grading)
                    item("overview") {
                        ConsoleSurface {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("当前账号 · 本地诊断", fontSize = 11.5.sp, color = colors.onSurfaceVariant)
                                        Text(
                                            if (parsed.userId.isBlank() || parsed.userId == "未读取到") "未读取到账号" else "UID ${parsed.userId}",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    val modeTint = if (full) warningColor else infoColor
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = modeTint.copy(alpha = .12f),
                                        border = BorderStroke(.6.dp, modeTint.copy(alpha = .32f)),
                                    ) {
                                        Text(
                                            if (full) "明文可见" else "已脱敏",
                                            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = modeTint,
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OverviewStatusPill(
                                        label = if (parsed.hasCookie) "Cookie 已读取" else "Cookie 未读取",
                                        tint = if (parsed.hasCookie) successColor else warningColor,
                                    )
                                    if (parsed.riskFlagCount > 0 || parsed.rootSummary != null || parsed.bootloaderSummary != null) {
                                        when {
                                            parsed.highRiskCount > 0 -> OverviewStatusPill(
                                                label = "高风险命中 ${parsed.highRiskCount} 项",
                                                tint = errorColor,
                                            )
                                            parsed.mediumRiskCount > 0 -> OverviewStatusPill(
                                                label = "中风险留意 ${parsed.mediumRiskCount} 项",
                                                tint = warningColor,
                                            )
                                            else -> OverviewStatusPill(
                                                label = "无高风险特征",
                                                tint = successColor,
                                            )
                                        }
                                    }
                                    parsed.rootSummary?.let { summary ->
                                        OverviewStatusPill(
                                            label = if (parsed.rootHit) "检出 Root 信号" else summary,
                                            tint = if (parsed.rootHit) errorColor else successColor,
                                        )
                                    }
                                    parsed.bootloaderSummary?.let { summary ->
                                        OverviewStatusPill(
                                            label = "BL: $summary",
                                            tint = if (parsed.bootloaderUnlocked) errorColor else successColor,
                                        )
                                    }
                                    if (parsed.routineActiveLabels.isNotEmpty()) {
                                        OverviewStatusPill(
                                            label = "常规环境: ${parsed.routineActiveLabels.joinToString("/")}",
                                            tint = infoColor,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Semantic Collapsible Group Cards (C1)
                    items(parsed.groups, key = { "cookie-group:${it.id}" }) { group ->
                        val expanded = groupToggles[group.id] ?: group.defaultExpanded
                        val chevronAngle by animateFloatAsState(
                            targetValue = if (expanded) 90f else 0f,
                            animationSpec = tween(150),
                            label = "cookie-group-chevron",
                        )
                        val badgeTint = semanticColor(group.badgeTone)
                        ConsoleSurface {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable(role = Role.Button) { groupToggles[group.id] = !expanded }
                                        .semantics { stateDescription = if (expanded) "已展开" else "已折叠" }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ConsoleIcon("next", Modifier.size(16.dp).rotate(chevronAngle), colors.onSurfaceVariant)
                                    Text(
                                        group.title,
                                        Modifier.weight(1f),
                                        fontSize = 14.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = badgeTint.copy(alpha = .11f),
                                        border = BorderStroke(.5.dp, badgeTint.copy(alpha = .28f)),
                                    ) {
                                        Text(
                                            group.badgeText,
                                            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = badgeTint,
                                        )
                                    }
                                }
                                if (expanded) {
                                    if (group.flagItems.isNotEmpty()) {
                                        HorizontalDivider(
                                            Modifier.padding(horizontal = 14.dp),
                                            thickness = .5.dp,
                                            color = colors.outlineVariant.copy(alpha = .35f),
                                        )
                                        Column(
                                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            group.flagItems.chunked(2).forEach { pair ->
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    pair.forEach { flag ->
                                                        RiskFlagTile(
                                                            item = flag,
                                                            modifier = Modifier.weight(1f),
                                                            onClick = { copyText(flag.key, "${flag.key}: ${flag.value}", "已复制 ${flag.key}") },
                                                        )
                                                    }
                                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                    group.items.forEach { item ->
                                        HorizontalDivider(
                                            Modifier.padding(horizontal = 14.dp),
                                            thickness = .5.dp,
                                            color = colors.outlineVariant.copy(alpha = .35f),
                                        )
                                        DiagKeyValueRow(
                                            item = item,
                                            onClick = { copyText(item.key, item.value, "已复制 ${item.key}") },
                                        )
                                    }
                                    group.rawBlocks.forEach { (blockTitle, blockBody) ->
                                        HorizontalDivider(
                                            Modifier.padding(horizontal = 14.dp),
                                            thickness = .5.dp,
                                            color = colors.outlineVariant.copy(alpha = .35f),
                                        )
                                        Column(
                                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    blockTitle,
                                                    Modifier.weight(1f),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.onSurfaceVariant,
                                                )
                                                Text(
                                                    "复制",
                                                    Modifier.clip(RoundedCornerShape(6.dp))
                                                        .clickable { copyText(blockTitle, blockBody, "已复制 $blockTitle") }
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = infoColor,
                                                )
                                            }
                                            Surface(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(10.dp),
                                                color = colors.surfaceContainer,
                                                border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .35f)),
                                            ) {
                                                SettingsSelectionContainer {
                                                    Text(
                                                        blockBody,
                                                        Modifier.padding(10.dp),
                                                        fontSize = 11.sp,
                                                        lineHeight = 16.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = colors.onSurface,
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

        // Bottom Floating Dock (C1)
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
                                label = if (full) "显示脱敏" else "显示完整",
                                onClick = { full = !full },
                                modifier = modifier.heightIn(min = 42.dp),
                                enabled = !busy && state.fullText != null,
                                style = ConsoleButtonStyle.Secondary,
                                icon = if (full) "mask" else "reveal",
                            )
                        } else {
                            ConsoleActionButton(
                                label = "导出报告",
                                onClick = { showExportDialog = true },
                                modifier = modifier.heightIn(min = 42.dp),
                                enabled = !busy && activeText.isNotBlank(),
                                style = ConsoleButtonStyle.Tool,
                            )
                        }
                    }
                }
            }
        }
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
                        Text(
                            if (full) "导出完整身份诊断" else "导出脱敏身份诊断",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Text(
                            if (full) "当前处于明文模式，报告包含完整账号、Cookie 与设备身份，请仅在本机调试时使用，切勿公开分享。"
                            else "当前处于脱敏模式，账号、Cookie 与敏感标识已自动打码处理。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = if (full) warningColor else colors.onSurfaceVariant,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (tool is SettingsCookieDiagnosticsController) {
                                ConsoleActionButton(
                                    label = "导出为文本文件 (.txt)",
                                    onClick = {
                                        showExportDialog = false
                                        tool.exportReport(controller.activity, activeText)
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                    style = ConsoleButtonStyle.Tool,
                                )
                            }
                            ConsoleActionButton(
                                label = if (full) "复制完整信息到剪贴板" else "复制到剪贴板",
                                onClick = {
                                    showExportDialog = false
                                    copyText("QDHelper 身份诊断", activeText, if (full) "已复制完整信息" else "已复制脱敏信息")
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
                            ) { Text("取消", fontWeight = FontWeight.Medium) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewStatusPill(label: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = .11f),
        border = BorderStroke(.5.dp, tint.copy(alpha = .28f)),
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
        )
    }
}

@Composable
private fun RiskFlagTile(item: DiagKvItem, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val okColor = semanticColor(SemanticTone.Success)
    val infoColor = semanticColor(SemanticTone.Info)
    val warnColor = semanticColor(SemanticTone.Warning)
    val errColor = semanticColor(SemanticTone.Error)
    val (tint, bg, border, labelColor) = when (item.severity) {
        RiskSeverity.High -> Quad(errColor, errColor.copy(alpha = .10f), BorderStroke(.6.dp, errColor.copy(alpha = .34f)), errColor)
        RiskSeverity.Medium -> Quad(warnColor, warnColor.copy(alpha = .10f), BorderStroke(.6.dp, warnColor.copy(alpha = .34f)), warnColor)
        RiskSeverity.Info -> Quad(infoColor, infoColor.copy(alpha = .08f), BorderStroke(.5.dp, infoColor.copy(alpha = .24f)), colors.onSurface)
        RiskSeverity.Clear -> Quad(okColor, colors.surfaceContainer, null, colors.onSurfaceVariant)
    }
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = border,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    item.displayLabel,
                    Modifier.weight(1f),
                    fontSize = 11.sp,
                    fontWeight = if (item.severity != RiskSeverity.Clear) FontWeight.SemiBold else FontWeight.Medium,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(Modifier.size(6.dp).clip(CircleShape).background(tint))
                Text(
                    when (item.severity) {
                        RiskSeverity.High -> "高风险"
                        RiskSeverity.Medium -> "留意"
                        RiskSeverity.Info -> "常规"
                        RiskSeverity.Clear -> item.value
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tint,
                    maxLines = 1,
                )
            }
            Text(
                formatTechnicalBreakable(item.key),
                fontSize = 9.5.sp,
                lineHeight = 12.5.sp,
                fontFamily = FontFamily.Monospace,
                color = colors.onSurfaceVariant.copy(alpha = .78f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun DiagKeyValueRow(item: DiagKvItem, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val valueColor = when (item.severity) {
        RiskSeverity.High -> semanticColor(SemanticTone.Error)
        RiskSeverity.Medium -> semanticColor(SemanticTone.Warning)
        RiskSeverity.Info -> semanticColor(SemanticTone.Info)
        RiskSeverity.Clear -> colors.onSurface
    }
    if (item.isMultiline || item.value.length > 34 || item.value.contains('\n')) {
        Column(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                item.displayLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant,
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(9.dp),
                color = colors.surfaceContainer,
            ) {
                Text(
                    item.value,
                    Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = valueColor,
                )
            }
        }
    } else {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                item.displayLabel,
                Modifier.weight(0.46f),
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.value,
                Modifier.weight(0.54f),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (item.severity != RiskSeverity.Clear) FontWeight.SemiBold else FontWeight.Medium,
                color = valueColor,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class RawDiagSection(val title: String, val body: String)

private fun parseCookieDiagnostics(raw: String): ParsedCookieDiagnostics {
    val sections = splitDiagSections(raw)
    if (sections.isEmpty()) {
        return ParsedCookieDiagnostics("", false, null, false, null, false, 0, 0, emptyList(), 0, emptyList())
    }

    val accountItems = mutableListOf<DiagKvItem>()
    val deviceItems = mutableListOf<DiagKvItem>()
    val riskSummaryItems = mutableListOf<DiagKvItem>()
    val riskFlags = mutableListOf<DiagKvItem>()
    val riskOtherItems = mutableListOf<DiagKvItem>()
    val configItems = mutableListOf<DiagKvItem>()
    val tianyuItems = mutableListOf<DiagKvItem>()
    val rawBlocks = mutableListOf<Pair<String, String>>()
    val extraGroups = mutableListOf<DiagCardGroup>()

    sections.forEach { sec ->
        val t = sec.title
        when {
            t.contains("账号") -> accountItems += parseSectionKv(sec.body)
            t.contains("设备身份") -> deviceItems += parseSectionKv(sec.body)
            t.contains("服务端配置") -> configItems += parseSectionKv(sec.body)
            t.contains("原始 JSON") -> rawBlocks += (t to sec.body.trim())
            t.contains("宿主安全诊断") -> riskSummaryItems += parseSectionKv(sec.body).map { kv ->
                val sev = when {
                    kv.key.contains("Root") && kv.value.contains("检测到") && !kv.value.contains("未检测") -> RiskSeverity.High
                    kv.key.contains("Bootloader") && kv.value.contains("已解锁") -> RiskSeverity.High
                    else -> RiskSeverity.Clear
                }
                kv.copy(severity = sev)
            }
            t.contains("Bootloader") || t.contains("Root") || t.contains("其它宿主诊断") -> {
                parseSectionKv(sec.body).forEach { kv ->
                    if (isBooleanRiskFlag(kv.key, kv.value)) {
                        val active = isPositiveSignal(kv.value)
                        val severity = if (active) classifyActiveFlagRisk(kv.key) else RiskSeverity.Clear
                        riskFlags += kv.copy(
                            displayLabel = riskFlagDisplayLabel(kv.key),
                            isFlag = true,
                            severity = severity,
                        )
                    } else {
                        val sev = if (kv.key in DIRECT_BL_KEYS && looksUnlockedBootloaderValue(kv.value)) {
                            RiskSeverity.High
                        } else {
                            RiskSeverity.Clear
                        }
                        riskOtherItems += kv.copy(severity = sev)
                    }
                }
            }
            t.contains("天御") || t.contains("Turing") -> {
                val parsedKv = parseSectionKv(sec.body)
                if (parsedKv.isEmpty()) {
                    rawBlocks += (t to sec.body.trim())
                } else {
                    tianyuItems += parsedKv
                }
            }
            else -> {
                val kv = parseSectionKv(sec.body)
                if (kv.isNotEmpty()) {
                    extraGroups += DiagCardGroup(
                        id = "extra:$t",
                        title = t,
                        badgeText = "${kv.size} 项",
                        badgeTone = SemanticTone.Info,
                        defaultExpanded = false,
                        items = kv,
                    )
                } else if (sec.body.isNotBlank()) {
                    rawBlocks += (t to sec.body.trim())
                }
            }
        }
    }

    val sortedFlags = riskFlags.sortedWith(compareBy<DiagKvItem> { it.severity.sortRank }.thenBy { it.key })
    val userId = accountItems.firstOrNull { it.key.equals("User-ID", true) }?.value.orEmpty()
    val cookieVal = accountItems.firstOrNull { it.key.equals("Cookie", true) }?.value.orEmpty()
    val hasCookie = cookieVal.isNotBlank() && cookieVal != "未读取到"
    val rootSummary = riskSummaryItems.firstOrNull { it.key.contains("Root") }?.value
    val rootHit = rootSummary?.contains("检测到") == true && !rootSummary.contains("未检测")
    val blSummary = riskSummaryItems.firstOrNull { it.key.contains("Bootloader") }?.value
    val blUnlocked = blSummary?.contains("已解锁") == true

    val highFlagCount = sortedFlags.count { it.severity == RiskSeverity.High }
    val highRiskCount = highFlagCount + (if (blUnlocked) 1 else 0) + (if (rootHit && highFlagCount == 0) 1 else 0)
    val mediumRiskCount = sortedFlags.count { it.severity == RiskSeverity.Medium }
    val routineActiveLabels = sortedFlags
        .filter { it.severity == RiskSeverity.Info }
        .map { it.displayLabel }
        .distinct()

    val groups = buildList {
        if (accountItems.isNotEmpty()) {
            add(
                DiagCardGroup(
                    id = "account",
                    title = "账号与会话",
                    badgeText = "${accountItems.size} 项",
                    badgeTone = if (hasCookie) SemanticTone.Info else SemanticTone.Warning,
                    defaultExpanded = true,
                    items = accountItems,
                ),
            )
        }
        if (deviceItems.isNotEmpty()) {
            add(
                DiagCardGroup(
                    id = "device",
                    title = "设备身份与指纹",
                    badgeText = "${deviceItems.size} 项",
                    badgeTone = SemanticTone.Info,
                    defaultExpanded = true,
                    items = deviceItems,
                ),
            )
        }
        val riskAllItems = riskSummaryItems + riskOtherItems
        if (sortedFlags.isNotEmpty() || riskAllItems.isNotEmpty()) {
            val (badgeText, badgeTone) = when {
                highRiskCount > 0 -> "高风险 $highRiskCount 项" to SemanticTone.Error
                mediumRiskCount > 0 -> "留意 $mediumRiskCount 项" to SemanticTone.Warning
                routineActiveLabels.isNotEmpty() -> "无高风险 · 常规 ${routineActiveLabels.size}" to SemanticTone.Success
                sortedFlags.isNotEmpty() -> "${sortedFlags.size} 项正常" to SemanticTone.Success
                else -> "${riskAllItems.size} 项" to SemanticTone.Info
            }
            add(
                DiagCardGroup(
                    id = "risk",
                    title = "风控与环境检测",
                    badgeText = badgeText,
                    badgeTone = badgeTone,
                    defaultExpanded = highRiskCount > 0,
                    items = riskAllItems,
                    flagItems = sortedFlags,
                ),
            )
        }
        if (configItems.isNotEmpty()) {
            add(
                DiagCardGroup(
                    id = "config",
                    title = "服务端配置与接口",
                    badgeText = "${configItems.size} 项",
                    badgeTone = SemanticTone.Info,
                    defaultExpanded = false,
                    items = configItems,
                ),
            )
        }
        addAll(extraGroups)
        if (tianyuItems.isNotEmpty() || rawBlocks.isNotEmpty()) {
            add(
                DiagCardGroup(
                    id = "tianyu",
                    title = "天御与宿主采集明细",
                    badgeText = "${tianyuItems.size + rawBlocks.size} 项",
                    badgeTone = SemanticTone.Info,
                    defaultExpanded = false,
                    items = tianyuItems,
                    rawBlocks = rawBlocks,
                ),
            )
        }
    }

    return ParsedCookieDiagnostics(
        userId = userId,
        hasCookie = hasCookie,
        rootSummary = rootSummary,
        rootHit = rootHit,
        bootloaderSummary = blSummary,
        bootloaderUnlocked = blUnlocked,
        highRiskCount = highRiskCount,
        mediumRiskCount = mediumRiskCount,
        routineActiveLabels = routineActiveLabels,
        riskFlagCount = sortedFlags.size,
        groups = groups,
    )
}

/**
 * Evidence-backed risk tiers aligned with host com.yuewen.nib.Subscript (64 slots) & local audit docs:
 * - High: Root, Xposed/LSPosed, Zygisk, Inline Hook, Frida, suspicious dylib/patch, unlocked Bootloader.
 * - Medium: Multi-box/clone, Emulator/VMOS, Automation/Scrcpy.
 * - Info (never false-alarmed as risk): Accessibility service, ADB debugging, OEM unlock toggle.
 */
private val HIGH_RISK_FLAGS = setOf(
    "IS_ROOT_BY_PATH",
    "IS_ROOT_BY_PACKAGE_NAME",
    "IS_ROOT_BY_MAGISK",
    "IS_ROOT_BY_ATTR",
    "IS_XPOSED_BY_CLASS",
    "IS_XPOSED_BY_STACK",
    "IS_XPOSED_BY_MAPS",
    "IS_XPOSED_BY_CAS",
    "IS_LSP_BY_STACK",
    "IS_CHECK_ZYGISK_BY_MAP",
    "IS_INLINE_BY_FUNCS_ARM",
    "IS_PATCH_BY_RESOURCE_PATH",
    "HAS_SUSPICIOUS_DYLIB",
    "IS_FRIDA_BY_PORT",
    "IS_FRIDA_BY_FD",
    "IS_FRIDA_BY_TASK",
)

private val MEDIUM_RISK_FLAGS = setOf(
    "IS_MULTI_BOX_BY_PKG",
    "IS_MULTI_BOX_BY_FILE_STR",
    "IS_MULTI_BOX_BY_PARENT_DIR",
    "IS_MULTI_BOX_BY_UID",
    "IS_EMULATOR_BY_CPU_INFO",
    "IS_EMULATOR_BY_FILE",
    "IS_EMULATOR_BY_ETH0",
    "IS_VMOS_BY_WIFI",
    "IS_VMOS_BY_PACKAGE_NAME",
    "IS_VMOS_BY_PROPERTY",
    "IS_AUTO_JS_BY_ACCESSIBILITY",
    "IS_UIAUTOMATOR_BY_PKG",
    "IS_ATX",
    "IS_SCRCPY_BY_NET_STAT",
    "IS_APP_TOOL_BY_PKG",
)

private val ROUTINE_ENV_FLAGS = setOf(
    "IS_ACCESSIBILITY_ENABLE",
    "IS_ADB_BY_SYSTEM_PROPERTIES",
    "SYS_OEM_UNLOCK_ALLOWED",
)

private val DIRECT_BL_KEYS = setOf(
    "RO_SECUREBOOT_LOCKSTATE",
    "RO_BOOT_FLASH_LOCKED",
    "VENDOR_BOOT_VBMETA_DEVICE_STATE",
    "VENDOR_BOOT_VERIFIEDBOOTSTATE",
    "RO_BOOT_VBMETA_DEVICE_STATE",
    "ANDROIDBOOT_VERIFIEDSTATE",
)

private fun classifyActiveFlagRisk(key: String): RiskSeverity = when (key) {
    in HIGH_RISK_FLAGS -> RiskSeverity.High
    in MEDIUM_RISK_FLAGS -> RiskSeverity.Medium
    in ROUTINE_ENV_FLAGS -> RiskSeverity.Info
    else -> RiskSeverity.Medium
}

private fun looksUnlockedBootloaderValue(value: String): Boolean {
    val norm = value.trim().lowercase()
    return norm.contains("orange") || norm.contains("unlocked") || norm.contains("unverified") || norm == "0" || norm == "false"
}

private fun riskFlagDisplayLabel(key: String): String = when (key) {
    "IS_ROOT_BY_PATH" -> "Root(路径)"
    "IS_ROOT_BY_PACKAGE_NAME" -> "Root(包名)"
    "IS_ROOT_BY_MAGISK" -> "Root(Magisk)"
    "IS_ROOT_BY_ATTR" -> "Root(属性)"
    "IS_XPOSED_BY_CLASS" -> "Xposed(类)"
    "IS_XPOSED_BY_STACK" -> "Xposed(栈)"
    "IS_XPOSED_BY_MAPS" -> "Xposed(maps)"
    "IS_XPOSED_BY_CAS" -> "Xposed(CAS)"
    "IS_LSP_BY_STACK" -> "LSPosed(栈)"
    "IS_CHECK_ZYGISK_BY_MAP" -> "Zygisk(maps)"
    "IS_INLINE_BY_FUNCS_ARM" -> "Inline Hook"
    "IS_PATCH_BY_RESOURCE_PATH" -> "资源重打包"
    "HAS_SUSPICIOUS_DYLIB" -> "可疑动态库"
    "IS_FRIDA_BY_PORT" -> "Frida(端口)"
    "IS_FRIDA_BY_FD" -> "Frida(FD)"
    "IS_FRIDA_BY_TASK" -> "Frida(线程)"
    "IS_MULTI_BOX_BY_PKG" -> "多开(包名)"
    "IS_MULTI_BOX_BY_FILE_STR" -> "多开(路径)"
    "IS_MULTI_BOX_BY_PARENT_DIR" -> "多开(目录)"
    "IS_MULTI_BOX_BY_UID" -> "多开(UID)"
    "IS_EMULATOR_BY_CPU_INFO" -> "模拟器(CPU)"
    "IS_EMULATOR_BY_FILE" -> "模拟器(文件)"
    "IS_EMULATOR_BY_ETH0" -> "模拟器(网卡)"
    "IS_VMOS_BY_WIFI" -> "VMOS(Wi-Fi)"
    "IS_VMOS_BY_PACKAGE_NAME" -> "VMOS(包名)"
    "IS_VMOS_BY_PROPERTY" -> "VMOS(属性)"
    "IS_AUTO_JS_BY_ACCESSIBILITY" -> "AutoJS"
    "IS_UIAUTOMATOR_BY_PKG" -> "UIAutomator"
    "IS_ATX" -> "ATX 自动化"
    "IS_SCRCPY_BY_NET_STAT" -> "Scrcpy 投屏"
    "IS_APP_TOOL_BY_PKG" -> "调试工具包"
    "IS_ACCESSIBILITY_ENABLE" -> "无障碍"
    "IS_ADB_BY_SYSTEM_PROPERTIES" -> "ADB 调试"
    else -> key.removePrefix("IS_")
}

private val sectionHeaderRegex = Regex("^——\\s*(.+?)\\s*——$")

private fun splitDiagSections(raw: String): List<RawDiagSection> {
    if (raw.isBlank()) return emptyList()
    val result = mutableListOf<RawDiagSection>()
    var currentTitle: String? = null
    val buffer = StringBuilder()
    raw.lineSequence().forEach { line ->
        val match = sectionHeaderRegex.matchEntire(line.trim())
        if (match != null) {
            currentTitle?.let { result += RawDiagSection(it, buffer.toString().trim()) }
            currentTitle = match.groupValues[1].trim()
            buffer.clear()
        } else if (currentTitle != null) {
            if (buffer.isNotEmpty()) buffer.append('\n')
            buffer.append(line)
        }
    }
    currentTitle?.let { result += RawDiagSection(it, buffer.toString().trim()) }
    return result
}

private fun parseSectionKv(body: String): List<DiagKvItem> {
    if (body.isBlank()) return emptyList()
    val lines = body.lines()
    val result = mutableListOf<DiagKvItem>()
    var i = 0
    while (i < lines.size) {
        val trimmed = lines[i].trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        val sepIndex = indexOfKeySeparator(trimmed)
        if (sepIndex > 0) {
            val key = trimmed.substring(0, sepIndex).trim()
            val inlineVal = trimmed.substring(sepIndex + 1).trim()
            if (inlineVal.isNotEmpty()) {
                val multi = key.equals("Cookie", true) || key.equals("User-Agent", true) || inlineVal.length > 42
                result += DiagKvItem(key = key, value = inlineVal, isMultiline = multi)
                i++
            } else {
                val valLines = mutableListOf<String>()
                var j = i + 1
                while (j < lines.size) {
                    val next = lines[j].trim()
                    if (next.isEmpty()) break
                    if (indexOfKeySeparator(next) > 0 && valLines.isNotEmpty()) break
                    valLines += next
                    j++
                }
                val joined = valLines.joinToString("\n").ifBlank { "未返回" }
                val multi = key.equals("Cookie", true) || key.equals("User-Agent", true) || joined.length > 42 || joined.contains('\n')
                result += DiagKvItem(key = key, value = joined, isMultiline = multi)
                i = j
            }
        } else {
            result += DiagKvItem(key = "说明", value = trimmed, isMultiline = trimmed.length > 34)
            i++
        }
    }
    return result
}

private fun indexOfKeySeparator(line: String): Int {
    val cn = line.indexOf('：')
    val en = line.indexOf(':')
    val idx = when {
        cn > 0 && en > 0 -> minOf(cn, en)
        cn > 0 -> cn
        en > 0 -> en
        else -> -1
    }
    if (idx <= 0) return -1
    val key = line.substring(0, idx)
    if (key.contains("://") || key.startsWith("http")) return -1
    return idx
}

private fun isBooleanRiskFlag(key: String, value: String): Boolean {
    val norm = value.trim().lowercase()
    val isBool = norm == "0" || norm == "1" || norm == "true" || norm == "false"
    return isBool && (key.startsWith("IS_") || key.startsWith("HAS_"))
}

private fun isPositiveSignal(value: String): Boolean {
    val norm = value.trim().lowercase()
    return norm == "1" || norm == "true"
}
