package com.xiyunmn.qdhelper.settings.ui.compose.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import com.xiyunmn.qdhelper.shared.compose.ModuleDialogCard
import com.xiyunmn.qdhelper.shared.compose.ModuleFloatingDialog

/** Cancellation uses soft neutral fill + uniform 0.8dp hairline border to pair cleanly with the confirmation action. */
@Composable
internal fun ConsoleConfirmationDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    tone: SemanticTone? = null,
) {
    ModuleFloatingDialog(onDismissRequest = onDismiss) {
        BoxWithConstraints(Modifier.padding(8.dp)) {
            val colors = MaterialTheme.colorScheme
            val night = LocalModuleNightMode.current
            val stacked = maxWidth < 280.dp * LocalDensity.current.fontScale
            val confirmStyle = when (tone) {
                SemanticTone.Error -> ConsoleButtonStyle.DestructiveConfirm
                SemanticTone.Warning -> ConsoleButtonStyle.Caution
                SemanticTone.Info -> ConsoleButtonStyle.Tool
                else -> ConsoleButtonStyle.Primary
            }
            val cancelColors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (night) Color(0xFF2A2E38) else Color(0xFFEBF0F6),
                contentColor = if (night) Color(0xFFE2E8F0) else Color(0xFF334155),
            )
            val cancelBorder = BorderStroke(.8.dp, if (night) Color(0xFF94A3B8).copy(alpha = .36f) else Color(0xFF475569).copy(alpha = .25f))
            ModuleDialogCard(Modifier.heightIn(max = maxHeight)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(text, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), color = colors.onSurfaceVariant)
                    if (stacked) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConsoleActionButton(confirmLabel, onConfirm, Modifier.fillMaxWidth(), style = confirmStyle)
                            FilledTonalButton(onDismiss, Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp), border = cancelBorder, colors = cancelColors) { Text("取消") }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(onDismiss, Modifier.weight(1f).heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp), border = cancelBorder, colors = cancelColors) { Text("取消") }
                            ConsoleActionButton(confirmLabel, onConfirm, Modifier.weight(1f), style = confirmStyle)
                        }
                    }
                }
            }
        }
    }
}

/** Current tool commands: destructive clearing versus sensitive clipboard export. */
internal fun toolConfirmationTone(commandId: String): SemanticTone? = when (commandId) {
    "clear" -> SemanticTone.Error
    "copy" -> SemanticTone.Warning
    else -> null
}
