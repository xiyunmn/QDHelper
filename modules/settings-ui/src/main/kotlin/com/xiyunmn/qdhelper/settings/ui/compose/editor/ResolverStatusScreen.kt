package com.xiyunmn.qdhelper.settings.ui.compose.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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

private enum class ResolverFilter { All, Unresolved, Multiple, Resolved }

private data class ResolverDomainGroup(
    val domain: String,
    val label: String,
    val rules: List<SettingsResolverRuleItem>,
    val unresolvedCount: Int,
)

private data class EnvBadge(
    val label: String,
    val positive: Boolean = false,
)

@Composable
internal fun ResolverStatusScreen(
    tool: SettingsResolverStatusController,
    controller: SettingsController,
) {
    val entry = LocalSettingsEntry.current
    val focusManager = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val infoColor = semanticColor(SemanticTone.Info)
    val successColor = semanticColor(SemanticTone.Success)
    val warningColor = semanticColor(SemanticTone.Warning)
    val errorColor = semanticColor(SemanticTone.Error)

    var state by remember(tool) { mutableStateOf(tool.resolverState(controller.appContext)) }
    var busy by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(ResolverFilter.All) }
    var query by remember { mutableStateOf("") }
    var showExportDialog by remember { mutableStateOf(false) }
    var expandedRuleId by remember { mutableStateOf<String?>(null) }
    val groupToggles = remember { mutableStateMapOf<String, Boolean>() }
    val sink = remember { SettingsResultSink<SettingsToolResult>() }
    var request by remember { mutableStateOf<AutoCloseable?>(null) }

    fun copyText(label: String, text: String, @Suppress("UNUSED_PARAMETER") toast: String) {
        controller.activity.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, text))
            ?: controller.notify("无法访问剪贴板")
    }

    fun rescan() {
        if (busy) return
        busy = true
        request?.close()
        request = runCatching { tool.execute(controller.activity, "rescan", emptyMap(), sink::deliver) }.getOrElse {
            busy = false
            controller.notify("操作未完成：${it.javaClass.simpleName}")
            null
        }
    }

    DisposableEffect(tool) {
        sink.consumer = { result ->
            busy = false
            state = tool.resolverState(controller.appContext)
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
                    runCatching { tool.resolverState(controller.appContext) }.getOrNull()
                }
                if (updated != null) state = updated
            }
        }
    }

    val unresolvedTotal = remember(state) { (state.total - state.success).coerceAtLeast(0) }
    val multipleTotal = remember(state) { state.rules.count { it.multiple } }
    val envBadges = remember(state.environment) { parseEnvironmentBadges(state.environment) }
    val groups = remember(state.rules, filter, query) {
        val kw = query.trim().lowercase()
        val matched = state.rules.filter { rule ->
            val filterPass = when (filter) {
                ResolverFilter.All -> true
                ResolverFilter.Unresolved -> !rule.resolved
                ResolverFilter.Multiple -> rule.multiple
                ResolverFilter.Resolved -> rule.resolved
            }
            if (!filterPass) return@filter false
            if (kw.isEmpty()) return@filter true
            rule.id.lowercase().contains(kw) ||
                rule.purpose.lowercase().contains(kw) ||
                rule.matchedNames.any { it.lowercase().contains(kw) }
        }
        matched.groupBy { ruleDomain(it.id) }
            .map { (domain, rules) ->
                val sortedRules = rules.sortedWith(compareBy<SettingsResolverRuleItem> { it.resolved }.thenBy { it.id })
                ResolverDomainGroup(
                    domain = domain,
                    label = resolverDomainLabel(domain),
                    rules = sortedRules,
                    unresolvedCount = sortedRules.count { !it.resolved },
                )
            }
            .sortedWith(compareByDescending<ResolverDomainGroup> { it.unresolvedCount > 0 }.thenBy { it.domain })
    }
    val autoExpandAll = query.isNotBlank() || filter == ResolverFilter.Unresolved || filter == ResolverFilter.Multiple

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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 1. Compact Health Summary Card (K1-B)
                item("summary") {
                    val hasIssue = state.unavailableReason != null || unresolvedTotal > 0
                    val statusTint = when {
                        state.unavailableReason != null -> errorColor
                        unresolvedTotal > 0 || !state.prewarmAttempted -> warningColor
                        else -> successColor
                    }
                    val progress = if (state.total > 0) (state.success.toFloat() / state.total.toFloat()).coerceIn(0f, 1f) else 0f
                    ConsoleSurface {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "宿主规则命中",
                                        fontSize = 11.5.sp,
                                        color = colors.onSurfaceVariant,
                                    )
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(
                                            state.success.toString(),
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = statusTint,
                                        )
                                        Text(
                                            "/ ${state.total}",
                                            Modifier.padding(bottom = 2.dp),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                                val badgeText = when {
                                    state.unavailableReason != null -> "DexKit 不可用"
                                    unresolvedTotal > 0 -> "$unresolvedTotal 条未解析"
                                    state.prewarmAttempted -> "✓ 已执行预热"
                                    else -> "尚未预热"
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = statusTint.copy(alpha = .12f),
                                    border = BorderStroke(.6.dp, statusTint.copy(alpha = .32f)),
                                ) {
                                    Text(
                                        badgeText,
                                        Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = statusTint,
                                    )
                                }
                            }

                            Box(
                                Modifier.fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.surfaceContainer),
                            ) {
                                Box(
                                    Modifier.fillMaxWidth(progress)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (hasIssue) statusTint else successColor),
                                )
                            }

                            if (envBadges.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    envBadges.forEach { badge ->
                                        val bg = if (badge.positive) successColor.copy(alpha = .11f) else colors.surfaceContainer
                                        val fg = if (badge.positive) successColor else colors.onSurfaceVariant
                                        val border = if (badge.positive) BorderStroke(.5.dp, successColor.copy(alpha = .28f)) else null
                                        Surface(shape = RoundedCornerShape(999.dp), color = bg, border = border) {
                                            Text(
                                                badge.label,
                                                Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = fg,
                                            )
                                        }
                                    }
                                }
                            }

                            if (state.fingerprint.isNotBlank()) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = colors.surfaceContainer,
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clickable { copyText("宿主指纹", state.fingerprint, "已复制宿主指纹") }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            "指纹",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurfaceVariant,
                                        )
                                        Text(
                                            abbreviateFingerprint(state.fingerprint),
                                            Modifier.weight(1f),
                                            fontSize = 11.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "复制",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = infoColor,
                                        )
                                    }
                                }
                            }

                            state.unavailableReason?.takeIf { it.isNotBlank() }?.let { reason ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = errorColor.copy(alpha = .10f),
                                    border = BorderStroke(.6.dp, errorColor.copy(alpha = .28f)),
                                ) {
                                    Text(
                                        reason,
                                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        fontSize = 12.sp,
                                        color = errorColor,
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Filter Search Input
                item("search") {
                    ConsoleTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("筛选规则 ID、用途或方法签名…", fontSize = 13.sp) },
                        leadingIcon = { ConsoleIcon("search", Modifier.size(17.dp), LocalContentColor.current) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                ConsoleIconButton("close", "清空筛选") { query = "" }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    )
                }

                // 3. Status Filter Chips
                item("filters") {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ResolverFilterChip(
                            label = "全部 ${state.total}",
                            selected = filter == ResolverFilter.All,
                            accent = infoColor,
                            onClick = { filter = ResolverFilter.All },
                        )
                        ResolverFilterChip(
                            label = "未解析 $unresolvedTotal",
                            selected = filter == ResolverFilter.Unresolved,
                            accent = if (unresolvedTotal > 0) warningColor else infoColor,
                            onClick = { filter = ResolverFilter.Unresolved },
                        )
                        ResolverFilterChip(
                            label = "多目标规则 $multipleTotal",
                            selected = filter == ResolverFilter.Multiple,
                            accent = infoColor,
                            onClick = { filter = ResolverFilter.Multiple },
                        )
                        ResolverFilterChip(
                            label = "已解析 ${state.success}",
                            selected = filter == ResolverFilter.Resolved,
                            accent = successColor,
                            onClick = { filter = ResolverFilter.Resolved },
                        )
                    }
                }

                // 4. Grouped Domain Cards
                if (groups.isEmpty()) {
                    item("empty") {
                        ConsoleSurface {
                            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    if (state.rules.isEmpty()) "暂无规则解析记录" else "没有匹配的规则条目",
                                    fontSize = 13.sp,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(groups, key = { "group:${it.domain}" }) { group ->
                        val defaultExpanded = autoExpandAll || group.unresolvedCount > 0 || groups.size == 1
                        val expanded = groupToggles[group.domain] ?: defaultExpanded
                        val chevronAngle by animateFloatAsState(
                            targetValue = if (expanded) 90f else 0f,
                            animationSpec = tween(150),
                            label = "resolver-group-chevron",
                        )
                        ConsoleSurface {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable(role = Role.Button) {
                                            groupToggles[group.domain] = !expanded
                                        }
                                        .semantics { stateDescription = if (expanded) "已展开" else "已折叠" }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ConsoleIcon(
                                        "next",
                                        Modifier.size(16.dp).rotate(chevronAngle),
                                        colors.onSurfaceVariant,
                                    )
                                    Row(
                                        Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            group.label,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (group.label != group.domain) {
                                            Text(
                                                group.domain,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    val pillTint = if (group.unresolvedCount > 0) warningColor else successColor
                                    val pillText = if (group.unresolvedCount > 0) {
                                        "${group.rules.size - group.unresolvedCount}/${group.rules.size}"
                                    } else {
                                        "${group.rules.size} 项"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = pillTint.copy(alpha = .11f),
                                        border = BorderStroke(.5.dp, pillTint.copy(alpha = .28f)),
                                    ) {
                                        Text(
                                            pillText,
                                            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = pillTint,
                                        )
                                    }
                                }
                                if (expanded) {
                                    group.rules.forEach { rule ->
                                        HorizontalDivider(
                                            Modifier.padding(horizontal = 14.dp),
                                            thickness = .5.dp,
                                            color = colors.outlineVariant.copy(alpha = .35f),
                                        )
                                        val isRuleExpanded = expandedRuleId == rule.id
                                        val shortId = rule.id.removePrefix("${group.domain}.")
                                        Column(
                                            Modifier.fillMaxWidth()
                                                .clickable { expandedRuleId = if (isRuleExpanded) null else rule.id }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            ) {
                                                Box(
                                                    Modifier.size(7.dp)
                                                        .clip(CircleShape)
                                                        .background(if (rule.resolved) successColor else warningColor),
                                                )
                                                Text(
                                                    shortId,
                                                    Modifier.weight(1f),
                                                    fontSize = 12.5.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.onSurface,
                                                    maxLines = if (isRuleExpanded) 3 else 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                ) {
                                                    if (rule.multiple) {
                                                        Surface(
                                                            shape = RoundedCornerShape(5.dp),
                                                            color = colors.surfaceContainer,
                                                        ) {
                                                            Text(
                                                                "多目标",
                                                                Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                color = colors.onSurfaceVariant,
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        if (!rule.resolved) "未命中" else "${rule.count} 匹配",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (rule.resolved) infoColor else warningColor,
                                                    )
                                                }
                                            }
                                            if (rule.purpose.isNotBlank()) {
                                                Text(
                                                    rule.purpose,
                                                    Modifier.padding(start = 14.dp),
                                                    fontSize = 11.5.sp,
                                                    lineHeight = 16.sp,
                                                    color = colors.onSurfaceVariant,
                                                    maxLines = if (isRuleExpanded) Int.MAX_VALUE else 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            if (isRuleExpanded) {
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = colors.surfaceContainer,
                                                    border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .35f)),
                                                ) {
                                                    Column(
                                                        Modifier.fillMaxWidth().padding(10.dp),
                                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                                    ) {
                                                        Row(
                                                            Modifier.fillMaxWidth(),
                                                            verticalAlignment = Alignment.Top,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Text(
                                                                formatTechnicalBreakable(rule.id),
                                                                Modifier.weight(1f),
                                                                fontSize = 10.5.sp,
                                                                lineHeight = 14.5.sp,
                                                                fontFamily = FontFamily.Monospace,
                                                                color = colors.onSurfaceVariant,
                                                                maxLines = 3,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                            Text(
                                                                "复制签名",
                                                                Modifier.clip(RoundedCornerShape(6.dp))
                                                                    .clickable {
                                                                        val detail = buildString {
                                                                            appendLine(rule.id)
                                                                            if (rule.purpose.isNotBlank()) appendLine(rule.purpose)
                                                                            if (rule.matchedNames.isNotEmpty()) {
                                                                                append(rule.matchedNames.joinToString("\n"))
                                                                            }
                                                                        }.trimEnd()
                                                                        copyText("DexKit 规则签名", detail, "已复制规则签名")
                                                                    }
                                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = infoColor,
                                                            )
                                                        }
                                                        if (rule.multiple) {
                                                            Text(
                                                                "契约允许匹配多个目标 · 当前命中 ${rule.count} 个",
                                                                fontSize = 10.5.sp,
                                                                color = colors.onSurfaceVariant,
                                                            )
                                                        }
                                                        if (rule.matchedNames.isEmpty()) {
                                                            Text(
                                                                "当前未命中宿主符号，可点击底部「重新解析」重试。",
                                                                fontSize = 11.sp,
                                                                color = warningColor,
                                                            )
                                                        } else if (rule.matchedNames.size == 1) {
                                                            SettingsSelectionContainer {
                                                                Text(
                                                                    rule.matchedNames.first(),
                                                                    fontSize = 11.sp,
                                                                    lineHeight = 16.sp,
                                                                    fontFamily = FontFamily.Monospace,
                                                                    color = colors.onSurface,
                                                                )
                                                            }
                                                        } else {
                                                            SettingsSelectionContainer {
                                                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                    rule.matchedNames.forEachIndexed { idx, signature ->
                                                                        if (idx > 0) {
                                                                            HorizontalDivider(
                                                                                thickness = .5.dp,
                                                                                color = colors.outlineVariant.copy(alpha = .42f),
                                                                            )
                                                                        }
                                                                        Row(
                                                                            Modifier.fillMaxWidth(),
                                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                            verticalAlignment = Alignment.Top,
                                                                        ) {
                                                                            DisableSelection {
                                                                                Text(
                                                                                    "${idx + 1}.",
                                                                                    fontSize = 10.5.sp,
                                                                                    lineHeight = 16.sp,
                                                                                    fontFamily = FontFamily.Monospace,
                                                                                    color = colors.onSurfaceVariant,
                                                                                )
                                                                            }
                                                                            Text(
                                                                                signature,
                                                                                Modifier.weight(1f),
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
                            }
                        }
                    }
                }
            }
        }

        // Bottom Floating Action Dock (K1-B)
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
                                enabled = !busy,
                                style = ConsoleButtonStyle.Tool,
                            )
                        } else {
                            ConsoleActionButton(
                                label = if (busy) "解析中…" else "重新解析",
                                onClick = ::rescan,
                                modifier = modifier.heightIn(min = 42.dp),
                                enabled = !busy,
                                style = ConsoleButtonStyle.Primary,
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
                        Text("导出 DexKit 解析报告", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                        Text(
                            "包含宿主运行环境、指纹与全部 ${state.total} 条目标规则的解析签名。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = colors.onSurfaceVariant,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConsoleActionButton(
                                label = "导出为文本文件 (.txt)",
                                onClick = {
                                    showExportDialog = false
                                    tool.exportReport(controller.activity)
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                style = ConsoleButtonStyle.Tool,
                            )
                            ConsoleActionButton(
                                label = "复制到剪贴板",
                                onClick = {
                                    showExportDialog = false
                                    copyText("QDHelper DexKit 解析报告", state.exportText, "已复制解析报告")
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
private fun ResolverFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accent.copy(alpha = .12f) else colors.surfaceContainerLow,
        border = BorderStroke(
            if (selected) .8.dp else .5.dp,
            if (selected) accent.copy(alpha = .35f) else colors.outlineVariant.copy(alpha = .4f),
        ),
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) accent else colors.onSurfaceVariant,
        )
    }
}

private fun parseEnvironmentBadges(raw: String): List<EnvBadge> {
    if (raw.isBlank()) return emptyList()
    return raw.split(';', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { token ->
            val key = token.substringBefore('=').trim()
            val value = token.substringAfter('=', "").trim()
            if (value.isEmpty()) return@mapNotNull EnvBadge(token)
            when (key) {
                "abi" -> EnvBadge(value)
                "process64" -> EnvBadge(if (value.equals("true", true)) "64 位进程" else "32 位进程")
                "apkParts" -> EnvBadge("$value 分包")
                "native" -> EnvBadge(
                    label = if (value.equals("loaded", true)) "Native 已加载" else "Native: $value",
                    positive = value.equals("loaded", true),
                )
                else -> EnvBadge("$key=$value")
            }
        }
}

private fun abbreviateFingerprint(value: String): String {
    val trimmed = value.trim()
    return if (trimmed.length <= 24) trimmed else "${trimmed.take(12)}…${trimmed.takeLast(10)}"
}

private fun ruleDomain(id: String): String = id.substringBefore('.', missingDelimiterValue = "other")

private fun resolverDomainLabel(domain: String): String = when (domain) {
    "account" -> "账号与任务"
    "bookshelf" -> "书架定制"
    "book_shield", "shield" -> "书籍屏蔽"
    "circle" -> "书友圈"
    "content", "content_tools" -> "内容与详情"
    "debug" -> "诊断与探针"
    "dialog", "dialogs" -> "弹窗净化"
    "glass", "glass_bars" -> "液态玻璃"
    "maintenance" -> "维护与备份"
    "navigation" -> "底部导航"
    "network", "network_identity" -> "网络与身份"
    "page", "page_customization" -> "页面定制"
    "read_time", "readtime" -> "阅读时长"
    "reader" -> "阅读体验"
    "reader_font", "font" -> "阅读字体"
    "startup", "splash" -> "启动与开屏"
    "ui" -> "界面与主题"
    "welfare" -> "福利与签到"
    else -> domain
}
