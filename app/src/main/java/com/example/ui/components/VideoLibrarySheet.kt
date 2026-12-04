package com.example.ui.components

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DeviceMediaScanner
import com.example.model.VideoLibraryCategory
import com.example.model.VideoLibraryClip
import com.example.ui.EditorViewModel
import com.example.ui.theme.studioPalette
import java.util.Locale

private enum class AdminVideoSourceTab {
    FILE,
    URL
}

@Composable
fun VideoLibrarySheet(
    viewModel: EditorViewModel,
    onDismiss: () -> Unit,
    onSignInRequested: (() -> Unit)? = null,
    onImportClipToProject: ((VideoLibraryClip, Uri) -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = studioPalette()

    val clips by viewModel.videoLibraryClips.collectAsStateWithLifecycle()
    val isLoading by viewModel.videoLibraryLoading.collectAsStateWithLifecycle()
    val libraryError by viewModel.videoLibraryError.collectAsStateWithLifecycle()
    val isAdminUnlocked by viewModel.videoLibraryAdminUnlocked.collectAsStateWithLifecycle()
    val downloadingProgress by viewModel.downloadingClipProgress.collectAsStateWithLifecycle()
    val downloadedUris by viewModel.downloadedClipUris.collectAsStateWithLifecycle()
    val isBusy by viewModel.isVideoLibraryBusy.collectAsStateWithLifecycle()
    val isCloudAvailable = viewModel.isCloudVideoLibraryAvailable

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(VideoLibraryCategory.ALL.label) }
    var showAddOrEditDialog by remember { mutableStateOf(false) }
    var clipBeingEdited by remember { mutableStateOf<VideoLibraryClip?>(null) }
    var clipPendingDelete by remember { mutableStateOf<VideoLibraryClip?>(null) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshDownloadedVideoClips(context)
    }

    val availableCategories = remember(clips) {
        val base = VideoLibraryCategory.entries.map { it.label }.toMutableList()
        clips.map { it.category.trim() }
            .filter { it.isNotBlank() && it !in base }
            .distinct()
            .forEach { base.add(it) }
        base
    }

    val filteredClips = remember(clips, searchQuery, selectedCategory) {
        clips.filter { clip ->
            val matchesCategory = selectedCategory == VideoLibraryCategory.ALL.label ||
                clip.category.equals(selectedCategory, ignoreCase = true)
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                clip.title.contains(q, ignoreCase = true) ||
                clip.description.contains(q, ignoreCase = true) ||
                clip.category.contains(q, ignoreCase = true)
            matchesCategory && matchesQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .heightIn(min = 380.dp, max = 760.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .testTag("video_library_dialog"),
                color = palette.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VideoLibrary,
                                contentDescription = null,
                                tint = palette.accentPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Video Library",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = palette.surfaceVariant,
                                        border = BorderStroke(1.dp, palette.border)
                                    ) {
                                        Text(
                                            text = "${clips.size}",
                                            color = palette.accentPrimary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (isAdminUnlocked) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = palette.accentContainer,
                                            border = BorderStroke(1.dp, palette.accentPrimary)
                                        ) {
                                            Text(
                                                text = "ADMIN",
                                                color = palette.onAccentContainer,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Shared app clips ready to download into your studio",
                                    color = palette.textMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isAdminUnlocked) {
                                Button(
                                    onClick = {
                                        clipBeingEdited = null
                                        showAddOrEditDialog = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accentPrimary,
                                        contentColor = palette.onAccentPrimary
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .testTag("video_library_add_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add Video", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("video_library_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close Video Library",
                                    tint = palette.textSecondary
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = palette.divider)

                    // Guest sign-in banner if not signed in
                    if (!isCloudAvailable && viewModel.currentUserId == null) {
                        Surface(
                            color = palette.accentContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("video_library_signin_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Sign in with Google to browse and download clips from the shared Video Database.",
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                )
                                if (onSignInRequested != null) {
                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onSignInRequested()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.accentPrimary,
                                            contentColor = palette.onAccentPrimary
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("video_library_signin_button")
                                    ) {
                                        Text("Sign In", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (libraryError != null) {
                        Surface(
                            color = palette.danger.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .testTag("video_library_error_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = libraryError ?: "Unable to sync Video Library",
                                    color = palette.danger,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.retryVideoLibrarySync() }) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Retry",
                                        tint = palette.danger,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Retry", color = palette.danger, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    if (actionFeedback != null) {
                        Text(
                            text = actionFeedback!!,
                            color = palette.accentPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }

                    // Search & Category Filters
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    "Search video clips, descriptions, categories...",
                                    color = palette.textMuted,
                                    fontSize = 12.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search Video Library",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear search",
                                            tint = palette.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.accentPrimary,
                                unfocusedBorderColor = palette.border,
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                focusedContainerColor = palette.cardBg,
                                unfocusedContainerColor = palette.cardBg
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("video_library_search_input")
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableCategories.forEach { cat ->
                                val selected = selectedCategory.equals(cat, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedCategory = cat },
                                    label = {
                                        Text(
                                            text = cat,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = palette.accentContainer,
                                        selectedLabelColor = palette.onAccentContainer,
                                        containerColor = palette.cardBg,
                                        labelColor = palette.textSecondary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = palette.border,
                                        selectedBorderColor = palette.accentPrimary
                                    ),
                                    modifier = Modifier.testTag("video_library_cat_${cat.lowercase(Locale.US)}")
                                )
                            }
                        }
                    }

                    // Body List or Empty State
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when {
                            isLoading && clips.isEmpty() -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(color = palette.accentPrimary)
                                        Text(
                                            text = "Loading Video Library...",
                                            color = palette.textSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }

                            filteredClips.isEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp)
                                        .testTag("video_library_empty_state"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = palette.cardBg,
                                            border = BorderStroke(1.dp, palette.border),
                                            modifier = Modifier.size(64.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Movie,
                                                    contentDescription = null,
                                                    tint = palette.accentPrimary,
                                                    modifier = Modifier.size(30.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (clips.isEmpty()) {
                                                "Video Library is Empty"
                                            } else {
                                                "No Matching Clips"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = palette.textPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (clips.isEmpty()) {
                                                if (isAdminUnlocked) {
                                                    "Admin mode is unlocked. Add a clip to share it with all users."
                                                } else {
                                                    "No shared clips have been added yet. Admins can unlock Settings to upload videos."
                                                }
                                            } else {
                                                "Try clearing your search or selecting the All category."
                                            },
                                            color = palette.textMuted,
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center
                                        )
                                        if (clips.isEmpty() && isAdminUnlocked) {
                                            Button(
                                                onClick = {
                                                    clipBeingEdited = null
                                                    showAddOrEditDialog = true
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.accentPrimary,
                                                    contentColor = palette.onAccentPrimary
                                                ),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("video_library_empty_add_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Add First Video", fontWeight = FontWeight.Bold)
                                            }
                                        } else if (clips.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = {
                                                    searchQuery = ""
                                                    selectedCategory = VideoLibraryCategory.ALL.label
                                                },
                                                border = BorderStroke(1.dp, palette.border)
                                            ) {
                                                Text("Reset Filters", color = palette.textPrimary)
                                            }
                                        }
                                    }
                                }
                            }

                            else -> {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("video_library_list"),
                                    contentPadding = PaddingValues(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(filteredClips, key = { it.id }) { clip ->
                                        val progress = downloadingProgress[clip.id]
                                        val downloadedUri = downloadedUris[clip.id]
                                        VideoLibraryClipCard(
                                            clip = clip,
                                            isAdminUnlocked = isAdminUnlocked,
                                            isBusy = isBusy,
                                            downloadProgress = progress,
                                            downloadedUriString = downloadedUri,
                                            canDownload = isCloudAvailable,
                                            onDownload = {
                                                actionFeedback = null
                                                viewModel.downloadVideoLibraryClip(context, clip) { res ->
                                                    res.onFailure { err ->
                                                        actionFeedback = err.localizedMessage
                                                            ?: "Download failed"
                                                    }
                                                }
                                            },
                                            onImportToProject = if (downloadedUri != null && onImportClipToProject != null) {
                                                {
                                                    onImportClipToProject(clip, Uri.parse(downloadedUri))
                                                }
                                            } else null,
                                            onEdit = {
                                                clipBeingEdited = clip
                                                showAddOrEditDialog = true
                                            },
                                            onDelete = {
                                                clipPendingDelete = clip
                                            }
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

    if (showAddOrEditDialog) {
        AddOrEditVideoLibraryClipDialog(
            viewModel = viewModel,
            editingClip = clipBeingEdited,
            onDismiss = {
                showAddOrEditDialog = false
                clipBeingEdited = null
            }
        )
    }

    clipPendingDelete?.let { clip ->
        AlertDialog(
            onDismissRequest = { clipPendingDelete = null },
            containerColor = palette.darkBg,
            title = {
                Text(
                    text = "Delete Clip?",
                    color = palette.danger,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Remove \"${clip.title}\" from the shared Video Database? Other users will no longer see or download it.",
                    color = palette.textPrimary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteVideoLibraryClip(clip, context) { res ->
                            res.onFailure { err ->
                                actionFeedback = err.localizedMessage ?: "Failed to delete clip"
                            }
                        }
                        clipPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.danger,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("video_library_confirm_delete_${clip.id}")
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { clipPendingDelete = null }) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }
}

@Composable
private fun VideoLibraryClipCard(
    clip: VideoLibraryClip,
    isAdminUnlocked: Boolean,
    isBusy: Boolean,
    downloadProgress: Float?,
    downloadedUriString: String?,
    canDownload: Boolean,
    onDownload: () -> Unit,
    onImportToProject: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = studioPalette()
    val sizeText = remember(clip.fileSizeBytes) {
        if (clip.fileSizeBytes > 0L) {
            val mb = clip.fileSizeBytes.toDouble() / (1024.0 * 1024.0)
            if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb)
            else String.format(Locale.US, "%d KB", (clip.fileSizeBytes / 1024L).coerceAtLeast(1L))
        } else null
    }
    val durationText = remember(clip.durationMs) {
        if (clip.durationMs > 0L) DeviceMediaScanner.formatShortDuration(clip.durationMs) else null
    }

    Surface(
        color = palette.cardBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("video_library_card_${clip.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = clip.title,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = palette.accentContainer,
                            border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = clip.category,
                                color = palette.onAccentContainer,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }

                        if (durationText != null) {
                            Text(
                                text = durationText,
                                color = palette.textMuted,
                                fontSize = 10.sp
                            )
                        }

                        if (sizeText != null) {
                            Text(
                                text = "• $sizeText",
                                color = palette.textMuted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                if (isAdminUnlocked) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onEdit,
                            enabled = !isBusy,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_library_edit_${clip.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit ${clip.title}",
                                tint = palette.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            enabled = !isBusy,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_library_delete_${clip.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete ${clip.title}",
                                tint = palette.danger,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (clip.description.isNotBlank()) {
                Text(
                    text = clip.description,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (downloadProgress != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { downloadProgress.coerceIn(0f, 1f) },
                        color = palette.accentPrimary,
                        trackColor = palette.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Downloading ${(downloadProgress * 100).toInt()}%...",
                        color = palette.accentPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (downloadedUriString != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.success.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.success.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = palette.success,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Downloaded",
                                    color = palette.success,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (onImportToProject != null) {
                            Button(
                                onClick = onImportToProject,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accentPrimary,
                                    contentColor = palette.onAccentPrimary
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("video_library_use_${clip.id}")
                            ) {
                                Text("Use in Timeline", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Button(
                            onClick = onDownload,
                            enabled = canDownload,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accentPrimary,
                                contentColor = palette.onAccentPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("video_library_download_${clip.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudDownload,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (canDownload) "Download Clip" else "Sign In to Download",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddOrEditVideoLibraryClipDialog(
    viewModel: EditorViewModel,
    editingClip: VideoLibraryClip? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = studioPalette()
    val isEdit = editingClip != null

    var title by remember(editingClip) { mutableStateOf(editingClip?.title.orEmpty()) }
    var description by remember(editingClip) { mutableStateOf(editingClip?.description.orEmpty()) }
    var category by remember(editingClip) {
        mutableStateOf(editingClip?.category ?: VideoLibraryCategory.CINEMATIC.label)
    }
    var sourceTab by remember { mutableStateOf(AdminVideoSourceTab.FILE) }
    var videoUrl by remember { mutableStateOf(editingClip?.videoUrl.orEmpty()) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedFileLabel by remember { mutableStateOf<String?>(null) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            pickedUri = uri
            val fileName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c ->
                        if (c.moveToFirst()) {
                            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) c.getString(idx) else null
                        } else null
                    }
            }.getOrNull()
            pickedFileLabel = fileName ?: uri.lastPathSegment ?: "Selected video"
            if (title.isBlank() && fileName != null) {
                title = fileName.substringBeforeLast('.').take(120)
            }
            errorMessage = null
        }
    }

    Dialog(onDismissRequest = { if (!isSubmitting) onDismiss() }) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("add_edit_video_library_dialog"),
            color = palette.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (isEdit) "Edit Library Clip" else "Add Video to Database",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = { if (!isSubmitting) onDismiss() },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = palette.textSecondary
                        )
                    }
                }

                if (!isEdit) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = sourceTab == AdminVideoSourceTab.FILE,
                            onClick = { sourceTab = AdminVideoSourceTab.FILE; errorMessage = null },
                            label = { Text("Device Video", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.accentContainer,
                                selectedLabelColor = palette.onAccentContainer,
                                containerColor = palette.cardBg,
                                labelColor = palette.textSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_source_file_tab")
                        )
                        FilterChip(
                            selected = sourceTab == AdminVideoSourceTab.URL,
                            onClick = { sourceTab = AdminVideoSourceTab.URL; errorMessage = null },
                            label = { Text("Direct URL", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.accentContainer,
                                selectedLabelColor = palette.onAccentContainer,
                                containerColor = palette.cardBg,
                                labelColor = palette.textSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_source_url_tab")
                        )
                    }

                    if (sourceTab == AdminVideoSourceTab.FILE) {
                        OutlinedButton(
                            onClick = {
                                videoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            enabled = !isSubmitting,
                            border = BorderStroke(
                                1.dp,
                                if (pickedUri != null) palette.accentPrimary else palette.border
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("admin_pick_video_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Movie,
                                contentDescription = null,
                                tint = palette.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = pickedFileLabel ?: "Choose Video from Device (max 4.5 MB)",
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = videoUrl,
                            onValueChange = { videoUrl = it; errorMessage = null },
                            label = { Text("Video URL (https://...)") },
                            placeholder = { Text("https://example.com/clip.mp4") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = palette.accentPrimary
                                )
                            },
                            singleLine = true,
                            enabled = !isSubmitting,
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
                                .testTag("admin_video_url_input")
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120); errorMessage = null },
                    label = { Text("Clip Name") },
                    placeholder = { Text("Enter clip name") },
                    singleLine = true,
                    enabled = !isSubmitting,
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
                        .testTag("video_library_clip_name_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(500); errorMessage = null },
                    label = { Text("Description") },
                    placeholder = { Text("Describe the clip, style, or usage...") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isSubmitting,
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
                        .testTag("video_library_clip_desc_input")
                )

                Text(
                    text = "Category",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VideoLibraryCategory.editableCategories.forEach { cat ->
                        val isSel = category.equals(cat.label, ignoreCase = true)
                        FilterChip(
                            selected = isSel,
                            onClick = { if (!isSubmitting) category = cat.label },
                            label = { Text(cat.label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.accentContainer,
                                selectedLabelColor = palette.onAccentContainer,
                                containerColor = palette.cardBg,
                                labelColor = palette.textSecondary
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it.take(40); errorMessage = null },
                    label = { Text("Category Label") },
                    singleLine = true,
                    enabled = !isSubmitting,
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
                        .testTag("video_library_clip_category_input")
                )

                if (isSubmitting && !isEdit && sourceTab == AdminVideoSourceTab.FILE) {
                    LinearProgressIndicator(
                        progress = { uploadProgress.coerceIn(0.05f, 1f) },
                        color = palette.accentPrimary,
                        trackColor = palette.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = palette.danger,
                        fontSize = 12.sp,
                        modifier = Modifier.testTag("video_library_dialog_error")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting,
                        border = BorderStroke(1.dp, palette.border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Cancel", color = palette.textSecondary)
                    }

                    Button(
                        onClick = {
                            val cleanTitle = title.trim()
                            val cleanCategory = VideoLibraryCategory.normalize(category)
                            if (cleanTitle.isEmpty()) {
                                errorMessage = "Clip name is required."
                                return@Button
                            }
                            isSubmitting = true
                            errorMessage = null

                            if (isEdit) {
                                viewModel.updateVideoLibraryClipMetadata(
                                    clipId = editingClip!!.id,
                                    title = cleanTitle,
                                    description = description,
                                    category = cleanCategory
                                ) { res ->
                                    isSubmitting = false
                                    res.onSuccess { onDismiss() }
                                        .onFailure { err ->
                                            errorMessage = err.localizedMessage ?: "Failed to update clip"
                                        }
                                }
                            } else if (sourceTab == AdminVideoSourceTab.FILE) {
                                val targetUri = pickedUri
                                if (targetUri == null) {
                                    isSubmitting = false
                                    errorMessage = "Choose a video file first or switch to Direct URL."
                                    return@Button
                                }
                                viewModel.addVideoLibraryUriClip(
                                    context = context,
                                    uri = targetUri,
                                    title = cleanTitle,
                                    description = description,
                                    category = cleanCategory,
                                    onProgress = { prog -> uploadProgress = prog }
                                ) { res ->
                                    isSubmitting = false
                                    res.onSuccess { onDismiss() }
                                        .onFailure { err ->
                                            errorMessage = err.localizedMessage ?: "Failed to upload video"
                                        }
                                }
                            } else {
                                viewModel.addVideoLibraryUrlClip(
                                    title = cleanTitle,
                                    description = description,
                                    category = cleanCategory,
                                    videoUrl = videoUrl
                                ) { res ->
                                    isSubmitting = false
                                    res.onSuccess { onDismiss() }
                                        .onFailure { err ->
                                            errorMessage = err.localizedMessage ?: "Failed to add video URL"
                                        }
                                }
                            }
                        },
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accentPrimary,
                            contentColor = palette.onAccentPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("video_library_save_clip_button")
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                color = palette.onAccentPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Text(
                                text = if (isEdit) "Save Changes" else "Publish Video",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
