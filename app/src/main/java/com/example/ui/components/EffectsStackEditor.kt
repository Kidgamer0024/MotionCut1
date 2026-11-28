package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.EffectCatalog
import com.example.model.EffectType
import com.example.model.VideoEffect
import com.example.ui.theme.studioPalette
import java.util.Locale

@Composable
fun EffectsStackEditor(
    effects: List<VideoEffect>,
    onAddEffect: (EffectType) -> Unit,
    onUpdateEffect: (VideoEffect) -> Unit,
    onDeleteEffect: (String) -> Unit,
    onOpenEffectLibrary: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = studioPalette()
    val totalCount = EffectCatalog.allPresets.size

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.darkBg)
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Applied Effects (${effects.size})",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )

            Surface(
                color = palette.accentPrimary.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.accentPrimary),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenEffectLibrary() }
                    .testTag("open_fx_library_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Browse Effects",
                        tint = palette.accentPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Browse FX ($totalCount+)",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accentPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (effects.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceVariant)
                    .clickable { onOpenEffectLibrary() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No effects applied to this clip yet.\nTap '+ Browse FX ($totalCount+)' to explore Animated Backgrounds, filters, blur, lighting, glitch & more.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(effects, key = { it.id }) { fx ->
                    EffectCard(
                        effect = fx,
                        onUpdate = onUpdateEffect,
                        onDelete = { onDeleteEffect(fx.id) }
                    )
                }
            }
        }
    }
}

fun hsvToColorHex(hue: Float, saturation: Float, value: Float): Long {
    val hsv = floatArrayOf(
        hue.coerceIn(0f, 360f),
        saturation.coerceIn(0f, 1f),
        value.coerceIn(0f, 1f)
    )
    val argb = android.graphics.Color.HSVToColor(255, hsv)
    return argb.toLong() and 0xFFFFFFFFL
}

fun colorHexToHsv(colorHex: Long): FloatArray {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(colorHex.toInt(), hsv)
    return hsv
}

