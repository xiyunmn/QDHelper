package com.xiyunmn.qdhelper.feature.readtime

import com.xiyunmn.qdhelper.settings.api.SettingsReadTimeAuditCounter
import com.xiyunmn.qdhelper.settings.api.SettingsReadTimeAuditEventItem
import com.xiyunmn.qdhelper.settings.api.SettingsReadTimeAuditMetric
import com.xiyunmn.qdhelper.settings.api.SettingsToolStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class ReadTimeVerificationView(
    val badge: String,
    val status: SettingsToolStatus,
    val summary: String,
    val metrics: List<SettingsReadTimeAuditMetric> = emptyList(),
    val note: String? = null,
)

internal object ReadTimeAuditText {
    private val dateTimeFormat = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    internal fun counterItem(value: ReadTimeAuditCounters): SettingsReadTimeAuditCounter = SettingsReadTimeAuditCounter(
        reportedSummary = "${value.reportedRecords} 条 · 本地写入 ${value.insertSuccesses}/${value.insertAttempts} 条",
        originalDuration = formatDuration(value.reportedOriginalMillis),
        reportedDuration = formatDuration(value.reportedMillis),
        extraDuration = formatSignedDuration(value.extraReportedMillis),
        multiplierSummary = "写入 ${value.adjustmentInsertSuccesses}/${value.adjustmentAttempts} · 上报 ${value.adjustedReportedRecords} · 上限 ${value.clampedInsertSuccesses} 次",
    )

    internal fun countersText(label: String, value: ReadTimeAuditCounters): String = buildString {
        append(label).append("已上报：").append(value.reportedRecords).append(" 条")
        append(" · 本地写入：").append(value.insertSuccesses).append("/").append(value.insertAttempts).append(" 条")
        append("\n倍率生效：写入 ").append(value.adjustmentInsertSuccesses).append("/").append(value.adjustmentAttempts)
            .append(" 条 · 已上报 ").append(value.adjustedReportedRecords).append(" 条")
        append(" · 10分钟上限截断：").append(value.clampedInsertSuccesses).append(" 次")
        append("\n原始阅读时长：").append(formatDuration(value.reportedOriginalMillis))
        append("\n实际提交时长：").append(formatDuration(value.reportedMillis))
            .append("（差值 ").append(formatSignedDuration(value.extraReportedMillis)).append("）")
    }

