package com.xiyunmn.qdhelper.settings.ui.compose.editor

import android.graphics.Paint
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.xiyunmn.qdhelper.settings.api.SettingsFontPreview
import com.xiyunmn.qdhelper.settings.api.SettingsFontPreviewController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
private val fontPreviewDispatcher = Dispatchers.IO.limitedParallelism(2)

@Composable
internal fun rememberFontLibraryRevision(source: SettingsFontPreviewController): Int {
    var revision by remember(source) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    DisposableEffect(source) {
        val listener = source.addChangedListener { scope.launch(Dispatchers.Main.immediate) { revision++ } }
        onDispose { listener.close() }
    }
    return revision
}

@Composable
internal fun rememberFontPreview(
    source: SettingsFontPreviewController?,
    key: String?,
    revision: Int,
    sampleText: String? = null,
): State<SettingsFontPreview?> {
    val context = LocalContext.current.applicationContext
    val cached = remember(source, key, revision) { source?.peekPreview(key) }
    // Retain the last face while a replacement loads, including selection-triggered refreshes.
    return produceState(initialValue = cached, source, key, revision) {
        if (source == null) return@produceState
        if (cached != null) {
            value = cached
            return@produceState
        }
        val loaded = withContext(fontPreviewDispatcher) {
            runCatching {
                val preview = source.preview(context, key)
                // Warm up FreeType/Skia cmap & glyph metrics off the UI thread so first draw does not jank.
                val face = preview.typeface
                if (face != null && !sampleText.isNullOrBlank()) {
                    Paint().apply {
                        typeface = face
                        textSize = 48f
                    }.measureText(sampleText)
                }
                preview
            }.getOrElse { SettingsFontPreview(message = "字体预览不可用") }
        }
        // Yield one frame so multiple loaded CJK fonts stagger cleanly onto the UI thread.
        withFrameNanos { }
        value = loaded
    }
}
