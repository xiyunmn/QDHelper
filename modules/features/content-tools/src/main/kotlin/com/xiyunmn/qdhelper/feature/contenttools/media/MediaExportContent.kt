package com.xiyunmn.qdhelper.feature.contenttools.media

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import com.xiyunmn.qdhelper.shared.compose.ModuleComposeTheme
import com.xiyunmn.qdhelper.shared.compose.ModuleDialogCard
import com.xiyunmn.qdhelper.shared.compose.ModuleSemanticTone
import com.xiyunmn.qdhelper.shared.compose.moduleSemanticColor

@Composable
internal fun MediaExportContent(session: MediaExportSession) {
    ModuleComposeTheme(activity = session.activity, isVisible = { session.active }) {
        val colors = MaterialTheme.colorScheme
        val night = LocalModuleNightMode.current
        val errorColor = moduleSemanticColor(ModuleSemanticTone.Error)
        val infoColor = moduleSemanticColor(ModuleSemanticTone.Info)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            ModuleDialogCard(
                modifier = Modifier.heightIn(max = (maxHeight * .82f - 16.dp).coerceAtLeast(120.dp)),
                maxWidth = 520.dp,
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            session.title,
                            Modifier.weight(1f),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(session::dismiss, colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)) {
                            Text("关闭")
                        }
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (session.audioUrl != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("文件名", fontSize = 12.sp, color = colors.onSurfaceVariant)
                                OutlinedTextField(
                                    value = session.filename,
                                    onValueChange = { session.filename = it },
                                    enabled = !session.started,
                                    singleLine = true,
                                    textStyle = LocalTextStyle.current.copy(fontSize = 15.sp, color = colors.onSurface),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = colors.primary.copy(alpha = .6f),
                                        unfocusedBorderColor = colors.outlineVariant.copy(alpha = .5f),
                                        focusedContainerColor = colors.surfaceContainerLowest,
                                        unfocusedContainerColor = colors.surfaceContainerLowest,
                                        disabledContainerColor = colors.surfaceContainer,
                                    ),
                                )
                            }
                            Text("无需先播放，下载后按原始格式保存，自动补齐文件扩展名。",
                                fontSize = 13.sp, color = colors.onSurfaceVariant)
                        } else {
                            Text("${session.items.size} 张表情", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
                            Text("保存到 Pictures/QDHelper，保留原始格式。关闭窗口后停止后续导出。",
                                fontSize = 13.sp, color = colors.onSurfaceVariant)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(session.status, Modifier.weight(1f), fontSize = 14.sp, color = colors.onSurface)
                            if (session.audioUrl == null && session.items.isNotEmpty() && (session.busy || session.completed > 0)) {
                                val pct = ((session.completed.toFloat() / session.items.size) * 100f).toInt().coerceIn(0, 100)
                                Text("$pct%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = infoColor)
                            }
                        }
                        if (session.busy) {
                            if (session.audioUrl == null && session.items.isNotEmpty()) {
                                val fraction = (session.completed.toFloat() / session.items.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth(), color = colors.primary)
                            } else {
                                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.primary)
                            }
                        }
                        if (session.failures.isNotEmpty()) {
                            Text("未保存的文件（${session.failures.size}）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = errorColor)
                            session.failures.forEach { Text(it, fontSize = 13.sp, color = colors.onSurfaceVariant) }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        val exportEnabled = session.ready && !session.busy && !session.started
                        FilledTonalButton(
                            onClick = session::start,
                            modifier = Modifier.heightIn(min = 44.dp),
                            enabled = exportEnabled,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(.8.dp, colors.primary.copy(alpha = if (night) .40f else .34f)).takeIf { exportEnabled },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.primary.copy(alpha = if (night) .18f else .10f),
                                contentColor = colors.primary,
                            ),
                        ) {
                            if (session.busy) {
                                CircularProgressIndicator(Modifier.size(15.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(if (session.busy) "正在导出" else "导出")
                        }
                    }
                }
            }
        }
    }
}
