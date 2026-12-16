package com.motusplayer.library.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {

    @Query("SELECT * FROM media WHERE sourceId = :sourceId AND path = :path LIMIT 1")
    suspend fun findByPath(sourceId: String, path: String): MediaEntity?

    @Query("SELECT * FROM media WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): MediaEntity?

    @Query("SELECT * FROM media WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<MediaEntity?>

    /** 继续观看（LIB-01）：未看完优先，按最近播放倒序 */
    @Query(
        """
        SELECT * FROM media
        WHERE lastPositionMs > 0 AND finished = 0
        ORDER BY lastPlayedAt DESC
        LIMIT :limit
        """
    )
    fun observeContinueWatching(limit: Int = 20): Flow<List<MediaEntity>>

    /** 最近添加 */
    @Query("SELECT * FROM media ORDER BY dateAdded DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<MediaEntity>>

    /** 全部本地媒体 */
    @Query("SELECT * FROM media WHERE sourceId = :sourceId ORDER BY dateAdded DESC, id DESC")
    fun observeAllBySource(sourceId: String): Flow<List<MediaEntity>>

    /** 某文件夹下的条目（LIB-02） */
    @Query("SELECT * FROM media WHERE sourceId = :sourceId AND folderPath = :folderPath ORDER BY displayName COLLATE NOCASE ASC")
    fun observeFolder(sourceId: String, folderPath: String): Flow<List<MediaEntity>>

    /** 同目录兄弟文件（剧集连播 / 字幕发现用） */
    @Query("SELECT * FROM media WHERE sourceId = :sourceId AND folderPath = :folderPath")
    suspend fun siblings(sourceId: String, folderPath: String): List<MediaEntity>

    @Query("SELECT * FROM media WHERE sourceId = :sourceId AND folderPath = :folderPath")
    fun observeSiblings(sourceId: String, folderPath: String): Flow<List<MediaEntity>>

    @Query("SELECT DISTINCT folderPath FROM media WHERE sourceId = :sourceId ORDER BY folderPath COLLATE NOCASE ASC")
    fun observeFolders(sourceId: String): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM media WHERE sourceId = :sourceId")
    suspend fun countBySource(sourceId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<MediaEntity>): List<Long>

    @Upsert
    suspend fun upsert(item: MediaEntity): Long

    @Query("UPDATE media SET lastPositionMs = :positionMs, lastPlayedAt = :playedAt, finished = :finished WHERE id = :id")
    suspend fun updateProgress(id: Long, positionMs: Long, playedAt: Long, finished: Boolean)

    @Query("UPDATE media SET durationMs = :durationMs WHERE id = :id")
    suspend fun updateDuration(id: Long, durationMs: Long)

    @Query("UPDATE media SET displayName = :displayName WHERE id = :id")
    suspend fun updateDisplayName(id: Long, displayName: String)

    @Query(
        """
        UPDATE media
        SET displayName = :displayName,
            folderPath = :folderPath,
            mimeType = :mimeType,
            sizeBytes = :sizeBytes,
            durationMs = :durationMs,
            width = :width,
            height = :height,
            dateAdded = :dateAdded
        WHERE sourceId = :sourceId AND path = :path
        """
    )
    suspend fun updateMetadataByPath(
        sourceId: String,
        path: String,
        displayName: String,
        folderPath: String,
        mimeType: String?,
        sizeBytes: Long,
        durationMs: Long,
        width: Int,
        height: Int,
        dateAdded: Long
    )

    @Query("SELECT path FROM media WHERE sourceId = :sourceId")
    suspend fun pathsBySource(sourceId: String): List<String>

    @Query("DELETE FROM media WHERE sourceId = :sourceId AND path IN (:paths)")
    suspend fun deleteByPaths(sourceId: String, paths: List<String>)

    @Transaction
    suspend fun deleteMissingSafe(sourceId: String, alivePaths: Collection<String>) {
        val aliveSet = alivePaths.toHashSet()
        val toDelete = pathsBySource(sourceId).filter { it !in aliveSet }
        toDelete.chunked(500).forEach { chunk -> deleteByPaths(sourceId, chunk) }
    }

    @Transaction
    suspend fun syncMetadataAll(items: List<MediaEntity>) {
        items.forEach { item ->
            updateMetadataByPath(
                sourceId = item.sourceId,
                path = item.path,
                displayName = item.displayName,
                folderPath = item.folderPath,
                mimeType = item.mimeType,
                sizeBytes = item.sizeBytes,
                durationMs = item.durationMs,
                width = item.width,
                height = item.height,
                dateAdded = item.dateAdded
            )
        }
    }

    /** Publish one scan atomically so observers never see a partially updated library. */
    @Transaction
    suspend fun synchronizeScan(sourceId: String, items: List<MediaEntity>) {
        require(items.all { it.sourceId == sourceId }) { "Scan contains a different media source" }
        insertAll(items)
        syncMetadataAll(items)
        deleteMissingSafe(sourceId, items.map { it.path })
    }

    @Query("DELETE FROM media WHERE sourceId = :sourceId AND path NOT IN (:alivePaths)")
    suspend fun deleteMissing(sourceId: String, alivePaths: List<String>)

    @Query("DELETE FROM media WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface SourceDao {

    @Query("SELECT * FROM source ORDER BY displayName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM source")
    suspend fun all(): List<SourceEntity>

    @Query("SELECT * FROM source WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): SourceEntity?

    @Upsert
    suspend fun upsert(source: SourceEntity)

    @Query("DELETE FROM source WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface PrefsDao {

    @Query("SELECT * FROM file_prefs WHERE mediaId = :mediaId LIMIT 1")
    suspend fun filePrefs(mediaId: Long): FilePrefsEntity?

    @Query("SELECT * FROM file_prefs WHERE mediaId = :mediaId LIMIT 1")
    fun observeFilePrefs(mediaId: Long): Flow<FilePrefsEntity?>

    @Upsert
    suspend fun upsertFilePrefs(prefs: FilePrefsEntity)

    @Query("SELECT * FROM folder_prefs WHERE sourceIdPath = :key LIMIT 1")
    suspend fun folderPrefs(key: String): FolderPrefsEntity?

    @Query("SELECT * FROM folder_prefs WHERE sourceIdPath = :key LIMIT 1")
    fun observeFolderPrefs(key: String): Flow<FolderPrefsEntity?>

    @Upsert
    suspend fun upsertFolderPrefs(prefs: FolderPrefsEntity)

    @Query("DELETE FROM file_prefs WHERE mediaId = :mediaId")
    suspend fun clearFilePrefs(mediaId: Long)

    @Query("DELETE FROM folder_prefs WHERE sourceIdPath = :key")
    suspend fun clearFolderPrefs(key: String)
}
