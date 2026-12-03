package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.EffectCatalog
import com.example.model.EffectPreset
import com.example.model.VideoEffect
import com.example.ui.theme.studioPalette

@Composable
fun EffectLibraryDialog(
    favoriteIds: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onSelectEffect: (EffectPreset) -> Unit,
    onDismiss: () -> Unit,
    initialCategory: String = "All",
    activeEffects: List<VideoEffect> = emptyList(),
    onUpdateEffect: (VideoEffect) -> Unit = {},
    onDeleteEffect: (String) -> Unit = {},
    selectedClipTitle: String? = null
) {
    val palette = studioPalette()
    val categories = EffectCatalog.categories
    val resolvedInitialCat = if (categories.contains(initialCategory)) initialCategory else "All"
    var selectedCategory by remember(resolvedInitialCat) { mutableStateOf(resolvedInitialCat) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var showAppliedOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val totalCount = remember { EffectCatalog.allPresets.size }
    val activeAccent = Color(EffectCatalog.accentHexForCategory(selectedCategory))

    val filteredPresets by remember(selectedCategory, favoritesOnly, searchQuery, favoriteIds) {
        derivedStateOf {
            EffectCatalog.filterPresets(
                category = selectedCategory,
                query = searchQuery,
                favoritesOnly = favoritesOnly,
                favoriteIds = favoriteIds
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(18.dp))
                .testTag("effect_library_dialog"),
            color = palette.darkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Effects Library",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            val targetNote = selectedClipTitle?.let { " • Clip: $it" } ?: ""
                            Text(
                                text = if (showAppliedOnly) {
                                    "${activeEffects.size} applied$targetNote"
                                } else {
                                    "$totalCount effects • ${filteredPresets.size} shown$targetNote"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("fx_library_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Effects Library",
                            tint = palette.textSecondary
                        )
                    }
                }

                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        if (showAppliedOnly && it.isNotBlank()) showAppliedOnly = false
                    },
                    placeholder = {
                        Text(
                            text = "Search $totalCount+ FX (Teal-Orange, Bloom, VHS, Nebula, Glitch...)",
                            fontSize = 12.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accentPrimary,
                        unfocusedBorderColor = palette.border,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        focusedContainerColor = palette.surfaceVariant,
                        unfocusedContainerColor = palette.surfaceVariant
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("fx_library_search_input")
                )

                // Functional Category Tabs
                val selectedCatIndex = categories.indexOf(selectedCategory).coerceAtLeast(0)
                ScrollableTabRow(
                    selectedTabIndex = selectedCatIndex,
                    containerColor = palette.surface,
                    contentColor = activeAccent,
                    edgePadding = 10.dp,
                    indicator = { positions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(positions[selectedCatIndex]),
                            color = activeAccent,
                            height = 2.5.dp
                        )
                    },
                    divider = {}
                ) {
                    categories.forEach { cat ->
                        val count = remember(cat) { EffectCatalog.countForCategory(cat) }
                        val isSelected = !showAppliedOnly && cat == selectedCategory
                        val catAccent = Color(EffectCatalog.accentHexForCategory(cat))
                        Tab(
                            selected = isSelected,
                            onClick = {
                                showAppliedOnly = false
                                favoritesOnly = false
                                selectedCategory = cat
                            },
                            modifier = Modifier.testTag("fx_cat_${cat.lowercase().replace(" ", "_").replace("&", "and")}"),
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = cat,
                                        color = if (isSelected) catAccent else palette.textSecondary,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp
                                    )
                                    Surface(
                                        color = catAccent.copy(alpha = if (isSelected) 0.25f else 0.12f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "$count",
                                            color = catAccent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }

                // Utility Filter Row: Favorites + Applied Clip FX
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Surface(
                            color = if (favoritesOnly && !showAppliedOnly) palette.accentTertiary.copy(alpha = 0.22f) else palette.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, if (favoritesOnly && !showAppliedOnly) palette.accentTertiary else palette.border),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    showAppliedOnly = false
                                    favoritesOnly = !favoritesOnly
                                }
                                .testTag("fx_favorites_filter")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = palette.accentTertiary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Favorites (${favoriteIds.size})",
                                    color = if (favoritesOnly && !showAppliedOnly) palette.accentTertiary else palette.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    item {
                        Surface(
                            color = if (showAppliedOnly) palette.accentContainer else palette.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, if (showAppliedOnly) palette.accentPrimary else palette.border),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showAppliedOnly = !showAppliedOnly }
                                .testTag("fx_applied_filter")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = palette.accentPrimary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Options (${activeEffects.size})",
                                    color = if (showAppliedOnly) palette.onAccentContainer else palette.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Body: Either Applied Clip Effects Controls or Preset Browser Grid
                if (showAppliedOnly) {
                    if (activeEffects.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No effects applied to this clip yet",
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "Pick any category tab above to add an effect",
                                    color = palette.textMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("fx_applied_list"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(activeEffects, key = { it.id }) { fx ->
                                EffectCard(
                                    effect = fx,
                                    onUpdate = onUpdateEffect,
                                    onDelete = { onDeleteEffect(fx.id) }
                                )
                            }
                        }
                    }
                } else if (filteredPresets.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No matching effects found",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Try clearing the search term or switching categories",
                                color = palette.textMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("fx_library_grid"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredPresets, key = { it.id }) { preset ->
                            EffectPresetCard(
                                preset = preset,
                                isFavorite = favoriteIds.contains(preset.id),
                                onToggleFavorite = { onToggleFavorite(preset.id) },
                                onClick = {
                                    onSelectEffect(preset)
                                    showAppliedOnly = true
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
private fun EffectPresetCard(
    preset: EffectPreset,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit
) {
    val palette = studioPalette()
    val categoryColor = Color(EffectCatalog.accentHexForCategory(preset.category))
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("fx_preset_${preset.id}"),
        color = palette.cardBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, categoryColor.copy(alpha = 0.32f))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = categoryColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = preset.category.uppercase(),
                        color = categoryColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Outlined.StarOutline,
                        contentDescription = if (isFavorite) "Remove favorite" else "Favorite effect",
                        tint = if (isFavorite) palette.accentTertiary else palette.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = preset.name,
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp
            )

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = preset.description,
                color = palette.textSecondary,
                fontSize = 10.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 13.sp
            )

            Spacer(modifier = Modifier.height(5.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(preset.defaultColorHex))
                    )
                    if (preset.supportsSecondaryColor) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(preset.defaultSecondaryColorHex))
                        )
                    }
                    Text(
                        text = preset.paramALabel,
                        color = palette.textMuted,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${(preset.defaultIntensity * 100).toInt()}%",
                    color = categoryColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
