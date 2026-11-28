package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.CustomThemeDefinition
import com.example.ui.theme.paletteForCustomTheme
import com.example.ui.theme.studioPalette
import java.util.UUID

private enum class ThemeColorRole(val label: String) {
    ACCENT_PRIMARY("Accent"),
    ACCENT_SECONDARY("Secondary"),
    ACCENT_TERTIARY("Tertiary"),
    BACKGROUND("Background"),
    SURFACE("Surface")
}

private val AccentSwatches = listOf(
    0xFF00E5FF, 0xFF38BDF8, 0xFF6366F1, 0xFFA855F7,
    0xFFFF3366, 0xFFF97316, 0xFFFFB020, 0xFF10B981,
    0xFF2DD4BF, 0xFFFFFFFF, 0xFF111827, 0xFFEC4899
)

private val DarkBaseBgSwatches = listOf(
    0xFF000000, 0xFF090C12, 0xFF0B0E17, 0xFF07110E,
    0xFF120D0A, 0xFF120912, 0xFF141418, 0xFF0C1220
)

private val LightBaseBgSwatches = listOf(
    0xFFF4F6FA, 0xFFFFFFFF, 0xFFF8F5F0, 0xFFF0FDF4,
    0xFFF0F9FF, 0xFFFAF5FF, 0xFFFFF1F2, 0xFFE8EDF5
)

private val DarkSurfaceSwatches = listOf(
    0xFF0C0C0C, 0xFF111827, 0xFF161B26, 0xFF0F1F1A,
    0xFF1D1610, 0xFF1C101B, 0xFF1E1E24, 0xFF132036
)

private val LightSurfaceSwatches = listOf(
    0xFFFFFFFF, 0xFFF8FAFC, 0xFFF1F5F9, 0xFFFFFBF5,
    0xFFECFDF5, 0xFFEFF6FF, 0xFFF5F3FF, 0xFFFFF1F2
)

