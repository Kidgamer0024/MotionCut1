package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Legacy static palette constants (kept for backward compatibility)
val StudioDarkBg = Color(0xFF000000)
val StudioSurface = Color(0xFF0C0C0C)
val StudioSurfaceVariant = Color(0xFF161616)
val StudioCardBg = Color(0xFF1E1E1E)
val StudioBorder = Color(0xFF2F2F2F)
val StudioDivider = Color(0xFF222222)

// Accents
val MotionCyan = Color(0xFF00E5FF)
val KeyframeViolet = Color(0xFFA855F7)
val PlayheadAmber = Color(0xFFFFB020)
val CutRose = Color(0xFFFF3366)
val SuccessEmerald = Color(0xFF10B981)

// Track Colors
val TrackVideoColor = Color(0xFF1E3A5F)
val TrackOverlayColor = Color(0xFF2E2458)
val TrackAudioColor = Color(0xFF154834)
val TrackTextColor = Color(0xFF5A391E)
val TrackFxColor = Color(0xFF452458)

// Gradients & Scopes
val ScopeGreen = Color(0xFF00FF88)
val ScopeCyan = Color(0xFF00D4FF)
val ScopeRed = Color(0xFFFF4D4D)
val ScopeBlue = Color(0xFF388BFD)

enum class AppThemePreset(
    val displayName: String,
    val tagline: String,
    val previewSwatchHex: Long,
    val previewBgHex: Long
) {
    MONOCHROME("Black & White", "Crisp high-contrast monochrome", 0xFFFFFFFF, 0xFF000000),
    CYAN_STUDIO("Cyan Studio", "Deep slate & electric cyan", 0xFF00E5FF, 0xFF090C12),
    EMERALD_PRO("Emerald Pro", "Forest obsidian & mint green", 0xFF10B981, 0xFF07110E),
    AMBER_CINEMA("Amber Cinema", "Warm carbon & cinema gold", 0xFFFFB020, 0xFF120E09),
    ROSE_PULSE("Rose Pulse", "Midnight ink & crimson coral", 0xFFFF3366, 0xFF12090D),
    MINIMAL_LIGHT("Minimal Light", "Clean daylight editorial paper", 0xFF111827, 0xFFF4F6FA)
}

@Immutable
data class CustomThemeDefinition(
    val id: String,
    val name: String,
    val isLight: Boolean,
    val backgroundHex: Long,
    val surfaceHex: Long,
    val accentPrimaryHex: Long,
    val accentSecondaryHex: Long,
    val accentTertiaryHex: Long
)

@Immutable
data class StudioPalette(
    val preset: AppThemePreset,
    val isLight: Boolean,
    val darkBg: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val cardBg: Color,
    val border: Color,
    val divider: Color,
    val accentPrimary: Color,
    val onAccentPrimary: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val accentSecondary: Color,
    val accentTertiary: Color,
    val danger: Color,
    val success: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val dockBg: Color,
    val dockForeground: Color,
    val panelBg: Color,
    val customThemeId: String? = null,
    val themeName: String = preset.displayName
)

fun relativeLuminance(color: Color): Double {
    fun linearize(channel: Float): Double {
        val c = channel.toDouble().coerceIn(0.0, 1.0)
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * linearize(color.red) +
        0.7152 * linearize(color.green) +
        0.0722 * linearize(color.blue)
}

fun contrastForegroundFor(background: Color): Color {
    val lum = relativeLuminance(background)
    return if (lum > 0.36) Color(0xFF0A0F18) else Color(0xFFFFFFFF)
}

fun blendColor(from: Color, to: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = from.red + (to.red - from.red) * t,
        green = from.green + (to.green - from.green) * t,
        blue = from.blue + (to.blue - from.blue) * t,
        alpha = from.alpha + (to.alpha - from.alpha) * t
    )
}

