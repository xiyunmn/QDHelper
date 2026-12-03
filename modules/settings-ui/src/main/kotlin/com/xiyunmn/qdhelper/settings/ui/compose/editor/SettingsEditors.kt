package com.xiyunmn.qdhelper.settings.ui.compose.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.xiyunmn.qdhelper.settings.ui.compose.navigation.LocalSettingsEntry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.config.SettingsRuntime
import com.xiyunmn.qdhelper.settings.api.*
import com.xiyunmn.qdhelper.settings.ui.compose.component.*
import com.xiyunmn.qdhelper.settings.ui.compose.state.SettingsController
import com.xiyunmn.qdhelper.settings.ui.compose.state.SettingsResultSink
import com.xiyunmn.qdhelper.settings.ui.readSettingsCsvSelection
import com.xiyunmn.qdhelper.settings.ui.updateSettingsCsvSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

@Composable
internal fun SettingsEditor(row: SettingsRow, controller: SettingsController) {
    when (row) {
        is SettingsRow.DocumentEditor -> DocumentEditor(row, controller)
        is SettingsRow.PageCustomization -> PageCustomizationScreen(row, controller)
        is SettingsRow.ManagedList -> ManagedListEditor(row, controller)
        is SettingsRow.OrderedChoice, is SettingsRow.ParagraphOrder -> ReorderEditor(row, controller)
        is SettingsRow.TextInput, is SettingsRow.SessionTextInput -> TextEditor(row, controller)
        is SettingsRow.DynamicChoice, is SettingsRow.SingleChoice, is SettingsRow.MultiChoice -> {
            val entry = LocalSettingsEntry.current
            ChoiceEditor(row, controller, entry.scroll)
        }
        is SettingsRow.Action -> row.tool?.let { SettingsToolScreen(it, controller) }
        else -> Unit
    }
}

@Composable
private fun TextEditor(row: SettingsRow, controller: SettingsController) {
    val external = when (row) {
        is SettingsRow.TextInput -> controller.string(row.key)
        is SettingsRow.SessionTextInput -> row.valueProvider.value(controller.activity)
        else -> return
    }
    var text by remember(row.id, controller.resetRevision.intValue) { mutableStateOf(external) }
    var invalid by remember(row.id, controller.resetRevision.intValue) { mutableStateOf(false) }
    LaunchedEffect(external) {
        if (!invalid && external != text) {
            text = external
        }
    }
    val single = when (row) { is SettingsRow.TextInput -> row.singleLine; is SettingsRow.SessionTextInput -> row.singleLine; else -> true }
    val hint = when (row) { is SettingsRow.TextInput -> row.hint; is SettingsRow.SessionTextInput -> row.hint; else -> "" }
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(row.summary.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ConsoleTextField(text, { value ->
            text = value
            val validator = when (row) { is SettingsRow.TextInput -> row.validator; is SettingsRow.SessionTextInput -> row.validator; else -> null }
            invalid = validator?.invoke(value) == false
            if (!invalid) when (row) {
                is SettingsRow.TextInput -> if (controller.putString(row.key, value)) row.onChanged?.run(controller.scope, value)
                is SettingsRow.SessionTextInput -> row.onChanged.run(controller.scope, value)
                else -> Unit
            }
        }, Modifier.fillMaxWidth().then(if (!single) Modifier.weight(1f) else Modifier),
            label = { Text(row.title) }, placeholder = { Text(hint) }, singleLine = single, isError = invalid, fillHeight = !single,
            keyboardOptions = if (single) KeyboardOptions(imeAction = ImeAction.Done) else KeyboardOptions.Default,
            keyboardActions = if (single) KeyboardActions(onDone = { focus.clearFocus() }) else KeyboardActions.Default,
            supportingText = { Text(if (invalid) "格式不正确；尚未保存此输入" else "修改自动保存") })
    }
}

