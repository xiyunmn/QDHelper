package com.xiyunmn.qdhelper.settings.ui.compose.theme

import android.app.Activity
import androidx.compose.runtime.Composable
import com.xiyunmn.qdhelper.shared.compose.ModuleComposeTheme
import com.xiyunmn.qdhelper.shared.compose.ModuleHostPalette

internal typealias HostPalette = ModuleHostPalette

@Composable
internal fun QDHelperTheme(
    activity: Activity,
    isVisible: () -> Boolean = { true },
    onPalette: (HostPalette) -> Unit = {},
    content: @Composable () -> Unit,
) {
    ModuleComposeTheme(
        activity = activity,
        isVisible = isVisible,
        onPalette = onPalette,
        content = content,
    )
}
