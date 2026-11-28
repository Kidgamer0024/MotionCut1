package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ControlCamera
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WbIncandescent
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.gpu.PipelineTelemetry
import com.example.engine.gpu.PreviewRenderScale
import com.example.model.CameraConfig
import com.example.model.CameraMotionPreset
import com.example.model.ClipBlendMode
import com.example.model.ClipItem
import com.example.model.ClipType
import com.example.model.LightConfig
import com.example.model.LightType
import com.example.model.MotionBlurConfig
import com.example.model.NullConfig
import com.example.model.NullMarkerStyle
import com.example.model.Project
import com.example.model.ProxyStatus
import com.example.ui.theme.studioPalette
import java.util.Locale

@Composable
fun RigOptionsPanel(
    project: Project,
    selectedClip: ClipItem?,
    onLinkParent: (childId: String, parentId: String?) -> Unit,
    onUpdateNullConfig: (clipId: String, NullConfig) -> Unit,
    onUpdateCameraConfig: (clipId: String, CameraConfig) -> Unit,
    onUpdateLightConfig: (clipId: String, LightConfig) -> Unit = { _, _ -> },
    onUpdateBlendMode: (clipId: String, ClipBlendMode) -> Unit = { _, _ -> },
    onUpdateMotionBlur: (clipId: String, MotionBlurConfig) -> Unit = { _, _ -> },
    onGenerateProxy: (clipId: String) -> Unit = {},
    useProxies: Boolean = false,
    onToggleUseProxies: () -> Unit = {},
    onOpenTransitions: (clipId: String) -> Unit = {},
    onResetTransform: (clipId: String) -> Unit,
    onCreateQuickNull: () -> Unit,
    onCreateQuickCamera: () -> Unit,
    onCreateQuickLight: () -> Unit = {},
    hardwareAccelerationEnabled: Boolean = true,
    previewRenderScale: PreviewRenderScale = PreviewRenderScale.FULL,
    pipelineTelemetry: PipelineTelemetry = PipelineTelemetry(),
    onToggleHardwareAcceleration: () -> Unit = {},
    onSelectPreviewRenderScale: (PreviewRenderScale) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = studioPalette()
    val allClips = remember(project) {
        project.tracks.flatMap { it.clips }
    }
    val nullClips = remember(allClips) {
        allClips.filter { it.type == ClipType.NULL_OBJECT }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.darkBg)
            .testTag("rig_options_panel"),
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Quick Creation Row (Null + Camera + Light)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onCreateQuickNull,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.surfaceVariant,
                        contentColor = palette.textPrimary
                    ),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_add_null_button")
                ) {
                    Icon(Icons.Default.ControlCamera, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("+ Null", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onCreateQuickCamera,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.surfaceVariant,
                        contentColor = palette.textPrimary
                    ),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_add_camera_button")
                ) {
                    Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("+ Camera", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onCreateQuickLight,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.surfaceVariant,
                        contentColor = palette.textPrimary
                    ),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_add_light_button")
                ) {
                    Icon(Icons.Default.WbIncandescent, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("+ Light", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Hardware-Accelerated Render Pipeline Telemetry & Preview Quality Card
        item {
            Surface(
                color = palette.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (hardwareAccelerationEnabled) palette.accentPrimary.copy(alpha = 0.45f) else palette.border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hw_pipeline_card")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = null,
                                tint = if (hardwareAccelerationEnabled) palette.accentPrimary else palette.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text(
                                    text = "Hardware Render Pipeline",
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = "${pipelineTelemetry.backend.label} • ${String.format(Locale.US, "%.0f", pipelineTelemetry.estimatedFps)} FPS",
                                    color = if (hardwareAccelerationEnabled) palette.success else palette.textMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Switch(
                            checked = hardwareAccelerationEnabled,
                            onCheckedChange = { onToggleHardwareAcceleration() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.onAccentPrimary,
                                checkedTrackColor = palette.accentPrimary,
                                uncheckedThumbColor = palette.textMuted,
                                uncheckedTrackColor = palette.darkBg
                            ),
                            modifier = Modifier.testTag("hw_pipeline_toggle_switch")
                        )
                    }

                    Text(
                        text = "Build ${String.format(Locale.US, "%.1f", pipelineTelemetry.lastFrameBuildMs)}ms • ${pipelineTelemetry.activeLayerCount} active / ${pipelineTelemetry.culledLayerCount} culled • ${pipelineTelemetry.textureMemoryKb} KB cache",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Preview Scale",
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PreviewRenderScale.entries.forEach { scale ->
                                val selected = scale == previewRenderScale
                                Surface(
                                    color = if (selected) palette.accentPrimary else palette.cardBg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) palette.accentPrimary else palette.border
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSelectPreviewRenderScale(scale) }
                                        .testTag("hw_scale_${scale.name.lowercase()}")
                                ) {
                                    Text(
                                        text = scale.label,
                                        color = if (selected) palette.onAccentPrimary else palette.textSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedClip == null) {
            item {
                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Select any clip, Null Object, or Camera Rig",
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Link any clip to a Null Object or parent layer to drive shared position, scale, and rotation, or configure Camera framing & motion.",
                            color = palette.textMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
            return@LazyColumn
        }

        // Section 0: Layer Properties & Compositing (Blend Mode, Motion Blur, Transition, 720p Proxy)
        item {
            var showBlendMenu by remember { mutableStateOf(false) }
            Surface(
                color = palette.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("layer_properties_card")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Layers, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Layer Properties • ${selectedClip.title}",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Blend Mode Dropdown
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Blend Mode", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Box {
                            Surface(
                                color = palette.cardBg,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showBlendMenu = true }
                                    .testTag("blend_mode_dropdown_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = selectedClip.blendMode.label,
                                        color = palette.accentPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose Blend Mode", tint = palette.accentPrimary, modifier = Modifier.size(16.dp))
                                }
                            }

                            DropdownMenu(
                                expanded = showBlendMenu,
                                onDismissRequest = { showBlendMenu = false }
                            ) {
                                ClipBlendMode.entries.forEach { mode ->
                                    val isCur = mode == selectedClip.blendMode
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = mode.label,
                                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isCur) palette.accentPrimary else Color.Unspecified
                                            )
                                        },
                                        onClick = {
                                            onUpdateBlendMode(selectedClip.id, mode)
                                            showBlendMenu = false
                                        },
                                        modifier = Modifier.testTag("blend_mode_option_${mode.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    // Motion Blur Toggle & Tuning
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.BlurOn, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(15.dp))
                            Text("Motion Blur", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Switch(
                            checked = selectedClip.motionBlur.enabled,
                            onCheckedChange = { enabled ->
                                onUpdateMotionBlur(selectedClip.id, selectedClip.motionBlur.copy(enabled = enabled))
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.onAccentPrimary,
                                checkedTrackColor = palette.accentPrimary,
                                uncheckedThumbColor = palette.textMuted,
                                uncheckedTrackColor = palette.darkBg
                            ),
                            modifier = Modifier.testTag("motion_blur_switch")
                        )
                    }

                    if (selectedClip.motionBlur.enabled) {
                        RigSliderRow(
                            label = "Blur Amt",
                            value = selectedClip.motionBlur.intensity,
                            range = 0f..1f,
                            display = "${(selectedClip.motionBlur.intensity * 100).toInt()}%",
                            onValueChange = { onUpdateMotionBlur(selectedClip.id, selectedClip.motionBlur.copy(intensity = it)) }
                        )
                        RigSliderRow(
                            label = "Shutter",
                            value = selectedClip.motionBlur.shutterAngle,
                            range = 45f..360f,
                            display = "${selectedClip.motionBlur.shutterAngle.toInt()}°",
                            onValueChange = { onUpdateMotionBlur(selectedClip.id, selectedClip.motionBlur.copy(shutterAngle = it)) }
                        )
                    }

                    // Transition Quick Action
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Clip Transition", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = selectedClip.inTransition?.let { "${it.type.label} (${it.durationMs}ms)" } ?: "Cut (None)",
                                color = palette.textMuted,
                                fontSize = 10.sp
                            )
                        }
                        Surface(
                            color = palette.cardBg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenTransitions(selectedClip.id) }
                                .testTag("rig_open_transition_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(14.dp))
                                Text("Transitions", color = palette.accentPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // 720p Proxy Playback Controls for Video / Heavy Clips
                    if (selectedClip.type == ClipType.VIDEO_SAMPLE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("720p Editing Proxy", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${selectedClip.proxyStatus.label} • ${if (useProxies) "Proxy Mode ON" else "Full Res"}",
                                    color = if (selectedClip.proxyStatus == ProxyStatus.READY) palette.success else palette.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = palette.cardBg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, palette.border),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onGenerateProxy(selectedClip.id) }
                                        .testTag("generate_proxy_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Default.Speed, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = if (selectedClip.proxyStatus == ProxyStatus.READY) "Rebuild" else "Build Proxy",
                                            color = palette.textPrimary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Switch(
                                    checked = useProxies,
                                    onCheckedChange = { onToggleUseProxies() },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = palette.onAccentPrimary,
                                        checkedTrackColor = palette.accentPrimary,
                                        uncheckedThumbColor = palette.textMuted,
                                        uncheckedTrackColor = palette.darkBg
                                    ),
                                    modifier = Modifier.testTag("use_proxies_switch")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section 1: Parent Link / Null Linking for ANY selected clip
        item {
            val candidates = allClips.filter {
                it.id != selectedClip.id && it.type != ClipType.AUDIO && it.type != ClipType.CAMERA
            }
            val currentParent = selectedClip.parentClipId?.let { pid -> allClips.find { it.id == pid } }

            Surface(
                color = palette.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Link,
                                contentDescription = null,
                                tint = palette.accentPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Link '${selectedClip.title}' to Parent / Null",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (currentParent != null) {
                            Surface(
                                color = palette.danger.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onLinkParent(selectedClip.id, null) }
                                    .testTag("unlink_parent_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.LinkOff, contentDescription = null, tint = palette.danger, modifier = Modifier.size(12.dp))
                                    Text("Unlink", color = palette.danger, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (currentParent != null) {
                            "Linked parent: ${currentParent.title} (${currentParent.type.label})"
                        } else {
                            "Not linked to any Null or parent object yet."
                        },
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )

                    if (candidates.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(candidates, key = { it.id }) { cand ->
                                val isLinked = selectedClip.parentClipId == cand.id
                                Surface(
                                    color = if (isLinked) palette.accentPrimary else palette.cardBg,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (isLinked) palette.accentPrimary else palette.border),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onLinkParent(selectedClip.id, if (isLinked) null else cand.id)
                                        }
                                        .testTag("link_parent_chip_${cand.id}")
                                ) {
                                    Text(
                                        text = if (cand.type == ClipType.NULL_OBJECT) "Null: ${cand.title}" else cand.title,
                                        color = if (isLinked) palette.onAccentPrimary else palette.textSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    } else if (nullClips.isEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap '+ Null Object' above to create a Null controller.",
                            color = palette.accentPrimary,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        // Section 2: NULL_OBJECT specific options + Attach Objects to this Null
        if (selectedClip.type == ClipType.NULL_OBJECT) {
            val nc = selectedClip.nullConfig ?: NullConfig()
            val attachableChildren = allClips.filter {
                it.id != selectedClip.id && it.type != ClipType.AUDIO
            }

            item {
                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("null_options_card")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Null Object Options",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            IconButton(
                                onClick = { onResetTransform(selectedClip.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RestartAlt,
                                    contentDescription = "Reset Null Transform",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        // Attach / Link Objects to this Null
                        Text("Linked Child Objects", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        if (attachableChildren.isEmpty()) {
                            Text("Add a video, text, shape, or camera layer to attach it to this Null.", color = palette.textMuted, fontSize = 10.sp)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(attachableChildren, key = { it.id }) { child ->
                                    val attachedHere = child.parentClipId == selectedClip.id
                                    Surface(
                                        color = if (attachedHere) palette.accentPrimary else palette.cardBg,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (attachedHere) palette.accentPrimary else palette.border),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                onLinkParent(child.id, if (attachedHere) null else selectedClip.id)
                                            }
                                            .testTag("null_attach_child_${child.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (attachedHere) Icons.Default.Link else Icons.Default.Add,
                                                contentDescription = null,
                                                tint = if (attachedHere) palette.onAccentPrimary else palette.textSecondary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = child.title,
                                                color = if (attachedHere) palette.onAccentPrimary else palette.textSecondary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Marker Style chips
                        Text("Marker Style", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(NullMarkerStyle.entries, key = { it.name }) { style ->
                                val sel = style == nc.markerStyle
                                Surface(
                                    color = if (sel) palette.accentPrimary else palette.cardBg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (sel) palette.accentPrimary else palette.border),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onUpdateNullConfig(selectedClip.id, nc.copy(markerStyle = style)) }
                                ) {
                                    Text(
                                        text = style.label,
                                        color = if (sel) palette.onAccentPrimary else palette.textSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        // Marker Color Swatches
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Guide Color", color = palette.textMuted, fontSize = 10.sp, modifier = Modifier.width(68.dp))
                            listOf(0xFFFFFFFFL, 0xFF00E5FFL, 0xFFFFB020L, 0xFF10B981L, 0xFFFF3366L, 0xFFA855F7L).forEach { col ->
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(col))
                                        .border(if (nc.markerColorHex == col) 2.dp else 1.dp, palette.accentPrimary, CircleShape)
                                        .clickable { onUpdateNullConfig(selectedClip.id, nc.copy(markerColorHex = col)) }
                                )
                            }
                        }

                        // Inheritance switches
                        RigSwitchRow("Show Canvas Guide", nc.showGuide) {
                            onUpdateNullConfig(selectedClip.id, nc.copy(showGuide = it))
                        }
                        RigSwitchRow("Show Parent Link Lines", nc.showLinkLines) {
                            onUpdateNullConfig(selectedClip.id, nc.copy(showLinkLines = it))
                        }
                        RigSwitchRow("Children Inherit Position", nc.inheritPosition) {
                            onUpdateNullConfig(selectedClip.id, nc.copy(inheritPosition = it))
                        }
                        RigSwitchRow("Children Inherit Scale", nc.inheritScale) {
                            onUpdateNullConfig(selectedClip.id, nc.copy(inheritScale = it))
                        }
                        RigSwitchRow("Children Inherit Rotation", nc.inheritRotation) {
                            onUpdateNullConfig(selectedClip.id, nc.copy(inheritRotation = it))
                        }

                        RigSliderRow(
                            label = "Influence",
                            value = nc.influence,
                            range = 0f..1.5f,
                            display = "${(nc.influence * 100).toInt()}%",
                            onValueChange = { onUpdateNullConfig(selectedClip.id, nc.copy(influence = it)) }
                        )
                        RigSliderRow(
                            label = "Anchor X",
                            value = nc.anchorOffsetX,
                            range = -200f..200f,
                            display = "${nc.anchorOffsetX.toInt()}px",
                            onValueChange = { onUpdateNullConfig(selectedClip.id, nc.copy(anchorOffsetX = it)) }
                        )
                        RigSliderRow(
                            label = "Anchor Y",
                            value = nc.anchorOffsetY,
                            range = -200f..200f,
                            display = "${nc.anchorOffsetY.toInt()}px",
                            onValueChange = { onUpdateNullConfig(selectedClip.id, nc.copy(anchorOffsetY = it)) }
                        )
                    }
                }
            }
        }

        // Section 3: CAMERA specific options
        if (selectedClip.type == ClipType.CAMERA) {
            val cc = selectedClip.cameraConfig ?: CameraConfig()
            item {
                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("camera_options_card")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Camera Rig Options",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            IconButton(
                                onClick = { onUpdateCameraConfig(selectedClip.id, CameraConfig()) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RestartAlt,
                                    contentDescription = "Reset Camera Options",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        RigSwitchRow("Active Camera", cc.isActive) {
                            onUpdateCameraConfig(selectedClip.id, cc.copy(isActive = it))
                        }

                        Text("Camera Motion Preset", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(CameraMotionPreset.entries, key = { it.name }) { preset ->
                                val sel = preset == cc.motionPreset
                                Surface(
                                    color = if (sel) palette.accentPrimary else palette.cardBg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (sel) palette.accentPrimary else palette.border),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onUpdateCameraConfig(selectedClip.id, cc.copy(motionPreset = preset)) }
                                        .testTag("camera_preset_${preset.name.lowercase()}")
                                ) {
                                    Text(
                                        text = preset.label,
                                        color = if (sel) palette.onAccentPrimary else palette.textSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        RigSliderRow(
                            label = "Zoom",
                            value = cc.zoom,
                            range = 0.4f..3.0f,
                            display = String.format(Locale.US, "%.2fx", cc.zoom),
                            onValueChange = { onUpdateCameraConfig(selectedClip.id, cc.copy(zoom = it)) }
                        )
                        RigSliderRow(
                            label = "Pan X",
                            value = cc.panX,
                            range = -300f..300f,
                            display = "${cc.panX.toInt()}",
                            onValueChange = { onUpdateCameraConfig(selectedClip.id, cc.copy(panX = it)) }
                        )
                        RigSliderRow(
                            label = "Pan Y",
                            value = cc.panY,
                            range = -300f..300f,
                            display = "${cc.panY.toInt()}",
                            onValueChange = { onUpdateCameraConfig(selectedClip.id, cc.copy(panY = it)) }
                        )
                        RigSliderRow(
                            label = "Roll",
                            value = cc.rollDegrees,
                            range = -45f..45f,
                            display = "${cc.rollDegrees.toInt()}°",
                            onValueChange = { onUpdateCameraConfig(selectedClip.id, cc.copy(rollDegrees = it)) }
                        )
                        RigSliderRow(
                            label = "Lens FOV",
                            value = cc.fovDegrees,
                            range = 24f..110f,
                            display = "${cc.fovDegrees.toInt()}°",
                            onValueChange = { onUpdateCameraConfig(selectedClip.id, cc.copy(fovDegrees = it)) }
                        )
                        RigSliderRow(
                            label = "Shake",
                            value = cc.handheldShake,
                            range = 0f..1f,
                            display = "${(cc.handheldShake * 100).toInt()}%",
                            onValueChange = { onUpdateCameraConfig(selectedClip.id, cc.copy(handheldShake = it)) }
                        )
                        RigSliderRow(
                            label = "Vignette",
                            value = cc.vignette,
                            range = 0f..1f,
                            display = "${(cc.vignette * 100).toInt()}%",
                            onValueChange = { onUpdateCameraConfig(selectedClip.id, cc.copy(vignette = it)) }
                        )
                    }
                }
            }
        }

        // Section 4: LIGHT specific customization options
        if (selectedClip.type == ClipType.LIGHT) {
            val lc = selectedClip.lightConfig ?: LightConfig()
            item {
                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("light_options_card")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.WbIncandescent, contentDescription = null, tint = Color(lc.colorHex), modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Light Source Properties",
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            IconButton(
                                onClick = { onUpdateLightConfig(selectedClip.id, LightConfig()) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RestartAlt,
                                    contentDescription = "Reset Light Options",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Text("Light Type", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(LightType.entries, key = { it.name }) { lType ->
                                val sel = lType == lc.type
                                Surface(
                                    color = if (sel) palette.accentPrimary else palette.cardBg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (sel) palette.accentPrimary else palette.border),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onUpdateLightConfig(selectedClip.id, lc.copy(type = lType)) }
                                        .testTag("light_type_${lType.name.lowercase()}")
                                ) {
                                    Text(
                                        text = lType.label,
                                        color = if (sel) palette.onAccentPrimary else palette.textSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        // Light Color Swatches
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Light Color", color = palette.textMuted, fontSize = 10.sp, modifier = Modifier.width(68.dp))
                            listOf(0xFFFFB020L, 0xFFFFFFFFL, 0xFF00E5FFL, 0xFFFF3366L, 0xFFA855F7L, 0xFF10B981L).forEach { col ->
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color(col))
                                        .border(if (lc.colorHex == col) 2.dp else 1.dp, palette.accentPrimary, CircleShape)
                                        .clickable { onUpdateLightConfig(selectedClip.id, lc.copy(colorHex = col)) }
                                        .testTag("light_color_${col.toString(16)}")
                                )
                            }
                        }

                        RigSliderRow(
                            label = "Intensity",
                            value = lc.intensity,
                            range = 0.05f..2.5f,
                            display = "${(lc.intensity * 100).toInt()}%",
                            onValueChange = { onUpdateLightConfig(selectedClip.id, lc.copy(intensity = it)) }
                        )
                        RigSliderRow(
                            label = "Radius",
                            value = lc.radius,
                            range = 40f..500f,
                            display = "${lc.radius.toInt()}px",
                            onValueChange = { onUpdateLightConfig(selectedClip.id, lc.copy(radius = it)) }
                        )
                        RigSliderRow(
                            label = "Angle",
                            value = lc.angleDegrees,
                            range = 0f..360f,
                            display = "${lc.angleDegrees.toInt()}°",
                            onValueChange = { onUpdateLightConfig(selectedClip.id, lc.copy(angleDegrees = it)) }
                        )
                        RigSliderRow(
                            label = "Spread",
                            value = lc.coneSpreadDegrees,
                            range = 15f..120f,
                            display = "${lc.coneSpreadDegrees.toInt()}°",
                            onValueChange = { onUpdateLightConfig(selectedClip.id, lc.copy(coneSpreadDegrees = it)) }
                        )
                        RigSliderRow(
                            label = "Feather",
                            value = lc.feather,
                            range = 0.1f..1f,
                            display = "${(lc.feather * 100).toInt()}%",
                            onValueChange = { onUpdateLightConfig(selectedClip.id, lc.copy(feather = it)) }
                        )

                        RigSwitchRow("Pulsing Light", lc.pulsing) {
                            onUpdateLightConfig(selectedClip.id, lc.copy(pulsing = it))
                        }
                        if (lc.pulsing) {
                            RigSliderRow(
                                label = "Pulse Spd",
                                value = lc.pulseSpeed,
                                range = 0.2f..4.0f,
                                display = String.format(Locale.US, "%.1fx", lc.pulseSpeed),
                                onValueChange = { onUpdateLightConfig(selectedClip.id, lc.copy(pulseSpeed = it)) }
                            )
                        }
                        RigSwitchRow("Additive Glow Blend", lc.blendAdd) {
                            onUpdateLightConfig(selectedClip.id, lc.copy(blendAdd = it))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = studioPalette()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = palette.textSecondary, fontSize = 11.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccentPrimary,
                checkedTrackColor = palette.accentPrimary,
                uncheckedThumbColor = palette.textMuted,
                uncheckedTrackColor = palette.darkBg
            )
        )
    }
}

@Composable
private fun RigSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onValueChange: (Float) -> Unit
) {
    val palette = studioPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            color = palette.textMuted,
            fontSize = 10.sp,
            modifier = Modifier.width(56.dp)
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.accentPrimary,
                activeTrackColor = palette.accentPrimary,
                inactiveTrackColor = palette.border
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = display,
            color = palette.accentPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(42.dp)
        )
    }
}
