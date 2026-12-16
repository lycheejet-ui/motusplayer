package com.motusplayer.library.scan

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.motusplayer.library.LOCAL_SOURCE_ID
import com.motusplayer.library.MediaRepository
import com.motusplayer.library.db.MediaEntity
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * MediaStore 快速索引（SRC-01 / T-020）。
 *
 * 选择 MediaStore 而非遍历 SAF 目录的原因（§12 陷阱 4）：
 * `DocumentFile` 遍历大目录极慢，而 MediaStore 由系统维护索引，毫秒级返回。
 * SAF tree 授权仅用于"字幕同目录访问"与"用户显式选择的目录"。
 */
class MediaStoreScanner(
    private val context: Context,
    private val repository: MediaRepository
) {

    /**
     * 全量扫描视频（增量更新：已存在的 path 由唯一索引忽略，缺失的删除）。
     * @return 本次索引到的条目数
     */
    suspend fun scan(): Int = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val items = queryVideos()
            currentCoroutineContext().ensureActive()
            repository.synchronizeScan(LOCAL_SOURCE_ID, items)
            items.size
        }
    }

    internal fun queryVideos(): List<MediaEntity> {
        val useRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        @Suppress("DEPRECATION")
        val pathColumn = if (useRelativePath) {
            MediaStore.Video.Media.RELATIVE_PATH
        } else {
            MediaStore.Video.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            pathColumn,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED
        )

        val result = mutableListOf<MediaEntity>()
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

        val cursor = context.contentResolver.query(
            collection, projection, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC"
        ) ?: throw IOException("MediaStore returned no cursor")

        cursor.use { c ->
            val idIdx = c.getColumnIndex(MediaStore.Video.Media._ID)
            val nameIdx = c.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
            check(idIdx >= 0 && nameIdx >= 0) { "MediaStore omitted required video columns" }

            val durIdx = c.getColumnIndex(MediaStore.Video.Media.DURATION)
            val sizeIdx = c.getColumnIndex(MediaStore.Video.Media.SIZE)
            val pathIdx = c.getColumnIndex(pathColumn)
            val mimeIdx = c.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
            val widthIdx = c.getColumnIndex(MediaStore.Video.Media.WIDTH)
            val heightIdx = c.getColumnIndex(MediaStore.Video.Media.HEIGHT)
            val addedIdx = c.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)

            while (c.moveToNext()) {
                val id = c.getLong(idIdx)
                val name = c.getString(nameIdx) ?: continue
                val duration = if (durIdx >= 0) c.getLong(durIdx) else 0L
                if (duration <= 0L) continue     // 过滤无效条目

                val contentUri = ContentUris.withAppendedId(collection, id).toString()
                val folderPath = if (pathIdx < 0) {
                    "/"
                } else if (useRelativePath) {
                    val relative = (c.getString(pathIdx) ?: "").trimEnd('/')
                    if (relative.isBlank()) "/" else "/$relative"
                } else {
                    normalizeFolderPathFromData(c.getString(pathIdx))
                }

                result += MediaEntity(
                    sourceId = LOCAL_SOURCE_ID,
                    path = contentUri,
                    displayName = name,
                    folderPath = folderPath,
                    mimeType = if (mimeIdx >= 0) c.getString(mimeIdx) else null,
                    sizeBytes = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L,
                    durationMs = duration,
                    width = if (widthIdx >= 0) c.getInt(widthIdx) else 0,
                    height = if (heightIdx >= 0) c.getInt(heightIdx) else 0,
                    dateAdded = if (addedIdx >= 0) c.getLong(addedIdx) * 1000L else 0L,
                    lastPlayedAt = 0L
                )
            }
        }
        return result
    }

    internal companion object {
        // Home refresh and WorkManager can otherwise publish snapshots out of order.
        private val scanMutex = Mutex()

        @Suppress("DEPRECATION")
        internal fun normalizeFolderPathFromData(dataPath: String?): String {
            if (dataPath.isNullOrBlank()) return "/"
            val normalized = dataPath.replace('\\', '/')
            val parent = normalized.substringBeforeLast('/', "")
            if (parent.isBlank()) return "/"

            val extRoot = runCatching {
                Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
            }.getOrNull()

            val roots = buildList {
                if (!extRoot.isNullOrBlank()) add(extRoot)
                add("/storage/emulated/0")
                add("/sdcard")
            }

            var stripped = parent
            for (root in roots) {
                if (stripped == root) {
                    return "/"
                }
                if (stripped.startsWith("$root/")) {
                    stripped = stripped.removePrefix(root)
                    break
                }
            }
            val clean = stripped.trim('/')
            return if (clean.isBlank()) "/" else "/$clean"
        }
    }
}
