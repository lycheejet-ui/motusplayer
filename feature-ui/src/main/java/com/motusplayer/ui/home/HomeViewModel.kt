package com.motusplayer.ui.home

import android.app.Application
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.motusplayer.core.model.GlobalSettings
import com.motusplayer.core.model.LibrarySortBy
import com.motusplayer.core.model.LibraryTab
import com.motusplayer.core.model.LibraryViewMode
import com.motusplayer.library.MediaItem
import com.motusplayer.library.MediaRepository
import com.motusplayer.library.scan.MediaStoreScanner
import com.motusplayer.settings.SettingsRepository
import com.motusplayer.ui.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 文件夹汇总条目 */
data class FolderSummary(
    val path: String,
    val displayName: String,
    val videoCount: Int,
    val totalDurationMs: Long,
    val totalSizeBytes: Long,
    val previewUri: String?,
    val latestDateAdded: Long
)

/**
 * 首页与媒体库 ViewModel。
 */
class HomeViewModel(
    application: Application,
    private val mediaRepository: MediaRepository,
    private val settingsRepository: SettingsRepository
) : AndroidViewModel(application) {

    private val scanner = MediaStoreScanner(application, mediaRepository)

    val settings: StateFlow<GlobalSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, GlobalSettings())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val allLocalMedia = mediaRepository.observeAllLocal()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val continueWatching: StateFlow<List<MediaItem>> = combine(
        mediaRepository.observeContinueWatching(20),
        settings
    ) { items, s ->
        items.filter { it.folderPath !in s.hiddenFolders }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val videos: StateFlow<List<MediaItem>> = combine(
        allLocalMedia,
        settings,
        _searchQuery
    ) { items, s, query ->
        val q = query.trim().lowercase()
        val visible = items.filter { item ->
            item.folderPath !in s.hiddenFolders &&
                (q.isEmpty() ||
                    item.displayName.lowercase().contains(q) ||
                    item.folderPath.lowercase().contains(q))
        }
        sortVideos(visible, s.librarySortBy, s.librarySortAscending)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val folders: StateFlow<List<FolderSummary>> = combine(
        allLocalMedia,
        settings,
        _searchQuery
    ) { items, s, query ->
        val q = query.trim().lowercase()
        val grouped = items
            .filter { it.folderPath !in s.hiddenFolders }
            .groupBy { it.folderPath }
            .map { (path, list) ->
                val name = path.trimStart('/').ifBlank { "/" }
                FolderSummary(
                    path = path,
                    displayName = name,
                    videoCount = list.size,
                    totalDurationMs = list.sumOf { it.durationMs },
                    totalSizeBytes = list.sumOf { it.sizeBytes },
                    previewUri = list.maxByOrNull { it.dateAdded }?.path,
                    latestDateAdded = list.maxOfOrNull { it.dateAdded } ?: 0L
                )
            }
            .filter { f ->
                q.isEmpty() || f.displayName.lowercase().contains(q)
            }
        sortFolders(grouped, s.librarySortBy, s.librarySortAscending)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        scan()
    }

    fun scan() {
        if (_scanning.value) return
        _scanning.value = true
        viewModelScope.launch {
            try {
                scanner.scan()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("HomeViewModel", "Media library scan failed", e)
                _toast.value = getApplication<Application>().getString(R.string.library_scan_failed)
            } finally {
                _scanning.value = false
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setTab(tab: LibraryTab) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(libraryTab = tab) }
        }
    }

    fun toggleViewMode() {
        viewModelScope.launch {
            settingsRepository.update {
                val next = if (it.libraryViewMode == LibraryViewMode.LIST) {
                    LibraryViewMode.GRID
                } else {
                    LibraryViewMode.LIST
                }
                it.copy(libraryViewMode = next)
            }
        }
    }

    fun setSort(sortBy: LibrarySortBy, ascending: Boolean) {
        viewModelScope.launch {
            settingsRepository.update {
                it.copy(librarySortBy = sortBy, librarySortAscending = ascending)
            }
        }
    }

    fun hideFolder(folderPath: String) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(hiddenFolders = it.hiddenFolders + folderPath) }
        }
    }

    fun observeFolderSorted(folderPath: String) = combine(
        mediaRepository.observeFolder(com.motusplayer.library.LOCAL_SOURCE_ID, folderPath),
        settings
    ) { items, s ->
        sortVideos(items, s.librarySortBy, s.librarySortAscending)
    }

    /**
     * 尝试重命名本地视频；Android 11+ 若无写权限，返回系统授权 IntentSender。
     */
    suspend fun requestRename(item: MediaItem, newName: String): RenameResult =
        withContext(Dispatchers.IO) {
            val cleanName = ensureExtension(newName.trim(), item.displayName)
            if (cleanName.isBlank()) return@withContext RenameResult.Failed

            val uri = Uri.parse(item.path)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
            }
            val resolver = getApplication<Application>().contentResolver
            try {
                val updated = resolver.update(uri, values, null, null)
                if (updated > 0) {
                    mediaRepository.renameLocalRecord(item.id, cleanName)
                    return@withContext RenameResult.Success
                }
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val pending = MediaStore.createWriteRequest(resolver, listOf(uri))
                    return@withContext RenameResult.NeedsConsent(pending.intentSender, cleanName)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                    return@withContext RenameResult.NeedsConsent(e.userAction.actionIntent.intentSender, cleanName)
                }
            } catch (_: Exception) {
                return@withContext RenameResult.Failed
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pending = runCatching {
                    MediaStore.createWriteRequest(resolver, listOf(uri))
                }.getOrNull()
                if (pending != null) {
                    return@withContext RenameResult.NeedsConsent(pending.intentSender, cleanName)
                }
            }
            RenameResult.Failed
        }

    fun completeRenameAfterConsent(item: MediaItem, newName: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val uri = Uri.parse(item.path)
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
                    }
                    val updated = getApplication<Application>().contentResolver
                        .update(uri, values, null, null)
                    if (updated > 0) {
                        mediaRepository.renameLocalRecord(item.id, newName)
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
            }
            onDone(ok)
        }
    }

    /**
     * 请求删除本地视频；Android 11+ 使用系统确认弹窗，Android 10 捕获 [RecoverableSecurityException] 走授权。
     */
    suspend fun requestDelete(item: MediaItem): DeleteResult = withContext(Dispatchers.IO) {
        val resolver = getApplication<Application>().contentResolver
        val uri = Uri.parse(item.path)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pending = runCatching {
                MediaStore.createDeleteRequest(resolver, listOf(uri))
            }.getOrNull()
            return@withContext if (pending != null) {
                DeleteResult.NeedsConsent(pending.intentSender, requiresRetryAfterConsent = false)
            } else {
                DeleteResult.Failed
            }
        }
        try {
            val deleted = resolver.delete(uri, null, null)
            if (deleted > 0) {
                mediaRepository.deleteById(item.id)
                DeleteResult.Success
            } else {
                DeleteResult.Failed
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                DeleteResult.NeedsConsent(e.userAction.actionIntent.intentSender, requiresRetryAfterConsent = true)
            } else {
                DeleteResult.Failed
            }
        } catch (_: Exception) {
            DeleteResult.Failed
        }
    }

    fun completeDeleteAfterConsent(
        item: MediaItem,
        retryDelete: Boolean,
        onDone: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val ok = if (retryDelete) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val deleted = getApplication<Application>().contentResolver
                            .delete(Uri.parse(item.path), null, null)
                        if (deleted > 0) {
                            mediaRepository.deleteById(item.id)
                            true
                        } else {
                            false
                        }
                    }.getOrDefault(false)
                }
            } else {
                mediaRepository.deleteById(item.id)
                true
            }
            onDone(ok)
        }
    }

    fun showToast(message: String) {
        _toast.value = message
    }

    fun consumeToast() {
        _toast.value = null
    }

    private fun ensureExtension(newName: String, original: String): String {
        val ext = original.substringAfterLast('.', "")
        if (ext.isBlank() || newName.contains('.')) return newName
        return "$newName.$ext"
    }

    private fun sortVideos(
        list: List<MediaItem>,
        sortBy: LibrarySortBy,
        asc: Boolean
    ): List<MediaItem> {
        val comparator: Comparator<MediaItem> = when (sortBy) {
            LibrarySortBy.NAME -> compareBy { it.displayName.lowercase() }
            LibrarySortBy.DATE_ADDED -> compareBy<MediaItem> { it.dateAdded }.thenBy { it.id }
            LibrarySortBy.DURATION -> compareBy { it.durationMs }
            LibrarySortBy.SIZE -> compareBy { it.sizeBytes }
        }
        return if (asc) list.sortedWith(comparator) else list.sortedWith(comparator.reversed())
    }

    private fun sortFolders(
        list: List<FolderSummary>,
        sortBy: LibrarySortBy,
        asc: Boolean
    ): List<FolderSummary> {
        val comparator: Comparator<FolderSummary> = when (sortBy) {
            LibrarySortBy.NAME -> compareBy { it.displayName.lowercase() }
            LibrarySortBy.DATE_ADDED -> compareBy { it.latestDateAdded }
            LibrarySortBy.DURATION -> compareBy { it.totalDurationMs }
            LibrarySortBy.SIZE -> compareBy { it.totalSizeBytes }
        }
        return if (asc) list.sortedWith(comparator) else list.sortedWith(comparator.reversed())
    }
}

sealed interface RenameResult {
    data object Success : RenameResult
    data class NeedsConsent(val intentSender: IntentSender, val targetName: String) : RenameResult
    data object Failed : RenameResult
}

sealed interface DeleteResult {
    data object Success : DeleteResult
    data class NeedsConsent(
        val intentSender: IntentSender,
        val requiresRetryAfterConsent: Boolean = false
    ) : DeleteResult
    data object Failed : DeleteResult
}
