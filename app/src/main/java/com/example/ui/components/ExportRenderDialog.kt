package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.ExportedVideoResult
import com.example.engine.VideoExporter
import com.example.model.BatchExportJob
import com.example.model.ExportPreset
import com.example.model.ExportResolution
import com.example.model.FrameRate
import com.example.model.Project
import com.example.ui.theme.studioPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ExportRenderDialog(
    project: Project,
    allProjects: List<Project> = listOf(project),
    customPresets: List<ExportPreset> = emptyList(),
    batchQueue: List<BatchExportJob> = emptyList(),
    isBatchExporting: Boolean = false,
    onSaveExportPreset: (String, ExportResolution, FrameRate, Float) -> Unit = { _, _, _, _ -> },
    onAddBatchJob: (Project, ExportResolution, FrameRate, Float) -> Unit = { _, _, _, _ -> },
    onRemoveBatchJob: (String) -> Unit = {},
    onRunBatchExport: (Context) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val palette = studioPalette()
    var selectedRes by remember(project.id) { mutableStateOf(project.resolution) }
    var selectedFps by remember(project.id) { mutableStateOf(project.frameRate) }
    var selectedBitrateMbps by remember(project.id) { mutableFloatStateOf(project.resolution.bitrateMbps) }
    var batchTabActive by remember { mutableStateOf(false) }
    var showSavePresetInput by remember { mutableStateOf(false) }
    var newPresetName by remember { mutableStateOf("") }

    var isRendering by remember { mutableStateOf(false) }
    var renderProgress by remember { mutableFloatStateOf(0f) }
    var currentFrameNum by remember { mutableIntStateOf(0) }
    var totalFrameCount by remember { mutableIntStateOf(0) }
    var exportResult by remember { mutableStateOf<ExportedVideoResult?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var savedCopyNotice by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { destUri ->
        val srcFile = exportResult?.localFile
        if (destUri != null && srcFile != null && srcFile.exists()) {
            coroutineScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(destUri)?.use { out ->
                            srcFile.inputStream().use { inp -> inp.copyTo(out) }
                        }
                    }.isSuccess
                }
                savedCopyNotice = if (ok) {
                    "Copied MP4 to selected folder"
                } else {
                    "Could not write to selected location"
                }
            }
        }
    }

    val estimatedMb = remember(selectedBitrateMbps, selectedFps, project.durationMs) {
        val totalSec = project.durationMs / 1000f
        val mb = (totalSec * selectedBitrateMbps) / 8f
        String.format(Locale.US, "%.1f MB", mb)
    }

    val targetDims = remember(project.aspectRatio, selectedRes) {
        VideoExporter.computeExportDimensions(project.aspectRatio, selectedRes)
    }

    val displayedPresets = remember(customPresets) {
        customPresets.ifEmpty {
            listOf(
                ExportPreset("ig_reels", "Reels 1080p", ExportResolution.FHD_1080P, FrameRate.FPS_60, 16f, isBuiltIn = true),
                ExportPreset("yt_standard", "YouTube HD", ExportResolution.FHD_1080P, FrameRate.FPS_30, 12f, isBuiltIn = true),
                ExportPreset("cinema_4k", "Cinema 4K", ExportResolution.UHD_4K, FrameRate.FPS_24, 35f, isBuiltIn = true)
            )
        }
    }

    Dialog(onDismissRequest = { if (!isRendering && !isBatchExporting) onDismiss() }) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .testTag("export_render_dialog"),
            color = palette.darkBg
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .heightIn(max = 580.dp)
            ) {
                // Header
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
                            imageVector = if (batchTabActive) Icons.Default.Queue else Icons.Default.Movie,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = when {
                                exportResult != null -> "Export Complete!"
                                isRendering -> "Encoding MP4 Video..."
                                batchTabActive -> "Batch Export Queue"
                                else -> "Export Master Video"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = {
                            if (isRendering) {
                                activeJob?.cancel()
                                isRendering = false
                            } else if (!isBatchExporting) {
                                onDismiss()
                            }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = if (isRendering) "Cancel export" else "Close",
                            tint = palette.textMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (!isRendering && exportResult == null) {
                    // Single vs Batch Queue Mode Switcher
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = if (!batchTabActive) palette.accentContainer else palette.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (!batchTabActive) palette.accentPrimary else palette.border),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !isBatchExporting) { batchTabActive = false }
                                .testTag("export_mode_single")
                        ) {
                            Text(
                                text = "Single Export",
                                color = if (!batchTabActive) palette.onAccentContainer else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        Surface(
                            color = if (batchTabActive) palette.accentContainer else palette.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (batchTabActive) palette.accentPrimary else palette.border),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { batchTabActive = true }
                                .testTag("export_mode_batch")
                        ) {
                            Text(
                                text = "Batch Queue (${batchQueue.size})",
                                color = if (batchTabActive) palette.onAccentContainer else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }

                    if (batchTabActive) {
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        onAddBatchJob(project, selectedRes, selectedFps, selectedBitrateMbps)
                                    },
                                    enabled = !isBatchExporting,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accentContainer,
                                        contentColor = palette.onAccentContainer
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("batch_add_current_button")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Queue Current (${selectedRes.label.split(" ").first()})", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            val otherProjects = allProjects.filter { it.id != project.id }
                            if (otherProjects.isNotEmpty()) {
                                Text(
                                    text = "Add Other Projects",
                                    color = palette.textMuted,
                                    fontSize = 10.sp
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    otherProjects.forEach { proj ->
                                        Surface(
                                            color = palette.cardBg,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, palette.border),
                                            modifier = Modifier.clickable(enabled = !isBatchExporting) {
                                                onAddBatchJob(proj, proj.resolution, proj.frameRate, proj.resolution.bitrateMbps)
                                            }
                                        ) {
                                            Text(
                                                text = "+ ${proj.title}",
                                                color = palette.textSecondary,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (batchQueue.isEmpty()) {
                                Surface(
                                    color = palette.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, palette.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Queue is empty. Add current or saved projects to batch render sequentially.",
                                        color = palette.textMuted,
                                        fontSize = 11.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                batchQueue.forEach { job ->
                                    Surface(
                                        color = palette.cardBg,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, palette.border),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("batch_job_${job.id}")
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = job.projectTitle,
                                                        color = palette.textPrimary,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${job.resolution.label.split(" ").first()} • ${job.frameRate.fps}fps • ${job.bitrateMbps.roundToInt()} Mbps • ${job.status}",
                                                        color = when (job.status) {
                                                            "Done" -> palette.success
                                                            "Failed" -> palette.danger
                                                            "Encoding" -> palette.accentPrimary
                                                            else -> palette.textMuted
                                                        },
                                                        fontSize = 10.sp
                                                    )
                                                }
                                                if (!isBatchExporting) {
                                                    IconButton(
                                                        onClick = { onRemoveBatchJob(job.id) },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(Icons.Default.Delete, contentDescription = "Remove Batch Job", tint = palette.danger, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                            if (job.progress > 0f && job.status != "Queued") {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                LinearProgressIndicator(
                                                    progress = { job.progress.coerceIn(0f, 1f) },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(2.dp)),
                                                    color = if (job.status == "Done") palette.success else palette.accentPrimary,
                                                    trackColor = palette.surfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { onRunBatchExport(context) },
                            enabled = batchQueue.isNotEmpty() && !isBatchExporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("batch_start_export_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accentPrimary,
                                contentColor = palette.onAccentPrimary,
                                disabledContainerColor = palette.surfaceVariant,
                                disabledContentColor = palette.textMuted
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBatchExporting) "Batch Encoding..." else "Run Batch Queue (${batchQueue.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        // Single Export Configuration Phase
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                        ) {
                            if (exportError != null) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.danger.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = exportError.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.danger,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }

                            // Quality Presets Strip
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Quality Presets",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary,
                                    fontSize = 11.sp
                                )
                                Surface(
                                    color = palette.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .clickable { showSavePresetInput = !showSavePresetInput }
                                        .testTag("save_export_preset_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(12.dp))
                                        Text("Save Preset", color = palette.accentPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            if (showSavePresetInput) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = newPresetName,
                                        onValueChange = { newPresetName = it },
                                        placeholder = { Text("Preset name", fontSize = 11.sp, color = palette.textMuted) },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = palette.textPrimary,
                                            unfocusedTextColor = palette.textPrimary,
                                            focusedBorderColor = palette.accentPrimary,
                                            unfocusedBorderColor = palette.border
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("export_preset_name_input")
                                    )
                                    Button(
                                        onClick = {
                                            val clean = newPresetName.trim().ifBlank { "Custom ${selectedRes.label.split(" ").first()}" }
                                            onSaveExportPreset(clean, selectedRes, selectedFps, selectedBitrateMbps)
                                            newPresetName = ""
                                            showSavePresetInput = false
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.accentPrimary, contentColor = palette.onAccentPrimary),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("Save", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                displayedPresets.forEach { preset ->
                                    val isMatch = selectedRes == preset.resolution &&
                                        selectedFps == preset.frameRate &&
                                        kotlin.math.abs(selectedBitrateMbps - preset.bitrateMbps) < 0.5f
                                    Surface(
                                        color = if (isMatch) palette.accentContainer else palette.cardBg,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, if (isMatch) palette.accentPrimary else palette.border),
                                        modifier = Modifier
                                            .clickable {
                                                selectedRes = preset.resolution
                                                selectedFps = preset.frameRate
                                                selectedBitrateMbps = preset.bitrateMbps
                                            }
                                            .testTag("export_preset_${preset.id}")
                                    ) {
                                        Text(
                                            text = "${preset.name} (${preset.bitrateMbps.roundToInt()}M)",
                                            color = if (isMatch) palette.onAccentContainer else palette.textSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "Resolution (${project.aspectRatio.ratioText} → ${targetDims.first}×${targetDims.second})",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ExportResolution.values().forEach { res ->
                                    val isSel = res == selectedRes
                                    val dims = VideoExporter.computeExportDimensions(project.aspectRatio, res)
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, if (isSel) palette.accentPrimary else palette.border, RoundedCornerShape(8.dp))
                                            .clickable {
                                                selectedRes = res
                                                selectedBitrateMbps = res.bitrateMbps
                                            },
                                        color = if (isSel) palette.accentContainer else palette.surfaceVariant
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = res.label.split(" ").first(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isSel) palette.onAccentContainer else palette.textPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                text = "${dims.first}×${dims.second}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = palette.textMuted,
                                                fontSize = 9.sp
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "Frame Rate (FPS)",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FrameRate.values().forEach { fps ->
                                    val isSel = fps == selectedFps
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, if (isSel) palette.accentPrimary else palette.border, RoundedCornerShape(8.dp))
                                            .clickable { selectedFps = fps },
                                        color = if (isSel) palette.accentContainer else palette.surfaceVariant
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "${fps.fps} FPS",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isSel) palette.onAccentContainer else palette.textPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                text = if (fps.fps == 24) "Cinema" else if (fps.fps == 60) "Fluid" else "Standard",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = palette.textMuted,
                                                fontSize = 9.sp
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Custom Bitrate Mbps Slider
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Target Bitrate",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f Mbps", selectedBitrateMbps),
                                    color = palette.accentPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = selectedBitrateMbps,
                                onValueChange = { selectedBitrateMbps = it },
                                valueRange = 4f..50f,
                                colors = SliderDefaults.colors(
                                    thumbColor = palette.accentPrimary,
                                    activeTrackColor = palette.accentPrimary,
                                    inactiveTrackColor = palette.border
                                ),
                                modifier = Modifier.testTag("export_bitrate_slider")
                            )

                            // Summary Card
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp)),
                                color = palette.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "Estimated File Size",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textMuted,
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            text = estimatedMb,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = palette.accentPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = "H.264 MP4 • ${project.durationMs / 1000}s",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                exportError = null
                                isRendering = true
                                renderProgress = 0f
                                currentFrameNum = 0
                                totalFrameCount = 0
                                activeJob = coroutineScope.launch {
                                    try {
                                        val result = VideoExporter.exportProjectToMp4(
                                            context = context,
                                            project = project,
                                            resolution = selectedRes,
                                            frameRate = selectedFps,
                                            bitrateMbpsOverride = selectedBitrateMbps,
                                            onProgress = { progress, frame, total ->
                                                renderProgress = progress
                                                currentFrameNum = frame
                                                totalFrameCount = total
                                            }
                                        )
                                        exportResult = result
                                    } catch (_: CancellationException) {
                                        exportError = "Export cancelled"
                                    } catch (e: Exception) {
                                        exportError = e.localizedMessage ?: "Video encoder failed on this device"
                                    } finally {
                                        isRendering = false
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("start_export_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accentPrimary,
                                contentColor = palette.onAccentPrimary
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Start Export", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                } else if (isRendering) {
                    // Rendering Progress Phase
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "${(renderProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.accentPrimary,
                            fontWeight = FontWeight.Black
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { renderProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = palette.accentPrimary,
                            trackColor = palette.surfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Encoding frame $currentFrameNum / ${totalFrameCount.coerceAtLeast(1)} (${targetDims.first}×${targetDims.second} @ ${selectedFps.fps}fps)",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = {
                                activeJob?.cancel()
                                isRendering = false
                            },
                            border = BorderStroke(1.dp, palette.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textSecondary),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Cancel")
                        }
                    }
                } else {
                    // Render Completed Phase
                    val result = exportResult!!
                    val sizeText = if (result.fileSizeBytes >= 1_048_576L) {
                        String.format(Locale.US, "%.2f MB", result.fileSizeBytes / 1_048_576f)
                    } else {
                        String.format(Locale.US, "%.0f KB", (result.fileSizeBytes / 1024f).coerceAtLeast(1f))
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = palette.success,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "MP4 Exported Successfully!",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${result.width}×${result.height} • ${result.totalFrames} frames • $sizeText",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accentPrimary,
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = result.displayLocation,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center
                        )
                        if (savedCopyNotice != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = savedCopyNotice!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.success,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedButton(
                            onClick = {
                                val suggestedName = "${VideoExporter.sanitizeFileName(project.title)}.mp4"
                                saveAsLauncher.launch(suggestedName)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .testTag("save_as_export_button"),
                            border = BorderStroke(1.dp, palette.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save As (Choose Folder)", fontWeight = FontWeight.SemiBold)
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.surfaceVariant, contentColor = palette.textPrimary),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Done")
                            }

                            Button(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "video/mp4"
                                        putExtra(Intent.EXTRA_STREAM, result.shareUri)
                                        putExtra(Intent.EXTRA_SUBJECT, project.title)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share ${project.title}.mp4")
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("share_export_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accentPrimary,
                                    contentColor = palette.onAccentPrimary
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
