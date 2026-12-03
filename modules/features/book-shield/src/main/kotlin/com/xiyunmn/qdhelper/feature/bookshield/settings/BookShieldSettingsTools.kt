package com.xiyunmn.qdhelper.feature.bookshield.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.xiyunmn.qdhelper.config.BookShieldRuleOperationResult
import com.xiyunmn.qdhelper.config.BookShieldRuleRepository
import com.xiyunmn.qdhelper.config.SettingsRuntime
import com.xiyunmn.qdhelper.feature.api.runtime.ActivityCallbacks
import com.xiyunmn.qdhelper.feature.bookshield.policy.WordCountBlockRule
import com.xiyunmn.qdhelper.feature.bookshield.stats.BookShieldStats
import com.xiyunmn.qdhelper.feature.bookshield.ui.BookShieldStatsText
import com.xiyunmn.qdhelper.feature.bookshield.ui.bookShieldMetadataParts
import com.xiyunmn.qdhelper.feature.bookshield.ui.formatShieldWords
import com.xiyunmn.qdhelper.foundation.identity.OwnerId
import com.xiyunmn.qdhelper.hook.activity.ActivityResultRegistry
import com.xiyunmn.qdhelper.hook.concurrency.ManagedExecutor
import com.xiyunmn.qdhelper.settings.api.*
import com.xiyunmn.qdhelper.shared.io.OemFilePickerLauncher
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object BookShieldWordRangeTool : SettingsToolController {
    private val worker = ManagedExecutor("feature.book-shield.settings-range", "QDHelper-RangeSettings")
    override fun read(context: Context): SettingsToolState {
        val rules = BookShieldRuleRepository.snapshot(context)
        return SettingsToolState(
            text = "屏蔽 ≤ 下限或 ≥ 上限的书籍。留空停用对应一侧；字数未知或不大于 0 的书籍始终放行。",
            fields = listOf(
                SettingsToolField("atMost", "下限（≤）", rules.wordsAtMost?.toString().orEmpty(), true, rangeEnd = "atLeast"),
                SettingsToolField("atLeast", "上限（≥）", rules.wordsAtLeast?.toString().orEmpty(), true),
            ),
            commands = listOf(SettingsToolCommand("clear-draft", "清空输入"), SettingsToolCommand("save", "保存")),
        )
    }
    override fun execute(activity: Activity, command: String, values: Map<String, String>, result: (SettingsToolResult) -> Unit): AutoCloseable? {
        val context = activity.applicationContext
        val low = values["atMost"].orEmpty().trim(); val high = values["atLeast"].orEmpty().trim()
        val rule = WordCountBlockRule.parse(low, high)
        if (rule.validationError != null) { result(SettingsToolResult(read(context).copy(error = rule.validationError))); return null }
        if (!worker.execute {
            val saved = BookShieldRuleRepository.update(context) { it.copy(wordsAtMost = rule.atMost, wordsAtLeast = rule.atLeast) }
            result(
                if (saved is BookShieldRuleOperationResult.Success) SettingsToolResult(close = true)
                else SettingsToolResult(read(context).copy(error = (saved as BookShieldRuleOperationResult.Failure).error.displayMessage())),
            )
        }) result(SettingsToolResult(message = "保存未启动，请重新打开设置"))
        return null
    }
}

internal object BookShieldStatsTool : SettingsBookShieldStatsController {
    override val refreshIntervalMillis = 1500L
    private const val REQUEST_EXPORT_SHIELD_STATS = 0x514459
    private const val MAX_RETAINED_EVENTS = 400
    private val mainHandler = Handler(Looper.getMainLooper())
    private val exportWorker = ManagedExecutor("feature.book-shield.export", "QDHelper-ShieldExport")
    private var mutation = Long.MIN_VALUE
    private var cached = SettingsToolState()
    private var statsMutation = Long.MIN_VALUE
    private var cachedStats = SettingsBookShieldStatsState(
        totalRemoved = 0L,
        retained = 0,
        maxRetained = MAX_RETAINED_EVENTS,
        dropped = 0L,
        sessionStartLabel = null,
        locationCounts = emptyList(),
        reasonCounts = emptyList(),
        events = emptyList(),
        exportText = "",
    )

    override fun read(context: Context): SettingsToolState {
        val signature = BookShieldStats.mutationSignature()
        if (signature == mutation) return cached
        val snapshot = BookShieldStats.snapshot()
        mutation = signature
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        cached = SettingsToolState(
            text = "本次运行共屏蔽 ${snapshot.totalRemoved} 本\n" + BookShieldStatsText.metaOf(snapshot) + "\n" + BookShieldStatsText.breakdownOf(snapshot),
            entries = snapshot.events.mapIndexed { index, event ->
                val reason = BookShieldStatsText.reasonText(event)
                val locationLabel = SettingsRuntime.bookShieldLocationLabel(event.location)
                val location = if (locationLabel == event.location) event.location else "$locationLabel（${event.location}）"
                SettingsToolEntry(
                    id = "${snapshot.sessionStart}:${snapshot.totalRemoved - index}",
                    title = event.title ?: "未知书名",
                    detail = listOf(
                        reason,
                        location,
                        bookShieldMetadataParts(event).joinToString(" · "),
                        timeFmt.format(Date(event.timestamp)),
                    ).joinToString("\n"),
                    emphasizedText = reason,
                )
            },
            commands = listOf(SettingsToolCommand("clear", "清空统计", "只清空本次运行统计，不修改屏蔽规则。")),
        )
        return cached
    }

