package com.xiyunmn.qdhelper.shared.compose

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xiyunmn.qdhelper.shared.ui.UiColors
import kotlinx.coroutines.delay

/** Unified snapshot of the host theme colors sampled via UiColors. */
data class ModuleHostPalette(
    val night: Boolean,
    val brand: Int,
    val surface: Int,
    val text: Int,
    val muted: Int,
    val divider: Int,
) {
    companion object {
        fun read(activity: Activity): ModuleHostPalette {
            UiColors.refresh(activity)
            return ModuleHostPalette(
                night = UiColors.IsNight,
                brand = UiColors.Brand,
                surface = UiColors.Panel,
                text = UiColors.Text,
                muted = UiColors.Muted,
                divider = UiColors.Divider,
            )
        }
    }
}

enum class ModuleSemanticTone { Info, Success, Warning, Error, Accent }

val LocalModuleNightMode = compositionLocalOf { false }

fun moduleSemanticColor(tone: ModuleSemanticTone, night: Boolean): Color = when (tone) {
    ModuleSemanticTone.Info -> if (night) Color(0xFF4DA3FF) else Color(0xFF0066FF)
    ModuleSemanticTone.Success -> if (night) Color(0xFF34D399) else Color(0xFF16A34A)
    ModuleSemanticTone.Warning -> if (night) Color(0xFFFBBF24) else Color(0xFFD97706)
    ModuleSemanticTone.Error -> if (night) Color(0xFFFF4D73) else Color(0xFFD91E43)
    ModuleSemanticTone.Accent -> if (night) Color(0xFFB078FF) else Color(0xFF8538EF)
}

@Composable
fun moduleSemanticColor(tone: ModuleSemanticTone): Color =
    moduleSemanticColor(tone, LocalModuleNightMode.current)

fun moduleColorScheme(palette: ModuleHostPalette): ColorScheme {
    val surface = Color(palette.surface)
    val text = Color(palette.text)
    val brand = Color(palette.brand)
    val error = moduleSemanticColor(ModuleSemanticTone.Error, palette.night)
    val container = lerp(surface, brand, if (palette.night) 0.24f else 0.10f)
    val errorContainer = lerp(surface, error, if (palette.night) 0.24f else 0.12f)
    val onBrand = if (brand.luminance() > 0.4f) Color.Black else Color.White
    val onError = if (error.luminance() > 0.4f) Color.Black else Color.White
    val cardSurface = if (palette.night) lerp(surface, text, 0.055f) else lerp(surface, Color.White, 0.78f)
    // Recessed container sits one soft step cooler/darker than cardSurface so nested trays and popups stay crisp, never heavy.
    val recessedSurface = if (palette.night) lerp(surface, text, 0.032f) else lerp(cardSurface, Color(0xFFDCE2EC), 0.28f)
    val base = if (palette.night) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = brand,
        onPrimary = onBrand,
        primaryContainer = container,
        onPrimaryContainer = text,
        secondary = brand,
        onSecondary = onBrand,
        secondaryContainer = container,
        onSecondaryContainer = text,
        tertiary = brand,
        onTertiary = onBrand,
        tertiaryContainer = container,
        onTertiaryContainer = text,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = error,
        background = if (palette.night) surface else lerp(surface, Color(0xFFB7C4E1), 0.08f),
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = lerp(surface, text, 0.06f),
        onSurfaceVariant = Color(palette.muted),
        surfaceTint = brand,
        outline = Color(palette.muted),
        outlineVariant = Color(palette.divider),
        surfaceContainerLowest = if (palette.night) surface else Color.White,
        surfaceContainerLow = cardSurface,
        surfaceContainer = recessedSurface,
        surfaceContainerHigh = lerp(surface, text, if (palette.night) 0.085f else 0.075f),
        surfaceContainerHighest = lerp(surface, text, if (palette.night) 0.12f else 0.105f),
        inverseSurface = text,
        inverseOnSurface = surface,
        inversePrimary = brand,
        surfaceBright = lerp(surface, text, 0.04f),
        surfaceDim = lerp(surface, Color.Black, 0.04f),
        primaryFixed = container,
        primaryFixedDim = container,
        onPrimaryFixed = text,
        onPrimaryFixedVariant = text,
        secondaryFixed = container,
        secondaryFixedDim = container,
        onSecondaryFixed = text,
        onSecondaryFixedVariant = text,
        tertiaryFixed = container,
        tertiaryFixedDim = container,
        onTertiaryFixed = text,
        onTertiaryFixedVariant = text,
    )
}

@Composable
fun ModuleComposeTheme(
    activity: Activity,
    isVisible: () -> Boolean = { true },
    onPalette: (ModuleHostPalette) -> Unit = {},
    content: @Composable () -> Unit,
) {
    var palette by remember(activity) { mutableStateOf(ModuleHostPalette.read(activity)) }
    LaunchedEffect(activity) {
        while (true) {
            delay(500)
            if (isVisible() && !activity.isDestroyed && !activity.isFinishing) {
                palette = ModuleHostPalette.read(activity)
            }
        }
    }
    val colors = remember(palette) { moduleColorScheme(palette) }
    val selectionColors = remember(palette.night) {
        val info = moduleSemanticColor(ModuleSemanticTone.Info, palette.night)
        TextSelectionColors(handleColor = info, backgroundColor = info.copy(alpha = 0.24f))
    }
    SideEffect { onPalette(palette) }
    CompositionLocalProvider(LocalModuleNightMode provides palette.night) {
        MaterialTheme(colorScheme = colors) {
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors, content = content)
        }
    }
}

/** Shared 24dp floating dialog surface used across settings, copy, quick-shield, and export popups. */
@Composable
fun ModuleDialogCard(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 480.dp,
    shadowElevation: Dp = 8.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().widthIn(max = maxWidth),
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = shadowElevation,
        border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Column(content = content)
    }
}
