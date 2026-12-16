package com.motusplayer.library

import android.content.Context
import android.net.Uri
import com.motusplayer.core.model.PreparedSubtitle
import com.motusplayer.core.model.SubtitleDiscovery
import com.motusplayer.library.scan.LocalSiblingSource
import com.motusplayer.source.subtitle.SubtitleLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 字幕门面（SUB-01/02/04）。
 *
 * 存在的意义：`feature-ui` 按 §5.2 不允许直接依赖 `:source`，
 * 因此由 `:library`（已经依赖 source）暴露一个面向"媒体条目"的入口。
 */
class SubtitleFacade(private val context: Context) {

    private val loader = SubtitleLoader(context)
    private val siblingSource = LocalSiblingSource(context)

    /**
     * 为本地媒体准备外挂字幕。
     * 远端源的字幕发现未交付，直接返回空（见 docs/V2_NOTES.md §M3）。
     */
    suspend fun prepareFor(
        item: MediaItem,
        delayMs: Long = 0L,
        charsetOverride: String? = null,
        languagePreference: List<String> = SubtitleDiscovery.DEFAULT_LANGUAGE_PREFERENCE
    ): List<PreparedSubtitle> = withContext(Dispatchers.IO) {
        if (!item.isLocal) return@withContext emptyList()
        try {
            val siblings = siblingSource.siblings(item.folderPath)
            loader.prepare(
                videoName = item.displayName,
                siblings = siblings,
                languagePreference = languagePreference,
                delayMs = delayMs,
                charsetOverride = charsetOverride
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun prepareExternalUri(
        uriString: String,
        displayName: String,
        delayMs: Long = 0L,
        charsetOverride: String? = null
    ): PreparedSubtitle? = loader.prepareFromUri(
        uri = Uri.parse(uriString),
        displayName = displayName,
        delayMs = delayMs,
        charsetOverride = charsetOverride
    )

    fun clearCache() = loader.clearCache()
}
