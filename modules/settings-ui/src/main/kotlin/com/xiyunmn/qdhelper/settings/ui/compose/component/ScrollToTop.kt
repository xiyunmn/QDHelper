package com.xiyunmn.qdhelper.settings.ui.compose.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode
import kotlinx.coroutines.launch

/** Also handles a diagnostic dump occupying one very tall lazy item. */
@Composable
internal fun ScrollToTopContainer(
    state: LazyListState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val threshold = with(LocalDensity.current) { 240.dp.roundToPx() }
    val visible by remember(state, threshold) {
        derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > threshold }
    }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val night = LocalModuleNightMode.current
    val infoColor = semanticColor(SemanticTone.Info)

    Box(modifier.fillMaxSize()) {
        content()
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 14.dp),
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(110)),
        ) {
            Surface(
                onClick = { scope.launch { state.animateScrollToItem(0) } },
                modifier = Modifier.size(46.dp).semantics { contentDescription = "返回顶部" },
                shape = RoundedCornerShape(15.dp),
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, infoColor.copy(alpha = if (night) .38f else .30f)),
                shadowElevation = 0.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ConsoleIcon("top", Modifier.size(22.dp), color = infoColor)
                }
            }
        }
    }
}
