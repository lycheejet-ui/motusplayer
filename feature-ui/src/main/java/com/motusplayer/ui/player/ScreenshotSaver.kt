package com.motusplayer.ui.player

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import com.motusplayer.core.model.ImageData
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 截图落库（VID-05）。
 *
 * API 29+ 通过 MediaStore `IS_PENDING` 原子写入（无需 `WRITE_EXTERNAL_STORAGE`）；
 * API 26–28 依赖 `WRITE_EXTERNAL_STORAGE (maxSdkVersion=28)` 写入公共相册。
 */
object ScreenshotSaver {

    suspend fun save(context: Context, image: ImageData, baseName: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val timestamp = System.currentTimeMillis()
                val fileName = "motus_${sanitize(baseName)}_$timestamp.jpg"

                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.DATE_ADDED, timestamp / 1000)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Motus Player")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }

                val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }

                val uri = context.contentResolver.insert(collection, values)
                    ?: throw IOException("insert 失败")

                try {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(image.bytes) }
                        ?: throw IOException("openOutputStream 失败")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        context.contentResolver.update(uri, values, null, null)
                    }
                } catch (t: Throwable) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    throw t
                }
                true
            }.getOrDefault(false)
        }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^a-zA-Z0-9_\\-\\u4e00-\\u9fa5]"), "_").take(40)
}