    override fun statsState(context: Context): SettingsBookShieldStatsState {
        val signature = BookShieldStats.mutationSignature()
        if (signature == statsMutation) return cachedStats
        val snapshot = BookShieldStats.snapshot()
        statsMutation = signature
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val sessionFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val locationCounts = snapshot.locationCounts.entries
            .sortedByDescending { it.value }
            .map { SettingsBookShieldCountItem(it.key, SettingsRuntime.bookShieldLocationLabel(it.key), it.value) }
        val reasonCounts = snapshot.reasonCounts.entries
            .sortedByDescending { it.value }
            .map { SettingsBookShieldCountItem(it.key.name, it.key.label, it.value) }
        val events = snapshot.events.mapIndexed { index, event ->
            SettingsBookShieldEventItem(
                id = "${snapshot.sessionStart}:${snapshot.totalRemoved - index}:${event.timestamp}",
                title = event.title?.trim()?.takeIf(String::isNotEmpty) ?: "未知书名",
                reasonKindKey = event.reasonKind.name,
                reasonKindLabel = event.reasonKind.label,
                reasonText = BookShieldStatsText.reasonText(event),
                locationKey = event.location,
                locationLabel = SettingsRuntime.bookShieldLocationLabel(event.location),
                author = event.author?.trim()?.takeIf(String::isNotEmpty),
                wordsLabel = formatShieldWords(event.words),
                category = event.category?.trim()?.takeIf(String::isNotEmpty),
                tags = event.tags?.trim()?.takeIf(String::isNotEmpty),
                bookId = event.bookId?.takeIf { it > 0L },
                source = event.source.trim(),
                timeLabel = timeFmt.format(Date(event.timestamp)),
            )
        }
        val legacy = read(context)
        val exportText = legacy.text + legacy.entries.joinToString(
            separator = "\n\n",
            prefix = if (legacy.entries.isEmpty()) "" else "\n\n",
        ) { "${it.title}\n${it.detail}" }
        cachedStats = SettingsBookShieldStatsState(
            totalRemoved = snapshot.totalRemoved,
            retained = snapshot.retained,
            maxRetained = MAX_RETAINED_EVENTS,
            dropped = snapshot.dropped,
            sessionStartLabel = snapshot.sessionStart.takeIf { it > 0L }?.let { sessionFmt.format(Date(it)) },
            locationCounts = locationCounts,
            reasonCounts = reasonCounts,
            events = events,
            exportText = exportText,
        )
        return cachedStats
    }

    private val pendingExportText = java.util.concurrent.atomic.AtomicReference<String?>(null)

    override fun exportReport(activity: Activity, reportText: String) {
        pendingExportText.set(reportText)
        val registration = ActivityCallbacks.registerResult(
            OwnerId("book-shield"),
            REQUEST_EXPORT_SHIELD_STATS,
        ) { host, code, data ->
            val snapshotText = pendingExportText.getAndSet(null)
            val uri = data?.data
            if (code == Activity.RESULT_OK && uri != null && snapshotText != null) {
                val context = host.applicationContext
                if (!exportWorker.execute {
                    val message = runCatching {
                        val stream = context.contentResolver.openOutputStream(uri, "wt")
                            ?: error("无法打开保存位置")
                        stream.use { it.write(snapshotText.toByteArray(Charsets.UTF_8)) }
                        "屏蔽统计报告已导出"
                    }.getOrElse { "导出失败：${it.message ?: it.javaClass.simpleName}" }
                    notifyExport(host, message)
                }) {
                    notifyExport(host, "导出未启动，请重试")
                }
            }
            true
        }
        if (registration is ActivityResultRegistry.RegistrationResult.RequestCodeConflict) {
            pendingExportText.set(null)
            notifyExport(activity, "报告导出暂不可用")
            return
        }
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "QDHelper-book-shield-$timestamp.txt")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        if (!OemFilePickerLauncher.startActivityForResult(activity, intent, REQUEST_EXPORT_SHIELD_STATS)) {
            pendingExportText.set(null)
            notifyExport(activity, "无法打开文件保存位置")
        }
    }

    override fun execute(activity: Activity, command: String, values: Map<String, String>, result: (SettingsToolResult) -> Unit): AutoCloseable? {
        if (command == "clear") {
            BookShieldStats.clear()
            mutation = Long.MIN_VALUE
            statsMutation = Long.MIN_VALUE
        }
        result(SettingsToolResult(read(activity.applicationContext)))
        return null
    }

    private fun notifyExport(activity: Activity, message: String) {
        val ref = WeakReference(activity)
        mainHandler.post {
            val host = ref.get() ?: return@post
            if (!host.isFinishing && !host.isDestroyed) {
                Toast.makeText(host, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
