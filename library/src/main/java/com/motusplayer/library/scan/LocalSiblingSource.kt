package com.motusplayer.library.scan

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import com.motusplayer.core.model.SiblingFile
import com.motusplayer.source.subtitle.SubtitleLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 本地文件的同目录兄弟列表（供字幕发现使用）。
 *
 * 用 MediaStore.Files 查询而不是 DocumentFile 遍历（§12 陷阱 4）：
 * 后者在大目录下极慢，而 MediaStore 已有索引。
 */
class LocalSiblingSource(private val context: Context) {

    suspend fun siblings(folderPath: String): List<SiblingFile> = withContext(Dispatchers.IO) {
        val useRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val collection = if (useRelativePath) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

        val normalizedFolder = folderPath.trim('/').let { if (it.isEmpty()) "/" else "/$it" }
        val relative = folderPath.trim('/').let { if (it.isEmpty()) "" else "$it/" }

        @Suppress("DEPRECATION")
        val projection = if (useRelativePath) {
            arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME
            )
        } else {
            arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATA
            )
        }

        @Suppress("DEPRECATION")
        val selection = if (useRelativePath) {
            "${MediaStore.Files.FileColumns.RELATIVE_PATH} = ?"
        } else if (normalizedFolder == "/") {
            null
        } else {
            "${MediaStore.Files.FileColumns.DATA} LIKE ?"
        }

        val args = if (useRelativePath) {
            arrayOf(relative)
        } else if (normalizedFolder == "/") {
            null
        } else {
            arrayOf("%$normalizedFolder/%")
        }

        val result = mutableListOf<SiblingFile>()
        val cursor = runCatching {
            context.contentResolver.query(collection, projection, selection, args, null)
        }.getOrNull() ?: return@withContext emptyList()

        cursor.use { c ->
            val idIdx = c.getColumnIndex(MediaStore.Files.FileColumns._ID)
            val nameIdx = c.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
            if (idIdx < 0 || nameIdx < 0) return@withContext emptyList()

            @Suppress("DEPRECATION")
            val dataIdx = if (useRelativePath) -1 else c.getColumnIndex(MediaStore.Files.FileColumns.DATA)

            while (c.moveToNext()) {
                val id = c.getLong(idIdx)
                val name = c.getString(nameIdx) ?: continue
                if (!useRelativePath && dataIdx >= 0) {
                    val rowFolder = MediaStoreScanner.normalizeFolderPathFromData(c.getString(dataIdx))
                    if (rowFolder != normalizedFolder) continue
                }

                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext !in SUBTITLE_EXTENSIONS) continue

                val uri = ContentUris.withAppendedId(collection, id)
                result += SiblingFile(name) {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use {
                            SubtitleLoader.readBoundedBytes(it, SubtitleLoader.MAX_SUBTITLE_BYTES)
                        } ?: ByteArray(0)
                    }
                }
            }
        }
        result
    }

    private companion object {
        val SUBTITLE_EXTENSIONS = setOf("srt", "ass", "ssa", "vtt")
    }
}
