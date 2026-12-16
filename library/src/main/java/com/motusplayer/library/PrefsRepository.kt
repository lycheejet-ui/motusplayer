package com.motusplayer.library

import android.content.Context
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EffectivePrefs
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.FilePrefs
import com.motusplayer.core.model.FolderPrefs
import com.motusplayer.core.model.GlobalSettings
import com.motusplayer.core.model.resolveEffective
import com.motusplayer.library.db.FilePrefsEntity
import com.motusplayer.library.db.FolderPrefsEntity
import com.motusplayer.library.db.MotusDatabase
import com.motusplayer.library.db.PrefsDao

/**
 * 文件 / 文件夹偏好覆盖的持久化（LIB-04）。
 *
 * 领域类型在 `core-model`（[FilePrefs] / [FolderPrefs]），
 * 这里负责 Room 实体与领域对象的双向映射，并调用纯函数 [resolveEffective]。
 */
class PrefsRepository(private val dao: PrefsDao) {

    constructor(context: Context) : this(MotusDatabase.get(context).prefsDao())

    suspend fun filePrefs(mediaId: Long): FilePrefs? = dao.filePrefs(mediaId)?.toDomain()

    suspend fun folderPrefs(sourceId: String, folderPath: String): FolderPrefs? =
        dao.folderPrefs(FolderPrefsEntity.key(sourceId, folderPath))?.toDomain()

    /** 三层解析（§6.4） */
    suspend fun effective(mediaId: Long, sourceId: String, folderPath: String, global: GlobalSettings): EffectivePrefs =
        resolveEffective(
            file = filePrefs(mediaId),
            folder = folderPrefs(sourceId, folderPath),
            global = global
        )

    suspend fun saveFilePrefs(mediaId: Long, prefs: FilePrefs) {
        dao.upsertFilePrefs(prefs.toEntity(mediaId))
    }

    suspend fun saveFolderPrefs(sourceId: String, folderPath: String, prefs: FolderPrefs) {
        dao.upsertFolderPrefs(prefs.toEntity(FolderPrefsEntity.key(sourceId, folderPath)))
    }

    suspend fun clearFilePrefs(mediaId: Long) = dao.clearFilePrefs(mediaId)

    suspend fun clearFolderPrefs(sourceId: String, folderPath: String) =
        dao.clearFolderPrefs(FolderPrefsEntity.key(sourceId, folderPath))

    // ── 映射 ────────────────────────────────────────────────────────────

    private fun FilePrefsEntity.toDomain() = FilePrefs(
        engine = engine.toEngine(),
        decoder = decoder.toDecoder(),
        speed = speed,
        audioLang = audioLang,
        subtitleLang = subtitleLang,
        subtitleDelayMs = subtitleDelayMs,
        audioDelayMs = audioDelayMs,
        aspectMode = aspectMode.toAspect()
    )

    private fun FilePrefs.toEntity(mediaId: Long) = FilePrefsEntity(
        mediaId = mediaId,
        engine = engine?.name,
        decoder = decoder?.name,
        speed = speed,
        audioLang = audioLang,
        subtitleLang = subtitleLang,
        subtitleDelayMs = subtitleDelayMs,
        audioDelayMs = audioDelayMs,
        aspectMode = aspectMode?.name
    )

    private fun FolderPrefsEntity.toDomain() = FolderPrefs(
        engine = engine.toEngine(),
        decoder = decoder.toDecoder(),
        speed = speed,
        audioLang = audioLang,
        subtitleLang = subtitleLang,
        subtitleDelayMs = subtitleDelayMs,
        audioDelayMs = audioDelayMs,
        aspectMode = aspectMode.toAspect(),
        lastEpisodeMediaId = lastEpisodeMediaId
    )

    private fun FolderPrefs.toEntity(key: String) = FolderPrefsEntity(
        sourceIdPath = key,
        engine = engine?.name,
        decoder = decoder?.name,
        speed = speed,
        audioLang = audioLang,
        subtitleLang = subtitleLang,
        subtitleDelayMs = subtitleDelayMs,
        audioDelayMs = audioDelayMs,
        aspectMode = aspectMode?.name,
        lastEpisodeMediaId = lastEpisodeMediaId
    )

    private fun String?.toEngine(): EngineKind? =
        this?.let { runCatching { EngineKind.valueOf(it) }.getOrNull() }

    private fun String?.toDecoder(): DecoderMode? =
        this?.let { runCatching { DecoderMode.valueOf(it) }.getOrNull() }

    private fun String?.toAspect(): AspectMode? =
        this?.let { runCatching { AspectMode.valueOf(it) }.getOrNull() }
}