@Composable
internal fun ChoiceEditor(row: SettingsRow, controller: SettingsController, scroll: LazyListState = rememberLazyListState(), onNavigate: () -> Unit = {}, modifier: Modifier = Modifier, compact: Boolean = false) {
    val revision = controller.revision.intValue
    // Read external state in composition, not in the cached LazyColumn content builder.
    // The revision must invalidate the snapshot so an open dialog updates after a write.
    val dynamicState = remember(row, revision) {
        (row as? SettingsRow.DynamicChoice)?.let {
            it.controller.items(controller.activity) to it.controller.selectedKey(controller.activity)
        }
    }
    LazyColumn(modifier.fillMaxWidth(), state = scroll, contentPadding = PaddingValues(bottom = if (compact) 8.dp else 12.dp)) {
        if (!row.summary.isNullOrBlank()) item("description") { Text(row.summary.orEmpty(), Modifier.padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 16.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        when (row) {
            is SettingsRow.SingleChoice -> items(row.choices, key = { it.key }) { choice ->
                SettingLine(choice.title, choice.summary, compact = compact, onClick = { controller.putString(row.key, choice.key) }) {
                    RadioButton(controller.string(row.key) == choice.key, { controller.putString(row.key, choice.key) })
                }
            }
            is SettingsRow.MultiChoice -> items(row.choices, key = { it.key }) { choice ->
                val valid = row.choices.map { it.key }
                val selected = readSettingsCsvSelection(controller.string(row.key), valid, row.defaultSelected)
                fun change() {
                    val next = updateSettingsCsvSelection(controller.string(row.key), valid, row.defaultSelected, choice.key, choice.key !in selected)
                    controller.putString(row.key, next.serialized)
                }
                SettingLine(choice.title, choice.summary, compact = compact, onClick = ::change) { Checkbox(choice.key in selected, { change() }) }
            }
            is SettingsRow.DynamicChoice -> {
                val (options, selected) = checkNotNull(dynamicState)
                fun select(key: String?) {
                    val result = row.controller.select(controller.activity, key)
                    if (!result.success) controller.notify(result.message.ifBlank { "更新失败" })
                    controller.refreshValues()
                }
                item("default") { SettingLine(row.defaultChoiceTitle, onClick = { select(null) }) { RadioButton(selected == null, { select(null) }) } }
                items(options, key = { it.key }) { choice -> SettingLine(choice.title, choice.summary, onClick = { select(choice.key) }) { RadioButton(selected == choice.key, { select(choice.key) }) } }
                if (options.isEmpty()) item("empty") { Text(row.emptyText, Modifier.padding(16.dp)) }
                item("library") { SettingLine("共享字体库", "导入、排序和删除字体", onClick = { onNavigate(); controller.navigator.open("font-library") }) { Chevron() } }
            }
            else -> Unit
        }
    }
}

@Composable
internal fun ReorderHandle() {
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center) { ConsoleIcon("drag", Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun ReorderEditor(row: SettingsRow, controller: SettingsController, inline: Boolean = false) {
    val entry = LocalSettingsEntry.current
    var highlight by remember { mutableStateOf<String?>(null) }
    val choices: List<SettingsChoice>
    val orderKey: String
    when (row) {
        is SettingsRow.OrderedChoice -> { choices = row.choices; orderKey = row.orderKey }
        is SettingsRow.ParagraphOrder -> { choices = row.choices; orderKey = row.orderKey }
        else -> return
    }
    val valid = choices.map { it.key }
    val raw = controller.string(orderKey)
    val order = if (row is SettingsRow.ParagraphOrder) row.normalize(raw) else (raw.split(',').map(String::trim).filter { it in valid } + valid).distinct()
    val focus = if (inline) entry.focusChoice else entry.focusRow
    LaunchedEffect(focus) {
        val target = focus ?: return@LaunchedEffect
        val choice = choices.firstOrNull { it.key == target || it.title == target }?.key ?: return@LaunchedEffect
        if (!inline) entry.scroll.animateScrollToItem(order.indexOf(choice).coerceAtLeast(0) + 1)
        highlight = choice
        delay(1700)
        highlight = null
        if (inline) entry.focusChoice = null else entry.focusRow = null
    }
    fun changed() { if (row is SettingsRow.OrderedChoice) row.onChanged?.run(controller.scope); controller.refreshValues() }
    val previewHidden = when (row) {
        is SettingsRow.OrderedChoice -> readSettingsCsvSelection(controller.string(row.hiddenKey), valid).also { if (it.size >= valid.size) it.clear() }
        is SettingsRow.ParagraphOrder -> if (controller.boolean(row.copyEnabledKey)) emptySet() else setOf(row.copyChoiceKey)
        else -> emptySet()
    }
    val dragHost = LocalSettingsDrag.current
    val dragGroup = rememberDragGroup(row.id, order.map { id -> DragItem(id, choices.first { it.key == id }.title) }) { next ->
        val edit = SettingsRuntime.prefs(controller.activity).edit().putString(orderKey, next.joinToString(","))
        if (row is SettingsRow.OrderedChoice) {
            val currentHidden = readSettingsCsvSelection(controller.string(row.hiddenKey), valid).also { if (it.size >= valid.size) it.clear() }
            edit.putBoolean(row.enabledKey, next != valid || currentHidden.isNotEmpty())
        }
        edit.commit().also { success -> if (success) changed() else controller.notify("排序保存失败") }
    }
    val description: @Composable () -> Unit = {
        Column {
            ReorderPreview(choices, dragHost.preview(dragGroup, order), previewHidden, dragHost.activeKey(dragGroup))
            if (!inline && !row.summary.isNullOrBlank()) {
                SemanticText(row.summary.orEmpty(), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
        }
    }
    val itemContent: @Composable (String, Modifier) -> Unit = { key, modifier ->
        val choice = choices.first { it.key == key }
        val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        LaunchedEffect(highlight == key) {
            if (inline && highlight == key) {
                delay(320)
                requester.bringIntoView()
            }
        }
        DragRow(dragGroup, key, modifier.bringIntoViewRequester(requester), trailingExclusion = if (row is SettingsRow.OrderedChoice) 64.dp else 0.dp) {
            Row(Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .settingsFocusHighlight(highlight == key),
                verticalAlignment = Alignment.CenterVertically) {
                ReorderHandle()
                Box(Modifier.weight(1f)) {
                    if (row is SettingsRow.OrderedChoice) {
                        val hidden = readSettingsCsvSelection(controller.string(row.hiddenKey), valid).also { if (it.size >= valid.size) it.clear() }
                        SettingLine(choice.title, choice.summary) {
                            Switch(key !in hidden, { visible ->
                                val next = updateSettingsCsvSelection(hidden.joinToString(","), valid, key = key, selected = !visible)
                                if (next.keys.size >= valid.size) controller.notify("至少保留一项")
                                else {
                                    val customized = order != valid || next.keys.isNotEmpty()
                                    if (SettingsRuntime.prefs(controller.activity).edit().putString(row.hiddenKey, next.serialized).putBoolean(row.enabledKey, customized).commit()) changed()
                                    else controller.notify("保存失败")
                                }
                            })
                        }
                    } else {
                        row as SettingsRow.ParagraphOrder
                        SettingLine(choice.title, if (key == row.copyChoiceKey && !controller.boolean(row.copyEnabledKey)) "复制未开启，仍可调整位置" else choice.summary)
                    }
                }
            }
        }
    }
    if (inline) Column {
        description()
        order.forEach { choice -> key(choice) { itemContent(choice, Modifier) } }
    } else LazyColumn(state = entry.scroll, contentPadding = PaddingValues(12.dp)) {
        item("description") { description() }
        items(order, key = { it }) { key -> itemContent(key, Modifier) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocumentEditor(row: SettingsRow.DocumentEditor, controller: SettingsController) {
    var state by remember { mutableStateOf(row.controller.state(controller.activity)) }
    val editor = remember(row.id) { TextFieldState(state.text) }
    val editResetRevision = remember(row.id) { controller.resetRevision.intValue }
    var saving by remember { mutableStateOf(false) }
    var externalConfirmation by remember { mutableStateOf(false) }
    val sink = remember(row.id) { SettingsResultSink<SettingsDocumentActionResult>() }
    fun syncDraft() {
        // Reset can pop this editor while its exit animation still owns pending input effects.
        if (controller.resetRevision.intValue != editResetRevision) return
        val text = editor.text.toString()
        if (text != state.text) {
            row.controller.updateDraft(text)
            state = state.copy(text = text, dirty = true, errorMessage = null)
        }
    }
    LaunchedEffect(editor) { snapshotFlow { editor.text.toString() }.collect { syncDraft() } }
    // The controller owns the draft across screens; composing never reloads over unsaved input.
    DisposableEffect(row.id) {
        sink.consumer = { result ->
            saving = false
            // Flush input that arrived after the worker finished but before its main-thread reply.
            syncDraft()
            state = row.controller.state(controller.activity)
            if (editor.text.toString() != state.text) editor.edit {
                val previous = selection
                replace(0, length, state.text)
                selection = TextRange(previous.start.coerceIn(0, length), previous.end.coerceIn(0, length))
            }
            controller.notify(result.message)
        }
        onDispose { syncDraft(); sink.close() }
    }
    fun external() {
        syncDraft()
        row.controller.openExternalEditor(controller.activity, sink::deliver)
    }
    fun save() {
        if (saving) return
        syncDraft()
        saving = true
        row.controller.save(controller.activity, sink::deliver)
    }
    val colors = MaterialTheme.colorScheme
    val infoColor = semanticColor(SemanticTone.Info)
    val warningColor = semanticColor(SemanticTone.Warning)
    val errorColor = semanticColor(SemanticTone.Error)
    val docScroll = rememberScrollState()
    var docLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scope = rememberCoroutineScope()
    val currentText = editor.text.toString()
    val sections = remember(currentText) { parseYamlSections(currentText) }
    var activeSectionKey by remember { mutableStateOf<String?>(null) }
    val fileName = remember(state.sourcePath, state.sourceLabel) {
        val raw = state.sourcePath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        raw ?: state.sourceLabel.substringAfterLast('/').ifBlank { "rules.yaml" }
    }
    val compactPath = remember(state.sourcePath, state.sourceLabel) {
        abbreviateDocumentPath(state.sourcePath ?: state.sourceLabel)
    }

    fun copyFilePath() {
        val path = state.sourcePath ?: return
        controller.activity.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("规则文件路径", path))
            ?: controller.notify("无法访问剪贴板")
    }

    val density = LocalDensity.current
    fun jumpToSection(section: YamlSectionAnchor) {
        activeSectionKey = section.key
        val clamped = section.offset.coerceIn(0, editor.text.length)
        editor.edit { selection = TextRange(clamped) }
        val layout = docLayout
        if (layout != null) {
            val visualLine = layout.getLineForOffset(clamped.coerceIn(0, layout.layoutInput.text.length))
            val marginPx = with(density) { 24.dp.toPx() }
            val targetY = (layout.getLineTop(visualLine) - marginPx).toInt().coerceIn(0, docScroll.maxValue)
            scope.launch { docScroll.animateScrollTo(targetY) }
        }
    }

    val imeVisible = WindowInsets.isImeVisible

    // E1: normal mode keeps full Y1-A; keyboard mode collapses file card and shrinks dock to a 40dp strip.
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(
                start = 16.dp,
                end = 16.dp,
                top = if (imeVisible) 4.dp else 6.dp,
                bottom = if (imeVisible) 6.dp else 10.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!imeVisible) {
                ConsoleSurface {
                    Row(
                        Modifier.fillMaxWidth()
                            .combinedClickable(
                                enabled = state.sourcePath != null,
                                onClick = ::copyFilePath,
                                onLongClickLabel = "复制文件路径",
                                onLongClick = ::copyFilePath,
                            )
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    fileName,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val (badgeText, badgeTint) = when {
                                    state.errorMessage != null -> "校验未通过" to errorColor
                                    state.dirty -> "草稿未保存" to warningColor
                                    else -> "${state.ruleCount} 条规则" to infoColor
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = badgeTint.copy(alpha = .11f),
                                    border = BorderStroke(.5.dp, badgeTint.copy(alpha = .30f)),
                                ) {
                                    Text(
                                        badgeText,
                                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = badgeTint,
                                    )
                                }
                            }
                            Text(
                                compactPath,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (state.sourcePath != null) {
                            Text(
                                "复制路径",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = infoColor,
                            )
                        }
                    }
                }
            }

            state.errorMessage?.let { errorText ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = errorColor.copy(alpha = .10f),
                    border = BorderStroke(.6.dp, errorColor.copy(alpha = .32f)),
                ) {
                    Text(
                        errorText,
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = errorColor,
                    )
                }
            }

            ConsoleDocumentField(
                state = editor,
                modifier = Modifier.fillMaxWidth().weight(1f),
                enabled = !saving,
                isError = state.errorMessage != null,
                showLineNumbers = true,
                applyInnerImePadding = false,
                scrollState = docScroll,
                syntax = rememberYamlHighlight(currentText),
                onTextLayoutChanged = { docLayout = it },
                header = if (sections.isNotEmpty()) {
                    {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(colors.surfaceContainer.copy(alpha = .55f))
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            sections.forEach { section ->
                                val selected = activeSectionKey == section.key
                                Surface(
                                    onClick = { jumpToSection(section) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) infoColor.copy(alpha = .12f) else colors.surfaceContainerLow,
                                    border = BorderStroke(
                                        if (selected) .7.dp else .5.dp,
                                        if (selected) infoColor.copy(alpha = .34f) else colors.outlineVariant.copy(alpha = .4f),
                                    ),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            section.label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) infoColor else colors.onSurfaceVariant,
                                        )
                                        if (section.itemCount > 0) {
                                            Text(
                                                section.itemCount.toString(),
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (selected) infoColor.copy(alpha = .8f) else colors.onSurfaceVariant.copy(alpha = .7f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    null
                },
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors.surfaceContainerLow,
            shadowElevation = if (imeVisible) 2.dp else 6.dp,
        ) {
            Column(Modifier.fillMaxWidth().then(if (imeVisible) Modifier else Modifier.navigationBarsPadding())) {
                HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant.copy(alpha = .45f))
                if (imeVisible) {
                    val night = LocalModuleNightMode.current
                    val secondaryColor = if (night) Color(0xFF818CF8) else Color(0xFF4F46E5)
                    val primaryColor = colors.primary
                    Row(
                        Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Surface(
                            onClick = { syncDraft(); if (state.dirty) externalConfirmation = true else external() },
                            enabled = !saving,
                            shape = RoundedCornerShape(9.dp),
                            color = secondaryColor.copy(alpha = if (night) .17f else .10f),
                            border = BorderStroke(.7.dp, secondaryColor.copy(alpha = if (night) .40f else .32f)),
                        ) {
                            Text(
                                "外部编辑",
                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = secondaryColor,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                when {
                                    state.errorMessage != null -> "校验未通过"
                                    state.dirty -> "草稿未保存"
                                    else -> "${state.ruleCount} 条规则"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = when {
                                    state.errorMessage != null -> errorColor
                                    state.dirty -> warningColor
                                    else -> colors.onSurfaceVariant
                                },
                            )
                            Surface(
                                onClick = ::save,
                                enabled = !saving,
                                shape = RoundedCornerShape(9.dp),
                                color = primaryColor.copy(alpha = .11f),
                                border = BorderStroke(.7.dp, primaryColor.copy(alpha = .34f)),
                            ) {
                                Text(
                                    when {
                                        saving -> "保存中…"
                                        state.dirty -> "保存更改"
                                        else -> "保存"
                                    },
                                    Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryColor,
                                )
                            }
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        ConsoleActionGrid(2) { index, modifier ->
                            if (index == 0) {
                                ConsoleActionButton(
                                    label = "外部编辑",
                                    onClick = { syncDraft(); if (state.dirty) externalConfirmation = true else external() },
                                    modifier = modifier.heightIn(min = 42.dp),
                                    enabled = !saving,
                                    style = ConsoleButtonStyle.Secondary,
                                )
                            } else {
                                ConsoleActionButton(
                                    label = when {
                                        saving -> "保存中…"
                                        state.dirty -> "保存更改"
                                        else -> "保存"
                                    },
                                    onClick = ::save,
                                    modifier = modifier.heightIn(min = 42.dp),
                                    enabled = !saving,
                                    style = ConsoleButtonStyle.Primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (externalConfirmation) ConsoleConfirmationDialog("打开外部编辑器？", "当前草稿将交给外部编辑器。返回后会校验修改，并更新规则文件。", "继续",
        onConfirm = { externalConfirmation = false; external() }, onDismiss = { externalConfirmation = false })
}

private data class YamlSectionAnchor(
    val key: String,
    val label: String,
    val offset: Int,
    val itemCount: Int,
)

private fun parseYamlSections(text: String): List<YamlSectionAnchor> {
    if (text.isBlank()) return emptyList()
    val anchors = mutableListOf<Triple<String, Int, Int>>()
    var offset = 0
    val lines = text.split('\n')
    for (line in lines) {
        val trimmed = line.trim()
        if (line.isNotEmpty() && !line[0].isWhitespace() && !trimmed.startsWith('#')) {
            val colon = trimmed.indexOf(':')
            if (colon > 0) {
                val key = trimmed.substring(0, colon).trim()
                if (key != "version") {
                    anchors += Triple(key, offset, 0)
                }
            }
        }
        offset += line.length + 1
    }
    if (anchors.isEmpty()) return emptyList()
    return anchors.mapIndexed { index, (key, startOffset, _) ->
        val endOffset = anchors.getOrNull(index + 1)?.second ?: text.length
        val slice = text.substring(startOffset.coerceIn(0, text.length), endOffset.coerceIn(0, text.length))
        val count = slice.lineSequence().drop(1).count { it.trimStart().startsWith("- ") }
        YamlSectionAnchor(
            key = key,
            label = yamlSectionLabel(key),
            offset = startOffset,
            itemCount = count,
        )
    }
}

private fun yamlSectionLabel(key: String): String = when (key) {
    "authors" -> "作者"
    "author_keywords" -> "作者关键词"
    "title_keywords" -> "书名关键词"
    "full_titles" -> "完整书名"
    "book_ids" -> "书号"
    "types" -> "分类"
    "word_count" -> "字数"
    else -> key
}

private fun abbreviateDocumentPath(raw: String): String {
    val cleaned = raw.removePrefix("持久文件：").removePrefix("持久文件:").trim()
    val parts = cleaned.split('/').filter { it.isNotEmpty() }
    return if (parts.size <= 3) cleaned else "…/${parts.takeLast(3).joinToString("/")}"
}
