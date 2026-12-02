package com.xiyunmn.qdhelper.settings.ui.compose.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.xiyunmn.qdhelper.settings.api.SettingsDocumentState
import com.xiyunmn.qdhelper.settings.api.SettingsRow
import com.xiyunmn.qdhelper.settings.api.SettingsFontEffectsController
import com.xiyunmn.qdhelper.settings.ui.compose.component.*
import com.xiyunmn.qdhelper.settings.ui.compose.editor.ManagedListEditor
import com.xiyunmn.qdhelper.settings.ui.compose.editor.FontEffectsScreen
import com.xiyunmn.qdhelper.settings.ui.compose.editor.QuickShieldRuleEditor
import com.xiyunmn.qdhelper.settings.ui.compose.editor.StartupImageSetting
import com.xiyunmn.qdhelper.settings.ui.compose.editor.PageCustomizationScreen
import com.xiyunmn.qdhelper.settings.ui.compose.navigation.SettingsEntry
import com.xiyunmn.qdhelper.settings.ui.compose.presentation.SettingsPageBlock
import com.xiyunmn.qdhelper.settings.ui.compose.presentation.settingsPageBlocks
import com.xiyunmn.qdhelper.settings.ui.compose.presentation.startupInputGroups
import com.xiyunmn.qdhelper.settings.ui.compose.row.SettingsRowRenderer
import com.xiyunmn.qdhelper.settings.ui.compose.row.GroupedFeatureSetting
import com.xiyunmn.qdhelper.settings.ui.compose.row.groupedFeatureRows
import com.xiyunmn.qdhelper.settings.ui.compose.state.SettingsController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsPage(entry: SettingsEntry, controller: SettingsController, edit: (SettingsRow) -> Unit) {
    val catalog = controller.catalog
    if (entry.destination == "page-customization") {
        PageCustomizationTabs(entry, controller)
        return
    }
    val rows = catalog.rowsFor(entry.destination)
    if (entry.destination == "font-effects") {
        FontEffectsScreen(rows.filterIsInstance<SettingsRow.Action>().single().tool as SettingsFontEffectsController, controller)
        return
    }
    if (entry.destination == "font-library") {
        ManagedListEditor(rows.filterIsInstance<SettingsRow.ManagedList>().single(), controller) { edit(catalog.rows.getValue("reader-font.manager-clear")) }
        return
    }
    if (entry.destination in setOf("mine", "selection", "detail-layout")) {
        PageCustomizationScreen(rows.filterIsInstance<SettingsRow.PageCustomization>().single(), controller, rows.filter { it !is SettingsRow.PageCustomization })
        return
    }
    val glassTabs = remember { listOf("main" to "主界面", "detail" to "详情页", "directory" to "目录页") }
    val glassPlace = entry.selectedTab ?: "main"
    LaunchedEffect(entry.focusRow) {
        if (entry.destination == "glass") {
            entry.focusRow?.split('.')?.getOrNull(1)?.takeIf { target -> glassTabs.any { it.first == target } }
                ?.let { entry.selectedTab = it }
        }
    }
    val blocks = remember(catalog, entry.destination, glassPlace) { settingsPageBlocks(catalog, entry.destination, glassPlace) }
    val target = entry.focusRow
    LaunchedEffect(target, glassPlace) {
        if (target != null) {
            val index = blocks.indexOfFirst { block ->
                block.rows.any { it.id == target } ||
                    block.special == "backup" && catalog.rowsFor("backup").any { it.id == target } ||
                    block.special == "shield-entry" && target == "book-shield.enabled" ||
                    block.links.contains("shield-yaml") && target == "book-shield.file-editor-link"
            }
            if (index >= 0) entry.scroll.animateScrollToItem(index)
        }
    }
    ScrollToTopContainer(entry.scroll, Modifier.imePadding()) {
        LazyColumn(Modifier.fillMaxSize(), state = entry.scroll,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(blocks, key = { it.id }, contentType = { if (it.special != null) it.special else if (it.rows.isNotEmpty()) "group" else "links" }) { block ->
                when {
                    block.rows.isNotEmpty() -> SettingsGroup(block, entry, controller, edit)
                    block.links.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        block.links.forEach { id -> key(id) { DestinationCard(id, controller) } }
                    }
                    else -> when (block.special) {
                        "resolver" -> ConsoleSurface { ResolverSummary(controller) }
                        "shield-overview" -> ShieldOverview(controller)
                        "shield-entry" -> ConsoleSurface {
                            Column {
                                Row(Modifier.fillMaxWidth().clickable { controller.openDestination("shield") }.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    IconTile("shield")
                                    Column(Modifier.weight(1f)) {
                                        Text("书籍屏蔽", style = MaterialTheme.typography.titleMedium)
                                        Text("规则、范围与最近统计", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Chevron()
                                }
                                val row = catalog.rows.getValue("book-shield.enabled") as SettingsRow.Toggle
                                SettingLine("启用屏蔽", onClick = { controller.toggle(row, !controller.boolean(row.key)) }) {
                                    Switch(controller.boolean(row.key), { controller.toggle(row, it) })
                                }
                                Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                                    ConsoleActionGrid(2) { index, modifier ->
                                        if (index == 0) {
                                            ConsoleActionButton("快速规则", { entry.expanded["quick-rules"] = entry.expanded["quick-rules"] != true },
                                                modifier, style = ConsoleButtonStyle.Tool,
                                                trailingIcon = if (entry.expanded["quick-rules"] == true) "up" else "down")
                                        } else {
                                            ConsoleActionButton("完整 YAML", { controller.openDestination("shield-yaml") }, modifier, style = ConsoleButtonStyle.Secondary)
                                        }
                                    }
                                }
                                if (entry.expanded["quick-rules"] == true) {
                                    QuickShieldRuleEditor(catalog.rowsFor("shield-quick"), controller, entry.focusRow)
                                }
                            }
                        }
                        "backup" -> ConsoleSurface {
                            Column {
                                GroupHeading("配置与规则", "backup")
                                val backupRows = catalog.rowsFor("backup")
                                Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                                    ConsoleActionGrid(backupRows.size) { index, modifier ->
                                        val row = backupRows[index]
                                        val label = when (row.id) {
                                            "maintenance.export-book-shield-rules" -> "导出屏蔽规则"
                                            "maintenance.import-book-shield-rules" -> "导入屏蔽规则"
                                            else -> row.title
                                        }
                                        ConsoleActionButton(label, { edit(row) }, modifier,
                                            style = if (row.id.contains("import")) ConsoleButtonStyle.Secondary else ConsoleButtonStyle.Tool)
                                    }
                                }
                            }
                        }
                        "glass-tabs" -> ConsoleTabs(glassTabs, glassPlace, { entry.selectedTab = it })
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeading(
    title: String,
    iconId: String,
    colorCategory: String = iconId,
    expanded: Boolean? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                    .semantics { if (expanded != null) stateDescription = if (expanded) "已展开" else "已折叠" }
                else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ConsoleIcon(iconId, Modifier.size(20.dp), categoryAccent(colorCategory))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (expanded != null) ConsoleIcon(if (expanded) "up" else "down", Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun groupHeadingIcon(blockId: String, fallbackDestination: String): Pair<String, String> = when (blockId) {
    "group:reader-clean" -> blockId to "reading"
    "group:copy" -> blockId to "reading"
    "group:background" -> blockId to "reading"
    "group:fonts" -> blockId to "font-library"
    "group:splash" -> blockId to "interface"
    "group:bookshelf" -> blockId to "interface"
    "group:navigation" -> blockId to "interface"
    "group:detail-tools" -> blockId to "content"
    "group:profile" -> blockId to "content"
    "group:images" -> blockId to "content"
    "group:cards" -> blockId to "content"
    "group:media-export" -> blockId to "content"
    "group:automation" -> blockId to "account"
    "group:read-time" -> blockId to "account"
    "group:welfare" -> blockId to "account"
    "group:lookup" -> blockId to "account"
    "group:reports" -> blockId to "privacy"
    "group:dns" -> blockId to "privacy"
    "group:dialogs" -> blockId to "privacy"
    "group:probes" -> blockId to "probes"
    "maintenance:clear" -> blockId to "tools"
    else -> fallbackDestination to fallbackDestination
}

@Composable
private fun SettingsGroup(block: SettingsPageBlock, entry: SettingsEntry, controller: SettingsController, edit: (SettingsRow) -> Unit) {
    val focus = entry.focusRow
    val quickRules = block.special == "quick-rules"
    LaunchedEffect(focus) { if (block.rows.any { it.id == focus }) entry.expanded[block.id] = true }
    val expanded = entry.expanded[block.id] == true || block.rows.any { it.id == focus }
    val visible = if (expanded) block.rows else block.rows.take(block.previewRows)
    val albumActions = visible.filter { it.id in setOf("startup.local-pick", "startup.local-clear") }
    val logActions = visible.filter { it.id in setOf("diagnostics.export-logs", "diagnostics.clear-logs") }
    val groupedInputs = startupInputGroups.filterKeys { parent -> visible.any { it.id == parent } }
    val inputIds = groupedInputs.values.flatten().toSet()
    val featureGroups = groupedFeatureRows.filterKeys { parent -> visible.any { it.id == parent } }
    val childIds = featureGroups.values.flatten().toSet()
    val rendered = visible.filterNot { it.id in childIds || it.id in inputIds || albumActions.size == 2 && it.id == "startup.local-clear" ||
        logActions.size == 2 && it.id == "diagnostics.clear-logs" }
    ConsoleSurface {
        Column {
            if (quickRules) {
                SettingLine(block.title, if (expanded) null else "作者、书名、分类与书号",
                    onClick = { entry.expanded[block.id] = !expanded }) {
                    ConsoleIcon(if (expanded) "up" else "down", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (expanded) QuickShieldRuleEditor(block.rows, controller, focus)
            } else {
                if (block.title.isNotBlank()) {
                    val (headingIcon, headingColor) = groupHeadingIcon(block.id, entry.destination)
                    if (block.rows.size > block.previewRows) GroupHeading(block.title, headingIcon, headingColor, expanded) { entry.expanded[block.id] = !expanded }
                    else GroupHeading(block.title, headingIcon, headingColor)
                }
                block.links.forEach { id ->
                    val destination = controller.catalog.destinations.getValue(id)
                    SettingLine(destination.title, destination.summary, onClick = { controller.openDestination(id) }) { Chevron() }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
                }
                rendered.forEachIndexed { index, row ->
                    key(row.id) {
                        val requester = remember { BringIntoViewRequester() }
                        val actions = when (row.id) {
                            "startup.sync" -> listOf(row)
                            "startup.local-pick" -> albumActions
                            "diagnostics.export-logs" -> logActions
                            else -> emptyList()
                        }.filterIsInstance<SettingsRow.Action>()
                        val inputs = groupedInputs[row.id].orEmpty().map { controller.catalog.rows.getValue(it) as SettingsRow.TextInput }
                        val focused = focus == row.id || actions.any { it.id == focus } || inputs.any { it.id == focus }
                        LaunchedEffect(focused) {
                            if (focused) {
                                // First the lazy list mounts this group, then locate the individual row.
                                delay(280)
                                requester.bringIntoView()
                                delay(1600)
                                if (entry.focusRow == focus) entry.focusRow = null
                            }
                        }
                        Box(Modifier.fillMaxWidth().bringIntoViewRequester(requester).settingsFocusHighlight(focused)) {
                            if (row.id in featureGroups) GroupedFeatureSetting(row,
                                featureGroups.getValue(row.id).mapNotNull { id -> visible.firstOrNull { it.id == id } }, controller, edit)
                            else if (inputs.isNotEmpty()) StartupImageSetting(row as SettingsRow.Toggle, inputs, controller)
                            else if (row.id == "diagnostics.export-logs") LogFileActions(actions, edit)
                            else if (actions.isNotEmpty()) StartupImageActions(actions, controller, edit)
                            else SettingsRowRenderer(row, controller, edit)
                        }
                        val nextRowId = rendered.getOrNull(index + 1)?.id
                        val startupChild = row.id == "startup.dark-logo" && nextRowId == "startup.sync" ||
                            row.id == "startup.local-enabled" && nextRowId == "startup.local-pick"
                        if (nextRowId != null && !startupChild) HorizontalDivider(Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
                    }
                }
            }
            if (!quickRules && block.rows.size > block.previewRows) {
                val expandColor = semanticColor(SemanticTone.Info)
                TextButton(
                    { entry.expanded[block.id] = !expanded },
                    Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = expandColor),
                ) {
                    Text(if (expanded) "收起" else "展开其余 ${block.rows.size - visible.size} 项")
                    Spacer(Modifier.width(6.dp))
                    ConsoleIcon(if (expanded) "up" else "down", Modifier.size(16.dp), expandColor)
                }
            }
        }
    }
}

@Composable
private fun LogFileActions(actions: List<SettingsRow.Action>, edit: (SettingsRow) -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        ConsoleActionGrid(actions.size) { index, modifier ->
            val row = actions[index]
            ConsoleActionButton(row.title, { edit(row) }, modifier,
                tone = if (row.id == "diagnostics.clear-logs") SemanticTone.Error else SemanticTone.Info)
        }
    }
}

@Composable
private fun StartupImageActions(actions: List<SettingsRow.Action>, controller: SettingsController, edit: (SettingsRow) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConsoleActionGrid(actions.size) { index, modifier ->
            val row = actions[index]
            ConsoleActionButton(
                when (row.id) {
                    "startup.sync" -> "同步启动图"
                    "startup.local-pick" -> "从相册选择"
                    else -> "清除相册图"
                },
                { edit(row) }, modifier, enabled = controller.dependency(row) == null,
                tone = if (row.id == "startup.local-clear") SemanticTone.Error else SemanticTone.Info,
            )
        }
        Text(if (actions.first().id == "startup.sync") "同步当前图片源，供下次冷启动使用。"
            else "选图后可旋转、裁剪；清除会关闭相册启动图。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ShieldOverview(controller: SettingsController) {
    val document = controller.catalog.rows.getValue("book-shield.document-editor") as SettingsRow.DocumentEditor
    val context = controller.activity.applicationContext
    val state by produceState<SettingsDocumentState?>(null, controller.revision.intValue) {
        value = withContext(Dispatchers.IO) { runCatching { document.controller.state(context) }.getOrNull() }
    }
    val data = state
    ConsoleSurface {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("规则概览", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(data?.let { "${it.ruleCount} 条规则" } ?: "读取中", style = MaterialTheme.typography.labelLarge, color = semanticColor(SemanticTone.Info))
            }
            if (data != null) {
                val entries = data.ruleBreakdown.entries.toList()
                // Data visualization exception: 6 distinct chart hues matching all 6 rule breakdown dimensions.
                val accents = listOf(
                    iconPaletteColor(SettingsIconColor.Green),
                    iconPaletteColor(SettingsIconColor.Blue),
                    iconPaletteColor(SettingsIconColor.Violet),
                    iconPaletteColor(SettingsIconColor.Amber),
                    iconPaletteColor(SettingsIconColor.Teal),
                    iconPaletteColor(SettingsIconColor.Rose),
                )
                if (data.ruleCount > 0) Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                    entries.forEachIndexed { index, value -> if (value.value > 0) Box(Modifier.weight(value.value.toFloat()).fillMaxHeight().background(accents[index % accents.size])) }
                } else Text("尚未添加规则", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                entries.chunked(3).forEachIndexed { rowIdx, chunk ->
                    Row(Modifier.fillMaxWidth()) {
                        chunk.forEachIndexed { colIdx, value ->
                            val accent = accents[(rowIdx * 3 + colIdx) % accents.size]
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(value.value.toString(), style = MaterialTheme.typography.titleLarge, color = accent)
                                Text(value.key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (data.dirty) Text("有未保存的 YAML 草稿", color = semanticColor(SemanticTone.Warning), style = MaterialTheme.typography.bodySmall)
                data.errorMessage?.let { Text(it, color = semanticColor(SemanticTone.Error), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
