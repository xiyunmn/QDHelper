package com.xiyunmn.qdhelper.feature.bookshield.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.shared.compose.ModuleComposeTheme
import com.xiyunmn.qdhelper.shared.compose.ModuleDialogCard
import com.xiyunmn.qdhelper.shared.compose.ModuleSemanticTone
import com.xiyunmn.qdhelper.shared.compose.moduleSemanticColor
import kotlinx.coroutines.delay

@Composable
internal fun QuickShieldContent(session: QuickShieldSession) {
    LaunchedEffect(session.active) {
        if (session.active) while (true) {
            session.refresh()
            delay(500)
        }
    }
    ModuleComposeTheme(activity = session.activity, isVisible = { session.active }) {
        val colors = MaterialTheme.colorScheme
        val removeColor = moduleSemanticColor(ModuleSemanticTone.Error)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            ModuleDialogCard(
                modifier = Modifier.heightIn(max = (maxHeight - 16.dp).coerceAtLeast(120.dp)),
                maxWidth = 520.dp,
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("快速屏蔽", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                            Text("加入后自动启用屏蔽", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        TextButton(session::dismiss, colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)) { Text("关闭") }
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        session.rules.forEachIndexed { index, rule -> key(rule.kind) {
                            val present = session.membership[index]
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceContainer,
                                border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .3f)),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            if (present) "${rule.kind.label} · 已屏蔽" else rule.kind.label,
                                            Modifier.weight(1f),
                                            fontSize = 12.sp,
                                            color = if (present) removeColor else colors.onSurfaceVariant,
                                        )
                                        OutlinedButton(
                                            onClick = { session.copy(index) },
                                            modifier = Modifier.heightIn(min = 38.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            border = BorderStroke(.5.dp, colors.outlineVariant),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                                        ) { Text("复制", fontSize = 13.sp) }
                                        val container = if (present) removeColor.copy(alpha = .12f) else colors.primaryContainer
                                        val content = if (present) removeColor else colors.primary
                                        FilledTonalButton(
                                            onClick = { session.change(index) },
                                            enabled = !session.busy,
                                            modifier = Modifier.heightIn(min = 38.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = container, contentColor = content),
                                        ) {
                                            if (session.busy) {
                                                CircularProgressIndicator(Modifier.size(14.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                                            } else {
                                                Text(if (present) "移出" else "加入", fontSize = 13.sp)
                                            }
                                        }
                                    }
                                    // Keep the full width for long titles; actions share the label row.
                                    Text(
                                        rule.value,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                        fontFamily = if (rule.kind == QuickShieldRule.Kind.ID) FontFamily.Monospace else FontFamily.Default,
                                    )
                                }
                            }
                        } }
                    }
                }
            }
        }
    }
}
