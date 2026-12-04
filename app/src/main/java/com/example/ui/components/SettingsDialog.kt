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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.StudioSettingsManager
import com.example.engine.gpu.PreviewRenderScale
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import com.example.model.AspectRatio
import com.example.model.ExportResolution
import com.example.model.FrameRate
import com.example.ui.EditorViewModel
import com.example.ui.theme.ThemeManager
import com.example.ui.theme.studioPalette

@Composable
fun SettingsDialog(
    viewModel: EditorViewModel? = null,
    onOpenThemePicker: () -> Unit,
    onOpenVideoLibrary: (() -> Unit)? = null,
    onAddVideoToLibrary: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    val context = LocalContext.current
    val settings by StudioSettingsManager.settings.collectAsStateWithLifecycle()
    val activeThemeName by ThemeManager.activeThemeName.collectAsStateWithLifecycle()

    var cacheRefreshTick by remember { mutableIntStateOf(0) }
    var cacheFeedback by remember { mutableStateOf<String?>(null) }
    val cacheStats = remember(cacheRefreshTick) {
        StudioSettingsManager.computeCacheStats(context)
    }

    var adminKeyInput by remember { mutableStateOf("") }
    var adminKeyVisible by remember { mutableStateOf(false) }
    var adminStatusFeedback by remember { mutableStateOf<String?>(null) }
    var adminIsSubmitting by remember { mutableStateOf(false) }
    val isAdminUnlocked = viewModel?.videoLibraryAdminUnlocked?.collectAsStateWithLifecycle()?.value ?: false


    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("studio_settings_dialog"),
            color = palette.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Studio Settings",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Theme, project defaults & render pipeline",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Settings",
                            tint = palette.textSecondary
                        )
                    }
                }

                HorizontalDivider(color = palette.divider)

                // 1. Appearance & Custom Themes
                SettingsSectionHeader(title = "APPEARANCE & THEME")
                Surface(
                    color = palette.cardBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onDismiss()
                            onOpenThemePicker()
                        }
                        .testTag("settings_open_themes_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.darkBg)
                                    .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(palette.accentPrimary)
                                )
                            }
                            Column {
                                Text(
                                    text = activeThemeName,
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Tap to switch or build custom themes",
                                    color = palette.textMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = "Customize Theme",
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // 2. New Project Defaults
                SettingsSectionHeader(title = "NEW PROJECT DEFAULTS")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Default Aspect Ratio", color = palette.textSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            AspectRatio.PORTRAIT_9_16,
                            AspectRatio.LANDSCAPE_16_9,
                            AspectRatio.SQUARE_1_1,
                            AspectRatio.CINEMATIC_21_9
                        ).forEach { ratio ->
                            val isSel = settings.defaultAspectRatio == ratio
                            SettingsChoiceChip(
                                label = ratio.ratioText,
                                selected = isSel,
                                onClick = {
                                    StudioSettingsManager.updateSettings(context) {
                                        it.copy(defaultAspectRatio = ratio)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_aspect_${ratio.name.lowercase()}")
                            )
                        }
                    }

                    Text("Default Frame Rate", color = palette.textSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60).forEach { fps ->
                            val isSel = settings.defaultFrameRate == fps
                            SettingsChoiceChip(
                                label = "${fps.fps} fps",
                                selected = isSel,
                                onClick = {
                                    StudioSettingsManager.updateSettings(context) {
                                        it.copy(defaultFrameRate = fps)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_fps_${fps.fps}")
                            )
                        }
                    }

                    Text("Default Export Resolution", color = palette.textSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExportResolution.entries.forEach { res ->
                            val isSel = settings.defaultExportResolution == res
                            SettingsChoiceChip(
                                label = when (res) {
                                    ExportResolution.HD_720P -> "720p"
                                    ExportResolution.FHD_1080P -> "1080p"
                                    ExportResolution.UHD_4K -> "4K"
                                },
                                selected = isSel,
                                onClick = {
                                    StudioSettingsManager.updateSettings(context) {
                                        it.copy(defaultExportResolution = res)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_res_${res.name.lowercase()}")
                            )
                        }
                    }

                    Text("Default New Layer Duration", color = palette.textSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(3000L, 4000L, 5000L, 6000L).forEach { durMs ->
                            val isSel = settings.defaultClipDurationMs == durMs
                            SettingsChoiceChip(
                                label = "${durMs / 1000L}s",
                                selected = isSel,
                                onClick = {
                                    StudioSettingsManager.updateSettings(context) {
                                        it.copy(defaultClipDurationMs = durMs)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_clip_dur_${durMs / 1000L}s")
                            )
                        }
                    }
                }

                HorizontalDivider(color = palette.divider)

                // 3. Editor & Render Pipeline
                SettingsSectionHeader(title = "TIMELINE & RENDER PIPELINE")
                SettingsToggleRow(
                    title = "Hardware GPU Acceleration",
                    subtitle = "Use GLES20 hardware compositor when available",
                    checked = settings.defaultHardwareAcceleration,
                    onCheckedChange = { enabled ->
                        StudioSettingsManager.updateSettings(context) {
                            it.copy(defaultHardwareAcceleration = enabled)
                        }
                        viewModel?.setHardwareAccelerationEnabled(enabled)
                    },
                    testTag = "settings_hw_accel_switch"
                )

                Text("Preview Render Scale", color = palette.textSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PreviewRenderScale.entries.forEach { scale ->
                        val isSel = settings.defaultPreviewScale == scale
                        SettingsChoiceChip(
                            label = scale.label,
                            selected = isSel,
                            onClick = {
                                StudioSettingsManager.updateSettings(context) {
                                    it.copy(defaultPreviewScale = scale)
                                }
                                viewModel?.setPreviewRenderScale(scale)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_scale_${scale.name.lowercase()}")
                        )
                    }
                }

                SettingsToggleRow(
                    title = "Magnetic Timeline Snapping",
                    subtitle = "Snap clip edges to playhead and adjacent clips",
                    checked = settings.defaultMagneticSnap,
                    onCheckedChange = { enabled ->
                        StudioSettingsManager.updateSettings(context) {
                            it.copy(defaultMagneticSnap = enabled)
                        }
                        viewModel?.setMagneticSnapEnabled(enabled)
                    },
                    testTag = "settings_magnetic_snap_switch"
                )

                SettingsToggleRow(
                    title = "Prefer 720p Proxy Playback",
                    subtitle = "Use lightweight proxies for smoother 4K scrubbing",
                    checked = settings.defaultUseProxies,
                    onCheckedChange = { enabled ->
                        StudioSettingsManager.updateSettings(context) {
                            it.copy(defaultUseProxies = enabled)
                        }
                        viewModel?.setUseProxiesEnabled(enabled)
                    },
                    testTag = "settings_use_proxies_switch"
                )

                HorizontalDivider(color = palette.divider)

                // 4. Cache & Storage
                SettingsSectionHeader(title = "CACHE & STORAGE")
                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Proxy & GPU Texture Cache",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = cacheFeedback
                                    ?: "${cacheStats.proxyFileCount} proxy file(s) • ${cacheStats.totalKb} KB used",
                                color = if (cacheFeedback != null) palette.success else palette.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = {
                                val freedKb = StudioSettingsManager.clearCaches(context)
                                cacheRefreshTick += 1
                                cacheFeedback = "Cleared ${freedKb} KB"
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.cardBg,
                                contentColor = palette.textPrimary
                            ),
                            border = BorderStroke(1.dp, palette.border),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_clear_cache_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CleaningServices,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Clear", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // 5. Video Library Admin Access
                if (viewModel != null) {
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsSectionHeader("VIDEO LIBRARY ADMIN")
                            if (isAdminUnlocked) {
                                Surface(
                                    color = palette.success.copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, palette.success.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = "ADMIN ACTIVE",
                                        color = palette.success,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        if (!isAdminUnlocked) {
                            Text(
                                text = "Enter your admin master key to publish new videos to the cloud video library, update metadata, or delete clips.",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )

                            OutlinedTextField(
                                value = adminKeyInput,
                                onValueChange = {
                                    adminKeyInput = it
                                    adminStatusFeedback = null
                                },
                                label = { Text("Admin Master Key", fontSize = 12.sp) },
                                singleLine = true,
                                visualTransformation = if (adminKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (adminKeyInput.isNotBlank() && !adminIsSubmitting) {
                                            adminIsSubmitting = true
                                            viewModel.unlockVideoLibraryAdmin(adminKeyInput.trim()) { res ->
                                                adminIsSubmitting = false
                                                if (res.isSuccess) {
                                                    adminStatusFeedback = "Admin privileges unlocked."
                                                    adminKeyInput = ""
                                                } else {
                                                    adminStatusFeedback = res.exceptionOrNull()?.message ?: "Invalid admin key"
                                                }
                                            }
                                        }
                                    }
                                ),
                                trailingIcon = {
                                    IconButton(
                                        onClick = { adminKeyVisible = !adminKeyVisible },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = if (adminKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (adminKeyVisible) "Hide key" else "Show key",
                                            tint = palette.textMuted
                                        )
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = palette.accentPrimary,
                                    unfocusedBorderColor = palette.border,
                                    focusedTextColor = palette.textPrimary,
                                    unfocusedTextColor = palette.textPrimary,
                                    focusedContainerColor = palette.cardBg,
                                    unfocusedContainerColor = palette.cardBg
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_admin_key_input")
                            )

                            if (adminStatusFeedback != null) {
                                Text(
                                    text = adminStatusFeedback.orEmpty(),
                                    color = if (isAdminUnlocked) palette.success else palette.danger,
                                    fontSize = 11.sp
                                )
                            }

                            Button(
                                onClick = {
                                    if (adminKeyInput.isNotBlank() && !adminIsSubmitting) {
                                        adminIsSubmitting = true
                                        viewModel.unlockVideoLibraryAdmin(adminKeyInput.trim()) { res ->
                                            adminIsSubmitting = false
                                            if (res.isSuccess) {
                                                adminStatusFeedback = "Admin privileges unlocked."
                                                adminKeyInput = ""
                                            } else {
                                                adminStatusFeedback = res.exceptionOrNull()?.message ?: "Invalid admin key"
                                            }
                                        }
                                    }
                                },
                                enabled = adminKeyInput.isNotBlank() && !adminIsSubmitting,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accentPrimary,
                                    contentColor = palette.onAccentPrimary
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_admin_unlock_button")
                            ) {
                                if (adminIsSubmitting) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                        color = palette.onAccentPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Key,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text("Unlock Admin Access", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        } else {
                            Text(
                                text = "Admin permissions are unlocked. You can add new video assets to the shared database, modify titles and categories, or remove clips.",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (onOpenVideoLibrary != null) {
                                    Button(
                                        onClick = onOpenVideoLibrary,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.cardBg,
                                            contentColor = palette.textPrimary
                                        ),
                                        border = BorderStroke(1.dp, palette.border),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("settings_admin_open_library_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.VideoLibrary,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = palette.accentPrimary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open Library", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                if (onAddVideoToLibrary != null) {
                                    Button(
                                        onClick = onAddVideoToLibrary,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.accentPrimary,
                                            contentColor = palette.onAccentPrimary
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("settings_admin_add_video_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CloudUpload,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add Video", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    viewModel.lockVideoLibraryAdmin {
                                        adminStatusFeedback = null
                                    }
                                },
                                border = BorderStroke(1.dp, palette.border),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_admin_lock_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Relock Admin Mode", color = palette.textSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // 6. Reset & Release Footer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            StudioSettingsManager.resetToDefaults(context)
                            val defaults = StudioSettingsManager.settings.value
                            viewModel?.setHardwareAccelerationEnabled(defaults.defaultHardwareAcceleration)
                            viewModel?.setPreviewRenderScale(defaults.defaultPreviewScale)
                            viewModel?.setMagneticSnapEnabled(defaults.defaultMagneticSnap)
                            viewModel?.setUseProxiesEnabled(defaults.defaultUseProxies)
                        },
                        border = BorderStroke(1.dp, palette.border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_reset_defaults_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset Defaults", color = palette.textSecondary, fontSize = 12.sp)
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accentPrimary,
                            contentColor = palette.onAccentPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_done_button")
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Text(
                    text = "NovaCut Studio • This release will be published soon",
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    val palette = studioPalette()
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = palette.accentPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp
    )
}

@Composable
private fun SettingsChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = studioPalette()
    Surface(
        color = if (selected) palette.accentContainer else palette.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) palette.accentPrimary else palette.border
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) palette.onAccentContainer else palette.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val palette = studioPalette()
    Surface(
        color = palette.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                Text(
                    text = subtitle,
                    color = palette.textMuted,
                    fontSize = 10.sp
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onAccentPrimary,
                    checkedTrackColor = palette.accentPrimary,
                    uncheckedThumbColor = palette.textSecondary,
                    uncheckedTrackColor = palette.cardBg,
                    uncheckedBorderColor = palette.border
                ),
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}
