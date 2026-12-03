package com.xiyunmn.qdhelper.feature.diagnostics.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.xiyunmn.qdhelper.feature.api.runtime.ActivityCallbacks
import com.xiyunmn.qdhelper.feature.diagnostics.cookie.CookieDebugInfo
import com.xiyunmn.qdhelper.foundation.identity.OwnerId
import com.xiyunmn.qdhelper.hook.activity.ActivityResultRegistry
import com.xiyunmn.qdhelper.hook.concurrency.ManagedExecutor
import com.xiyunmn.qdhelper.host.api.gateway.ResolverDiagnosticsGateway
import com.xiyunmn.qdhelper.host.api.gateway.ResolverStatusSnapshot
import com.xiyunmn.qdhelper.settings.api.*
import com.xiyunmn.qdhelper.shared.io.OemFilePickerLauncher
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal class ResolverSettingsTool(private val gateway: ResolverDiagnosticsGateway) : SettingsResolverStatusController {
    override val refreshIntervalMillis = 1500L
    private val rescanning = AtomicBoolean(false)

    override fun read(context: Context): SettingsToolState {
        val snapshot = gateway.snapshot()
        return SettingsToolState(
            text = formatSummary(snapshot),
            entries = snapshot.rules.map {
                SettingsToolEntry(
                    it.id,
                    (if (it.resolved) "已解析 · " else "未解析 · ") + it.id,
                    "${it.purpose}\n匹配 ${it.count} 个${if (it.multiple) "（多个目标）" else ""}\n${it.matchedNames.joinToString("\n")}",
                    if (it.resolved) SettingsToolStatus.Success else SettingsToolStatus.Warning,
                )
            },
            commands = listOf(SettingsToolCommand("rescan", "重新解析")),
            status = when {
                snapshot.unavailableReason != null -> SettingsToolStatus.Error
                !snapshot.prewarmAttempted || snapshot.success < snapshot.total -> SettingsToolStatus.Warning
                else -> SettingsToolStatus.Success
            },
        )
    }

    override fun resolverState(context: Context): SettingsResolverStatusState {
        val snapshot = gateway.snapshot()
        return SettingsResolverStatusState(
            total = snapshot.total,
            success = snapshot.success,
            fingerprint = snapshot.fingerprint,
            unavailableReason = snapshot.unavailableReason,
            prewarmAttempted = snapshot.prewarmAttempted,
            environment = snapshot.environment,
            rules = snapshot.rules.map { rule ->
                SettingsResolverRuleItem(
                    id = rule.id,
                    purpose = rule.purpose,
                    multiple = rule.multiple,
                    resolved = rule.resolved,
                    count = rule.count,
                    matchedNames = rule.matchedNames,
                )
            },
            exportText = formatExportReport(snapshot),
        )
    }

    override fun exportReport(activity: Activity) {
        pendingExportText.set(formatExportReport(gateway.snapshot()))
        val registration = ActivityCallbacks.registerResult(
            OwnerId("diagnostics"),
            REQUEST_EXPORT_RESOLVER_REPORT,
        ) { host, code, data ->
            val reportText = pendingExportText.getAndSet(null)
            val uri = data?.data
            if (code == Activity.RESULT_OK && uri != null && reportText != null) {
                val context = host.applicationContext
                if (!exportWorker.execute {
                    val message = runCatching {
                        val stream = context.contentResolver.openOutputStream(uri, "wt")
                            ?: error("无法打开保存位置")
                        stream.use { it.write(reportText.toByteArray(Charsets.UTF_8)) }
                        "DexKit 解析报告已导出"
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
            putExtra(Intent.EXTRA_TITLE, "QDHelper-dexkit-$timestamp.txt")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        if (!OemFilePickerLauncher.startActivityForResult(activity, intent, REQUEST_EXPORT_RESOLVER_REPORT)) {
            pendingExportText.set(null)
            notifyExport(activity, "无法打开文件保存位置")
        }
    }

    override fun execute(
        activity: Activity,
        command: String,
        values: Map<String, String>,
        result: (SettingsToolResult) -> Unit,
    ): AutoCloseable? {
        if (!rescanning.compareAndSet(false, true)) {
            result(SettingsToolResult(message = "正在解析，请稍候"))
            return null
        }
        gateway.rescan(activity.classLoader) { hits, failures, reason ->
            rescanning.set(false)
            result(
                SettingsToolResult(
                    message = reason?.let { "DexKit 不可用：$it" } ?: "解析完成：成功 $hits，失败 $failures",
                ),
            )
        }
        return null
    }

    private fun formatSummary(snapshot: ResolverStatusSnapshot): String =
        "已解析 ${snapshot.success} / ${snapshot.total}\n${snapshot.environment}\n指纹：${snapshot.fingerprint}\n" +
            (snapshot.unavailableReason ?: if (snapshot.prewarmAttempted) "已执行预热" else "尚未预热")

    private fun formatExportReport(snapshot: ResolverStatusSnapshot): String = buildString {
        appendLine("QDHelper DexKit 解析报告")
        appendLine("状态：已解析 ${snapshot.success} / ${snapshot.total}")
        appendLine("环境：${snapshot.environment}")
        appendLine("指纹：${snapshot.fingerprint}")
        appendLine("预热：${snapshot.unavailableReason ?: if (snapshot.prewarmAttempted) "已执行预热" else "尚未预热"}")
        if (snapshot.rules.isNotEmpty()) {
            appendLine()
            snapshot.rules.forEachIndexed { index, rule ->
                if (index > 0) appendLine()
                appendLine("${if (rule.resolved) "已解析" else "未解析"} · ${rule.id}")
                if (rule.purpose.isNotBlank()) appendLine(rule.purpose)
                appendLine("匹配 ${rule.count} 个${if (rule.multiple) "（多个目标）" else ""}")
                rule.matchedNames.forEach { appendLine(it) }
            }
        }
    }.trimEnd()

    private fun notifyExport(activity: Activity, message: String) {
        activity.runOnUiThread {
            Toast.makeText(activity.applicationContext, message, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        private const val REQUEST_EXPORT_RESOLVER_REPORT = 0x514457
        private val pendingExportText = java.util.concurrent.atomic.AtomicReference<String?>(null)
        private val exportWorker = ManagedExecutor("feature.diagnostics.resolver-export", "QDHelper-ResolverExport")
    }
}

internal object CookieSettingsTool : SettingsCookieDiagnosticsController {
    private const val REQUEST_EXPORT_COOKIE_REPORT = 0x514458
    private val pendingExportText = java.util.concurrent.atomic.AtomicReference<String?>(null)
    private val worker = ManagedExecutor("feature.diagnostics.settings-cookie", "QDHelper-SettingsCookie")
    override val initialCommand = "load"
    override fun read(context: Context) = SettingsToolState("正在读取账号、设备身份与宿主诊断…")
    override fun execute(activity: Activity, command: String, values: Map<String, String>, result: (SettingsToolResult) -> Unit): AutoCloseable? {
        val host = WeakReference(activity)
        val app = activity.applicationContext
        val cancelled = AtomicBoolean(false)
        val handler = Handler(Looper.getMainLooper())
        val accepted = worker.execute {
            runCatching { CookieDebugInfo.prepareHostCookieGetter(app) }
            handler.post {
                val current = host.get()
                if (!cancelled.get() && current != null && !current.isDestroyed && !current.isFinishing) {
                    val info = CookieDebugInfo.read(current)
                    result(SettingsToolResult(SettingsToolState(info.toDisplayText(), fullText = info.toFullText())))
                }
            }
        }
        if (!accepted) result(SettingsToolResult(SettingsToolState(error = "读取未启动，请重新打开设置")))
        return AutoCloseable { cancelled.set(true); host.clear(); handler.removeCallbacksAndMessages(null) }
    }

    override fun exportReport(activity: Activity, reportText: String) {
        pendingExportText.set(reportText)
        val registration = ActivityCallbacks.registerResult(
            OwnerId("diagnostics"),
            REQUEST_EXPORT_COOKIE_REPORT,
        ) { host, code, data ->
            val snapshotText = pendingExportText.getAndSet(null)
            val uri = data?.data
            if (code == Activity.RESULT_OK && uri != null && snapshotText != null) {
                val context = host.applicationContext
                if (!worker.execute {
                    val message = runCatching {
                        val stream = context.contentResolver.openOutputStream(uri, "wt")
                            ?: error("无法打开保存位置")
                        stream.use { it.write(snapshotText.toByteArray(Charsets.UTF_8)) }
                        "诊断报告已导出"
                    }.getOrElse { "导出失败：${it.message ?: it.javaClass.simpleName}" }
                    notify(host, message)
                }) {
                    notify(host, "导出未启动，请重试")
                }
            }
            true
        }
        if (registration is ActivityResultRegistry.RegistrationResult.RequestCodeConflict) {
            pendingExportText.set(null)
            notify(activity, "报告导出暂不可用")
            return
        }
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "QDHelper-identity-$timestamp.txt")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        if (!OemFilePickerLauncher.startActivityForResult(activity, intent, REQUEST_EXPORT_COOKIE_REPORT)) {
            pendingExportText.set(null)
            notify(activity, "无法打开文件保存位置")
        }
    }

    private fun notify(activity: Activity, message: String) {
        activity.runOnUiThread { Toast.makeText(activity.applicationContext, message, Toast.LENGTH_LONG).show() }
    }
}
