package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.StudioSettingsManager
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectMappers
import com.example.model.AspectRatio
import com.example.model.ExportResolution
import com.example.model.FrameRate
import com.example.ui.CloudSyncState
import com.example.ui.EditorViewModel
import com.example.ui.ProjectSortMode
import androidx.compose.material.icons.filled.VideoLibrary
import com.example.ui.components.ExportRenderDialog
import com.example.ui.components.SettingsDialog
import com.example.ui.components.ThemePickerDialog
import com.example.ui.components.VideoLibrarySheet
import com.example.ui.theme.ThemeManager
import com.example.ui.theme.studioPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandingScreen(
    viewModel: EditorViewModel,
    onOpenProject: (String) -> Unit,
    modifier: Modifier = Modifier,
    userDisplayName: String? = null,
    userEmail: String? = null,
    onSignOutClicked: (() -> Unit)? = null,
    onSignInClicked: (() -> Unit)? = null
) {
    val projects by viewModel.filteredProjects.collectAsStateWithLifecycle()
    val allProjectsCount by viewModel.savedProjects.collectAsStateWithLifecycle()
    val searchQuery by viewModel.projectSearchQuery.collectAsStateWithLifecycle()
    val sortMode by viewModel.projectSortMode.collectAsStateWithLifecycle()
    val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()
    val currentProject by viewModel.currentProject.collectAsStateWithLifecycle()
    val currentTheme by ThemeManager.currentTheme.collectAsStateWithLifecycle()
    val activeThemeName by ThemeManager.activeThemeName.collectAsStateWithLifecycle()
    val palette = studioPalette()

    // Dialog States
    var projectToRename by remember { mutableStateOf<ProjectEntity?>(null) }
    var renameInputText by remember { mutableStateOf("") }
    var projectToDelete by remember { mutableStateOf<ProjectEntity?>(null) }
    var projectIdToExport by remember { mutableStateOf<String?>(null) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showThemePickerDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showVideoLibraryDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.darkBg,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewProjectDialog = true },
                containerColor = palette.accentPrimary,
                contentColor = palette.onAccentPrimary,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New Project", fontWeight = FontWeight.Bold) },
                modifier = Modifier.testTag("new_project_fab")
            )
        }
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 320.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 80.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("landing_projects_grid")
        ) {
            // 1. Studio Header & Branding
            item(span = { GridItemSpan(maxLineSpan) }) {
                LandingHeader(
                    totalProjects = allProjectsCount.size,
                    userDisplayName = userDisplayName,
                    userEmail = userEmail,
                    themeName = activeThemeName,
                    onSignOutClicked = onSignOutClicked,
                    onSignInClicked = onSignInClicked,
                    onThemePickerClicked = { showThemePickerDialog = true },
                    onSettingsClicked = { showSettingsDialog = true },
                    onVideoLibraryClicked = { showVideoLibraryDialog = true },
                    onNewProjectClicked = { showNewProjectDialog = true }
                )
            }

            // 2. Search & Filter Bar
            item(span = { GridItemSpan(maxLineSpan) }) {
                LandingSearchAndSortBar(
                    searchQuery = searchQuery,
                    onSearchQueryChanged = { viewModel.setProjectSearchQuery(it) },
                    sortMode = sortMode,
                    onSortModeChanged = { viewModel.setProjectSortMode(it) }
                )
            }

            // 3. Section Title
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Saved Projects",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = CircleShape,
                            color = palette.surfaceVariant,
                            border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
                        ) {
                            Text(
                                text = "${projects.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    val (syncLabel, syncTint, syncIcon) = when (cloudSyncState) {
                        is CloudSyncState.Synced -> Triple("Cloud Firestore + Room", palette.success, Icons.Default.CloudDone)
                        is CloudSyncState.Syncing -> Triple("Syncing Cloud...", palette.accentPrimary, Icons.Default.CloudSync)
                        is CloudSyncState.Error -> Triple("Cloud Sync Error", palette.danger, Icons.Default.CloudOff)
                        CloudSyncState.LocalOnly -> Triple("Room Local Database", palette.textMuted, Icons.Default.Storage)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = syncIcon,
                            contentDescription = syncLabel,
                            tint = syncTint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = syncLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = syncTint
                        )
                    }
                }
            }

            if (cloudSyncState is CloudSyncState.Error) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val errMsg = (cloudSyncState as CloudSyncState.Error).message
                    Surface(
                        color = palette.danger.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.danger.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cloud_sync_error_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = errMsg,
                                color = palette.danger,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { viewModel.retryCloudSync() },
                                border = androidx.compose.foundation.BorderStroke(1.dp, palette.danger),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("retry_cloud_sync_button")
                            ) {
                                Text("Retry Sync", color = palette.danger, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 5. Empty State (if no projects found)
            if (projects.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyProjectsState(
                        isSearching = searchQuery.isNotBlank(),
                        onClearSearch = { viewModel.setProjectSearchQuery("") },
                        onCreateProject = { showNewProjectDialog = true }
                    )
                }
            } else {
                // 6. Saved Project Cards
                items(projects, key = { it.id }) { project ->
                    VideoProjectCard(
                        project = project,
                        onClick = {
                            viewModel.selectProject(project.id)
                            onOpenProject(project.id)
                        },
                        onRenameRequested = {
                            projectToRename = project
                            renameInputText = project.title
                        },
                        onDuplicateRequested = {
                            viewModel.duplicateProject(project.id)
                        },
                        onExportRequested = {
                            viewModel.selectProject(project.id)
                            projectIdToExport = project.id
                        },
                        onDeleteRequested = {
                            projectToDelete = project
                        }
                    )
                }
            }
        }
    }

    // --- RENAME DIALOG ---
    projectToRename?.let { project ->
        AlertDialog(
            onDismissRequest = { projectToRename = null },
            modifier = Modifier.testTag("rename_project_dialog"),
            containerColor = palette.darkBg,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = palette.accentPrimary
                    )
                    Text(
                        text = "Rename Project",
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Enter a new name for your video project:",
                        color = palette.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    OutlinedTextField(
                        value = renameInputText,
                        onValueChange = { renameInputText = it },
                        singleLine = true,
                        placeholder = { Text("Project Title", color = palette.textMuted) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accentPrimary,
                            unfocusedBorderColor = palette.border,
                            focusedTextColor = palette.textPrimary,
                            unfocusedTextColor = palette.textPrimary,
                            focusedContainerColor = palette.surface,
                            unfocusedContainerColor = palette.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rename_project_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = renameInputText.trim()
                        if (trimmed.isNotEmpty()) {
                            viewModel.renameProject(project.id, trimmed)
                        }
                        projectToRename = null
                    },
                    enabled = renameInputText.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accentPrimary,
                        contentColor = palette.onAccentPrimary
                    ),
                    modifier = Modifier.testTag("save_rename_button")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { projectToRename = null },
                    modifier = Modifier.testTag("cancel_rename_button")
                ) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }

    // --- DELETE CONFIRMATION DIALOG ---
    projectToDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { projectToDelete = null },
            modifier = Modifier.testTag("delete_project_dialog"),
            containerColor = palette.darkBg,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = palette.danger
                    )
                    Text(
                        text = "Delete Project?",
                        color = palette.danger,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Are you sure you want to permanently delete \"${project.title}\"?",
                        color = palette.textPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "This will remove all video clips, keyframe tracks, audio, and color gradings from your local Room database. This action cannot be undone.",
                        color = palette.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteProject(project.id)
                        projectToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.danger,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { projectToDelete = null },
                    modifier = Modifier.testTag("cancel_delete_button")
                ) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }

    // --- NEW PROJECT CREATION DIALOG ---
    if (showNewProjectDialog) {
        NewProjectDialog(
            onDismiss = { showNewProjectDialog = false },
            onCreate = { title, aspect, fps, res ->
                viewModel.createProject(title, aspect, fps, res)
                showNewProjectDialog = false
                val created = viewModel.currentProject.value
                onOpenProject(created.id)
            }
        )
    }

    // --- EXPORT DIALOG FROM LANDING CARD ---
    if (projectIdToExport != null && currentProject.id == projectIdToExport) {
        ExportRenderDialog(
            project = currentProject,
            onDismiss = { projectIdToExport = null }
        )
    }

    if (showThemePickerDialog) {
        ThemePickerDialog(
            currentTheme = currentTheme,
            onSelectTheme = { showThemePickerDialog = false },
            onDismiss = { showThemePickerDialog = false }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            viewModel = viewModel,
            onOpenThemePicker = {
                showSettingsDialog = false
                showThemePickerDialog = true
            },
            onOpenVideoLibrary = {
                showSettingsDialog = false
                showVideoLibraryDialog = true
            },
            onAddVideoToLibrary = {
                showSettingsDialog = false
                showVideoLibraryDialog = true
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    if (showVideoLibraryDialog) {
        VideoLibrarySheet(
            viewModel = viewModel,
            onDismiss = { showVideoLibraryDialog = false },
            onSignInRequested = onSignInClicked,
            onImportClipToProject = { clip, localUri ->
                showVideoLibraryDialog = false
            }
        )
    }
}

@Composable
private fun LandingHeader(
    totalProjects: Int,
    userDisplayName: String?,
    userEmail: String?,
    themeName: String,
    onSignOutClicked: (() -> Unit)?,
    onSignInClicked: (() -> Unit)?,
    onThemePickerClicked: () -> Unit,
    onSettingsClicked: () -> Unit,
    onVideoLibraryClicked: () -> Unit,
    onNewProjectClicked: () -> Unit
) {
    val palette = studioPalette()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                1.dp,
                Brush.horizontalGradient(listOf(palette.accentPrimary.copy(alpha = 0.45f), palette.border)),
                RoundedCornerShape(16.dp)
            ),
        color = palette.surface
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            palette.accentPrimary.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Transparent,
                            border = androidx.compose.foundation.BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.novacut_app_icon),
                                contentDescription = "NovaCut Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "NovaCut",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = palette.accentContainer,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
                                ) {
                                    Text(
                                        text = "PRO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.onAccentContainer,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = userDisplayName?.takeIf { it.isNotBlank() }
                                    ?: userEmail?.takeIf { it.isNotBlank() }
                                    ?: "Advanced Mobile Video & Motion Studio",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = onVideoLibraryClicked,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                .background(palette.surfaceVariant)
                                .testTag("landing_video_library_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.VideoLibrary,
                                contentDescription = "Video Library",
                                tint = palette.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = onSettingsClicked,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                .background(palette.surfaceVariant)
                                .testTag("landing_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Studio Settings",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (onSignOutClicked != null) {
                            IconButton(
                                onClick = onSignOutClicked,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                    .background(palette.surfaceVariant)
                                    .testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = "Sign Out",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else if (onSignInClicked != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = palette.accentPrimary.copy(alpha = 0.14f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSignInClicked() }
                                    .testTag("header_sign_in_button")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Sign In",
                                        color = palette.accentPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.surfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onThemePickerClicked() }
                            .testTag("landing_theme_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = "Theme: $themeName",
                                tint = palette.accentPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = themeName,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Total project counter pill
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.surfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Storage,
                                contentDescription = null,
                                tint = palette.accentTertiary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "$totalProjects Saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Hero New Project Banner Button
                Button(
                    onClick = onNewProjectClicked,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("new_project_hero_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accentPrimary,
                        contentColor = palette.onAccentPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Create New Video Project",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun LandingSearchAndSortBar(
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    sortMode: ProjectSortMode,
    onSortModeChanged: (ProjectSortMode) -> Unit
) {
    val palette = studioPalette()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Search TextField
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChanged,
            placeholder = { Text("Search projects by name...", color = palette.textMuted, fontSize = 13.sp) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = if (searchQuery.isNotEmpty()) palette.accentPrimary else palette.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { onSearchQueryChanged("") },
                        modifier = Modifier.size(24.dp)
                    ) {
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
                focusedContainerColor = palette.surface,
                unfocusedContainerColor = palette.surface
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("search_projects_input")
        )

        // Sort Mode Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Sort,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(16.dp)
            )
            ProjectSortMode.values().forEach { mode ->
                val isSelected = sortMode == mode
                FilterChip(
                    selected = isSelected,
                    onClick = { onSortModeChanged(mode) },
                    label = {
                        Text(
                            text = mode.label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.accentContainer,
                        selectedLabelColor = palette.onAccentContainer,
                        containerColor = palette.surface,
                        labelColor = palette.textSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = palette.border,
                        selectedBorderColor = palette.accentPrimary
                    ),
                    modifier = Modifier.testTag("sort_chip_${mode.name}")
                )
            }
        }
    }
}

@Composable
fun VideoProjectCard(
    project: ProjectEntity,
    onClick: () -> Unit,
    onRenameRequested: () -> Unit,
    onDuplicateRequested: () -> Unit,
    onExportRequested: () -> Unit,
    onDeleteRequested: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = studioPalette()
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("project_card_${project.id}"),
        colors = CardDefaults.cardColors(containerColor = palette.cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Thumbnail Viewport with Overlays
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color(project.thumbnailColorHex))
            ) {
                if (project.thumbnailResId != null) {
                    Image(
                        painter = painterResource(id = project.thumbnailResId),
                        contentDescription = "Thumbnail for ${project.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Procedural Fallback Thumbnail
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color(project.thumbnailColorHex),
                                        palette.surface
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                // Cinematic subtle vignette / bottom gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.35f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.75f)
                                )
                            )
                        )
                )

                // Top-Left Aspect Ratio Badge
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = project.aspectRatioRatioText,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accentPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Top-Right Spec Pill
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${project.frameRateFps} fps",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Bottom-Left Tracks & Clips Badge
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.7f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${project.trackCount} Tracks • ${project.clipCount} Clips",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.LightGray,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Bottom-Right Duration Badge
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.8f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = ProjectMappers.formatDuration(project.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // 2. Card Metadata & Options Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Edited ${ProjectMappers.formatProjectTimestamp(project.updatedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            fontSize = 10.sp
                        )
                        Text(
                            text = "•",
                            color = palette.textMuted,
                            fontSize = 10.sp
                        )
                        Text(
                            text = project.resolutionLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                // Quick Export button + Three-dot Options Menu
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onExportRequested,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("card_export_button_${project.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Export ${project.title}",
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("project_options_button_${project.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Project options",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier
                                .background(palette.surface)
                                .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                        ) {
                            DropdownMenuItem(
                                text = { Text("Open in Editor", color = palette.textPrimary) },
                                leadingIcon = {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = palette.accentPrimary)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onClick()
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Export Video", color = palette.accentPrimary, fontWeight = FontWeight.SemiBold) },
                                leadingIcon = {
                                    Icon(Icons.Default.Download, contentDescription = null, tint = palette.accentPrimary)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onExportRequested()
                                },
                                modifier = Modifier.testTag("option_export_${project.id}")
                            )

                            DropdownMenuItem(
                                text = { Text("Rename", color = palette.textPrimary) },
                                leadingIcon = {
                                    Icon(Icons.Default.Edit, contentDescription = null, tint = palette.accentTertiary)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRenameRequested()
                                },
                                modifier = Modifier.testTag("option_rename_${project.id}")
                            )

                            DropdownMenuItem(
                                text = { Text("Duplicate", color = palette.textPrimary) },
                                leadingIcon = {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, tint = palette.accentSecondary)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDuplicateRequested()
                                },
                                modifier = Modifier.testTag("option_duplicate_${project.id}")
                            )

                            DropdownMenuItem(
                                text = { Text("Delete", color = palette.danger) },
                                leadingIcon = {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = palette.danger)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteRequested()
                                },
                                modifier = Modifier.testTag("option_delete_${project.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyProjectsState(
    isSearching: Boolean,
    onClearSearch: () -> Unit,
    onCreateProject: () -> Unit
) {
    val palette = studioPalette()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, palette.border, RoundedCornerShape(16.dp)),
        color = palette.surface
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isSearching) Icons.Default.Search else Icons.Default.Folder,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (isSearching) "No matching projects" else "No projects saved yet",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isSearching) "Try a different search query" else "Create your first cinematic video project to get started",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted
            )
            Spacer(modifier = Modifier.height(16.dp))
            if (isSearching) {
                OutlinedButton(
                    onClick = onClearSearch,
                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.accentPrimary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Clear Search", color = palette.accentPrimary)
                }
            } else {
                Button(
                    onClick = onCreateProject,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accentPrimary, contentColor = palette.onAccentPrimary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Create New Project", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (String, AspectRatio, FrameRate, ExportResolution) -> Unit
) {
    val palette = studioPalette()
    val studioDefaults by StudioSettingsManager.settings.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf("New Cinematic Edit") }
    var selectedAspect by remember(studioDefaults.defaultAspectRatio) { mutableStateOf(studioDefaults.defaultAspectRatio) }
    var selectedFps by remember(studioDefaults.defaultFrameRate) { mutableStateOf(studioDefaults.defaultFrameRate) }
    var selectedRes by remember(studioDefaults.defaultExportResolution) { mutableStateOf(studioDefaults.defaultExportResolution) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("new_project_dialog"),
        containerColor = palette.darkBg,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Videocam, contentDescription = null, tint = palette.accentPrimary)
                Text("Create Video Project", color = palette.textPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Project Title") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accentPrimary,
                        unfocusedBorderColor = palette.border,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        focusedContainerColor = palette.surface,
                        unfocusedContainerColor = palette.surface,
                        focusedLabelColor = palette.accentPrimary,
                        unfocusedLabelColor = palette.textMuted
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Aspect Ratio", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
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
                        val isSel = selectedAspect == ratio
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, if (isSel) palette.accentPrimary else palette.border, RoundedCornerShape(6.dp))
                                .clickable { selectedAspect = ratio },
                            color = if (isSel) palette.accentContainer else palette.surface
                        ) {
                            Text(
                                text = ratio.ratioText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSel) palette.onAccentContainer else palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }

                Text("Framerate", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60).forEach { fps ->
                        val isSel = selectedFps == fps
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, if (isSel) palette.accentPrimary else palette.border, RoundedCornerShape(6.dp))
                                .clickable { selectedFps = fps },
                            color = if (isSel) palette.accentContainer else palette.surface
                        ) {
                            Text(
                                text = "${fps.fps} fps",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSel) palette.onAccentContainer else palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }

                Text("Resolution", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExportResolution.entries.forEach { res ->
                        val isSel = selectedRes == res
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, if (isSel) palette.accentPrimary else palette.border, RoundedCornerShape(6.dp))
                                .clickable { selectedRes = res },
                            color = if (isSel) palette.accentContainer else palette.surface
                        ) {
                            Text(
                                text = when (res) {
                                    ExportResolution.HD_720P -> "720p"
                                    ExportResolution.FHD_1080P -> "1080p"
                                    ExportResolution.UHD_4K -> "4K"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSel) palette.onAccentContainer else palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalTitle = title.trim().ifEmpty { "Untitled Project" }
                    onCreate(finalTitle, selectedAspect, selectedFps, selectedRes)
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accentPrimary, contentColor = palette.onAccentPrimary),
                modifier = Modifier.testTag("confirm_create_project_button")
            ) {
                Text("Create Project", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textMuted)
            }
        }
    )
}
