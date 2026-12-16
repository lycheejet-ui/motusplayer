package com.motusplayer.library.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 媒体源（PLAYER_SPEC §6.3）。
 * [credentialRef] 指向加密存储中的条目，**不存明文**（D-10）。
 */
@Entity(tableName = "source")
data class SourceEntity(
    @PrimaryKey val id: String,
    /** LOCAL_SAF | WEBDAV（SMB / SFTP 未交付，见 docs/V2_NOTES.md） */
    val type: String,
    val displayName: String,
    val host: String? = null,
    val port: Int? = null,
    val username: String? = null,
    val credentialRef: String? = null,
    /** SAF tree uri 或远端根路径 */
    val rootPath: String
)

/**
 * 媒体条目。
 *
 * 在 §6.3 基础上补充 `displayName` / `folderPath` / `mimeType`：
 * 列表与同目录字幕发现需要它们，避免每次回查文件系统。
 */
@Entity(
    tableName = "media",
    indices = [Index(value = ["sourceId", "path"], unique = true)]
)
data class MediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: String,
    val path: String,
    val displayName: String,
    val folderPath: String,
    val mimeType: String? = null,
    val sizeBytes: Long = 0,
    val durationMs: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val dateAdded: Long = 0,
    val lastPositionMs: Long = 0,
    val lastPlayedAt: Long = 0,
    val finished: Boolean = false
)

/** 单文件覆盖；所有字段可空，null = 沿用上层（§6.4） */
@Entity(tableName = "file_prefs")
data class FilePrefsEntity(
    @PrimaryKey val mediaId: Long,
    val engine: String? = null,
    val decoder: String? = null,
    val speed: Float? = null,
    val audioLang: String? = null,
    val subtitleLang: String? = null,
    val subtitleDelayMs: Long? = null,
    val audioDelayMs: Long? = null,
    val aspectMode: String? = null
)

/** 文件夹覆盖；主键为 `"$sourceId|$folderPath"` */
@Entity(tableName = "folder_prefs")
data class FolderPrefsEntity(
    @PrimaryKey val sourceIdPath: String,
    val engine: String? = null,
    val decoder: String? = null,
    val speed: Float? = null,
    val audioLang: String? = null,
    val subtitleLang: String? = null,
    val subtitleDelayMs: Long? = null,
    val audioDelayMs: Long? = null,
    val aspectMode: String? = null,
    /** 剧集连播进度（LIB-03） */
    val lastEpisodeMediaId: Long? = null
) {
    companion object {
        fun key(sourceId: String, folderPath: String): String = "$sourceId|$folderPath"
    }
}
