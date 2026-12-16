package com.motusplayer.library

import com.motusplayer.library.db.MediaEntity

/** 本地媒体源固定 ID（MediaStore 索引） */
const val LOCAL_SOURCE_ID = "local"

/**
 * 面向 UI / 播放层的媒体条目。
 *
 * [path] 对本地源是 `content://` URI（D-06 允许内核直接消费），
 * 对远端源是 VFS 内的相对路径。
 */
data class MediaItem(
    val id: Long,
    val sourceId: String,
    val path: String,
    val displayName: String,
    val folderPath: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val dateAdded: Long = 0,
    val lastPositionMs: Long,
    val finished: Boolean,
    val lastPlayedAt: Long
) {
    val isLocal: Boolean get() = sourceId == LOCAL_SOURCE_ID

    /** 直接交给内核的 URI（远端需先经回环服务注册） */
    val playableUri: String get() = path

    /** 分辨率标签（如 4K / 1080p / 720p） */
    val resolutionLabel: String?
        get() {
            if (width <= 0 || height <= 0) return null
            val shortSide = minOf(width, height)
            val longSide = maxOf(width, height)
            return when {
                shortSide >= 2160 || longSide >= 3840 -> "4K"
                shortSide >= 1440 || longSide >= 2560 -> "1440p"
                shortSide >= 1080 || longSide >= 1920 -> "1080p"
                shortSide >= 720 || longSide >= 1280 -> "720p"
                shortSide >= 480 -> "480p"
                else -> "${shortSide}p"
            }
        }
}

fun MediaEntity.toItem(): MediaItem = MediaItem(
    id = id,
    sourceId = sourceId,
    path = path,
    displayName = displayName,
    folderPath = folderPath,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    durationMs = durationMs,
    width = width,
    height = height,
    dateAdded = dateAdded,
    lastPositionMs = lastPositionMs,
    finished = finished,
    lastPlayedAt = lastPlayedAt
)
