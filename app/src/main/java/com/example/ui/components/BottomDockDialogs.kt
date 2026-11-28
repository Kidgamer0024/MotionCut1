package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.ViewQuilt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.AspectRatio
import com.example.model.ClipItem
import com.example.model.ClipType
import com.example.model.ExportResolution
import com.example.ui.theme.studioPalette
import java.util.Locale
import java.util.UUID

private data class LayoutFramePreset(
    val label: String,
    val subtitle: String,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float
)

@Composable
fun LibraryHubDialog(
    mainVideoTrackId: String,
    currentTimeMs: Long,
    onOpenMarketplace: () -> Unit,
    onOpenMusicLibrary: () -> Unit,
    onOpenEffectLibrary: () -> Unit = {},
    onInsertStockClip: (ClipItem) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("library_hub_dialog"),
            color = palette.darkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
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
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Creator Asset Library",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textSecondary)
                    }
                }

                Text(
                    text = "Import templates, LUT presets, royalty-free tracks, or instant stock B-roll.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.accentSecondary.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onDismiss()
                            onOpenMarketplace()
                        }
                        .testTag("library_open_marketplace_button")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Storefront, contentDescription = null, tint = palette.accentSecondary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Templates & LUT Marketplace", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Transitions, color packs, and community templates", color = palette.textSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onDismiss()
                            onOpenEffectLibrary()
                        }
                        .testTag("library_open_fx_button")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.accentPrimary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Effects Library (${com.example.data.EffectCatalog.allPresets.size} FX)", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Filters, blur, lighting, glitch, retro, motion & framing", color = palette.textSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.accentTertiary.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onDismiss()
                            onOpenMusicLibrary()
                        }
                        .testTag("library_open_music_button")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = palette.accentTertiary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Music & Soundtracks", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Preview & drop beat-synced audio stems onto timeline", color = palette.textSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onInsertStockClip(
                                ClipItem(
                                    id = UUID.randomUUID().toString(),
                                    trackId = mainVideoTrackId,
                                    title = "Studio Backdrop B-Roll",
                                    type = ClipType.COLOR_BG,
                                    colorHex = 0xFF0A2E47,
                                    startTimeMs = currentTimeMs,
                                    durationMs = 3000L
                                )
                            )
                            onDismiss()
                        }
                        .testTag("library_insert_stock_button")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = null, tint = palette.accentPrimary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Insert Studio Stock Backdrop", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Drops a 3.0s studio backdrop layer at playhead", color = palette.textSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayoutConfigDialog(
    currentAspectRatio: AspectRatio,
    selectedClipTitle: String?,
    onApplyLayout: (AspectRatio, String, Float, Float, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    var chosenRatio by remember { mutableStateOf(currentAspectRatio) }
    val presets = remember {
        listOf(
            LayoutFramePreset("Full Frame", "100% centered canvas", 1.0f, 0f, 0f),
            LayoutFramePreset("Cinema Framing", "85% letterbox safe", 0.85f, 0f, 0f),
            LayoutFramePreset("Split Left", "Left column frame", 0.65f, -140f, 0f),
            LayoutFramePreset("Split Right", "Right column frame", 0.65f, 140f, 0f),
            LayoutFramePreset("PiP Corner", "45% floating inset", 0.45f, 150f, -180f)
        )
    }
    var chosenPreset by remember { mutableStateOf(presets.first()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("layout_config_dialog"),
            color = palette.darkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AspectRatio, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Canvas Layout & Framing",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("ASPECT RATIO", color = palette.accentPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AspectRatio.values().forEach { ratio ->
                        val isSel = chosenRatio == ratio
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) palette.accentPrimary.copy(alpha = 0.22f) else palette.surface,
                            border = BorderStroke(1.dp, if (isSel) palette.accentPrimary else palette.border),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { chosenRatio = ratio }
                                .testTag("layout_ratio_${ratio.name.lowercase()}")
                        ) {
                            Text(
                                text = ratio.ratioText,
                                color = if (isSel) palette.accentPrimary else palette.textPrimary,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "CLIP FRAME PRESET (${selectedClipTitle ?: "Canvas"})",
                    color = palette.accentPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        val isSel = chosenPreset.label == preset.label
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) palette.accentSecondary.copy(alpha = 0.22f) else palette.surfaceVariant,
                            border = BorderStroke(1.dp, if (isSel) palette.accentSecondary else palette.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { chosenPreset = preset }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(preset.label, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                Text(preset.subtitle, color = if (isSel) palette.accentSecondary else palette.textMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        onApplyLayout(
                            chosenRatio,
                            chosenPreset.label,
                            chosenPreset.scale,
                            chosenPreset.offsetX,
                            chosenPreset.offsetY
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("apply_layout_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accentPrimary,
                        contentColor = palette.onAccentPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Apply Layout (${chosenRatio.ratioText})", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SplitIntoPartsDialog(
    targetClipTitle: String?,
    targetClipDurationMs: Long?,
    onSplitAtPlayhead: () -> Unit,
    onSplitIntoParts: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("split_parts_dialog"),
            color = palette.darkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ViewQuilt, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Split Into Parts",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textSecondary)
                    }
                }

                Text(
                    text = if (targetClipTitle != null && targetClipDurationMs != null) {
                        "Target: $targetClipTitle (${targetClipDurationMs / 1000f}s)"
                    } else {
                        "No clip selected on timeline"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSplitAtPlayhead() }
                        .testTag("split_at_playhead_option")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.ContentCut, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(18.dp))
                        Column {
                            Text("Split at Playhead", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Cut into 2 segments at the current timeline position", color = palette.textSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("EQUAL SEGMENT CUTS", color = palette.accentPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(2, 3, 4).forEach { count ->
                        Surface(
                            color = palette.cardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSplitIntoParts(count) }
                                .testTag("split_${count}_parts_button")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("$count Parts", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                if (targetClipDurationMs != null && targetClipDurationMs >= count * 200L) {
                                    val eachSec = (targetClipDurationMs / count) / 1000f
                                    Text(
                                        text = String.format(Locale.US, "%.1fs ea", eachSec),
                                        color = palette.accentPrimary,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UpscaleResolutionDialog(
    currentResolution: ExportResolution,
    isProcessing: Boolean,
    statusMessage: String?,
    onApplyUpscale: (ExportResolution) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    var selectedRes by remember {
        mutableStateOf(
            if (currentResolution == ExportResolution.UHD_4K) ExportResolution.UHD_4K
            else ExportResolution.UHD_4K
        )
    }

    Dialog(onDismissRequest = { if (!isProcessing) onDismiss() }) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("upscale_resolution_dialog"),
            color = palette.darkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Hd, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(22.dp))
                        Text(
                            text = "HD / 4K Output Resolution",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !isProcessing, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textSecondary)
                    }
                }

                Text(
                    text = "Current output: ${currentResolution.label} (${currentResolution.width}x${currentResolution.height})",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportResolution.values().forEach { res ->
                        val isSel = selectedRes == res
                        Surface(
                            color = if (isSel) palette.accentPrimary.copy(alpha = 0.2f) else palette.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (isSel) palette.accentPrimary else palette.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isProcessing) { selectedRes = res }
                                .testTag("upscale_res_${res.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(res.label, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("${res.width} x ${res.height} • ${res.bitrateMbps} Mbps", color = palette.textSecondary, fontSize = 11.sp)
                                }
                                if (isSel) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                if (isProcessing) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = statusMessage ?: "Updating output resolution...",
                        color = palette.accentPrimary,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = palette.accentPrimary,
                        trackColor = palette.border
                    )
                } else if (!statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = statusMessage,
                        color = palette.danger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = { onApplyUpscale(selectedRes) },
                    enabled = !isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("run_upscale_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accentPrimary,
                        contentColor = palette.onAccentPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Hd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Upscale to ${selectedRes.label}", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
