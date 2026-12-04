package com.xiyunmn.qdhelper.settings.ui.compose.screen

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.settings.api.SettingsRow
import com.xiyunmn.qdhelper.settings.ui.compose.component.*
import com.xiyunmn.qdhelper.settings.ui.compose.editor.*
import com.xiyunmn.qdhelper.settings.ui.compose.navigation.LocalSettingsEntry
import com.xiyunmn.qdhelper.settings.ui.compose.navigation.SettingsSearchResult
import com.xiyunmn.qdhelper.settings.ui.compose.navigation.SettingsSearchStore
import com.xiyunmn.qdhelper.settings.ui.compose.presentation.SettingsApplyPolicy
import com.xiyunmn.qdhelper.settings.ui.compose.state.SettingsController
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SettingsApp(controller: SettingsController, installBack: ((() -> Unit) -> Unit)) {
    val navigator = controller.navigator
    val entry = navigator.current
    var menu by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf<Boolean?>(null) }
    var restartConfirmation by remember { mutableStateOf(false) }
    var choiceDialog by remember { mutableStateOf<SettingsRow?>(null) }
    var searching by remember { mutableStateOf(false) }
    var autoFocusSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searchStoreRevision by remember { mutableIntStateOf(0) }
    var actionConfirmation by remember { mutableStateOf<SettingsRow.Action?>(null) }
    var pendingExpanded by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val searchListState = remember { LazyListState() }
    fun recordSearch(term: String) {
        val cleaned = term.trim()
        if (cleaned.isEmpty()) return
        SettingsSearchStore.record(controller.appContext, cleaned)
        searchStoreRevision++
    }
    LaunchedEffect(searching, query) {
        val cleaned = query.trim()
        if (!searching || cleaned.isEmpty()) return@LaunchedEffect
        delay(800)
        recordSearch(cleaned)
    }
    val focusManager = LocalFocusManager.current
    val selections = remember { SettingsSelections() }
    val keyboardVisible = rememberUpdatedState(WindowInsets.isImeVisible)
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    LaunchedEffect(ime, imeTarget, density, focusManager) {
        var wasActive = false
        snapshotFlow { keyboardVisible.value || ime.getBottom(density) > 0 || imeTarget.getBottom(density) > 0 }
            .collect { active ->
                // Visibility can turn false before the closing animation releases its insets.
                if (wasActive && !active) focusManager.clearFocus(force = true)
                wasActive = active
            }
    }
    val iconColors = remember(controller.catalog) { settingsIconColors(controller.catalog) }
    val resetDestination = if (entry.destination == "page-customization") entry.selectedTab ?: "mine" else entry.destination
    fun openSearch() {
        autoFocusSearch = true
        searching = true
    }
    fun exitSearch() {
        if (query.isNotBlank()) recordSearch(query)
        searching = false
        autoFocusSearch = false
        query = ""
        focusManager.clearFocus()
    }
    fun openSearchResult(result: SettingsSearchResult) {
        val currentQuery = query
        if (currentQuery.isNotBlank()) recordSearch(currentQuery)
        SettingsSearchStore.recordResult(controller.appContext, result)
        searchStoreRevision++
        val beforeSize = navigator.stack.size
        searching = false
        autoFocusSearch = false
        focusManager.clearFocus()
        if (result.isCategory || result.rowId.isEmpty()) {
            controller.openDestination(result.destination)
        } else {
            val row = controller.catalog.rows.getValue(result.rowId)
            if (result.subTarget != null && row is SettingsRow.ParagraphOrder) controller.openRow(row, result.subTarget)
            else if (row is SettingsRow.PageLink) controller.openDestination(result.destination)
            else controller.openDestination(result.destination, row.id)
        }
        if (navigator.stack.size > beforeSize) {
            navigator.current.returnSearchQuery = currentQuery
        } else {
            query = ""
        }
    }
    fun navigateBack() {
        focusManager.clearFocus()
        val popped = navigator.current
        if (!navigator.back()) {
            controller.closePanel()
            return
        }
        // Only restore search results when popping the exact page opened from search (not deeper children).
        if (navigator.current !== popped && popped.returnSearchQuery != null) {
            query = popped.returnSearchQuery.orEmpty()
            autoFocusSearch = false
            searching = true
        }
    }
    LaunchedEffect(searching, autoFocusSearch) {
        if (searching && autoFocusSearch) searchFocus.requestFocus()
    }
    val isSubPage = entry.editor != null || entry.destination != "home"
    SideEffect { installBack {
        when {
            choiceDialog != null -> choiceDialog = null
            actionConfirmation != null -> actionConfirmation = null
            restartConfirmation -> restartConfirmation = false
            menu -> menu = false
            reset != null -> reset = null
            pendingExpanded -> pendingExpanded = false
            selections.dismiss() -> focusManager.clearFocus()
            searching -> exitSearch()
            else -> navigateBack()
        }
    } }
    fun edit(row: SettingsRow) {
        focusManager.clearFocus()
        if (row is SettingsRow.Action && row.id in setOf("reader-font.manager-clear", "startup.local-clear", "diagnostics.clear-logs")) actionConfirmation = row
        else if (row is SettingsRow.SingleChoice || row is SettingsRow.MultiChoice || row is SettingsRow.DynamicChoice) choiceDialog = row
        else controller.openRow(row)
    }
    val revision = controller.revision.intValue
    val pending = remember(controller.catalog, revision) {
        SettingsApplyPolicy.pending(controller.catalog, controller::value)
    }
    LaunchedEffect(pending.isEmpty()) { if (pending.isEmpty()) pendingExpanded = false }
    CompositionLocalProvider(LocalSettingsSelections provides selections, LocalSettingsIconColors provides iconColors) {
    Scaffold(
        modifier = Modifier.dismissSelectionOnTap(selections),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            val barColors = MaterialTheme.colorScheme
            val density = LocalDensity.current
            val statusTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
            val topInset = (statusTop - 6.dp).coerceAtLeast(0.dp)
            if (searching) {
                Surface(color = barColors.background) {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(start = 6.dp, end = 14.dp, top = topInset + 5.dp, bottom = 5.dp)
                            .heightIn(min = 42.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CompactTopBarIconButton("back", "退出搜索", ::exitSearch)
                        ConsoleTextField(
                            query,
                            { query = it },
                            Modifier.weight(1f).focusRequester(searchFocus),
                            singleLine = true,
                            placeholder = { Text("搜索设置、功能或关键词", style = MaterialTheme.typography.bodyMedium) },
                            leadingIcon = { ConsoleIcon("search", Modifier.size(18.dp), LocalContentColor.current) },
                            trailingIcon = {
                                if (query.isNotEmpty()) ConsoleIconButton("close", "清空搜索") {
                                    recordSearch(query)
                                    query = ""
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (query.isNotBlank()) recordSearch(query)
                                focusManager.clearFocus()
                            }),
                        )
                    }
                }
            } else {
                Surface(color = barColors.background) {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(start = 6.dp, end = 6.dp, top = topInset)
                            .height(52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (isSubPage) {
                            CompactTopBarIconButton("back", "返回", ::navigateBack)
                        } else {
                            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                Surface(
                                    modifier = Modifier.size(28.dp),
                                    shape = RoundedCornerShape(9.dp),
                                    color = barColors.primary.copy(alpha = .12f),
                                    border = BorderStroke(.6.dp, barColors.primary.copy(alpha = .28f)),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            "Q",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = barColors.primary,
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = entry.editor?.let { controller.catalog.rows.getValue(it).title }
                                ?: controller.catalog.destinations.getValue(entry.destination).title,
                            modifier = Modifier.weight(1f).padding(start = 2.dp, end = 4.dp),
                            fontSize = 19.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = barColors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        CompactTopBarIconButton("search", "搜索设置", ::openSearch)
                        if (pending.isEmpty()) {
                            CompactTopBarIconButton("restart", "重启起点") { restartConfirmation = true }
                        }
                        Box {
                            CompactTopBarIconButton("more", "更多操作") { menu = true }
                            DropdownMenu(
                                expanded = menu,
                                onDismissRequest = { menu = false },
                                shape = RoundedCornerShape(16.dp),
                                containerColor = barColors.surfaceContainerLow,
                                border = BorderStroke(.5.dp, barColors.outlineVariant.copy(alpha = .4f)),
                            ) {
                                if (isSubPage) {
                                    val resetLabel = if (entry.destination == "page-customization") "重置当前标签页设置" else "重置当前页面设置"
                                    DropdownMenuItem(
                                        text = { Text(resetLabel, fontWeight = FontWeight.Medium) },
                                        leadingIcon = { ConsoleIcon("reset-page", Modifier.size(18.dp), barColors.onSurface) },
                                        onClick = { menu = false; reset = false },
                                    )
                                    HorizontalDivider(
                                        Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                        color = barColors.outlineVariant.copy(alpha = .35f),
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("恢复模块默认设置", fontWeight = FontWeight.Medium, color = semanticColor(SemanticTone.Error)) },
                                    leadingIcon = { ConsoleIcon("reset-all", Modifier.size(18.dp), semanticColor(SemanticTone.Error)) },
                                    onClick = { menu = false; reset = true },
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (pending.isNotEmpty() && !searching) {
                val colors = MaterialTheme.colorScheme
                Surface(
                    color = colors.primaryContainer,
                    tonalElevation = 0.dp,
                    shadowElevation = 4.dp,
                ) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                        HorizontalDivider(color = colors.primary.copy(alpha = .18f))
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { pendingExpanded = !pendingExpanded }
                                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    "${pending.size} 项修改需重启起点生效",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onPrimaryContainer,
                                )
                                ConsoleIcon(
                                    if (pendingExpanded) "up" else "down",
                                    Modifier.size(16.dp),
                                    colors.onPrimaryContainer.copy(alpha = .75f),
                                )
                            }
                            val night = LocalModuleNightMode.current
                            Surface(
                                onClick = { restartConfirmation = true },
                                shape = RoundedCornerShape(10.dp),
                                color = colors.surfaceContainerLow,
                                border = BorderStroke(.8.dp, colors.primary.copy(alpha = if (night) .38f else .30f)),
                            ) {
                                Text(
                                    "立即重启",
                                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.primary,
                                )
                            }
                        }
                        AnimatedVisibility(pendingExpanded) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .heightIn(max = 168.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                HorizontalDivider(color = colors.primary.copy(alpha = .14f))
                                Spacer(Modifier.height(2.dp))
                                pending.forEach { row ->
                                    Text(
                                        "• ${row.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (searching) {
                SearchScreen(
                    controller = controller,
                    query = query,
                    storeRevision = searchStoreRevision,
                    listState = searchListState,
                    onQueryChange = { query = it },
                    onPickSuggestion = { term ->
                        recordSearch(term)
                        query = term
                    },
                    onClearHistory = {
                        SettingsSearchStore.clearHistory(controller.appContext)
                        searchStoreRevision++
                    },
                    onClearRecentResults = {
                        SettingsSearchStore.clearRecentResults(controller.appContext)
                        searchStoreRevision++
                    },
                    select = ::openSearchResult,
                )
            } else AnimatedContent(entry, modifier = Modifier.fillMaxSize(), transitionSpec = {
                val direction = if (navigator.forward) 1 else -1
                ((slideInHorizontally(tween(180)) { it / 10 * direction } + fadeIn(tween(150))) togetherWith
                    (slideOutHorizontally(tween(180)) { -it / 10 * direction } + fadeOut(tween(120)))).using(null)
            }, label = "settings-page", contentKey = { it.id }) { current ->
                // Outgoing content retains its own entry and full viewport throughout the transition.
                CompositionLocalProvider(LocalSettingsEntry provides current) {
                    SettingsDragHost(current.scroll) {
                        if (current.editor != null) SettingsEditor(controller.catalog.rows.getValue(current.editor), controller)
                        else if (current.destination == "home") Dashboard(current, controller)
                        else SettingsPage(current, controller, ::edit)
                    }
                }
            }
        }
    }
    }
    choiceDialog?.let { row -> SettingsChoiceDialog(row, controller, onDismiss = { choiceDialog = null }) }
    if (restartConfirmation) {
        ConsoleConfirmationDialog(
            title = "重启起点？",
            text = "将关闭并重新启动起点读书。",
            confirmLabel = "立即重启",
            onConfirm = { restartConfirmation = false; controller.restart() },
            onDismiss = { restartConfirmation = false },
        )
    }
    reset?.let { all ->
        val pageTitle = controller.catalog.destinations.getValue(resetDestination).title
        ConsoleConfirmationDialog(
            title = if (all) "恢复模块默认设置？" else "重置当前页面设置？",
            text = if (all) "模块开关、用户设置和已登记的规则重置项将恢复默认值。此操作不可撤销。"
            else "仅恢复「$pageTitle」的开关、参数与排序为默认值；已导入的字体、书籍屏蔽规则等资源不会删除。",
            confirmLabel = "重置",
            tone = if (all) SemanticTone.Error else SemanticTone.Warning,
            onConfirm = { controller.reset(resetDestination, all); reset = null; if (entry.editor != null) navigateBack() },
            onDismiss = { reset = null },
        )
    }
    actionConfirmation?.let { row ->
        ConsoleConfirmationDialog(row.title + "？", row.summary, row.actionText,
            onConfirm = { actionConfirmation = null; controller.openRow(row) },
            onDismiss = { actionConfirmation = null }, tone = SemanticTone.Error)
    }
}

@Composable
private fun SearchScreen(
    controller: SettingsController,
    query: String,
    storeRevision: Int,
    listState: LazyListState,
    onQueryChange: (String) -> Unit,
    onPickSuggestion: (String) -> Unit,
    onClearHistory: () -> Unit,
    onClearRecentResults: () -> Unit,
    select: (SettingsSearchResult) -> Unit,
) {
    val results = remember(query) { controller.search.search(query) }
    val suggestions = remember(controller.catalog, storeRevision) {
        SettingsSearchStore.load(controller.appContext, controller.catalog)
    }
    val colors = MaterialTheme.colorScheme
    val accent = semanticColor(SemanticTone.Info)
    ScrollToTopContainer(listState, Modifier.imePadding()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (query.isBlank()) {
                if (suggestions.history.isNotEmpty()) {
                    item("history") {
                        ConsoleSurface {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("搜索历史", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "清空",
                                        Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClearHistory).padding(horizontal = 6.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                BoundedChipFlow(maxLines = 3, horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
                                    suggestions.history.forEach { term ->
                                        Surface(
                                            onClick = { onPickSuggestion(term) },
                                            shape = RoundedCornerShape(999.dp),
                                            color = accent.copy(alpha = .11f),
                                            border = BorderStroke(.6.dp, accent.copy(alpha = .28f)),
                                        ) {
                                            Text(
                                                term,
                                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (suggestions.recentResults.isNotEmpty()) {
                    item("recent-results-header") {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("最近访问", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "清空",
                                Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClearRecentResults).padding(horizontal = 6.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    items(
                        suggestions.recentResults,
                        key = { "recent:${it.isCategory}:${it.destination}:${it.rowId}:${it.title}:${it.subTarget}" },
                    ) { result ->
                        SearchResultCard(result, "", onClick = { select(result) })
                    }
                }
                if (suggestions.history.isEmpty() && suggestions.recentResults.isEmpty()) {
                    item("search-hint") {
                        ConsoleSurface {
                            Column(
                                Modifier.fillMaxWidth().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("暂无搜索记录", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "输入功能名称或关键词即可实时搜索设置",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else {
                item("count") {
                    Text(
                        "找到 ${results.size} 项",
                        Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (results.isEmpty()) {
                    item("empty") {
                        ConsoleSurface {
                            Column(
                                Modifier.fillMaxWidth().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("未找到与「$query」匹配的设置", style = MaterialTheme.typography.titleSmall)
                                ConsoleActionButton("清空搜索", { onQueryChange("") }, tone = SemanticTone.Info)
                            }
                        }
                    }
                } else {
                    items(results, key = { "${it.isCategory}:${it.destination}:${it.rowId}:${it.title}:${it.subTarget}" }) { result ->
                        SearchResultCard(result, query, onClick = { select(result) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(result: SettingsSearchResult, query: String, onClick: () -> Unit) {
    val accent = semanticColor(SemanticTone.Info)
    val terms = remember(query) { query.trim().split(Regex("\\s+")).filter(String::isNotBlank) }
    fun highlight(source: String) = buildAnnotatedString {
        append(source)
        val lower = source.lowercase()
        terms.forEach { term ->
            val target = term.lowercase()
            var index = lower.indexOf(target)
            while (index >= 0) {
                addStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold), index, index + target.length)
                index = lower.indexOf(target, index + target.length)
            }
        }
    }
    val highlightedTitle = remember(result.title, terms, accent) { highlight(result.title) }
    val highlightedReason = remember(result.matchReason, terms, accent) { result.matchReason?.let(::highlight) }
    ConsoleSurface {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 58.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconTile(result.destination)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(highlightedTitle, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (result.isCategory) SemanticBadge("分类", SemanticTone.Info)
                }
                Text(result.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (highlightedReason != null) {
                    Text(highlightedReason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Chevron()
        }
    }
}

/** Flow layout that places only complete chips fitting within [maxLines] rows. */
@Composable
private fun BoundedChipFlow(
    maxLines: Int,
    horizontalSpacing: Dp,
    verticalSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier.fillMaxWidth()) { measurables, constraints ->
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val maxWidth = constraints.maxWidth
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placed = mutableListOf<Triple<androidx.compose.ui.layout.Placeable, Int, Int>>()
        var line = 0
        var x = 0
        var y = 0
        var rowHeight = 0

        for (measurable in measurables) {
            val placeable = measurable.measure(childConstraints)
            val widthNeeded = if (x == 0) placeable.width else x + hGap + placeable.width
            if (x > 0 && widthNeeded > maxWidth) {
                line++
                if (line >= maxLines) break
                y += rowHeight + vGap
                x = 0
                rowHeight = 0
            }
            val posX = if (x == 0) 0 else x + hGap
            placed += Triple(placeable, posX, y)
            x = posX + placeable.width
            if (placeable.height > rowHeight) rowHeight = placeable.height
        }

        val totalHeight = if (placed.isEmpty()) 0 else y + rowHeight
        layout(maxWidth, totalHeight) {
            placed.forEach { (placeable, posX, posY) ->
                placeable.placeRelative(posX, posY)
            }
        }
    }
}

@Composable
private fun CompactTopBarIconButton(icon: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        ConsoleIcon(icon, Modifier.size(22.dp), MaterialTheme.colorScheme.onSurface)
    }
}
