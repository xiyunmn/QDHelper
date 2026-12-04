package com.xiyunmn.qdhelper.feature.readtime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.xiyunmn.qdhelper.config.SettingsRuntime
import com.xiyunmn.qdhelper.feature.api.runtime.ActivityCallbacks
import com.xiyunmn.qdhelper.foundation.identity.OwnerId
import com.xiyunmn.qdhelper.hook.activity.ActivityResultRegistry
import com.xiyunmn.qdhelper.hook.concurrency.ManagedExecutor
import com.xiyunmn.qdhelper.settings.api.*
import com.xiyunmn.qdhelper.shared.io.OemFilePickerLauncher
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

internal object ReadTimeAuditTool : SettingsReadTimeAuditController {
    override val refreshIntervalMillis = 1500L
    override val initialCommand = "auto-query"
    private const val REQUEST_EXPORT_READ_TIME_AUDIT = 0x51445A
    private val mainHandler = Handler(Looper.getMainLooper())
    private val exportWorker = ManagedExecutor("feature.read-time.export", "QDHelper-ReadTimeExport")
    private val pendingExportText = AtomicReference<String?>(null)

    private data class CachedProbe(
        val userId: Long?,
        val cloud: ReadTimeCloudProbe.Result?,
        val local: ReadTimeLocalStatisticsStore.Totals?,
        val error: String?,
    )

    @Volatile
    private var cachedProbe: CachedProbe? = null

    override fun auditState(context: Context): SettingsReadTimeAuditState {
        val userId = ReadTimeRuntime.userId(context)
        val state = ReadTimeReportAuditStore.snapshot(context, userId)
        val verification = ReadTimeCloudAuditStore.snapshot(context, userId).latest
        val probe = cachedProbe?.takeIf { it.userId == userId }
        val multiplierEnabled = SettingsRuntime.isReadTimeMultiplierEnabled(context)
        val multiplier = ReadTimeCloudPresentationPolicy.multiplierState(
            enabled = multiplierEnabled,
            raw = SettingsRuntime.readTimeMultiplierRaw(context),
            automaticLimitRaw = ReadTimeCloudAuditStore.automaticLimit(context, userId)?.toString().orEmpty(),
        )
        val localDisplay = if (SettingsRuntime.isReadTimeLocalDisplayRealEnabled(context)) "本地原始时长" else "与上报一致"
        val accountLabel = when (userId) {
            null -> "无法识别"
            0L -> "游客"
            else -> userId.toString()
        }
        val verifyView = ReadTimeAuditText.buildVerificationView(
            multiplierEnabled = multiplierEnabled,
            calibrationSuspended = false,
            value = verification,
        )
        val todayCounter = ReadTimeAuditText.counterItem(state.today)
        val sessionCounter = ReadTimeAuditText.counterItem(state.session)
        val events = state.events.asReversed().mapIndexed { index, event ->
            ReadTimeAuditText.eventItem(
                "$userId:${event.recordedAt}:${state.droppedEvents + state.events.size - index}",
                event,
            )
        }
        val cloudToday = probe?.cloud?.let { ReadTimeAuditText.formatSecondsShort(it.todaySeconds) } ?: "--"
        val cloudWeek = probe?.cloud?.let { ReadTimeAuditText.formatSecondsShort(it.weekSeconds) } ?: "--"
        val localToday = probe?.local?.let { ReadTimeAuditText.formatSecondsShort(it.todaySeconds) }
            ?: ReadTimeAuditText.formatSecondsShort((state.today.reportedOriginalMillis / 1000L).toInt())
        val localTodayMeta = probe?.local?.let { "${it.todayRecords}条" } ?: "${state.today.reportedRecords}条"
        val localWeekMeta = probe?.local?.let { "本周 ${ReadTimeAuditText.formatSecondsShort(it.weekSeconds)}" }
            ?: "待刷新本周"
        val retentionHint = if (state.droppedEvents > 0) {
            "仅保留近期明细（早期 ${state.droppedEvents} 条已自动清理）"
        } else {
            null
        }
        val copyText = buildString {
            append("当前账号：").append(accountLabel)
            append("\n服务端今日：").append(cloudToday).append(" · 本周：").append(cloudWeek)
            append("\n本地原始今日：").append(localToday).append("（").append(localTodayMeta).append("）")
            probe?.local?.let {
                append(" · 本周：").append(ReadTimeAuditText.formatSecondsShort(it.weekSeconds))
                    .append("（").append(it.weekRecords).append(" 条）")
            }
            append("\n当前倍率：").append(multiplier.label).append(" · 本地显示：").append(localDisplay)
            append("\n\n倍率折损检测：").append(verifyView.badge)
            if (verifyView.metrics.isNotEmpty()) {
                append("\n  ").append(verifyView.metrics.joinToString(" · ") { "${it.label} ${it.value}" })
            }
            if (verifyView.summary.isNotBlank()) append("\n  ").append(verifyView.summary)
            verifyView.note?.let { append("\n  ").append(it) }
            append("\n\n").append(ReadTimeAuditText.countersText("今日", state.today))
            append("\n\n").append(ReadTimeAuditText.countersText("本次启动", state.session))
            retentionHint?.let { append("\n\n").append(it) }
            if (events.isNotEmpty()) {
                append("\n\n").append(events.joinToString("\n\n", transform = ReadTimeAuditText::eventPlainText))
            }
        }
        return SettingsReadTimeAuditState(
            accountLabel = accountLabel,
            cloudToday = cloudToday,
            cloudWeek = cloudWeek,
            cloudReady = probe?.cloud != null,
            cloudHint = probe?.error,
            localToday = localToday,
            localTodayMeta = localTodayMeta,
            localWeekMeta = localWeekMeta,
            verificationBadge = verifyView.badge,
            verificationStatus = verifyView.status,
            verificationSummary = verifyView.summary,
            verificationMetrics = verifyView.metrics,
            verificationNote = verifyView.note,
            multiplierSummary = multiplier.label,
            localDisplaySummary = localDisplay,
            today = todayCounter,
            session = sessionCounter,
            retentionHint = retentionHint,
            events = events,
            copyText = copyText,
        )
    }

