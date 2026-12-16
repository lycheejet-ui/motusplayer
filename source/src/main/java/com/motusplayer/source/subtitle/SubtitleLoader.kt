package com.motusplayer.source.subtitle

import android.content.Context
import android.net.Uri
import android.util.Log
import com.motusplayer.core.model.PreparedSubtitle
import com.motusplayer.core.model.SiblingFile
import com.motusplayer.core.model.SubtitleDiscovery
import com.motusplayer.core.model.SubtitleEncoding
import com.motusplayer.core.model.SubtitleTimeline
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Discovers, decodes and shifts external subtitles into immutable UTF-8 cache files. */
class SubtitleLoader(private val context: Context) {

    suspend fun prepare(
        videoName: String,
        siblings: List<SiblingFile>,
        languagePreference: List<String> = SubtitleDiscovery.DEFAULT_LANGUAGE_PREFERENCE,
        delayMs: Long = 0L,
        charsetOverride: String? = null,
        maxCandidates: Int = 3
    ): List<PreparedSubtitle> = withContext(Dispatchers.IO) {
        val candidates = SubtitleDiscovery.findCandidates(
            videoFileName = videoName,
            siblingNames = siblings.map { it.name },
            languagePreference = languagePreference
        ).take(maxCandidates)
        val result = mutableListOf<PreparedSubtitle>()
        for (candidate in candidates) {
            currentCoroutineContext().ensureActive()
            val sibling = siblings.firstOrNull { it.name == candidate.name } ?: continue
            val prepared = try {
                prepareBytes(candidate.name, sibling.readBytes(), delayMs, charsetOverride)
                    ?.copy(language = candidate.language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not prepare sibling subtitle", e)
                null
            }
            if (prepared != null) result += prepared
        }
        result
    }

    suspend fun prepareFromUri(
        uri: Uri,
        displayName: String,
        delayMs: Long = 0L,
        charsetOverride: String? = null
    ): PreparedSubtitle? = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use {
                readBoundedBytes(it)
            } ?: return@withContext null
            currentCoroutineContext().ensureActive()
            prepareBytes(displayName, bytes, delayMs, charsetOverride)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not prepare selected subtitle", e)
            null
        }
    }

    private fun prepareBytes(
        displayName: String,
        bytes: ByteArray,
        delayMs: Long,
        charsetOverride: String?
    ): PreparedSubtitle? {
        if (bytes.isEmpty() || bytes.size > MAX_SUBTITLE_BYTES) return null
        val guess = SubtitleEncoding.detect(bytes, charsetOverride)
        val raw = SubtitleEncoding.decode(bytes, guess.charset)
        val extension = displayName.substringAfterLast('.', "srt").lowercase()
            .takeIf { it in SUBTITLE_EXTENSIONS } ?: "srt"
        val utf8 = SubtitleTimeline.shift(raw, extension, delayMs).toByteArray(Charsets.UTF_8)
        val cacheDir = File(context.cacheDir, "subtitles").apply { mkdirs() }
        // Content identity prevents same-name files, edited files and encoding overrides
        // from replacing a subtitle that another engine is still reading.
        val outFile = File(cacheDir, cacheKey(displayName, delayMs, extension, utf8))
        if (!outFile.isFile) {
            val temporary = File.createTempFile(".subtitle-", ".tmp", cacheDir)
            try {
                temporary.writeBytes(utf8)
                Files.move(temporary.toPath(), outFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temporary.delete()
            }
        }
        return PreparedSubtitle(displayName, null, Uri.fromFile(outFile).toString(), guess.charset)
    }

    fun clearCache() {
        runCatching { File(context.cacheDir, "subtitles").deleteRecursively() }
    }

    internal fun cacheKey(name: String, delayMs: Long, extension: String, content: ByteArray = byteArrayOf()): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(name.toByteArray(Charsets.UTF_8))
        digest.update(0.toByte())
        val hex = digest.digest(content).take(16).joinToString("") { "%02x".format(it) }
        return "${hex}_${delayMs}.$extension"
    }

    companion object {
        private const val TAG = "SubtitleLoader"
        private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")
        const val MAX_SUBTITLE_BYTES: Int = 10 * 1024 * 1024

        /** Reads at most the cap plus one probe byte; the caller owns the stream. */
        fun readBoundedBytes(input: InputStream, maxBytes: Int = MAX_SUBTITLE_BYTES): ByteArray? {
            require(maxBytes >= 0) { "maxBytes must be non-negative" }
            val buffer = ByteArray(8 * 1024)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val requested = minOf(buffer.size.toLong(), maxBytes.toLong() - total + 1).toInt()
                val n = input.read(buffer, 0, requested)
                if (n < 0) break
                if (n == 0) {
                    // Some providers return zero from bulk reads. Make progress instead
                    // of spinning forever; single-byte reads retain InputStream semantics.
                    val next = input.read()
                    if (next < 0) break
                    if (total == maxBytes) return null
                    out.write(next)
                    total++
                } else {
                    if (n > maxBytes - total) return null
                    total += n
                    out.write(buffer, 0, n)
                }
            }
            return out.toByteArray()
        }
    }
}