fun paletteForCustomTheme(custom: CustomThemeDefinition): StudioPalette {
    val bg = Color(custom.backgroundHex)
    val surf = Color(custom.surfaceHex)
    val accent1 = Color(custom.accentPrimaryHex)
    val accent2 = Color(custom.accentSecondaryHex)
    val accent3 = Color(custom.accentTertiaryHex)

    val bgLum = relativeLuminance(bg)
    val isEffectivelyLight = bgLum > 0.42 || custom.isLight && bgLum > 0.28
    val textPrimary = if (isEffectivelyLight) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val textSecondary = blendColor(textPrimary, bg, 0.26f)
    val textMuted = blendColor(textPrimary, bg, 0.48f)

    val surfaceVariant = blendColor(surf, textPrimary, if (isEffectivelyLight) 0.06f else 0.08f)
    val cardBg = blendColor(surf, accent1, if (isEffectivelyLight) 0.05f else 0.08f)
    val border = blendColor(surf, textPrimary, if (isEffectivelyLight) 0.18f else 0.20f)
    val divider = blendColor(surf, textPrimary, if (isEffectivelyLight) 0.11f else 0.13f)

    val onAccentPrimary = contrastForegroundFor(accent1)
    val accentContainer = blendColor(surf, accent1, if (isEffectivelyLight) 0.18f else 0.28f)
    val onAccentContainer = contrastForegroundFor(accentContainer)

    val dockBg = blendColor(surf, bg, 0.35f)
    val dockForeground = contrastForegroundFor(dockBg)

    return StudioPalette(
        preset = if (isEffectivelyLight) AppThemePreset.MINIMAL_LIGHT else AppThemePreset.CYAN_STUDIO,
        isLight = isEffectivelyLight,
        darkBg = bg,
        surface = surf,
        surfaceVariant = surfaceVariant,
        cardBg = cardBg,
        border = border,
        divider = divider,
        accentPrimary = accent1,
        onAccentPrimary = onAccentPrimary,
        accentContainer = accentContainer,
        onAccentContainer = onAccentContainer,
        accentSecondary = accent2,
        accentTertiary = accent3,
        danger = if (isEffectivelyLight) Color(0xFFDC2626) else Color(0xFFFF4D6D),
        success = if (isEffectivelyLight) Color(0xFF059669) else Color(0xFF10B981),
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted,
        dockBg = dockBg,
        dockForeground = dockForeground,
        panelBg = blendColor(surf, bg, 0.25f),
        customThemeId = custom.id,
        themeName = custom.name.ifBlank { "Custom Theme" }
    )
}

