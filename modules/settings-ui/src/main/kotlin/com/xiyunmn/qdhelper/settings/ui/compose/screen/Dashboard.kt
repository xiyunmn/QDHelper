package com.xiyunmn.qdhelper.settings.ui.compose.screen

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.host.api.gateway.ResolverStatusSnapshot
import com.xiyunmn.qdhelper.settings.api.SettingsRow
import com.xiyunmn.qdhelper.settings.ui.SettingsUiRuntime
import com.xiyunmn.qdhelper.settings.ui.compose.component.*
import com.xiyunmn.qdhelper.settings.ui.compose.navigation.SettingsEntry
import com.xiyunmn.qdhelper.settings.ui.compose.state.SettingsController
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Dashboard(entry: SettingsEntry, controller: SettingsController) {
    val config = SettingsUiRuntime.requireConfiguration()
    val version = remember { runCatching { controller.activity.packageManager.getPackageInfo(controller.activity.packageName, 0).versionName }.getOrNull() ?: "未知" }
    val moduleVersion by produceState(config.moduleVersion) {
        if (value.isBlank()) {
            val manager = controller.activity.packageManager
            val apk = com.xiyunmn.qdhelper.shared.compose.ModuleComposeEnvironment.moduleApkPath
            value = withContext(Dispatchers.IO) { runCatching { apk?.let { manager.getPackageArchiveInfo(it, 0)?.versionName } }.getOrNull().orEmpty() }
        }
    }
    val module = controller.catalog.rows.getValue("core.module-enabled") as SettingsRow.Toggle
    val about = remember(controller.catalog) { controller.catalog.rowsFor("about") }
    val focus = entry.focusRow
    LaunchedEffect(focus) {
        val target = when {
            focus == module.id -> "status"
            about.any { it.id == focus } -> "about"
            else -> null
        }
        if (target != null) {
            val count = snapshotFlow { entry.scroll.layoutInfo.totalItemsCount }.first { it > 1 }
            entry.scroll.animateScrollToItem(if (target == "status") 0 else count - 1)
            delay(1600)
            if (entry.focusRow == focus) entry.focusRow = null
        }
    }
    val moduleEnabled = controller.boolean(module.key)
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        state = entry.scroll,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
    ) {
        item("status") {
            ConsoleSurface {
                Column {
                    Row(
                        Modifier.fillMaxWidth()
                            .settingsFocusHighlight(focus == module.id)
                            .toggleable(moduleEnabled, role = Role.Switch, onValueChange = { controller.toggle(module, it) })
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val colors = MaterialTheme.colorScheme
                        val night = LocalModuleNightMode.current
                        val powerTint = if (moduleEnabled) colors.primary else colors.onSurfaceVariant
                        val powerBg = if (moduleEnabled) colors.primary.copy(alpha = if (night) .18f else .11f) else colors.onSurface.copy(alpha = if (night) .08f else .07f)
                        Surface(Modifier.size(38.dp), color = powerBg, shape = RoundedCornerShape(11.dp)) {
                            Box(contentAlignment = Alignment.Center) { ConsoleIcon("power", color = powerTint) }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("模块功能", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (moduleEnabled) "已启用" else "已关闭，仅保留设置入口",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(moduleEnabled, onCheckedChange = null)
                    }
                    RuntimeDetails(moduleVersion, version, config.frameworkName)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                    ResolverSummary(controller)
                }
            }
        }
        item("features-label") { SectionLabel("功能") }
        items(listOf("reading", "interface", "content", "account", "privacy", "tools"), key = { it }) { id ->
            DestinationCard(id, controller, Modifier.padding(bottom = 10.dp))
        }
        item("about-label") { SectionLabel("关于") }
        item("about") {
            ConsoleSurface {
                Column {
                    about.forEachIndexed { index, row ->
                        Box(Modifier.settingsFocusHighlight(focus == row.id)) {
                            SettingLine(row.title, row.summary, onClick = { controller.openRow(row) },
                                leading = { ConsoleIcon(row.id, color = semanticColor(SemanticTone.Info)) }) { Chevron() }
                        }
                        if (index < about.lastIndex) HorizontalDivider(
                            Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .35f),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuntimeDetails(moduleVersion: String, hostVersion: String, frameworkName: String) {
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val version = moduleVersion.takeIf { it.isNotBlank() }?.let { "v${it.removePrefix("v")}" } ?: "未知"
        Text("模块 $version", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("宿主 $hostVersion", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Android ${Build.VERSION.RELEASE}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("框架 $frameworkName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private enum class DexRingPhase { Loading, Idle, Success, Partial, Error }

@Composable
internal fun ResolverSummary(controller: SettingsController) {
    val gateway = SettingsUiRuntime.requireConfiguration().resolver
    val snapshot by produceState(controller.lastResolverSnapshot, gateway, controller.revision.intValue) {
        val loaded = withContext(Dispatchers.Default) { runCatching { gateway?.snapshot() }.getOrNull() }
        if (loaded != null) controller.lastResolverSnapshot = loaded
        value = loaded ?: controller.lastResolverSnapshot
    }
    val state = snapshot
    val summary = state?.let {
        if (it.unavailableReason != null) "暂不可用：${it.unavailableReason}"
        else if (!it.prewarmAttempted) "尚未预热"
        else "${it.success} / ${it.total} 个目标已解析"
    } ?: "读取中"
    val phase = when {
        state == null -> DexRingPhase.Loading
        state.unavailableReason != null -> DexRingPhase.Error
        !state.prewarmAttempted -> DexRingPhase.Idle
        state.total > 0 && state.success >= state.total -> DexRingPhase.Success
        else -> DexRingPhase.Partial
    }
    val statusTone = when (phase) {
        DexRingPhase.Error -> SemanticTone.Error
        DexRingPhase.Loading -> SemanticTone.Info
        DexRingPhase.Idle, DexRingPhase.Partial -> SemanticTone.Warning
        DexRingPhase.Success -> SemanticTone.Success
    }
    val ratio = if (state != null && state.total > 0) (state.success.toFloat() / state.total).coerceIn(0f, 1f) else 0f
    val stateKey = state?.let { "${phase.name}:${it.success}:${it.total}" }
    val statusColor = semanticColor(statusTone)
    Row(
        Modifier.fillMaxWidth().clickable { controller.openDestination("resolver") }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DexKitStatusRing(phase = phase, progress = ratio, color = statusColor, stateKey = stateKey, controller = controller)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("DexKit 解析状态", style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = statusColor)
        }
        Chevron()
    }
}

@Composable
private fun DexKitStatusRing(
    phase: DexRingPhase,
    progress: Float,
    color: Color,
    stateKey: String?,
    controller: SettingsController,
) {
    val targetProgress = when (phase) {
        DexRingPhase.Success -> 1f
        DexRingPhase.Partial -> progress
        else -> 0f
    }
    val targetCheck = if (phase == DexRingPhase.Success) 1f else 0f
    val alreadyAnimated = stateKey != null && controller.dexRingAnimatedKey == stateKey
    val progressAnim = remember { Animatable(if (alreadyAnimated) targetProgress else 0f) }
    val checkAnim = remember { Animatable(if (alreadyAnimated) targetCheck else 0f) }
    LaunchedEffect(stateKey, targetProgress, targetCheck) {
        if (stateKey == null) {
            progressAnim.snapTo(0f)
            checkAnim.snapTo(0f)
            return@LaunchedEffect
        }
        if (controller.dexRingAnimatedKey == stateKey) {
            progressAnim.snapTo(targetProgress)
            checkAnim.snapTo(targetCheck)
            return@LaunchedEffect
        }
        controller.dexRingAnimatedKey = stateKey
        coroutineScope {
            launch { progressAnim.animateTo(targetProgress, tween(durationMillis = 520, easing = FastOutSlowInEasing)) }
            launch { checkAnim.animateTo(targetCheck, tween(durationMillis = 280, delayMillis = 120)) }
        }
    }
    val animatedProgress = progressAnim.value
    val checkAlpha = checkAnim.value
    val spinAngle: Float
    val pulse: Float
    if (phase == DexRingPhase.Loading || phase == DexRingPhase.Idle) {
        val infinite = rememberInfiniteTransition(label = "dex-ring-loop")
        spinAngle = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
            label = "dex-ring-spin",
        ).value
        pulse = infinite.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "dex-ring-pulse",
        ).value
    } else {
        spinAngle = 0f
        pulse = 1f
    }
    Surface(
        modifier = Modifier.size(38.dp),
        color = color.copy(alpha = .12f),
        shape = RoundedCornerShape(11.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(28.dp)) {
                val strokePx = 2.8.dp.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                val topLeft = Offset(inset, inset)
                when (phase) {
                    DexRingPhase.Loading -> {
                        drawArc(color.copy(alpha = .2f), 0f, 360f, false, topLeft, arcSize, style = Stroke(strokePx))
                        drawArc(color, spinAngle - 90f, 110f, false, topLeft, arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                    }
                    DexRingPhase.Idle -> {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(4.5.dp.toPx(), 3.5.dp.toPx()), 0f)
                        drawArc(
                            color.copy(alpha = pulse),
                            0f,
                            360f,
                            false,
                            topLeft,
                            arcSize,
                            style = Stroke(strokePx * 0.9f, cap = StrokeCap.Round, pathEffect = dash),
                        )
                        drawCircle(color.copy(alpha = pulse), radius = 2.8.dp.toPx(), center = center)
                    }
                    DexRingPhase.Success -> {
                        drawArc(color.copy(alpha = .2f), 0f, 360f, false, topLeft, arcSize, style = Stroke(strokePx))
                        drawArc(color, -90f, 360f * animatedProgress, false, topLeft, arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                        if (checkAlpha > 0.01f) {
                            val check = Path().apply {
                                moveTo(size.width * 0.30f, size.height * 0.51f)
                                lineTo(size.width * 0.44f, size.height * 0.65f)
                                lineTo(size.width * 0.71f, size.height * 0.37f)
                            }
                            drawPath(
                                path = check,
                                color = color.copy(alpha = checkAlpha),
                                style = Stroke(strokePx * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                    DexRingPhase.Partial -> {
                        drawArc(color.copy(alpha = .2f), 0f, 360f, false, topLeft, arcSize, style = Stroke(strokePx))
                        drawArc(color, -90f, 360f * animatedProgress, false, topLeft, arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                    }
                    DexRingPhase.Error -> {
                        drawArc(color.copy(alpha = .85f), 0f, 360f, false, topLeft, arcSize, style = Stroke(strokePx))
                        drawLine(
                            color = color,
                            start = Offset(center.x, size.height * 0.28f),
                            end = Offset(center.x, size.height * 0.56f),
                            strokeWidth = strokePx * 0.85f,
                            cap = StrokeCap.Round,
                        )
                        drawCircle(color, radius = strokePx * 0.52f, center = Offset(center.x, size.height * 0.71f))
                    }
                }
            }
            if (phase == DexRingPhase.Partial) {
                Text(
                    "${(progress * 100f).roundToInt()}%",
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = color,
                )
            }
        }
    }
}

@Composable
internal fun DestinationCard(id: String, controller: SettingsController, modifier: Modifier = Modifier) {
    val destination = controller.catalog.destinations.getValue(id)
    ConsoleSurface(modifier) {
        Row(Modifier.fillMaxWidth().clickable { controller.openDestination(id) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(id)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(destination.title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                if (destination.summary.isNotBlank()) Text(destination.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Chevron()
        }
    }
}
