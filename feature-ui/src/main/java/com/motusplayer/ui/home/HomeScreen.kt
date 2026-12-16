package com.motusplayer.ui.home

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.motusplayer.core.model.LibrarySortBy
import com.motusplayer.core.model.LibraryTab
import com.motusplayer.core.model.LibraryViewMode
import com.motusplayer.library.MediaItem
import com.motusplayer.ui.R
import com.motusplayer.ui.common.formatDuration
import com.motusplayer.ui.common.formatSize
import com.motusplayer.ui.common.progressFraction
import com.motusplayer.ui.theme.PlayerColors

/**
 * 现代媒体库首页（极简高效流）：
 * 顶部搜索/本地打开/排序/视图切换/设置 + 下拉刷新 + 继续观看横滑卡片 +
 * 文件夹/全部视频分段切换 + 悬浮续播 FAB。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    isPartialMediaAccess: Boolean,
    onRequestFullMediaAccess: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    onOpenExternalUri: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()

    var searchActive by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedMedia by remember { mutableStateOf<MediaItem?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toast) {
        val msg = toast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onOpenExternalUri(uri.toString())
        }
    }

    val isGrid = settings.libraryViewMode == LibraryViewMode.GRID
    val latestResume = continueWatching.firstOrNull()

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (searchActive) {
                TopAppBar(
                    title = {
                        TextField(
                            value = searchQuery,
                            onValueChange = viewModel::setSearchQuery,
                            placeholder = { Text(stringResource(R.string.home_search_hint)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            searchActive = false
                            viewModel.setSearchQuery("")
                        }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.folder_back)
                            )
                        }
                    },
                    actions = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = null)
                            }
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.home_title),
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    actions = {
                        IconButton(onClick = { searchActive = true }) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.home_search)
                            )
                        }
                        IconButton(onClick = { openDocLauncher.launch(arrayOf("video/*")) }) {
                            Icon(
                                Icons.Rounded.FolderOpen,
                                contentDescription = stringResource(R.string.home_open_file)
                            )
                        }
                        IconButton(onClick = { viewModel.toggleViewMode() }) {
                            Icon(
                                imageVector = if (isGrid) {
                                    Icons.AutoMirrored.Rounded.ViewList
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = stringResource(
                                    if (isGrid) R.string.home_view_list else R.string.home_view_grid
                                )
                            )
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = stringResource(R.string.home_sort)
                                )
                            }
                            SortDropdownMenu(
                                expanded = showSortMenu,
                                sortBy = settings.librarySortBy,
                                ascending = settings.librarySortAscending,
                                onSelect = { by, asc ->
                                    showSortMenu = false
                                    viewModel.setSort(by, asc)
                                },
                                onDismiss = { showSortMenu = false }
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.home_settings)
                            )
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (latestResume != null && !searchActive) {
                ExtendedFloatingActionButton(
                    onClick = { onOpenMedia(latestResume.id) },
                    icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    text = { Text(stringResource(R.string.home_resume_fab)) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = scanning,
            onRefresh = { viewModel.scan() },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val isEmpty = folders.isEmpty() && videos.isEmpty() && !scanning
            if (isEmpty && !isPartialMediaAccess) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(
                            if (searchQuery.isNotBlank()) R.string.home_empty_search else R.string.home_empty
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (isGrid) 2 else 1),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        bottom = if (latestResume != null) 96.dp else 24.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (isGrid) 10.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isGrid) 10.dp else 0.dp)
                ) {
                    if (isPartialMediaAccess) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            PartialAccessBanner(onGrantAll = onRequestFullMediaAccess)
                        }
                    }

                    if (continueWatching.isNotEmpty() && searchQuery.isBlank()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionLabel(stringResource(R.string.home_continue_watching))
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            FeaturedContinueCard(
                                item = continueWatching.first(),
                                onClick = { onOpenMedia(continueWatching.first().id) },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        if (continueWatching.size > 1) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(continueWatching.drop(1), key = { "cw_${it.id}" }) { item ->
                                        ContinueCard(item = item, onClick = { onOpenMedia(item.id) })
                                    }
                                }
                            }
                        }
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        LibraryTabSelector(
                            selected = settings.libraryTab,
                            onSelect = viewModel::setTab,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }

                    when (settings.libraryTab) {
                        LibraryTab.FOLDERS -> {
                            itemsIndexed(
                                items = folders,
                                key = { _, it -> "folder_${it.path}" }
                            ) { idx, folder ->
                                val hiddenHint = stringResource(
                                    R.string.home_folder_hidden_hint,
                                    folder.displayName
                                )
                                if (isGrid) {
                                    FolderGridCard(
                                        folder = folder,
                                        onClick = { onOpenFolder(folder.path) },
                                        onHide = {
                                            viewModel.hideFolder(folder.path)
                                            viewModel.showToast(hiddenHint)
                                        },
                                        modifier = Modifier.padding(
                                            start = if (idx % 2 == 0) 16.dp else 0.dp,
                                            end = if (idx % 2 == 1) 16.dp else 0.dp
                                        )
                                    )
                                } else {
                                    FolderListRow(
                                        folder = folder,
                                        onClick = { onOpenFolder(folder.path) },
                                        onHide = {
                                            viewModel.hideFolder(folder.path)
                                            viewModel.showToast(hiddenHint)
                                        }
                                    )
                                }
                            }
                        }

                        LibraryTab.ALL_VIDEOS -> {
                            itemsIndexed(
                                items = videos,
                                key = { _, it -> "vid_${it.id}" }
                            ) { idx, item ->
                                if (isGrid) {
                                    VideoGridCard(
                                        item = item,
                                        onClick = { onOpenMedia(item.id) },
                                        onMore = { selectedMedia = item },
                                        modifier = Modifier.padding(
                                            start = if (idx % 2 == 0) 16.dp else 0.dp,
                                            end = if (idx % 2 == 1) 16.dp else 0.dp
                                        )
                                    )
                                } else {
                                    VideoListRow(
                                        item = item,
                                        onClick = { onOpenMedia(item.id) },
                                        onMore = { selectedMedia = item }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    MediaActionsHost(
        selectedItem = selectedMedia,
        viewModel = viewModel,
        onOpenMedia = onOpenMedia,
        onDismissSheet = { selectedMedia = null }
    )
}

@Composable
private fun PartialAccessBanner(onGrantAll: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.home_partial_access_banner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onGrantAll) {
                Text(stringResource(R.string.home_partial_access_action))
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)
    )
}

@Composable
private fun LibraryTabSelector(
    selected: LibraryTab,
    onSelect: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val items = listOf(
                LibraryTab.FOLDERS to R.string.home_tab_folders,
                LibraryTab.ALL_VIDEOS to R.string.home_tab_videos
            )
            items.forEach { (tab, labelRes) ->
                val isSelected = selected == tab
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(tab) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    contentColor = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedContinueCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color(0xFF0B0E14))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(item.path)
                    .videoFrameMillis(2_000L)
                    .crossfade(true)
                    .build(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.18f),
                            0.45f to Color.Transparent,
                            1.0f to Color(0xE605070B)
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item.resolutionLabel?.let { res ->
                    Surface(
                        color = PlayerColors.badgeBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.75.dp, PlayerColors.glassBorder)
                    ) {
                        Text(
                            text = res,
                            style = MaterialTheme.typography.labelSmall,
                            color = PlayerColors.gold,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Surface(
                    color = PlayerColors.badgeBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.75.dp, PlayerColors.glassBorder)
                ) {
                    Text(
                        text = "${formatDuration(item.lastPositionMs)} / ${formatDuration(item.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    val folderLabel = item.folderPath.trimStart('/').substringAfterLast('/').ifBlank { "/" }
                    Text(
                        text = "$folderLabel · ${formatSize(item.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(12.dp))
                Surface(
                    shape = CircleShape,
                    color = PlayerColors.accent,
                    contentColor = Color(0xFF042622),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { progressFraction(item.lastPositionMs, item.durationMs) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter),
                color = PlayerColors.accent,
                trackColor = Color.White.copy(alpha = 0.2f),
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun ContinueCard(item: MediaItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(196.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                .background(Color(0xFF14171C))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(item.path)
                    .videoFrameMillis(2_000L)
                    .crossfade(true)
                    .build(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                        )
                    )
            )
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(8.dp)
                )
            }
            Text(
                text = "${formatDuration(item.lastPositionMs)} / ${formatDuration(item.durationMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 8.dp, vertical = 7.dp)
            )
            LinearProgressIndicator(
                progress = { progressFraction(item.lastPositionMs, item.durationMs) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter),
                color = PlayerColors.accent,
                trackColor = Color.White.copy(alpha = 0.25f),
                strokeCap = StrokeCap.Round
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.displayName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FolderListRow(
    folder: FolderSummary,
    onClick: () -> Unit,
    onHide: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 72.dp, height = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                if (folder.previewUri != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(folder.previewUri)
                            .videoFrameMillis(2_000L)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.28f))
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.displayName.substringAfterLast('/'),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${stringResource(R.string.home_folder_count, folder.videoCount)} · ${formatSize(folder.totalSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.player_more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                        text = { Text(stringResource(R.string.home_hide_folder)) },
                        onClick = {
                            menuOpen = false
                            onHide()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderGridCard(
    folder: FolderSummary,
    onClick: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                if (folder.previewUri != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(folder.previewUri)
                            .videoFrameMillis(2_000L)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.25f))
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .size(20.dp)
                )
                Surface(
                    color = PlayerColors.badgeBg,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.home_folder_count, folder.videoCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = folder.displayName.substringAfterLast('/'),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                            text = { Text(stringResource(R.string.home_hide_folder)) },
                            onClick = {
                                menuOpen = false
                                onHide()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SortDropdownMenu(
    expanded: Boolean,
    sortBy: LibrarySortBy,
    ascending: Boolean,
    onSelect: (LibrarySortBy, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        LibrarySortBy.entries.forEach { option ->
            val label = when (option) {
                LibrarySortBy.NAME -> stringResource(R.string.sort_name)
                LibrarySortBy.DATE_ADDED -> stringResource(R.string.sort_date)
                LibrarySortBy.DURATION -> stringResource(R.string.sort_duration)
                LibrarySortBy.SIZE -> stringResource(R.string.sort_size)
            }
            DropdownMenuItem(
                text = { Text(label) },
                trailingIcon = {
                    if (option == sortBy) Icon(Icons.Rounded.Check, contentDescription = null)
                },
                onClick = { onSelect(option, ascending) }
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(if (ascending) R.string.sort_ascending else R.string.sort_descending)
                )
            },
            trailingIcon = {
                Icon(
                    imageVector = if (ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                    contentDescription = null
                )
            },
            onClick = { onSelect(sortBy, !ascending) }
        )
    }
}
