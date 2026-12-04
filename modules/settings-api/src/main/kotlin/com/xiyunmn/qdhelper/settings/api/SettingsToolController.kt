package com.xiyunmn.qdhelper.settings.api

import android.app.Activity
import android.content.Context

/** Feature-owned data and commands for dedicated settings tools, without a UI toolkit dependency. */
data class SettingsToolField(val id: String, val label: String, val value: String, val numeric: Boolean = false,
    val rangeEnd: String? = null)
enum class SettingsToolStatus { Neutral, Success, Warning, Error }
data class SettingsToolEntry(
    val id: String,
    val title: String,
    val detail: String,
    val status: SettingsToolStatus = SettingsToolStatus.Neutral,
    /** Exact feature-provided fragment to emphasize, without guessing from display wording. */
    val emphasizedText: String? = null,
)
data class SettingsToolCommand(val id: String, val label: String, val confirmation: String? = null)
data class SettingsToolState(
    val text: String = "",
    val fullText: String? = null,
    val fields: List<SettingsToolField> = emptyList(),
    val entries: List<SettingsToolEntry> = emptyList(),
    val commands: List<SettingsToolCommand> = emptyList(),
    val error: String? = null,
    val status: SettingsToolStatus = SettingsToolStatus.Neutral,
)
data class SettingsToolResult(val state: SettingsToolState? = null, val message: String = "", val close: Boolean = false)

interface SettingsToolController {
    val refreshIntervalMillis: Long get() = 0
    val initialCommand: String? get() = null
    /** Main-thread snapshot. Expensive work belongs in execute, using the Feature's existing worker. */
    fun read(context: Context): SettingsToolState
    fun execute(activity: Activity, command: String, values: Map<String, String>, result: (SettingsToolResult) -> Unit): AutoCloseable?
}

data class SettingsReadTimeAuditCounter(
    val reportedSummary: String,
    val originalDuration: String,
    val reportedDuration: String,
    val extraDuration: String,
    val multiplierSummary: String,
)

data class SettingsReadTimeAuditEventItem(
    val id: String,
    val title: String,
    val bookTypeLabel: String,
    val isAudio: Boolean,
    val statusLabel: String,
    val status: SettingsToolStatus,
    val timeLabel: String,
    val durationSummary: String,
    val processSummary: String,
    val detailLines: List<String>,
    val primaryLines: List<String> = emptyList(),
    val abnormalLines: List<String> = emptyList(),
    val technicalLines: List<String> = emptyList(),
)

data class SettingsReadTimeAuditMetric(
    val label: String,
    val value: String,
    val status: SettingsToolStatus = SettingsToolStatus.Neutral,
)

data class SettingsReadTimeAuditState(
    val accountLabel: String,
    val cloudToday: String,
    val cloudWeek: String,
    val cloudReady: Boolean,
    val cloudHint: String?,
    val localToday: String,
    val localTodayMeta: String,
    val localWeekMeta: String,
    val verificationBadge: String,
    val verificationStatus: SettingsToolStatus,
    val verificationSummary: String,
    val verificationMetrics: List<SettingsReadTimeAuditMetric> = emptyList(),
    val verificationNote: String? = null,
    val multiplierSummary: String,
    val localDisplaySummary: String,
    val today: SettingsReadTimeAuditCounter,
    val session: SettingsReadTimeAuditCounter,
    val retentionHint: String?,
    val events: List<SettingsReadTimeAuditEventItem>,
    val copyText: String,
)

interface SettingsReadTimeAuditController : SettingsToolController {
    fun auditState(context: Context): SettingsReadTimeAuditState
    fun exportReport(activity: Activity, reportText: String)
}

data class SettingsResolverRuleItem(
    val id: String,
    val purpose: String,
    val multiple: Boolean,
    val resolved: Boolean,
    val count: Int,
    val matchedNames: List<String>,
)

data class SettingsResolverStatusState(
    val total: Int,
    val success: Int,
    val fingerprint: String,
    val unavailableReason: String?,
    val prewarmAttempted: Boolean,
    val environment: String,
    val rules: List<SettingsResolverRuleItem>,
    val exportText: String,
)

interface SettingsResolverStatusController : SettingsToolController {
    fun resolverState(context: Context): SettingsResolverStatusState
    fun exportReport(activity: Activity)
}

interface SettingsCookieDiagnosticsController : SettingsToolController {
    fun exportReport(activity: Activity, reportText: String)
}

data class SettingsBookShieldCountItem(
    val key: String,
    val label: String,
    val count: Long,
)

data class SettingsBookShieldEventItem(
    val id: String,
    val title: String,
    val reasonKindKey: String,
    val reasonKindLabel: String,
    val reasonText: String,
    val locationKey: String,
    val locationLabel: String,
    val author: String?,
    val wordsLabel: String?,
    val category: String?,
    val tags: String?,
    val bookId: Long?,
    val source: String,
    val timeLabel: String,
)

data class SettingsBookShieldStatsState(
    val totalRemoved: Long,
    val retained: Int,
    val maxRetained: Int,
    val dropped: Long,
    val sessionStartLabel: String?,
    val locationCounts: List<SettingsBookShieldCountItem>,
    val reasonCounts: List<SettingsBookShieldCountItem>,
    val events: List<SettingsBookShieldEventItem>,
    val exportText: String,
)

interface SettingsBookShieldStatsController : SettingsToolController {
    fun statsState(context: Context): SettingsBookShieldStatsState
    fun exportReport(activity: Activity, reportText: String)
}
