package com.motusplayer.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motusplayer.core.model.LibraryViewMode
import com.motusplayer.library.MediaItem
import com.motusplayer.ui.R

/**
 * 文件夹视频列表页（支持列表/网格、排序、视频详情/重命名/删除/分享）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderScreen(
    folderPath: String,
    viewModel: HomeViewModel,
    onOpenMedia: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()
    val items by remember(folderPath) {
        viewModel.observeFolderSorted(folderPath)
    }.collectAsStateWithLifecycle(emptyList())

    var showSortMenu by remember { mutableStateOf(false) }
    var selectedMedia by remember { mutableStateOf<MediaItem?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toast) {
        val msg = toast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    val isGrid = settings.libraryViewMode == LibraryViewMode.GRID
    val title = folderPath.trimStart('/').ifBlank { "/" }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = title.substringAfterLast('/'),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.home_folder_count, items.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.folder_back)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.toggleViewMode() }) {
                        Icon(
                            imageVector = if (isGrid) {
                                Icons.AutoMirrored.Rounded.ViewList
                            } else {
                                Icons.Rounded.GridView
                            },
                            contentDescription = null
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
                }
            )
        }
    ) { padding ->
        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.folder_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(if (isGrid) 2 else 1),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isGrid) 10.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(if (isGrid) 10.dp else 0.dp)
        ) {
            itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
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

    MediaActionsHost(
        selectedItem = selectedMedia,
        viewModel = viewModel,
        onOpenMedia = onOpenMedia,
        onDismissSheet = { selectedMedia = null }
    )
}