    internal fun buildVerificationView(
        multiplierEnabled: Boolean,
        calibrationSuspended: Boolean,
        value: ReadTimeCloudVerification?,
    ): ReadTimeVerificationView {
        if (calibrationSuspended) {
            return ReadTimeVerificationView(
                badge = "今日暂停检测",
                status = SettingsToolStatus.Warning,
                summary = "今日已使用主动上报，云端时长混有补足增量，因此暂停自动倍率折损检测（上方服务端时长仍可正常刷新）。",
            )
        }
        if (!multiplierEnabled) {
            return ReadTimeVerificationView(
                badge = "未启用倍率",
                status = SettingsToolStatus.Neutral,
                summary = "当前按 1.0× 原始时长上报，无需检测倍率折损；开启「阅读时长倍率」后可在此核对服务端实际认可倍率。",
            )
        }
        if (value == null) {
            return ReadTimeVerificationView(
                badge = "待首次采样",
                status = SettingsToolStatus.Neutral,
                summary = "点击上方「刷新云端」记录当前起点；正常阅读满 1 分钟并等待宿主上报后再次刷新，即可检测服务端是否折损。",
            )
        }
        if (value.cloudDeltaMillis == null || value.status in setOf(
                ReadTimeCloudVerificationStatus.BASELINE,
                ReadTimeCloudVerificationStatus.NO_REPORTS,
                ReadTimeCloudVerificationStatus.RESET,
            )
        ) {
            val badge = if (value.status == ReadTimeCloudVerificationStatus.NO_REPORTS) "暂无新增上报" else "已记录起点"
            return ReadTimeVerificationView(
                badge = badge,
                status = SettingsToolStatus.Neutral,
                summary = "已记录当前云端起点。正常阅读满 1 分钟并等待宿主上报后，再次点击「刷新云端」即可对比服务端是否折损。",
            )
        }
        val submitted = formatDuration(value.reportedDeltaMillis ?: 0L)
        val cloudAdded = formatDuration(value.cloudDeltaMillis)
        val accepted = value.acceptedMultiplier?.let { String.format(Locale.US, "%.3f×", it) } ?: "--"
        val discounted = formatDuration(value.discountedMillis ?: 0L)
        val original = formatDuration(value.originalDeltaMillis ?: 0L)
        val (badge, status) = when (value.status) {
            ReadTimeCloudVerificationStatus.WAITING_FOR_CLOUD -> "等待云端更新" to SettingsToolStatus.Warning
            ReadTimeCloudVerificationStatus.ACCEPTED -> "无显著折损" to SettingsToolStatus.Success
            ReadTimeCloudVerificationStatus.DISCOUNTED -> "检测到折损" to SettingsToolStatus.Warning
            ReadTimeCloudVerificationStatus.EFFECTIVE_LIMIT_APPLIED -> "已自动限速" to SettingsToolStatus.Warning
            else -> "已核验" to SettingsToolStatus.Neutral
        }
        val acceptedTone = when (status) {
            SettingsToolStatus.Success -> SettingsToolStatus.Success
            SettingsToolStatus.Warning -> SettingsToolStatus.Warning
            else -> SettingsToolStatus.Neutral
        }
        val metrics = listOf(
            SettingsReadTimeAuditMetric("按倍率提交", submitted, SettingsToolStatus.Neutral),
            SettingsReadTimeAuditMetric("云端实增", cloudAdded, SettingsToolStatus.Success),
            SettingsReadTimeAuditMetric("实际认可", accepted, acceptedTone),
        )
        val summary = when (value.status) {
            ReadTimeCloudVerificationStatus.WAITING_FOR_CLOUD ->
                "本次提交后云端统计尚未同步更新，请稍后再点击「刷新云端」复查。"
            ReadTimeCloudVerificationStatus.ACCEPTED ->
                "服务端已基本全额认可本次提交时长（未检测到显著折损）。"
            ReadTimeCloudVerificationStatus.EFFECTIVE_LIMIT_APPLIED -> {
                val configured = value.configuredMultiplier?.let { String.format(Locale.US, "%.1f×", it) } ?: "--"
                val effective = value.effectiveMultiplierAfter?.let { String.format(Locale.US, "%.3f×", it) } ?: "--"
                "折损 $discounted · 生效倍率已自动收敛至 $effective（滑块仍保持 $configured，重新拖动滑块可解除限制）。"
            }
            else -> "检测到折损 $discounted，建议适当降低设定倍率后观察。"
        }
        return ReadTimeVerificationView(
            badge = badge,
            status = status,
            summary = summary,
            metrics = metrics,
            note = "采样原始阅读 $original",
        )
    }