    override fun read(context: Context): SettingsToolState {
        val snapshot = auditState(context)
        return SettingsToolState(
            text = snapshot.copyText,
            commands = listOf(
                SettingsToolCommand("query", "核验云端"),
                SettingsToolCommand("clear", "清空记录", "清除本账号的上报明细和核验对照基准，不影响宿主原始阅读记录与自动倍率上限。"),
            ),
        )
    }

    override fun execute(activity: Activity, command: String, values: Map<String, String>, result: (SettingsToolResult) -> Unit): AutoCloseable? {
        val app = activity.applicationContext
        if (command == "query" || command == "auto-query") {
            val manual = command == "query"
            val loader = activity.javaClass.classLoader
            val query = loader?.let { ReadTimeRuntime.session(app, it) }?.query { response ->
                val error = when {
                    response.cancelled -> if (manual) "刷新已取消，请重试。" else null
                    response.cloud == null -> "未能拉取云端数据，请稍后重试。"
                    else -> null
                }
                val existing = cachedProbe?.takeIf { it.userId == response.userId && it.cloud != null }
                cachedProbe = if (response.cloud != null) {
                    CachedProbe(response.userId, response.cloud, response.local, null)
                } else if (existing != null) {
                    existing.copy(local = response.local ?: existing.local, error = if (manual) error else null)
                } else {
                    CachedProbe(response.userId, null, response.local, error)
                }
                val message = if (manual && error != null && !response.cancelled) error else ""
                result(SettingsToolResult(read(app), message))
            }
            if (query == null) {
                val err = "当前环境暂不支持云端查询"
                cachedProbe = CachedProbe(ReadTimeRuntime.userId(app), null, null, err)
                result(SettingsToolResult(read(app), if (manual) err else ""))
            }
            return query
        }
        val user = ReadTimeRuntime.userId(app)
        val cleared = user != null && ReadTimeRuntime.session(app)?.clearAudit(user) == true
        result(SettingsToolResult(read(app), if (cleared) "" else "清空未完成，请确认当前账号后重试"))
        return null
    }

    override fun exportReport(activity: Activity, reportText: String) {
        pendingExportText.set(reportText)
        val registration = ActivityCallbacks.registerResult(
            OwnerId("read-time"),
            REQUEST_EXPORT_READ_TIME_AUDIT,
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
                        "上报记录报告已导出"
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
            putExtra(Intent.EXTRA_TITLE, "QDHelper-read-time-$timestamp.txt")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        if (!OemFilePickerLauncher.startActivityForResult(activity, intent, REQUEST_EXPORT_READ_TIME_AUDIT)) {
            pendingExportText.set(null)
            notifyExport(activity, "无法打开文件保存位置")
        }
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
