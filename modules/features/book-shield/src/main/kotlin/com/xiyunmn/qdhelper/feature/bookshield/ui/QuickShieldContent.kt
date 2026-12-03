package com.xiyunmn.qdhelper.feature.bookshield.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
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
        val night = LocalModuleNightMode.current
        val infoColor = moduleSemanticColor(ModuleSemanticTone.Info)
        val errorColor = moduleSemanticColor(ModuleSemanticTone.Error)
        val neutralBg = if (night) Color(0xFF2A2E38) else Color(0xFFEBF0F6)
        val neutralFg = if (night) Color(0xFFE2E8F0) else Color(0xFF334155)
        val neutralBorderColor = if (night) Color(0xFF94A3B8).copy(alpha = .36f) else Color(0xFF475569).copy(alpha = .25f)

        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            ModuleDialogCard(
                modifier = Modifier.heightIn(max = (maxHeight - 16.dp).coerceAtLeast(120.dp)),
                maxWidth = 520.dp,
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Header aligned with ModuleDialogCard / TaskRecordsDialog
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier.size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(infoColor.copy(alpha = if (night) .16f else .10f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            QuickShieldGlyph(infoColor, Modifier.size(18.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                "快速屏蔽",
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            Text(
                                "点击加入后立即生效并启用屏蔽",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Box(
                            Modifier.size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceContainer)
                                .clickable(role = Role.Button, onClick = session::dismiss)
                                .semantics { contentDescription = "关闭" },
                            contentAlignment = Alignment.Center,
                        ) {
                            QuickCloseGlyph(colors.onSurfaceVariant, Modifier.size(14.dp))
                        }
                    }

                    // Q1: Unified grouped card with compact inline actions
                    Surface(
                        modifier = Modifier.weight(1f, fill = false),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceContainer,
                        border = BorderStroke(.5.dp, colors.outlineVariant.copy(alpha = .45f)),
                    ) {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                            session.rules.forEachIndexed { index, rule ->
                                key(rule.kind) {
                                    if (index > 0) {
                                        HorizontalDivider(
                                            thickness = .5.dp,
                                            color = colors.outlineVariant.copy(alpha = .5f),
                                        )
                                    }
                                    val present = session.membership[index]
                                    val rowTint = if (present) errorColor.copy(alpha = if (night) .08f else .045f) else Color.Transparent
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .background(rowTint)
                                            .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    rule.kind.label,
                                                    fontSize = 11.5.sp,
                                                    color = colors.onSurfaceVariant,
                                                )
                                                if (present) {
                                                    Surface(
                                                        shape = RoundedCornerShape(5.dp),
                                                        color = errorColor.copy(alpha = if (night) .18f else .11f),
                                                    ) {
                                                        Text(
                                                            "已屏蔽",
                                                            Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = errorColor,
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                rule.value,
                                                fontSize = 14.5.sp,
                                                lineHeight = 20.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.onSurface,
                                                fontFamily = if (rule.kind == QuickShieldRule.Kind.ID) FontFamily.Monospace else FontFamily.Default,
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Surface(
                                                onClick = { session.copy(index) },
                                                modifier = Modifier.size(36.dp)
                                                    .semantics { contentDescription = "复制${rule.kind.label}" },
                                                shape = RoundedCornerShape(10.dp),
                                                color = neutralBg,
                                                border = BorderStroke(.8.dp, neutralBorderColor),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    QuickCopyGlyph(neutralFg, Modifier.size(16.dp))
                                                }
                                            }

                                            val actionColor = if (present) errorColor else colors.primary
                                            val actionBg = if (present) neutralBg else actionColor.copy(alpha = if (night) .18f else .10f)
                                            val actionBorder = BorderStroke(
                                                .8.dp,
                                                actionColor.copy(alpha = if (night) .42f else .34f),
                                            )
                                            FilledTonalButton(
                                                onClick = { session.change(index) },
                                                enabled = !session.busy,
                                                modifier = Modifier.heightIn(min = 36.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                border = if (!session.busy) actionBorder else null,
                                                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
                                                colors = ButtonDefaults.filledTonalButtonColors(
                                                    containerColor = actionBg,
                                                    contentColor = actionColor,
                                                ),
                                            ) {
                                                if (session.busy) {
                                                    CircularProgressIndicator(
                                                        Modifier.size(14.dp),
                                                        color = LocalContentColor.current,
                                                        strokeWidth = 2.dp,
                                                    )
                                                } else {
                                                    Text(
                                                        if (present) "移出" else "加入",
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickShieldGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.86f, h * 0.24f)
            lineTo(w * 0.86f, h * 0.50f)
            cubicTo(w * 0.86f, h * 0.72f, w * 0.69f, h * 0.85f, w * 0.50f, h * 0.92f)
            cubicTo(w * 0.31f, h * 0.85f, w * 0.14f, h * 0.72f, w * 0.14f, h * 0.50f)
            lineTo(w * 0.14f, h * 0.24f)
            close()
        }
        drawPath(path, color = color, style = stroke)
        drawLine(color, Offset(w * 0.38f, h * 0.42f), Offset(w * 0.62f, h * 0.66f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.62f, h * 0.42f), Offset(w * 0.38f, h * 0.66f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
private fun QuickCopyGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val r = 2.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.34f, h * 0.30f),
            size = Size(w * 0.52f, h * 0.56f),
            cornerRadius = CornerRadius(r, r),
            style = stroke,
        )
        val back = Path().apply {
            moveTo(w * 0.66f, h * 0.30f)
            lineTo(w * 0.66f, h * 0.20f)
            quadraticTo(w * 0.66f, h * 0.14f, w * 0.60f, h * 0.14f)
            lineTo(w * 0.20f, h * 0.14f)
            quadraticTo(w * 0.14f, h * 0.14f, w * 0.14f, h * 0.20f)
            lineTo(w * 0.14f, h * 0.64f)
            quadraticTo(w * 0.14f, h * 0.70f, w * 0.20f, h * 0.70f)
            lineTo(w * 0.34f, h * 0.70f)
        }
        drawPath(back, color = color, style = stroke)
    }
}

@Composable
private fun QuickCloseGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val pad = size.minDimension * 0.18f
        val sw = 1.8.dp.toPx()
        drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), strokeWidth = sw, cap = StrokeCap.Round)
    }
}
