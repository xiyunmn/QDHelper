package com.xiyunmn.qdhelper.settings.ui.compose.navigation

import com.xiyunmn.qdhelper.settings.api.SettingsRow
import com.xiyunmn.qdhelper.settings.ui.compose.presentation.SettingsPresentationCatalog

internal data class SettingsSearchResult(
    val title: String,
    val rowId: String,
    val destination: String,
    val path: String,
    val subTarget: String?,
    val summary: String? = null,
    val isCategory: Boolean = false,
    val matchReason: String? = null,
)

internal class SettingsSearchIndex(catalog: SettingsPresentationCatalog) {
    private data class IndexedEntry(
        val result: SettingsSearchResult,
        val titleLower: String,
        val keywords: List<String>,
        val keywordsLower: List<String>,
        val summaryLower: String,
        val order: Int,
    )

    private val entries: List<IndexedEntry> = buildList {
        var order = 0
        val seen = hashSetOf<String>()

        // 1. Index individual settings rows (without polluting with ancestor category path)
        catalog.rows.values.filter { it.title.isNotBlank() }.forEach { row ->
            val destination = if (row is SettingsRow.PageLink) {
                catalog.destinationForPage(row.targetPage)
            } else {
                catalog.metadata.getValue(row.id).destination
            }
            val path = catalog.path(destination)
            fun addItem(
                title: String,
                extraKeywords: Set<String>,
                target: String? = null,
                dest: String = destination,
                rowId: String = row.id,
                itemPath: String = path,
                summary: String? = row.summary?.takeIf(String::isNotBlank),
            ) {
                val dedupKey = "$rowId|$title|$target|$dest"
                if (!seen.add(dedupKey)) return
                val allKeywords = (row.keywords + extraKeywords).filter(String::isNotBlank).distinct()
                add(
                    IndexedEntry(
                        result = SettingsSearchResult(
                            title = title,
                            rowId = rowId,
                            destination = dest,
                            path = itemPath,
                            subTarget = target,
                            summary = summary,
                        ),
                        titleLower = title.lowercase(),
                        keywords = allKeywords,
                        keywordsLower = allKeywords.map(String::lowercase),
                        summaryLower = summary.orEmpty().lowercase(),
                        order = order++,
                    ),
                )
            }

            addItem(row.title, emptySet())
            row.searchAliases.forEach { alias ->
                if (row is SettingsRow.PageLink) {
                    val target = catalog.destinationForPage(row.targetPage, alias.focusTitle)
                    val targetRow = catalog.rowsFor(target).firstOrNull { it.title == alias.focusTitle }
                        ?: catalog.rowsFor(target).firstOrNull()
                    addItem(
                        title = alias.title,
                        extraKeywords = alias.keywords,
                        target = alias.focusTitle,
                        dest = target,
                        rowId = targetRow?.id ?: row.id,
                        itemPath = catalog.path(target),
                    )
                } else {
                    addItem(alias.title, alias.keywords, alias.focusTitle)
                }
            }
            if (row is SettingsRow.ParagraphOrder) {
                row.choices.forEach { choice ->
                    addItem(choice.title, emptySet(), target = choice.key, summary = "段落操作栏排序项")
                }
            }
        }

        // 2. Index navigable category destinations so users can jump straight to a section (e.g. "阅读体验", "阅读时长")
        catalog.destinations.values
            .filter { it.id != "home" && it.title.isNotBlank() }
            .forEach { dest ->
                val parentPath = dest.parent?.takeIf { it != "home" }?.let(catalog::path) ?: "分类页面"
                val dedupKey = "category|${dest.id}|${dest.title}"
                if (!seen.add(dedupKey)) return@forEach
                val summary = dest.summary.takeIf(String::isNotBlank)
                add(
                    IndexedEntry(
                        result = SettingsSearchResult(
                            title = dest.title,
                            rowId = "",
                            destination = dest.id,
                            path = parentPath,
                            subTarget = null,
                            summary = summary,
                            isCategory = true,
                        ),
                        titleLower = dest.title.lowercase(),
                        keywords = emptyList(),
                        keywordsLower = emptyList(),
                        summaryLower = summary.orEmpty().lowercase(),
                        order = order++,
                    ),
                )
            }
    }

    fun search(query: String): List<SettingsSearchResult> {
        val raw = query.trim().lowercase()
        val terms = raw.split(Regex("\\s+")).filter(String::isNotBlank)
        if (terms.isEmpty()) return emptyList()
        val strictShort = terms.size == 1 && raw.length <= 2

        val scoredAll = entries.mapNotNull { entry ->
            scoreEntry(entry, raw, terms, strictShort)
        }
        val hasStrongHits = scoredAll.any { it.first >= 200 }
        val filtered = if (strictShort && hasStrongHits) {
            scoredAll.filter { it.first >= 120 }
        } else {
            scoredAll
        }

        return filtered.sortedWith(
            compareByDescending<Pair<Int, IndexedEntry>> { it.first }
                .thenBy { it.second.result.isCategory }
                .thenBy { it.second.result.title.length }
                .thenBy { it.second.order },
        ).map { (_, entry) ->
            val titleMatched = terms.all { entry.titleLower.contains(it) }
            val reason = if (titleMatched) {
                null
            } else {
                val matchedKeyword = entry.keywords.firstOrNull { kw ->
                    val lower = kw.lowercase()
                    terms.any { lower == it || (!strictShort && lower.contains(it)) }
                }
                val summaryHit = if (strictShort && hasStrongHits) null else entry.result.summary?.takeIf { s ->
                    val lower = s.lowercase()
                    terms.any { lower.contains(it) }
                }
                when {
                    matchedKeyword != null -> "关键词：$matchedKeyword"
                    summaryHit != null -> summaryHit
                    else -> null
                }
            }
            entry.result.copy(matchReason = reason)
        }
    }

    private fun scoreEntry(entry: IndexedEntry, fullQuery: String, terms: List<String>, strictShort: Boolean): Pair<Int, IndexedEntry>? {
        var score = 0
        var titleHits = 0
        for (term in terms) {
            val termScore = when {
                entry.titleLower == term -> 260
                entry.titleLower.startsWith(term) -> 210
                entry.titleLower.contains(term) -> 160
                entry.keywordsLower.any { it == term } -> 130
                !strictShort && entry.keywordsLower.any { it.startsWith(term) } -> 105
                !strictShort && entry.keywordsLower.any { it.contains(term) } -> 85
                entry.summaryLower.contains(term) -> 45
                else -> 0
            }
            if (termScore == 0) return null
            if (entry.titleLower.contains(term)) titleHits++
            score += termScore
        }

        when {
            entry.titleLower == fullQuery -> score += if (entry.result.isCategory) 500 else 1000
            entry.titleLower.startsWith(fullQuery) -> score += if (entry.result.isCategory) 320 else 600
            entry.titleLower.contains(fullQuery) -> score += if (entry.result.isCategory) 240 else 440
            titleHits == terms.size -> score += if (entry.result.isCategory) 180 else 320
        }

        if (entry.result.isCategory && !entry.titleLower.contains(fullQuery)) {
            score -= 40
        }
        return score to entry
    }
}