@Composable
fun CustomThemeBuilderDialog(
    initialTheme: CustomThemeDefinition? = null,
    onSave: (CustomThemeDefinition) -> Unit,
    onDismiss: () -> Unit
) {
    val chromePalette = studioPalette()
    val themeId = remember(initialTheme?.id) {
        initialTheme?.id ?: "custom_${UUID.randomUUID().toString().take(8)}"
    }
    var name by remember(initialTheme) {
        mutableStateOf(initialTheme?.name ?: "My Studio Theme")
    }
    var isLight by remember(initialTheme) {
        mutableStateOf(initialTheme?.isLight ?: false)
    }
    var backgroundHex by remember(initialTheme) {
        mutableStateOf(initialTheme?.backgroundHex ?: 0xFF090C14)
    }
    var surfaceHex by remember(initialTheme) {
        mutableStateOf(initialTheme?.surfaceHex ?: 0xFF121826)
    }
    var accentPrimaryHex by remember(initialTheme) {
        mutableStateOf(initialTheme?.accentPrimaryHex ?: 0xFF38BDF8)
    }
    var accentSecondaryHex by remember(initialTheme) {
        mutableStateOf(initialTheme?.accentSecondaryHex ?: 0xFFA855F7)
    }
    var accentTertiaryHex by remember(initialTheme) {
        mutableStateOf(initialTheme?.accentTertiaryHex ?: 0xFFFFB020)
    }
    var selectedRole by remember { mutableStateOf(ThemeColorRole.ACCENT_PRIMARY) }

    val draftTheme = remember(
        themeId, name, isLight, backgroundHex, surfaceHex, accentPrimaryHex, accentSecondaryHex, accentTertiaryHex
    ) {
        CustomThemeDefinition(
            id = themeId,
            name = name,
            isLight = isLight,
            backgroundHex = backgroundHex,
            surfaceHex = surfaceHex,
            accentPrimaryHex = accentPrimaryHex,
            accentSecondaryHex = accentSecondaryHex,
            accentTertiaryHex = accentTertiaryHex
        )
    }
    val previewPalette = remember(draftTheme) { paletteForCustomTheme(draftTheme) }

    val activeHex = when (selectedRole) {
        ThemeColorRole.ACCENT_PRIMARY -> accentPrimaryHex
        ThemeColorRole.ACCENT_SECONDARY -> accentSecondaryHex
        ThemeColorRole.ACCENT_TERTIARY -> accentTertiaryHex
        ThemeColorRole.BACKGROUND -> backgroundHex
        ThemeColorRole.SURFACE -> surfaceHex
    }

    fun updateRoleColor(newHex: Long) {
        val opaque = newHex or 0xFF000000L
        when (selectedRole) {
            ThemeColorRole.ACCENT_PRIMARY -> accentPrimaryHex = opaque
            ThemeColorRole.ACCENT_SECONDARY -> accentSecondaryHex = opaque
            ThemeColorRole.ACCENT_TERTIARY -> accentTertiaryHex = opaque
            ThemeColorRole.BACKGROUND -> backgroundHex = opaque
            ThemeColorRole.SURFACE -> surfaceHex = opaque
        }
    }

    val hsv = remember(activeHex) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(activeHex.toInt(), it) }
    }

    val roleSwatches = when (selectedRole) {
        ThemeColorRole.BACKGROUND -> if (isLight) LightBaseBgSwatches else DarkBaseBgSwatches
        ThemeColorRole.SURFACE -> if (isLight) LightSurfaceSwatches else DarkSurfaceSwatches
        else -> AccentSwatches
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("custom_theme_builder_dialog"),
            color = chromePalette.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, chromePalette.border)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = null,
                            tint = chromePalette.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (initialTheme == null) "Create Custom Theme" else "Edit Custom Theme",
                            style = MaterialTheme.typography.titleMedium,
                            color = chromePalette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("custom_theme_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Custom Theme Builder",
                            tint = chromePalette.textSecondary
                        )
                    }
                }

                // Live Preview Card using the user's draft palette
                Surface(
                    color = previewPalette.darkBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, previewPalette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = name.ifBlank { "My Studio Theme" },
                                    color = previewPalette.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (previewPalette.isLight) "Light Studio Preview" else "Dark Studio Preview",
                                    color = previewPalette.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                            Surface(
                                color = previewPalette.accentPrimary,
                                shape = RoundedCornerShape(7.dp)
                            ) {
                                Text(
                                    text = "Export",
                                    color = previewPalette.onAccentPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Surface(
                            color = previewPalette.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, previewPalette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(previewPalette.accentContainer)
                                        .border(1.dp, previewPalette.accentSecondary, RoundedCornerShape(4.dp))
                                )
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(previewPalette.accentTertiary)
                                )
                                Text(
                                    text = "00:04",
                                    color = previewPalette.textSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Theme Name Field
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(28) },
                    label = { Text("Theme Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = chromePalette.accentPrimary,
                        unfocusedBorderColor = chromePalette.border,
                        focusedTextColor = chromePalette.textPrimary,
                        unfocusedTextColor = chromePalette.textPrimary,
                        focusedLabelColor = chromePalette.accentPrimary,
                        unfocusedLabelColor = chromePalette.textMuted
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_theme_name_input")
                )

                // Dark / Light Mode Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = if (!isLight) chromePalette.accentContainer else chromePalette.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (!isLight) chromePalette.accentPrimary else chromePalette.border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (isLight) {
                                    isLight = false
                                    backgroundHex = 0xFF090C14
                                    surfaceHex = 0xFF121826
                                    if (accentPrimaryHex == 0xFF111827L) {
                                        accentPrimaryHex = 0xFF38BDF8
                                    }
                                }
                            }
                            .testTag("custom_theme_mode_dark")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.DarkMode,
                                contentDescription = "Dark Base Mode",
                                tint = if (!isLight) chromePalette.onAccentContainer else chromePalette.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Dark Base",
                                color = if (!isLight) chromePalette.onAccentContainer else chromePalette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Surface(
                        color = if (isLight) chromePalette.accentContainer else chromePalette.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isLight) chromePalette.accentPrimary else chromePalette.border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (!isLight) {
                                    isLight = true
                                    backgroundHex = 0xFFF2F4F8
                                    surfaceHex = 0xFFFFFFFF
                                    if (accentPrimaryHex == 0xFFFFFFFFL) {
                                        accentPrimaryHex = 0xFF111827
                                    }
                                }
                            }
                            .testTag("custom_theme_mode_light")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.LightMode,
                                contentDescription = "Light Base Mode",
                                tint = if (isLight) chromePalette.onAccentContainer else chromePalette.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Light Base",
                                color = if (isLight) chromePalette.onAccentContainer else chromePalette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // Role Selector Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ThemeColorRole.entries.forEach { role ->
                        val roleHex = when (role) {
                            ThemeColorRole.ACCENT_PRIMARY -> accentPrimaryHex
                            ThemeColorRole.ACCENT_SECONDARY -> accentSecondaryHex
                            ThemeColorRole.ACCENT_TERTIARY -> accentTertiaryHex
                            ThemeColorRole.BACKGROUND -> backgroundHex
                            ThemeColorRole.SURFACE -> surfaceHex
                        }
                        val isSel = selectedRole == role
                        Surface(
                            color = if (isSel) chromePalette.accentContainer else chromePalette.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) chromePalette.accentPrimary else chromePalette.border
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedRole = role }
                                .testTag("custom_theme_role_${role.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(roleHex))
                                        .border(1.dp, chromePalette.border, CircleShape)
                                )
                                Text(
                                    text = role.label,
                                    color = if (isSel) chromePalette.onAccentContainer else chromePalette.textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Curated Swatches
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    roleSwatches.forEach { swatchHex ->
                        val selectedSwatch = (activeHex and 0x00FFFFFFL) == (swatchHex and 0x00FFFFFFL)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(swatchHex))
                                .border(
                                    width = if (selectedSwatch) 2.5.dp else 1.dp,
                                    color = if (selectedSwatch) chromePalette.accentPrimary else chromePalette.border,
                                    shape = CircleShape
                                )
                                .clickable { updateRoleColor(swatchHex) }
                        )
                    }
                }

                // Fine-Tuning HSV Sliders + Hex Readout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedRole.label} Color",
                        color = chromePalette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = String.format("#%06X", activeHex.toInt() and 0xFFFFFF),
                        color = chromePalette.accentPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Hue (${hsv[0].toInt()}°)", color = chromePalette.textMuted, fontSize = 10.sp)
                    Slider(
                        value = hsv[0],
                        onValueChange = { nextHue ->
                            val sat = if (hsv[1] < 0.08f) 0.75f else hsv[1]
                            val valB = if (hsv[2] < 0.12f) 0.85f else hsv[2]
                            val argb = android.graphics.Color.HSVToColor(floatArrayOf(nextHue, sat, valB))
                            updateRoleColor(argb.toLong() and 0xFFFFFFFFL)
                        },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(activeHex),
                            activeTrackColor = chromePalette.accentPrimary,
                            inactiveTrackColor = chromePalette.border
                        ),
                        modifier = Modifier.testTag("custom_theme_hue_slider")
                    )

                    Text("Saturation (${(hsv[1] * 100).toInt()}%)", color = chromePalette.textMuted, fontSize = 10.sp)
                    Slider(
                        value = hsv[1],
                        onValueChange = { nextSat ->
                            val argb = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], nextSat, hsv[2]))
                            updateRoleColor(argb.toLong() and 0xFFFFFFFFL)
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(activeHex),
                            activeTrackColor = chromePalette.accentPrimary,
                            inactiveTrackColor = chromePalette.border
                        ),
                        modifier = Modifier.testTag("custom_theme_sat_slider")
                    )

                    Text("Brightness (${(hsv[2] * 100).toInt()}%)", color = chromePalette.textMuted, fontSize = 10.sp)
                    Slider(
                        value = hsv[2],
                        onValueChange = { nextVal ->
                            val argb = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], nextVal))
                            updateRoleColor(argb.toLong() and 0xFFFFFFFFL)
                        },
                        valueRange = 0.02f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(activeHex),
                            activeTrackColor = chromePalette.accentPrimary,
                            inactiveTrackColor = chromePalette.border
                        ),
                        modifier = Modifier.testTag("custom_theme_val_slider")
                    )
                }

                // Bottom Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        border = BorderStroke(1.dp, chromePalette.border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cancel_custom_theme_button")
                    ) {
                        Text("Cancel", color = chromePalette.textSecondary)
                    }
                    Button(
                        onClick = {
                            val finalColorBg = backgroundHex or 0xFF000000L
                            val finalSurface = surfaceHex or 0xFF000000L
                            val finalPrimary = accentPrimaryHex or 0xFF000000L
                            val finalSecondary = accentSecondaryHex or 0xFF000000L
                            val finalTertiary = accentTertiaryHex or 0xFF000000L
                            onSave(
                                CustomThemeDefinition(
                                    id = themeId,
                                    name = name.trim().ifBlank { "Custom Theme" },
                                    isLight = isLight,
                                    backgroundHex = finalColorBg,
                                    surfaceHex = finalSurface,
                                    accentPrimaryHex = finalPrimary,
                                    accentSecondaryHex = finalSecondary,
                                    accentTertiaryHex = finalTertiary
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = chromePalette.accentPrimary,
                            contentColor = chromePalette.onAccentPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("save_custom_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save & Apply", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