    internal fun eventItem(id: String, event: ReadTimeAuditEvent): SettingsReadTimeAuditEventItem {
        val d = event.details
        val (statusLabel, status) = when {
            !event.daoSuccess -> "写入失败" to SettingsToolStatus.Error
            event.reportedAt != null -> "已上报" to SettingsToolStatus.Success
            else -> "待宿主上报" to SettingsToolStatus.Warning
        }
        val title = d.bookName?.takeIf(String::isNotBlank)
            ?: d.bookId.takeIf { it > 0 }?.let { "书号 $it" }
            ?: "未知书籍"
        val diff = event.persistedMillis - event.originalMillis
        val diffLabel = if (diff == 0L) "无增减" else formatSignedPrecise(diff)
        val multiplierTag = event.multiplier?.let { " · ×$it" }.orEmpty()
        val durationSummary = "原始 ${formatPrecise(event.originalMillis)} → 写入 ${formatPrecise(event.persistedMillis)}（$diffLabel）$multiplierTag"
        val processParts = buildList {
            add(
                when {
                    event.adjustmentApplied -> "已应用倍率"
                    event.adjustmentRequested -> "倍率未应用"
                    else -> "按原时长写入"
                },
            )
            if (event.clamped) add("触及 10 分钟单条上限")
            add("写入耗时 ${event.daoLatencyMillis}ms")
            add(if (event.encodedAfterDao) "加密串正常" else "加密串缺失")
            event.scaleError?.let { add("缩放异常：$it") }
            event.daoError?.let { add("写入异常：$it") }
            if (event.restoreFailed) add("实体恢复失败")
        }
        val normalProcessParts = buildList {
            add(
                when {
                    event.adjustmentApplied -> "已应用倍率"
                    event.adjustmentRequested -> "倍率未应用"
                    else -> "按原时长写入"
                },
            )
            add("写入耗时 ${event.daoLatencyMillis}ms")
            if (event.encodedAfterDao) add("加密串正常")
        }
        val abnormalLines = buildList {
            if (event.clamped) add("触及 10 分钟单条上限")
            if (!event.encodedAfterDao) add("加密串缺失")
            event.scaleError?.let { add("缩放异常：$it") }
            event.daoError?.let { add("写入异常：$it") }
            if (event.restoreFailed) add("实体恢复失败")
        }
        val chapterText = if (d.startChapterId == d.endChapterId) {
            "章节ID ${d.startChapterId}"
        } else {
            "章节ID ${d.startChapterId} → ${d.endChapterId}"
        }
        val vipLabel = when (d.chapterVip) {
            1 -> "VIP章"
            0 -> "免费章"
            else -> "VIP状态 ${d.chapterVip}"
        }
        val spanMillis = (d.endTime - d.startTime).coerceAtLeast(0L)
        val spanLine = "时段：${dateTime(d.startTime)} ～ ${dateTime(d.endTime)}（跨度 ${formatPrecise(spanMillis)}）"
        val confirmedLine = event.reportedAt?.let { "宿主上报确认：${dateTimeFormat.format(Date(it))}" }
        val primaryLines = buildList {
            add(normalProcessParts.joinToString(" · "))
            add(spanLine)
            confirmedLine?.let(::add)
        }
        val technicalLines = buildList {
            add("书号 ${d.bookId} · $chapterText")
            add("$vipLabel · 翻页模式 ${d.scrollMode} · 解锁状态 ${d.unlockStatus}（原因 ${d.unlockReason}）")
            d.source?.takeIf(String::isNotBlank)?.let { add("来源：$it") }
            d.extraJson?.takeIf { it.isNotBlank() && it != "{}" }?.let { add("扩展：$it") }
        }
        val details = buildList {
            add(spanLine)
            addAll(technicalLines)
            confirmedLine?.let(::add)
        }
        return SettingsReadTimeAuditEventItem(
            id = id,
            title = title,
            bookTypeLabel = bookTypeShortLabel(d.bookType),
            isAudio = d.bookType == 2,
            statusLabel = statusLabel,
            status = status,
            timeLabel = timeFormat.format(Date(event.recordedAt)),
            durationSummary = durationSummary,
            processSummary = processParts.joinToString(" · "),
            detailLines = details,
            primaryLines = primaryLines,
            abnormalLines = abnormalLines,
            technicalLines = technicalLines,
        )
    }

    internal fun eventPlainText(item: SettingsReadTimeAuditEventItem): String = buildString {
        append("${item.timeLabel} · ${item.statusLabel} · [${item.bookTypeLabel}] ${item.title}")
        append("\n").append(item.durationSummary)
        append("\n").append(item.processSummary)
        item.detailLines.forEach { append("\n").append(it) }
    }

    internal fun bookTypeShortLabel(bookType: Int): String = when (bookType) {
        1 -> "文字书"
        2 -> "有声书"
        7001, 7002 -> "听书"
        13 -> "漫剧"
        else -> "类型 $bookType"
    }

    internal fun formatDuration(millis: Long): String {
        val seconds = millis / 1000
        val hours = seconds / 3600
        val minutes = seconds % 3600 / 60
        val remaining = seconds % 60
        return buildString {
            if (hours > 0) append(hours).append(" 小时 ")
            if (hours > 0 || minutes > 0) append(minutes).append(" 分 ")
            append(remaining).append(" 秒")
        }
    }

    internal fun formatSecondsShort(seconds: Int): String {
        if (seconds < 0) return "--"
        val minutes = seconds / 60
        return when {
            minutes < 60 -> "${minutes}分钟"
            else -> {
                val h = minutes / 60
                val m = minutes % 60
                if (m == 0) "${h}小时" else "${h}小时${m}分"
            }
        }
    }

    private fun formatSignedDuration(millis: Long): String =
        (if (millis >= 0) "+" else "-") + formatDuration(kotlin.math.abs(millis))

    private fun formatPrecise(millis: Long): String = String.format(Locale.getDefault(), "%.2f 秒", millis / 1000.0)

    private fun formatSignedPrecise(millis: Long): String =
        String.format(Locale.getDefault(), "%+.2f 秒", millis / 1000.0)

    private fun dateTime(timestamp: Long): String =
        if (timestamp > 0) dateTimeFormat.format(Date(timestamp)) else "--"
}
