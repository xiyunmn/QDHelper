package com.xiyunmn.qdhelper.feature.bookshield.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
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
        val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.25f)
        val titleColWidth = 74.dp * fontScale
        val errorColor = moduleSemanticColor(ModuleSemanticTone.Error)
        val neutralBg = if (night) Color(0xFF2A2E38) else Color(0xFFEBF0F6)
        val neutralFg = if (night) Color(0xFFE2E8F0) else Color(0xFF334155)
        val neutralBorder = BorderStroke(
            .8.dp,
            if (night) Color(0xFF94A3B8).copy(alpha = .36f) else Color(0xFF475569).copy(alpha = .25f),
        )
        val addBg = colors.primary.copy(alpha = if (night) .18f else .10f)
        val addBorder = BorderStroke(.8.dp, colors.primary.copy(alpha = if (night) .40f else .34f))
        val selectedRowBg = if (night) errorColor.copy(alpha = .11f) else colors.primaryContainer.copy(alpha = .55f)
        val removeBorder = BorderStroke(.8.dp, errorColor.copy(alpha = if (night) .40f else .34f))

        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            ModuleDialogCard(
                modifier = Modifier.heightIn(max = (maxHeight * .82f - 16.dp).coerceAtLeast(160.dp)),
                maxWidth = 520.dp,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        Modifier.weight(1f).padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            "快速屏蔽",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Text(
                            "加入后立即生效并启用屏蔽",
                            fontSize = 12.5.sp,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = session::dismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
                    ) {
                        Text("关闭", fontSize = 14.5.sp)
                    }
                }

                // Pure un-nested list: fixed title column + flex-fill wide buttons + 3dp left status bar
                Column(
                    Modifier.fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 14.dp),
                ) {
                    session.rules.forEachIndexed { index, rule ->
                        key(rule.kind) {
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    thickness = .5.dp,
                                    color = colors.outlineVariant.copy(alpha = .35f),
                                )
                            }
                            val present = session.membership[index]
                            Box(
                                Modifier.fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (present) selectedRowBg else Color.Transparent),
                            ) {
                                Box(
                                    Modifier.matchParentSize()
                                        .padding(start = 3.dp, top = 13.dp, bottom = 13.dp),
                                ) {
                                    Box(
                                        Modifier.width(3.dp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(if (present) errorColor else Color.Transparent),
                                    )
                                }

                                Column(
                                    Modifier.fillMaxWidth()
                                        .padding(start = 13.dp, end = 10.dp, top = 13.dp, bottom = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(9.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(
                                            Modifier.width(titleColWidth),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                rule.kind.label,
                                                fontSize = 16.sp,
                                                lineHeight = 20.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (present) errorColor else colors.onSurface,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                            if (present) {
                                                Text(
                                                    "已屏蔽",
                                                    fontSize = 10.5.sp,
                                                    lineHeight = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = errorColor,
                                                    maxLines = 1,
                                                )
                                            }
                                        }

                                        Row(
                                            Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Surface(
                                                onClick = { session.copy(index) },
                                                modifier = Modifier.weight(1f).height(42.dp),
                                                shape = RoundedCornerShape(12.dp),
                                                color = neutralBg,
                                                border = neutralBorder,
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        "复制",
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = neutralFg,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }

                                            Surface(
                                                onClick = { session.change(index) },
                                                modifier = Modifier.weight(1f).height(42.dp),
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (present) colors.surfaceContainerLow else addBg,
                                                border = if (present) removeBorder else addBorder,
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        if (present) "移出" else "加入",
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (present) errorColor else colors.primary,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Text(
                                        rule.value,
                                        Modifier.fillMaxWidth(),
                                        fontSize = 16.5.sp,
                                        lineHeight = 24.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                        fontFamily = if (rule.kind == QuickShieldRule.Kind.ID) FontFamily.Monospace else FontFamily.Default,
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
