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

object ThemeManager {
    private const val PREFS_NAME = "motioncut_theme_prefs"
    private const val KEY_THEME = "selected_theme_preset"

    private val _currentTheme = MutableStateFlow(AppThemePreset.MONOCHROME)
    val currentTheme: StateFlow<AppThemePreset> = _currentTheme.asStateFlow()

    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedName = prefs.getString(KEY_THEME, AppThemePreset.MONOCHROME.name)
        _currentTheme.value = runCatching {
            AppThemePreset.valueOf(savedName ?: AppThemePreset.MONOCHROME.name)
        }.getOrDefault(AppThemePreset.MONOCHROME)
    }

    fun setTheme(preset: AppThemePreset, context: Context? = null) {
        _currentTheme.value = preset
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_THEME, preset.name)
            ?.apply()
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
    content: @Composable () -> Unit
) {
    val palette = paletteForPreset(themePreset)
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