fun paletteForPreset(preset: AppThemePreset): StudioPalette = when (preset) {
    AppThemePreset.MONOCHROME -> StudioPalette(
        preset = preset,
        isLight = false,
        darkBg = Color(0xFF000000),
        surface = Color(0xFF0C0C0C),
        surfaceVariant = Color(0xFF161616),
        cardBg = Color(0xFF1E1E1E),
        border = Color(0xFF333333),
        divider = Color(0xFF242424),
        accentPrimary = Color(0xFFFFFFFF),
        onAccentPrimary = Color(0xFF000000),
        accentContainer = Color(0xFF282828),
        onAccentContainer = Color(0xFFFFFFFF),
        accentSecondary = Color(0xFFD4D4D4),
        accentTertiary = Color(0xFFA3A3A3),
        danger = Color(0xFFEF4444),
        success = Color(0xFFE5E5E5),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFD1D5DB),
        textMuted = Color(0xFF8C8C8C),
        dockBg = Color(0xFF121212),
        dockForeground = Color(0xFFF3F3F3),
        panelBg = Color(0xFF0A0A0A)
    )
    AppThemePreset.CYAN_STUDIO -> StudioPalette(
        preset = preset,
        isLight = false,
        darkBg = Color(0xFF090C12),
        surface = Color(0xFF101520),
        surfaceVariant = Color(0xFF171E2D),
        cardBg = Color(0xFF1D2638),
        border = Color(0xFF2B364E),
        divider = Color(0xFF202A3C),
        accentPrimary = MotionCyan,
        onAccentPrimary = Color(0xFF002026),
        accentContainer = Color(0xFF004D5A),
        onAccentContainer = Color(0xFF70F3FF),
        accentSecondary = KeyframeViolet,
        accentTertiary = PlayheadAmber,
        danger = CutRose,
        success = SuccessEmerald,
        textPrimary = Color(0xFFF1F5F9),
        textSecondary = Color(0xFFCBD5E1),
        textMuted = Color(0xFF94A3B8),
        dockBg = Color(0xFF141923),
        dockForeground = Color(0xFFE5E9F0),
        panelBg = Color(0xFF0F131C)
    )
    AppThemePreset.EMERALD_PRO -> StudioPalette(
        preset = preset,
        isLight = false,
        darkBg = Color(0xFF060E0C),
        surface = Color(0xFF0C1814),
        surfaceVariant = Color(0xFF13241F),
        cardBg = Color(0xFF193029),
        border = Color(0xFF28473D),
        divider = Color(0xFF1C352D),
        accentPrimary = Color(0xFF10B981),
        onAccentPrimary = Color(0xFF002619),
        accentContainer = Color(0xFF0B4632),
        onAccentContainer = Color(0xFF86EFAC),
        accentSecondary = Color(0xFF34D399),
        accentTertiary = Color(0xFFFBBF24),
        danger = Color(0xFFF43F5E),
        success = Color(0xFF10B981),
        textPrimary = Color(0xFFECFDF5),
        textSecondary = Color(0xFFA7F3D0),
        textMuted = Color(0xFF6EE7B7),
        dockBg = Color(0xFF0E1B17),
        dockForeground = Color(0xFFE6FAF2),
        panelBg = Color(0xFF091411)
    )
    AppThemePreset.AMBER_CINEMA -> StudioPalette(
        preset = preset,
        isLight = false,
        darkBg = Color(0xFF100D09),
        surface = Color(0xFF1A150F),
        surfaceVariant = Color(0xFF241D15),
        cardBg = Color(0xFF2E251B),
        border = Color(0xFF473A2B),
        divider = Color(0xFF33291E),
        accentPrimary = Color(0xFFFFB020),
        onAccentPrimary = Color(0xFF261700),
        accentContainer = Color(0xFF523500),
        onAccentContainer = Color(0xFFFFDF9E),
        accentSecondary = Color(0xFFF97316),
        accentTertiary = Color(0xFF38BDF8),
        danger = Color(0xFFFB7185),
        success = Color(0xFF34D399),
        textPrimary = Color(0xFFFFFBEB),
        textSecondary = Color(0xFFFDE68A),
        textMuted = Color(0xFFD6B98C),
        dockBg = Color(0xFF1D1710),
        dockForeground = Color(0xFFFEF3C7),
        panelBg = Color(0xFF15110C)
    )
    AppThemePreset.ROSE_PULSE -> StudioPalette(
        preset = preset,
        isLight = false,
        darkBg = Color(0xFF10090D),
        surface = Color(0xFF190F15),
        surfaceVariant = Color(0xFF24161F),
        cardBg = Color(0xFF2F1D29),
        border = Color(0xFF492C3E),
        divider = Color(0xFF35202E),
        accentPrimary = Color(0xFFFF3366),
        onAccentPrimary = Color(0xFFFFFFFF),
        accentContainer = Color(0xFF5C1128),
        onAccentContainer = Color(0xFFFFB3C6),
        accentSecondary = Color(0xFFC084FC),
        accentTertiary = Color(0xFF38BDF8),
        danger = Color(0xFFFF4D6D),
        success = Color(0xFF2DD4BF),
        textPrimary = Color(0xFFFFF1F5),
        textSecondary = Color(0xFFFBCFE8),
        textMuted = Color(0xFFD19BB8),
        dockBg = Color(0xFF1B1017),
        dockForeground = Color(0xFFFCE7F3),
        panelBg = Color(0xFF140B11)
    )
    AppThemePreset.MINIMAL_LIGHT -> StudioPalette(
        preset = preset,
        isLight = true,
        darkBg = Color(0xFFF2F4F8),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFE6EAF2),
        cardBg = Color(0xFFECEFF6),
        border = Color(0xFFCBD5E1),
        divider = Color(0xFFDDE3EC),
        accentPrimary = Color(0xFF111827),
        onAccentPrimary = Color(0xFFFFFFFF),
        accentContainer = Color(0xFFDDE4F0),
        onAccentContainer = Color(0xFF111827),
        accentSecondary = Color(0xFF4F46E5),
        accentTertiary = Color(0xFFD97706),
        danger = Color(0xFFDC2626),
        success = Color(0xFF059669),
        textPrimary = Color(0xFF0F172A),
        textSecondary = Color(0xFF334155),
        textMuted = Color(0xFF64748B),
        dockBg = Color(0xFFF8FAFC),
        dockForeground = Color(0xFF0F172A),
        panelBg = Color(0xFFFFFFFF)
    )
}
