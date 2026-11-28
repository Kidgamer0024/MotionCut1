package com.example.ui.theme

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object ThemeManager {
    private const val PREFS_NAME = "motioncut_theme_prefs"
    private const val KEY_THEME = "selected_theme_preset"
    private const val KEY_CUSTOM_THEMES = "custom_themes_json"
    private const val KEY_ACTIVE_CUSTOM_ID = "active_custom_theme_id"

    private val _currentTheme = MutableStateFlow(AppThemePreset.MONOCHROME)
    val currentTheme: StateFlow<AppThemePreset> = _currentTheme.asStateFlow()

    private val _customThemes = MutableStateFlow<List<CustomThemeDefinition>>(emptyList())
    val customThemes: StateFlow<List<CustomThemeDefinition>> = _customThemes.asStateFlow()

    private val _activeCustomThemeId = MutableStateFlow<String?>(null)
    val activeCustomThemeId: StateFlow<String?> = _activeCustomThemeId.asStateFlow()

    private val _activePalette = MutableStateFlow(paletteForPreset(AppThemePreset.MONOCHROME))
    val activePalette: StateFlow<StudioPalette> = _activePalette.asStateFlow()

    private val _activeThemeName = MutableStateFlow(AppThemePreset.MONOCHROME.displayName)
    val activeThemeName: StateFlow<String> = _activeThemeName.asStateFlow()

    private var initialized = false

    fun initialize(context: Context, forceReload: Boolean = false) {
        if (initialized && !forceReload) return
        initialized = true
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedName = prefs.getString(KEY_THEME, AppThemePreset.MONOCHROME.name)
        _currentTheme.value = runCatching {
            AppThemePreset.valueOf(savedName ?: AppThemePreset.MONOCHROME.name)
        }.getOrDefault(AppThemePreset.MONOCHROME)

        val customJson = prefs.getString(KEY_CUSTOM_THEMES, null)
        _customThemes.value = decodeCustomThemes(customJson)

        val savedCustomId = prefs.getString(KEY_ACTIVE_CUSTOM_ID, null)
        _activeCustomThemeId.value = savedCustomId?.takeIf { id ->
            _customThemes.value.any { it.id == id }
        }
        recomputeActivePalette()
    }

    fun setTheme(preset: AppThemePreset, context: Context? = null) {
        _currentTheme.value = preset
        _activeCustomThemeId.value = null
        recomputeActivePalette()
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_THEME, preset.name)
            ?.remove(KEY_ACTIVE_CUSTOM_ID)
            ?.apply()
    }

    fun selectCustomTheme(themeId: String, context: Context? = null): Boolean {
        val found = _customThemes.value.firstOrNull { it.id == themeId } ?: return false
        _activeCustomThemeId.value = found.id
        recomputeActivePalette()
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_ACTIVE_CUSTOM_ID, found.id)
            ?.apply()
        return true
    }

    fun saveCustomTheme(
        theme: CustomThemeDefinition,
        applyImmediately: Boolean = true,
        context: Context? = null
    ) {
        val sanitized = theme.copy(
            name = theme.name.trim().ifBlank { "Custom Theme ${_customThemes.value.size + 1}" }
        )
        val updated = _customThemes.value.toMutableList().apply {
            val idx = indexOfFirst { it.id == sanitized.id }
            if (idx >= 0) set(idx, sanitized) else add(0, sanitized)
        }
        _customThemes.value = updated
        if (applyImmediately) {
            _activeCustomThemeId.value = sanitized.id
        }
        recomputeActivePalette()
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_CUSTOM_THEMES, encodeCustomThemes(updated))
            ?.apply {
                if (applyImmediately) putString(KEY_ACTIVE_CUSTOM_ID, sanitized.id)
            }
            ?.apply()
    }

    fun deleteCustomTheme(themeId: String, context: Context? = null) {
        val updated = _customThemes.value.filterNot { it.id == themeId }
        _customThemes.value = updated
        val wasActive = _activeCustomThemeId.value == themeId
        if (wasActive) {
            _activeCustomThemeId.value = null
        }
        recomputeActivePalette()
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_CUSTOM_THEMES, encodeCustomThemes(updated))
            ?.apply {
                if (wasActive) remove(KEY_ACTIVE_CUSTOM_ID)
            }
            ?.apply()
    }

    private fun recomputeActivePalette() {
        val activeCustom = _activeCustomThemeId.value?.let { id ->
            _customThemes.value.firstOrNull { it.id == id }
        }
        if (activeCustom != null) {
            _activePalette.value = paletteForCustomTheme(activeCustom)
            _activeThemeName.value = activeCustom.name
        } else {
            val presetPalette = paletteForPreset(_currentTheme.value)
            _activePalette.value = presetPalette
            _activeThemeName.value = _currentTheme.value.displayName
        }
    }

    private fun encodeCustomThemes(list: List<CustomThemeDefinition>): String {
        val array = JSONArray()
        list.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("isLight", item.isLight)
                    put("backgroundHex", item.backgroundHex)
                    put("surfaceHex", item.surfaceHex)
                    put("accentPrimaryHex", item.accentPrimaryHex)
                    put("accentSecondaryHex", item.accentSecondaryHex)
                    put("accentTertiaryHex", item.accentTertiaryHex)
                }
            )
        }
        return array.toString()
    }

    private fun decodeCustomThemes(raw: String?): List<CustomThemeDefinition> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        CustomThemeDefinition(
                            id = id,
                            name = obj.optString("name", "Custom Theme"),
                            isLight = obj.optBoolean("isLight", false),
                            backgroundHex = obj.optLong("backgroundHex", 0xFF0A0D14),
                            surfaceHex = obj.optLong("surfaceHex", 0xFF141926),
                            accentPrimaryHex = obj.optLong("accentPrimaryHex", 0xFF00E5FF),
                            accentSecondaryHex = obj.optLong("accentSecondaryHex", 0xFFA855F7),
                            accentTertiaryHex = obj.optLong("accentTertiaryHex", 0xFFFFB020)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

val LocalStudioPalette = staticCompositionLocalOf {
    paletteForPreset(AppThemePreset.MONOCHROME)
}

@Composable
fun studioPalette(): StudioPalette = LocalStudioPalette.current

@Composable
fun MyApplicationTheme(
    themePreset: AppThemePreset = AppThemePreset.MONOCHROME,
    studioPaletteOverride: StudioPalette? = null,
    content: @Composable () -> Unit
) {
    val palette = studioPaletteOverride ?: paletteForPreset(themePreset)
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.accentPrimary,
            onPrimary = palette.onAccentPrimary,
            primaryContainer = palette.accentContainer,
            onPrimaryContainer = palette.onAccentContainer,
            secondary = palette.accentSecondary,
            onSecondary = palette.onAccentPrimary,
            tertiary = palette.accentTertiary,
            error = palette.danger,
            background = palette.darkBg,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.divider
        )
    } else {
        darkColorScheme(
            primary = palette.accentPrimary,
            onPrimary = palette.onAccentPrimary,
            primaryContainer = palette.accentContainer,
            onPrimaryContainer = palette.onAccentContainer,
            secondary = palette.accentSecondary,
            onSecondary = palette.onAccentPrimary,
            tertiary = palette.accentTertiary,
            error = palette.danger,
            background = palette.darkBg,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.divider
        )
    }

    CompositionLocalProvider(LocalStudioPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
