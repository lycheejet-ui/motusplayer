package com.motusplayer.library

import android.content.Context
import com.motusplayer.core.model.EpisodeResolver
import com.motusplayer.core.model.ResumeRules
import com.motusplayer.library.db.MediaDao
import com.motusplayer.library.db.MediaEntity
import com.motusplayer.library.db.MotusDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 媒体库与续播仓库（LIB-01 / LIB-03 / PLY-03）。
 *
 * 续播规则集中在 [ResumeRules]（纯函数 + 单测），这里只负责落库与查询。
 */
class MediaRepository(
    private val dao: MediaDao
) {

    constructor(context: Context) : this(MotusDatabase.get(context).mediaDao())

    // ── 查询 ────────────────────────────────────────────────────────────

    fun observeContinueWatching(limit: Int = 20): Flow<List<MediaItem>> =
        dao.observeContinueWatching(limit).map { list -> list.map { it.toItem() } }

    fun observeRecent(limit: Int = 50): Flow<List<MediaItem>> =
        dao.observeRecent(limit).map { list -> list.map { it.toItem() } }

    fun observeAllLocal(): Flow<List<MediaItem>> =
        dao.observeAllBySource(LOCAL_SOURCE_ID).map { list -> list.map { it.toItem() } }

    fun observeFolder(sourceId: String, folderPath: String): Flow<List<MediaItem>> =
        dao.observeFolder(sourceId, folderPath).map { list -> list.map { it.toItem() } }

    fun observeFolders(sourceId: String = LOCAL_SOURCE_ID): Flow<List<String>> =
        dao.observeFolders(sourceId)

    fun observeById(id: Long): Flow<MediaItem?> =
        dao.observeById(id).map { it?.toItem() }

    suspend fun findById(id: Long): MediaItem? = dao.findById(id)?.toItem()

    suspend fun findByPath(sourceId: String, path: String): MediaItem? =
        dao.findByPath(sourceId, path)?.toItem()

    suspend fun siblings(item: MediaItem): List<MediaItem> =
        dao.siblings(item.sourceId, item.folderPath).map { it.toItem() }

    /** 下一集（LIB-03）：同目录内按（季, 集）升序 */
    suspend fun nextEpisode(item: MediaItem): MediaItem? {
        val siblings = siblings(item)
        val names = siblings.map { it.displayName }
        val nextName = EpisodeResolver.nextEpisode(item.displayName, names) ?: return null
        return siblings.firstOrNull { it.displayName == nextName }
    }

    /** 同目录自然排序后的剧集列表（优先按剧集号，其次按文件名） */
    suspend fun orderedSiblings(item: MediaItem): List<MediaItem> {
        val list = siblings(item)
        val resolved = EpisodeResolver.resolveDirectory(list.map { it.displayName })
        return list.sortedWith(
            compareBy<MediaItem>(
                { resolved[it.displayName]?.season ?: Int.MAX_VALUE },
                { resolved[it.displayName]?.episode ?: Int.MAX_VALUE },
                { it.displayName.lowercase() }
            )
        )
    }

    /** 同目录上一集 / 上一项 */
    suspend fun previousEpisode(item: MediaItem): MediaItem? {
        val ordered = orderedSiblings(item)
        val idx = ordered.indexOfFirst { it.id == item.id }
        return if (idx > 0) ordered[idx - 1] else null
    }

    /** 同目录下一项（优先严格剧集解析，退回目录有序下一项） */
    suspend fun nextInPlaylist(item: MediaItem): MediaItem? {
        nextEpisode(item)?.let { return it }
        val ordered = orderedSiblings(item)
        val idx = ordered.indexOfFirst { it.id == item.id }
        return if (idx >= 0 && idx + 1 < ordered.size) ordered[idx + 1] else null
    }

    // ── 续播 ────────────────────────────────────────────────────────────

    /**
     * 保存播放位置（§8.5）。
     * 位置 < 5s 归一化为 0；≥95% 或剩余 <30s 标记为已看完。
     */
    suspend fun saveProgress(mediaId: Long, positionMs: Long, durationMs: Long) {
        val normalized = ResumeRules.positionToSave(positionMs)
        val finished = ResumeRules.isFinished(normalized, durationMs)
        dao.updateProgress(
            id = mediaId,
            positionMs = if (finished) 0L else normalized,
            playedAt = System.currentTimeMillis(),
            finished = finished
        )
        if (durationMs > 0) dao.updateDuration(mediaId, durationMs)
    }

    /** 进入播放时的起始位置 */
    suspend fun startPosition(mediaId: Long): Long {
        val entity = dao.findById(mediaId) ?: return 0L
        return ResumeRules.startPosition(entity.lastPositionMs, entity.durationMs)
    }

    // ── 写入（扫描器使用）──────────────────────────────────────────────

    suspend fun synchronizeScan(sourceId: String, items: List<MediaEntity>) {
        // An empty MediaStore response can mean revoked/limited access. Preserve
        // the existing conservative behavior instead of treating it as deletion.
        if (items.isEmpty()) return
        dao.synchronizeScan(sourceId, items)
    }

    suspend fun upsertAll(items: List<MediaEntity>): Int = dao.insertAll(items).size

    suspend fun syncMetadata(items: List<MediaEntity>) {
        if (items.isEmpty()) return
        dao.syncMetadataAll(items)
    }

    suspend fun renameLocalRecord(id: Long, newName: String) = dao.updateDisplayName(id, newName)

    suspend fun deleteById(id: Long) = dao.delete(id)

    suspend fun deleteMissing(sourceId: String, alivePaths: List<String>) {
        if (alivePaths.isEmpty()) return
        dao.deleteMissingSafe(sourceId, alivePaths)
    }
}
