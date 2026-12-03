package com.xiyunmn.qdhelper.settings.ui.compose.navigation

import android.content.Context
import com.xiyunmn.qdhelper.settings.api.SettingsRow
import com.xiyunmn.qdhelper.settings.ui.compose.presentation.SettingsPresentationCatalog
import org.json.JSONArray
import org.json.JSONObject

internal data class SettingsSearchSuggestions(
    val history: List<String>,
    val recentResults: List<SettingsSearchResult>,
)

/** Persists local search history and recently opened search results (UI preference only). */
internal object SettingsSearchStore {
    private const val PREF_NAME = "qdhelper_settings_search"
    private const val KEY_HISTORY = "history"
    private const val KEY_HISTORY_AT = "history_last_at"
    private const val KEY_RECENT_RESULTS = "recent_results"
    private const val MAX_HISTORY = 30
    private const val MAX_RECENT_RESULTS = 10
    private const val PREFIX_COALESCE_WINDOW_MS = 5_000L

    fun load(context: Context, catalog: SettingsPresentationCatalog): SettingsSearchSuggestions {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return SettingsSearchSuggestions(
            history = readHistory(prefs.getString(KEY_HISTORY, null)),
            recentResults = readRecentResults(prefs.getString(KEY_RECENT_RESULTS, null), catalog),
        )
    }

    fun record(context: Context, rawQuery: String) {
        val term = rawQuery.trim()
        if (term.isEmpty() || term.length > 24) return
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastAt = prefs.getLong(KEY_HISTORY_AT, 0L)
        val history = readHistory(prefs.getString(KEY_HISTORY, null)).toMutableList()

        // Coalesce typing prefix recorded moments ago (e.g. "阅" -> "阅读") to avoid partial-input noise.
        val first = history.firstOrNull()
        if (
            first != null &&
            now - lastAt in 0..PREFIX_COALESCE_WINDOW_MS &&
            !first.equals(term, ignoreCase = true) &&
            term.startsWith(first, ignoreCase = true)
        ) {
            history.removeAt(0)
        }

        history.removeAll { it.equals(term, ignoreCase = true) }
        history.add(0, term)
        if (history.size > MAX_HISTORY) history.subList(MAX_HISTORY, history.size).clear()

        prefs.edit()
            .putString(KEY_HISTORY, JSONArray(history).toString())
            .putLong(KEY_HISTORY_AT, now)
            .apply()
    }

    fun recordResult(context: Context, result: SettingsSearchResult) {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val existing = readRawRecentResults(prefs.getString(KEY_RECENT_RESULTS, null)).toMutableList()
        val key = resultKey(result.isCategory, result.destination, result.rowId, result.subTarget)
        existing.removeAll { obj ->
            resultKey(
                obj.optBoolean("isCategory", false),
                obj.optString("destination"),
                obj.optString("rowId"),
                obj.optString("subTarget").takeIf(String::isNotEmpty),
            ) == key
        }
        val item = JSONObject()
            .put("title", result.title)
            .put("rowId", result.rowId)
            .put("destination", result.destination)
            .put("subTarget", result.subTarget ?: "")
            .put("isCategory", result.isCategory)
        existing.add(0, item)
        if (existing.size > MAX_RECENT_RESULTS) existing.subList(MAX_RECENT_RESULTS, existing.size).clear()
        prefs.edit()
            .putString(KEY_RECENT_RESULTS, JSONArray(existing).toString())
            .apply()
    }

    fun clearHistory(context: Context) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_HISTORY)
            .remove(KEY_HISTORY_AT)
            .apply()
    }

    fun clearRecentResults(context: Context) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_RECENT_RESULTS)
            .apply()
    }

    private fun resultKey(isCategory: Boolean, destination: String, rowId: String, subTarget: String?) =
        "$isCategory|$destination|$rowId|${subTarget.orEmpty()}"

    private fun readRecentResults(raw: String?, catalog: SettingsPresentationCatalog): List<SettingsSearchResult> =
        readRawRecentResults(raw).mapNotNull { obj ->
            val isCategory = obj.optBoolean("isCategory", false)
            val rowId = obj.optString("rowId")
            val subTarget = obj.optString("subTarget").takeIf(String::isNotEmpty)
            if (isCategory || rowId.isEmpty()) {
                val destId = obj.optString("destination").takeIf(String::isNotBlank) ?: return@mapNotNull null
                val dest = catalog.destinations[destId] ?: return@mapNotNull null
                val parentPath = dest.parent?.takeIf { it != "home" }?.let(catalog::path) ?: "分类页面"
                SettingsSearchResult(
                    title = dest.title,
                    rowId = "",
                    destination = destId,
                    path = parentPath,
                    subTarget = null,
                    isCategory = true,
                )
            } else {
                val row = catalog.rows[rowId] ?: return@mapNotNull null
                val currentDestId = when (row) {
                    is SettingsRow.PageLink -> catalog.destinationForPage(row.targetPage, subTarget)
                    else -> catalog.metadata[rowId]?.destination
                        ?: obj.optString("destination").takeIf(String::isNotBlank)
                } ?: return@mapNotNull null
                if (catalog.destinations[currentDestId] == null) return@mapNotNull null
                val savedTitle = obj.optString("title").takeIf(String::isNotBlank)
                val title = if (subTarget != null && savedTitle != null) savedTitle else row.title
                SettingsSearchResult(
                    title = title,
                    rowId = rowId,
                    destination = currentDestId,
                    path = catalog.path(currentDestId),
                    subTarget = subTarget,
                    isCategory = false,
                )
            }
        }.distinctBy { resultKey(it.isCategory, it.destination, it.rowId, it.subTarget) }.take(MAX_RECENT_RESULTS)

    private fun readRawRecentResults(raw: String?): List<JSONObject> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    private fun readHistory(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf(String::isNotEmpty) }
        }.getOrDefault(emptyList())
    }
}
