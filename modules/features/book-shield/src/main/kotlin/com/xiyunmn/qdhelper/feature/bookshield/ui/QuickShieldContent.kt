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
        val errorColor = moduleSemanticColor(ModuleSemanticTone.Error)
        val neutralBg = if (night) Color(0xFF262A35) else Color(0xFFF1F3F6)
        val neutralFg = if (night) Color(0xFFE4E4E7) else Color(0xFF3F3F46)
        val selectedRowBg = if (night) errorColor.copy(alpha = .11f) else colors.primaryContainer.copy(alpha = .55f)
        val removeBorder = BorderStroke(.8.dp, errorColor.copy(alpha = if (night) .38f else .30f))

        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            ModuleDialogCard(
                modifier = Modifier.heightIn(max = (maxHeight * .82f - 16.dp).coerceAtLeast(160.dp)),
                maxWidth = 520.dp,
            ) {
                // Clean un-divided header matching CopyDialogContent & FontChoiceDialog
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 16.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        Modifier.weight(1f).padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            "快速屏蔽",
                            fontSize = 19.sp,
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
                        Text("关闭", fontSize = 14.sp)
                    }
                }

                // Pure un-nested list: only shielded items float a soft rounded tint like FontChoiceDialog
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
                            Column(
                                Modifier.fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (present) selectedRowBg else Color.Transparent)
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            rule.kind.label,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.onSurfaceVariant,
                                        )
                                        if (present) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = errorColor.copy(alpha = if (night) .20f else .12f),
                                            ) {
                                                Text(
                                                    "已屏蔽",
                                                    Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = errorColor,
                                                )
                                            }
                                        }
                                    }

                                    // Equal-width, generous tonal buttons matching CopyDialog / FontChoiceDialog
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            onClick = { session.copy(index) },
                                            modifier = Modifier.width(72.dp).height(34.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = neutralBg,
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    "复制",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = neutralFg,
                                                )
                                            }
                                        }

                                        Surface(
                                            onClick = { session.change(index) },
                                            modifier = Modifier.width(72.dp).height(34.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (present) colors.surfaceContainerLow else colors.primaryContainer,
                                            border = if (present) removeBorder else null,
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    if (present) "移出" else "加入",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (present) errorColor else colors.primary,
                                                )
                                            }
                                        }
                                    }
                                }

                                Text(
                                    rule.value,
                                    Modifier.fillMaxWidth(),
                                    fontSize = 16.sp,
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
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
