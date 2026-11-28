package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.ClipItem
import com.example.ui.theme.studioPalette

private enum class AiStudioTab(val title: String) {
    CUTOUT_BG("Cutout & BG"),
    COLORIST("AI Colorist"),
    CAPTIONS("Viral Captions")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiStudioModal(
    selectedClip: ClipItem?,
    isProcessing: Boolean,
    statusMessage: String?,
    successFeedback: String?,
    onApplyCutout: (clipId: String?, subject: String, cutoutMode: String, featherPx: Float, expansion: Float) -> Unit,
    onApplyColorGrade: (clipId: String?, moodPrompt: String) -> Unit,
    onApplyCaptions: (sceneDescription: String, styleTheme: String) -> Unit,
    onClearFeedback: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: Int = AiStudioTab.CUTOUT_BG.ordinal
) {
    val palette = studioPalette()
    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, AiStudioTab.values().lastIndex)) }
    LaunchedEffect(initialTab) {
        selectedTab = initialTab.coerceIn(0, AiStudioTab.values().lastIndex)
    }

    var selectedSubject by remember { mutableStateOf("Person / Dancer") }
    var customSubject by remember { mutableStateOf("") }
    var selectedCutoutMode by remember { mutableStateOf("Transparent Cutout (Remove BG)") }
    var featherPx by remember { mutableFloatStateOf(12f) }
    var expansionPx by remember { mutableFloatStateOf(2f) }

    var selectedMoodPreset by remember { mutableStateOf("Blade Runner Teal & Amber") }
    var customMoodPrompt by remember { mutableStateOf("") }

    var captionSceneDesc by remember { mutableStateOf("Action-packed urban street visual flow") }
    var captionStyleTheme by remember { mutableStateOf("Studio Cyan Contrast") }

    val subjectPresets = listOf(
        "Person / Dancer",
        "Action Skater",
        "Sports Car",
        "Product Close-Up",
        "Custom Subject"
    )

    val cutoutModes = listOf(
        "Transparent Cutout (Remove BG)",
        "Edge Rim Halo",
        "Green Screen Chroma",
        "Invert Spotlight"
    )

    val colorPresets = listOf(
        "Blade Runner Teal & Amber",
        "Wes Anderson Pastel",
        "Golden Hour Sunset",
        "Euphoria Violet",
        "Oppenheimer B&W",
        "90s Retro VHS"
    )

    val captionStyles = listOf(
        "Studio Cyan Contrast",
        "Impact Yellow",
        "Clean Minimalist",
        "Kinetic Glitch"
    )

    Dialog(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(20.dp))
                .border(
                    BorderStroke(
                        1.5.dp,
                        Brush.linearGradient(
                            listOf(
                                palette.accentPrimary.copy(alpha = 0.8f),
                                palette.accentSecondary.copy(alpha = 0.8f)
                            )
                        )
                    ),
                    RoundedCornerShape(20.dp)
                )
                .testTag("ai_studio_modal"),
            color = palette.darkBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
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
                        Surface(
                            shape = CircleShape,
                            color = palette.accentSecondary.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, palette.accentSecondary)
                        ) {
                            Box(modifier = Modifier.padding(6.dp)) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = palette.accentPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "AI Magic Studio",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = palette.accentPrimary.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = "Gemini 3.8 Flash",
                                        color = palette.accentPrimary,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Gemini AI video synthesis & smart segmentation",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        enabled = !isProcessing,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceVariant,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Target Clip: ",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted,
                            fontSize = 11.sp
                        )
                        Text(
                            text = selectedClip?.title ?: "Master Timeline / Whole Project",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = palette.surface,
                    contentColor = palette.accentPrimary,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = palette.accentPrimary,
                            height = 2.dp
                        )
                    },
                    divider = {}
                ) {
                    AiStudioTab.values().forEachIndexed { index, tab ->
                        val isSelected = selectedTab == index
                        Tab(
                            selected = isSelected,
                            onClick = { selectedTab = index },
                            modifier = Modifier.testTag("ai_tab_${tab.name.lowercase()}"),
                            text = {
                                Text(
                                    text = tab.title,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) palette.accentPrimary else palette.textSecondary
                                )
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    when (selectedTab) {
                        AiStudioTab.CUTOUT_BG.ordinal -> {
                            Text(
                                text = "Isolate subject silhouette, strip backgrounds, and generate precise feathered masks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "TARGET SUBJECT",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                subjectPresets.forEach { sub ->
                                    val isSel = selectedSubject == sub
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) palette.accentPrimary.copy(alpha = 0.22f) else palette.surface,
                                        border = BorderStroke(1.dp, if (isSel) palette.accentPrimary else palette.border),
                                        modifier = Modifier.clickable { selectedSubject = sub }
                                    ) {
                                        Text(
                                            text = sub,
                                            color = if (isSel) palette.accentPrimary else palette.textPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            if (selectedSubject == "Custom Subject") {
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedTextField(
                                    value = customSubject,
                                    onValueChange = { customSubject = it },
                                    placeholder = { Text("e.g. Electric guitar player in red jacket", fontSize = 12.sp) },
                                    modifier = Modifier.fillMaxWidth().testTag("ai_custom_subject_input"),
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = palette.accentPrimary,
                                        unfocusedBorderColor = palette.border,
                                        focusedTextColor = palette.textPrimary,
                                        unfocusedTextColor = palette.textPrimary
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = "CUTOUT RENDERING MODE",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                cutoutModes.forEach { mode ->
                                    val isSel = selectedCutoutMode == mode
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) palette.accentSecondary.copy(alpha = 0.22f) else palette.surface,
                                        border = BorderStroke(1.dp, if (isSel) palette.accentSecondary else palette.border),
                                        modifier = Modifier.clickable { selectedCutoutMode = mode }
                                    ) {
                                        Text(
                                            text = mode,
                                            color = if (isSel) palette.accentSecondary else palette.textPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "EDGE FEATHERING (SOFTNESS)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary,
                                    fontSize = 10.sp
                                )
                                Text(
                                    text = "${featherPx.toInt()} px",
                                    color = palette.accentPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = featherPx,
                                onValueChange = { featherPx = it },
                                valueRange = 0f..30f,
                                colors = SliderDefaults.colors(
                                    thumbColor = palette.accentPrimary,
                                    activeTrackColor = palette.accentPrimary,
                                    inactiveTrackColor = palette.border
                                ),
                                modifier = Modifier.fillMaxWidth().height(28.dp)
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SILHOUETTE EXPANSION",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary,
                                    fontSize = 10.sp
                                )
                                Text(
                                    text = "${expansionPx.toInt()} px",
                                    color = palette.accentSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = expansionPx,
                                onValueChange = { expansionPx = it },
                                valueRange = -10f..20f,
                                colors = SliderDefaults.colors(
                                    thumbColor = palette.accentSecondary,
                                    activeTrackColor = palette.accentSecondary,
                                    inactiveTrackColor = palette.border
                                ),
                                modifier = Modifier.fillMaxWidth().height(28.dp)
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            Button(
                                onClick = {
                                    val subject = if (selectedSubject == "Custom Subject" && customSubject.isNotBlank()) {
                                        customSubject
                                    } else {
                                        selectedSubject
                                    }
                                    onApplyCutout(
                                        selectedClip?.id,
                                        subject,
                                        selectedCutoutMode,
                                        featherPx,
                                        expansionPx
                                    )
                                },
                                enabled = !isProcessing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("run_ai_cutout_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accentPrimary,
                                    contentColor = palette.onAccentPrimary
                                ),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Isolate Subject & Remove BG", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }

                        AiStudioTab.COLORIST.ordinal -> {
                            Text(
                                text = "Calibrate cinematic 3-Way color wheels, contrast curves, and LUTs matched by Gemini AI.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "CINEMATIC AESTHETIC MOODS",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                colorPresets.forEach { preset ->
                                    val isSel = selectedMoodPreset == preset
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) palette.accentPrimary.copy(alpha = 0.22f) else palette.surface,
                                        border = BorderStroke(1.dp, if (isSel) palette.accentPrimary else palette.border),
                                        modifier = Modifier.clickable { selectedMoodPreset = preset }
                                    ) {
                                        Text(
                                            text = preset,
                                            color = if (isSel) palette.accentPrimary else palette.textPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = "CUSTOM COLOR GRADE PROMPT",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedTextField(
                                value = customMoodPrompt,
                                onValueChange = { customMoodPrompt = it },
                                placeholder = {
                                    Text(
                                        "e.g. Golden hour sunset with soft teal shadows, warm skin tones, and subtle vignette",
                                        fontSize = 12.sp
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().testTag("ai_custom_color_prompt_input"),
                                minLines = 2,
                                maxLines = 3,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = palette.accentPrimary,
                                    unfocusedBorderColor = palette.border,
                                    focusedTextColor = palette.textPrimary,
                                    unfocusedTextColor = palette.textPrimary
                                )
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            Button(
                                onClick = {
                                    val mood = if (customMoodPrompt.isNotBlank()) customMoodPrompt else selectedMoodPreset
                                    onApplyColorGrade(selectedClip?.id, mood)
                                },
                                enabled = !isProcessing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("run_ai_color_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accentPrimary,
                                    contentColor = palette.onAccentPrimary
                                ),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.ColorLens, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Generate AI Color Grade", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }

                        AiStudioTab.CAPTIONS.ordinal -> {
                            Text(
                                text = "Generate auto-timed kinetic captions with punchy visual emphasis.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "SCENE TOPIC / CONTEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedTextField(
                                value = captionSceneDesc,
                                onValueChange = { captionSceneDesc = it },
                                placeholder = {
                                    Text("e.g. Extreme downhill longboard slide through city streets", fontSize = 12.sp)
                                },
                                modifier = Modifier.fillMaxWidth().testTag("ai_caption_topic_input"),
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = palette.accentPrimary,
                                    unfocusedBorderColor = palette.border,
                                    focusedTextColor = palette.textPrimary,
                                    unfocusedTextColor = palette.textPrimary
                                )
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = "TYPOGRAPHY STYLING",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                captionStyles.forEach { style ->
                                    val isSel = captionStyleTheme == style
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) palette.accentTertiary.copy(alpha = 0.22f) else palette.surface,
                                        border = BorderStroke(1.dp, if (isSel) palette.accentTertiary else palette.border),
                                        modifier = Modifier.clickable { captionStyleTheme = style }
                                    ) {
                                        Text(
                                            text = style,
                                            color = if (isSel) palette.accentTertiary else palette.textPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Button(
                                onClick = {
                                    onApplyCaptions(captionSceneDesc, captionStyleTheme)
                                },
                                enabled = !isProcessing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("run_ai_captions_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accentPrimary,
                                    contentColor = palette.onAccentPrimary
                                ),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.FormatQuote, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Synthesize Kinetic Captions", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }

                if (isProcessing) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                        border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = palette.accentPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = statusMessage ?: "Synthesizing with Gemini 3.8 Flash...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(4.dp),
                                color = palette.accentPrimary,
                                trackColor = palette.border
                            )
                        }
                    }
                }

                // Error Feedback Banner when not processing
                AnimatedVisibility(
                    visible = !isProcessing && statusMessage != null && successFeedback == null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    if (statusMessage != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.danger.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.danger),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = palette.danger,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = statusMessage,
                                        color = palette.textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(
                                    text = "DISMISS",
                                    color = palette.danger,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { onClearFeedback() }
                                        .padding(4.dp)
                                )
                            }
                        }
                    }
                }

                // Success Feedback Banner
                AnimatedVisibility(
                    visible = successFeedback != null && !isProcessing,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    if (successFeedback != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.success.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, palette.success),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = palette.success,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = successFeedback,
                                        color = palette.textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = "DISMISS",
                                    color = palette.success,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { onClearFeedback() }
                                        .padding(4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
