package com.xiyunmn.qdhelper.settings.ui.compose.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.settings.api.SettingsRow
import com.xiyunmn.qdhelper.settings.ui.compose.component.*
import com.xiyunmn.qdhelper.settings.ui.compose.state.SettingsController
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode

private fun quickRuleShortLabel(row: SettingsRow.SessionTextInput): String = when (row.id) {
    "book-shield.book-ids" -> "书号"
    else -> row.title
}

private fun parseQuickRuleItems(row: SettingsRow.SessionTextInput, raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    val tokens = if (row.id == "book-shield.book-ids") {
        raw.split(Regex("[\\s,，;；]+"))
    } else {
        raw.lineSequence().toList()
    }
    return tokens.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

/** Compact single-line quick-add + revocable session chip stream backed by existing SessionTextInput rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickShieldRuleEditor(
    rows: List<SettingsRow>,
    controller: SettingsController,
    focusRow: String? = null,
) {
    val inputs = remember(rows) { rows.filterIsInstance<SettingsRow.SessionTextInput>() }
    if (inputs.isEmpty()) return
    var selectedId by remember(inputs) { mutableStateOf(inputs.first().id) }
    LaunchedEffect(focusRow) {
        if (focusRow != null && inputs.any { it.id == focusRow }) selectedId = focusRow
    }
    val active = inputs.firstOrNull { it.id == selectedId } ?: inputs.first()
    var draft by remember(active.id, controller.resetRevision.intValue) { mutableStateOf("") }
    var invalid by remember(active.id, controller.resetRevision.intValue) { mutableStateOf(false) }

    // Re-read current session entries whenever config revision or reset changes.
    val revision = controller.revision.intValue
    val resetRev = controller.resetRevision.intValue
    val entriesByRow = remember(inputs, revision, resetRev) {
        inputs.associateWith { row ->
            parseQuickRuleItems(row, row.valueProvider.value(controller.activity))
        }
    }

    fun commitRow(row: SettingsRow.SessionTextInput, items: List<String>) {
        row.onChanged.run(controller.scope, items.joinToString("\n"))
        controller.refreshValues()
    }

    fun submitDraft() {
        val added = parseQuickRuleItems(active, draft)
        if (added.isEmpty()) return
        val candidate = (entriesByRow[active].orEmpty() + added).distinct()
        val serialized = candidate.joinToString("\n")
        if (active.validator?.invoke(serialized) == false) {
            invalid = true
            return
        }
        invalid = false
        draft = ""
        commitRow(active, candidate)
    }

    val colors = MaterialTheme.colorScheme
    val night = LocalModuleNightMode.current
    val blue = semanticColor(SemanticTone.Info)

    Column(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "选择类型后快速添加，自动合并到 YAML；点 × 仅撤销本次新增。",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            inputs.forEach { row ->
                val selected = row.id == active.id
                val count = entriesByRow[row].orEmpty().size
                val label = quickRuleShortLabel(row) + if (count > 0) " · $count" else ""
                Surface(
                    onClick = { selectedId = row.id; invalid = false },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) blue.copy(alpha = if (night) .18f else .11f) else colors.surfaceContainer,
                    border = BorderStroke(
                        .8.dp,
                        if (selected) blue.copy(alpha = if (night) .45f else .38f) else colors.outlineVariant.copy(alpha = .45f),
                    ),
                ) {
                    Text(
                        label,
                        Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) blue else colors.onSurfaceVariant,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleTextField(
                value = draft,
                onValueChange = { draft = it; if (invalid) invalid = false },
                modifier = Modifier.weight(1f),
                singleLine = true,
                isError = invalid,
                placeholder = { Text("输入${quickRuleShortLabel(active)}…") },
                supportingText = if (invalid) {
                    { Text("格式不正确（书号需为正整数）") }
                } else null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (active.id == "book-shield.book-ids") KeyboardType.Number else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submitDraft() }),
            )
            ConsoleActionButton(
                label = "添加",
                onClick = ::submitDraft,
                modifier = Modifier.height(44.dp),
                enabled = draft.isNotBlank(),
                style = ConsoleButtonStyle.Tool,
            )
        }
        val allChips = entriesByRow.entries.flatMap { (row, items) -> items.map { row to it } }
        if (allChips.isEmpty()) {
            Text(
                "本次会话尚未新增规则",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                allChips.forEach { (row, item) ->
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = colors.surfaceContainer,
                        border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .45f)),
                    ) {
                        Row(
                            Modifier.padding(start = 9.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                quickRuleShortLabel(row),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = blue,
                            )
                            Text(
                                item,
                                fontSize = 12.sp,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 180.dp),
                            )
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val remaining = entriesByRow[row].orEmpty().filterNot { it == item }
                                        commitRow(row, remaining)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                ConsoleIcon("close", Modifier.size(13.dp), colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
