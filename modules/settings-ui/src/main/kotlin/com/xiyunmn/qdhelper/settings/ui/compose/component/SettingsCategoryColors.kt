package com.xiyunmn.qdhelper.settings.ui.compose.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.xiyunmn.qdhelper.settings.ui.compose.presentation.SettingsPresentationCatalog
import com.xiyunmn.qdhelper.shared.compose.LocalModuleNightMode

internal val LocalSettingsIconColors = staticCompositionLocalOf<Map<String, SettingsIconColor>> { emptyMap() }

internal enum class SettingsIconColor(val light: Color, val dark: Color) {
    Blue(Color(0xFF0066FF), Color(0xFF4DA3FF)),
    Violet(Color(0xFF8B5CF6), Color(0xFFA78BFA)),
    Teal(Color(0xFF0D9488), Color(0xFF2DD4BF)),
    Amber(Color(0xFFD97706), Color(0xFFFBBF24)),
    Green(Color(0xFF16A34A), Color(0xFF34D399)),
    Rose(Color(0xFFE11D48), Color(0xFFFB7185)),
    Slate(Color(0xFF64748B), Color(0xFF94A3B8)),
}

/** Unified electric-cobalt icons across functional categories and destinations; semantic exceptions handle their own colors. */
private val defaultIconColors = mapOf(
    "reading" to SettingsIconColor.Blue,
    "interface" to SettingsIconColor.Blue,
    "content" to SettingsIconColor.Blue,
    "account" to SettingsIconColor.Blue,
    "privacy" to SettingsIconColor.Blue,
    "tools" to SettingsIconColor.Blue,
    "shield" to SettingsIconColor.Blue,
    "shield-quick" to SettingsIconColor.Blue,
    "shield-yaml" to SettingsIconColor.Blue,
    "book-shield.stats" to SettingsIconColor.Blue,
    "page-customization" to SettingsIconColor.Blue,
    "font-library" to SettingsIconColor.Blue,
    "font-effects" to SettingsIconColor.Blue,
    "backup" to SettingsIconColor.Blue,
    "cookie" to SettingsIconColor.Blue,
    "resolver" to SettingsIconColor.Blue,
    "probes" to SettingsIconColor.Blue,
)

@Composable
internal fun iconPaletteColor(palette: SettingsIconColor): Color =
    if (LocalModuleNightMode.current) palette.dark else palette.light

/** A destination overrides its parent; its ordinary children inherit that closest choice. */
internal fun settingsIconColors(catalog: SettingsPresentationCatalog,
    overrides: Map<String, SettingsIconColor> = emptyMap()): Map<String, SettingsIconColor> {
    val explicit = defaultIconColors + overrides
    val pages = catalog.destinations.keys.mapNotNull { id ->
        generateSequence(id) { catalog.destinations[it]?.parent }
            .firstNotNullOfOrNull { explicit[it] }?.let { id to it }
    }.toMap()
    return buildMap {
        putAll(pages)
        catalog.metadata.forEach { (id, meta) ->
            (explicit[id] ?: pages[meta.destination])?.let { put(id, it) }
        }
    }
}

@Composable
internal fun categoryAccent(id: String): Color {
    val palette = LocalSettingsIconColors.current[id] ?: defaultIconColors[id] ?: return MaterialTheme.colorScheme.primary
    return if (LocalModuleNightMode.current) palette.dark else palette.light
}