@Composable
internal fun EffectCard(
    effect: VideoEffect,
    onUpdate: (VideoEffect) -> Unit,
    onDelete: () -> Unit
) {
    val palette = studioPalette()
    val accent = if (effect.colorHex != 0L) {
        Color(effect.colorHex)
    } else {
        Color(EffectCatalog.accentHexForCategory(effect.effectiveCategory))
    }
    var showCustomColor by remember(effect.id) { mutableStateOf(false) }
    var showSecondaryColor by remember(effect.id) { mutableStateOf(false) }

    val fxColorSwatches = listOf(
        0xFFFFFFFFL,
        0xFF00E5FFL,
        0xFFFFB020L,
        0xFFD580FFL,
        0xFF10E878L,
        0xFFFF4D6DL
    )

    val hsv = remember(effect.colorHex) { colorHexToHsv(effect.colorHex) }
    val hexString = remember(effect.colorHex) {
        String.format(Locale.US, "#%06X", (effect.colorHex and 0xFFFFFFL).toInt())
    }
    val secondaryAccent = if (effect.secondaryColorHex != 0L) Color(effect.secondaryColorHex) else accent
    val secondaryHsv = remember(effect.secondaryColorHex) { colorHexToHsv(effect.secondaryColorHex) }
    val secondaryHexString = remember(effect.secondaryColorHex) {
        String.format(Locale.US, "#%06X", (effect.secondaryColorHex and 0xFFFFFFL).toInt())
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
        color = palette.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Switch(
                        checked = effect.isEnabled,
                        onCheckedChange = { onUpdate(effect.copy(isEnabled = it)) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = accent,
                            checkedTrackColor = accent.copy(alpha = 0.3f),
                            uncheckedThumbColor = palette.textMuted,
                            uncheckedTrackColor = palette.darkBg
                        ),
                        modifier = Modifier.size(width = 40.dp, height = 24.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = effect.effectiveName,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${effect.effectiveCategory} • Clip Effect",
                            color = palette.textMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val preset = effect.presetId?.let { EffectCatalog.findById(it) }
                    if (preset != null) {
                        IconButton(
                            onClick = {
                                onUpdate(
                                    effect.copy(
                                        intensity = preset.defaultIntensity,
                                        speed = preset.defaultSpeed,
                                        paramA = preset.defaultParamA,
                                        paramB = preset.defaultParamB,
                                        colorHex = preset.defaultColorHex,
                                        paramC = preset.defaultParamC,
                                        secondaryColorHex = preset.defaultSecondaryColorHex,
                                        variantEnabled = preset.defaultVariantEnabled
                                    )
                                )
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = "Reset Effect Parameters",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Remove Effect",
                            tint = palette.danger,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            EffectSliderRow(
                label = "Mix",
                value = effect.intensity,
                range = 0f..1f,
                accent = accent,
                display = "${(effect.intensity * 100).toInt()}%",
                onValueChange = { onUpdate(effect.copy(intensity = it)) }
            )

            EffectSliderRow(
                label = "Speed",
                value = effect.speed,
                range = 0.1f..3.0f,
                accent = accent,
                display = String.format(Locale.US, "%.1fx", effect.speed),
                onValueChange = { onUpdate(effect.copy(speed = it)) }
            )

            EffectSliderRow(
                label = effect.paramALabel,
                value = effect.paramA,
                range = 0f..1f,
                accent = accent,
                display = "${(effect.paramA * 100).toInt()}%",
                onValueChange = { onUpdate(effect.copy(paramA = it)) }
            )

            EffectSliderRow(
                label = effect.paramBLabel,
                value = effect.paramB,
                range = 0f..1f,
                accent = accent,
                display = "${(effect.paramB * 100).toInt()}%",
                onValueChange = { onUpdate(effect.copy(paramB = it)) }
            )

            EffectSliderRow(
                label = effect.paramCLabel,
                value = effect.paramC,
                range = 0f..1f,
                accent = accent,
                display = "${(effect.paramC * 100).toInt()}%",
                onValueChange = { onUpdate(effect.copy(paramC = it)) }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = effect.variantLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    fontSize = 10.sp
                )
                Switch(
                    checked = effect.variantEnabled,
                    onCheckedChange = { onUpdate(effect.copy(variantEnabled = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accent,
                        checkedTrackColor = accent.copy(alpha = 0.30f),
                        uncheckedThumbColor = palette.textMuted,
                        uncheckedTrackColor = palette.darkBg
                    ),
                    modifier = Modifier
                        .size(width = 38.dp, height = 22.dp)
                        .testTag("fx_variant_switch_${effect.id}")
                )
            }

            // Quick swatches + Free Custom Color Picker toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = "Color",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    modifier = Modifier.size(width = 48.dp, height = 14.dp)
                )
                fxColorSwatches.forEach { hex ->
                    val isSelectedColor = effect.colorHex == hex
                    Surface(
                        shape = CircleShape,
                        color = Color(hex),
                        border = if (isSelectedColor) BorderStroke(2.dp, palette.accentPrimary) else BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable { onUpdate(effect.copy(colorHex = hex)) }
                            .testTag("fx_color_${effect.id}_${hex.toString(16)}")
                    ) {}
                }
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.cardBg,
                    border = BorderStroke(1.dp, if (showCustomColor) palette.accentPrimary else palette.border),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showCustomColor = !showCustomColor }
                        .testTag("fx_custom_color_toggle_${effect.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(accent)
                                .border(1.dp, palette.border, CircleShape)
                        )
                        Text(
                            text = hexString,
                            color = palette.textPrimary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = if (showCustomColor) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Free Color Sliders",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            if (showCustomColor) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = palette.darkBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, palette.divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ColorLens,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Free Color Adjust (HSV)",
                                color = palette.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        // Rainbow Hue Strip Preview
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color.Red,
                                            Color.Yellow,
                                            Color.Green,
                                            Color.Cyan,
                                            Color.Blue,
                                            Color.Magenta,
                                            Color.Red
                                        )
                                    )
                                )
                        )
                        EffectSliderRow(
                            label = "Hue",
                            value = hsv[0],
                            range = 0f..360f,
                            accent = accent,
                            display = "${hsv[0].toInt()}°",
                            onValueChange = { newH ->
                                onUpdate(effect.copy(colorHex = hsvToColorHex(newH, hsv[1].coerceAtLeast(0.15f), hsv[2].coerceAtLeast(0.25f))))
                            }
                        )
                        EffectSliderRow(
                            label = "Sat",
                            value = hsv[1],
                            range = 0f..1f,
                            accent = accent,
                            display = "${(hsv[1] * 100).toInt()}%",
                            onValueChange = { newS ->
                                onUpdate(effect.copy(colorHex = hsvToColorHex(hsv[0], newS, hsv[2])))
                            }
                        )
                        EffectSliderRow(
                            label = "Bright",
                            value = hsv[2],
                            range = 0.05f..1f,
                            accent = accent,
                            display = "${(hsv[2] * 100).toInt()}%",
                            onValueChange = { newV ->
                                onUpdate(effect.copy(colorHex = hsvToColorHex(hsv[0], hsv[1], newV)))
                            }
                        )
                    }
                }
            }

            if (effect.supportsSecondaryColor) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = "Tint 2",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        modifier = Modifier.size(width = 48.dp, height = 14.dp)
                    )
                    fxColorSwatches.forEach { hex ->
                        val isSelectedColor = effect.secondaryColorHex == hex
                        Surface(
                            shape = CircleShape,
                            color = Color(hex),
                            border = if (isSelectedColor) BorderStroke(2.dp, palette.accentPrimary) else BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .clickable { onUpdate(effect.copy(secondaryColorHex = hex)) }
                                .testTag("fx_secondary_color_${effect.id}_${hex.toString(16)}")
                        ) {}
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.cardBg,
                        border = BorderStroke(1.dp, if (showSecondaryColor) palette.accentPrimary else palette.border),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showSecondaryColor = !showSecondaryColor }
                            .testTag("fx_secondary_color_toggle_${effect.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(secondaryAccent)
                                    .border(1.dp, palette.border, CircleShape)
                            )
                            Text(
                                text = secondaryHexString,
                                color = palette.textPrimary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(
                                imageVector = if (showSecondaryColor) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Secondary Color Sliders",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                if (showSecondaryColor) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        color = palette.darkBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.divider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = "Secondary Tint (HSV)",
                                color = palette.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            EffectSliderRow(
                                label = "Hue",
                                value = secondaryHsv[0],
                                range = 0f..360f,
                                accent = secondaryAccent,
                                display = "${secondaryHsv[0].toInt()}°",
                                onValueChange = { newH ->
                                    onUpdate(effect.copy(secondaryColorHex = hsvToColorHex(newH, secondaryHsv[1].coerceAtLeast(0.15f), secondaryHsv[2].coerceAtLeast(0.25f))))
                                }
                            )
                            EffectSliderRow(
                                label = "Sat",
                                value = secondaryHsv[1],
                                range = 0f..1f,
                                accent = secondaryAccent,
                                display = "${(secondaryHsv[1] * 100).toInt()}%",
                                onValueChange = { newS ->
                                    onUpdate(effect.copy(secondaryColorHex = hsvToColorHex(secondaryHsv[0], newS, secondaryHsv[2])))
                                }
                            )
                            EffectSliderRow(
                                label = "Bright",
                                value = secondaryHsv[2],
                                range = 0.05f..1f,
                                accent = secondaryAccent,
                                display = "${(secondaryHsv[2] * 100).toInt()}%",
                                onValueChange = { newV ->
                                    onUpdate(effect.copy(secondaryColorHex = hsvToColorHex(secondaryHsv[0], secondaryHsv[1], newV)))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    display: String,
    onValueChange: (Float) -> Unit
) {
    val palette = studioPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.size(width = 56.dp, height = 14.dp)
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = palette.border
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = display,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontSize = 10.sp,
            modifier = Modifier.size(width = 36.dp, height = 14.dp)
        )
    }
}
