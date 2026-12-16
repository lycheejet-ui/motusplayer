package com.motusplayer.source

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.motusplayer.source.subtitle.SubtitleLoader
import java.io.InputStream
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class SubtitleLoaderTest {

    @Test
    fun `readBoundedBytes rejects streams exceeding cap without OOM`() {
        val overCap = object : InputStream() {
            private var remaining = SubtitleLoader.MAX_SUBTITLE_BYTES + 4096

            override fun read(): Int {
                if (remaining <= 0) return -1
                remaining--
                return 'A'.code
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (remaining <= 0) return -1
                val chunk = minOf(len, remaining)
                b.fill('A'.code.toByte(), off, off + chunk)
                remaining -= chunk
                return chunk
            }
        }
        assertNull(SubtitleLoader.readBoundedBytes(overCap, SubtitleLoader.MAX_SUBTITLE_BYTES))
    }

    @Test
    fun `readBoundedBytes reads valid small stream completely`() {
        val sample = "1\n00:00:01,000 --> 00:00:02,000\nhello\n".toByteArray(Charsets.UTF_8)
        val result = SubtitleLoader.readBoundedBytes(sample.inputStream())
        assertNotNull(result)
        assertEquals(sample.size, result!!.size)
    }

    @Test
    fun `cacheKey uses collision-resistant 32-char SHA-256 prefix`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = SubtitleLoader(context)
        val k1 = loader.cacheKey("Aa", 0L, "srt")
        val k2 = loader.cacheKey("BB", 0L, "srt")
        assertNotEquals(k1, k2)
        // "Aa" and "BB" have identical String.hashCode() (2112), SHA-256 distinguishes them
        val hexPart = k1.substringBefore('_')
        assertEquals(32, hexPart.length)
    }

    @Test
    fun `same named subtitles from different sources keep independent cache files`() = kotlinx.coroutines.test.runTest {
        val loader = SubtitleLoader(ApplicationProvider.getApplicationContext<Context>())
        val first = loader.prepare("film.mp4", listOf(com.motusplayer.core.model.SiblingFile("film.srt") {
            "1\n00:00:01,000 --> 00:00:02,000\nfirst".toByteArray()
        })).single()
        val second = loader.prepare("film.mp4", listOf(com.motusplayer.core.model.SiblingFile("film.srt") {
            "1\n00:00:01,000 --> 00:00:02,000\nsecond".toByteArray()
        })).single()
        assertNotEquals(first.uri, second.uri)
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\nfirst", java.io.File(java.net.URI(first.uri)).readText())
    }

    @Test
    fun `prepare propagates cancellation and stops reading later candidates`() = kotlinx.coroutines.test.runTest {
        val loader = SubtitleLoader(ApplicationProvider.getApplicationContext<Context>())
        var readLater = false
        try {
            loader.prepare("film.mp4", listOf(
                com.motusplayer.core.model.SiblingFile("film.srt") { throw kotlinx.coroutines.CancellationException("cancelled") },
                com.motusplayer.core.model.SiblingFile("film.en.srt") { readLater = true; "hello".toByteArray() }
            ))
            org.junit.Assert.fail("cancellation must propagate")
        } catch (_: kotlinx.coroutines.CancellationException) {
            org.junit.Assert.assertFalse(readLater)
        }
    }

    @Test
    fun `one broken subtitle does not prevent loading another`() = kotlinx.coroutines.test.runTest {
        val loader = SubtitleLoader(ApplicationProvider.getApplicationContext<Context>())
        val result = loader.prepare("film.mp4", listOf(
            com.motusplayer.core.model.SiblingFile("film.srt") { throw java.io.IOException("unavailable") },
            com.motusplayer.core.model.SiblingFile("film.en.srt") { "hello".toByteArray() }
        ))
        assertEquals(listOf("film.en.srt"), result.map { it.displayName })
    }

    @Test
    fun `bounded reads accept exact cap and consume only one extra probe byte`() {
        val exact = "abcd".byteInputStream()
        assertEquals("abcd", SubtitleLoader.readBoundedBytes(exact, 4)!!.decodeToString())
        val oversized = "abcdefghij".byteInputStream()
        assertNull(SubtitleLoader.readBoundedBytes(oversized, 4))
        assertEquals(5, oversized.available())
        assertEquals(0, SubtitleLoader.readBoundedBytes("".byteInputStream(), 0)!!.size)
        assertNull(SubtitleLoader.readBoundedBytes("a".byteInputStream(), 0))
    }

    @Test
    fun `bounded reads make progress when provider returns zero from bulk read`() {
        val input = object : InputStream() {
            private val delegate = "hello".byteInputStream()
            override fun read(): Int = delegate.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        }
        assertEquals("hello", SubtitleLoader.readBoundedBytes(input, 5)!!.decodeToString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `bounded reads reject negative caps`() {
        SubtitleLoader.readBoundedBytes("a".byteInputStream(), -1)
    }

    @Test
    fun `encoding overrides keep independently decoded cache entries`() = kotlinx.coroutines.test.runTest {
        val loader = SubtitleLoader(ApplicationProvider.getApplicationContext<Context>())
        val sibling = com.motusplayer.core.model.SiblingFile("film.srt") { byteArrayOf(0xC3.toByte(), 0xA9.toByte()) }
        val utf8 = loader.prepare("film.mp4", listOf(sibling), charsetOverride = "UTF-8").single()
        val latin1 = loader.prepare("film.mp4", listOf(sibling), charsetOverride = "ISO-8859-1").single()
        assertNotEquals(utf8.uri, latin1.uri)
        assertEquals("é", java.io.File(java.net.URI(utf8.uri)).readText())
        assertEquals("Ã©", java.io.File(java.net.URI(latin1.uri)).readText())
    }

    @Test
    fun `concurrent identical preparations publish complete immutable files`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = SubtitleLoader(context)
        val text = "1\n00:00:01,000 --> 00:00:02,000\n" + "hello".repeat(1000)
        val sibling = com.motusplayer.core.model.SiblingFile("film.srt") { text.toByteArray() }
        val jobs = List(16) { async { loader.prepare("film.mp4", listOf(sibling)).single() } }
        val prepared = jobs.map { it.await() }
        assertEquals(1, prepared.map { it.uri }.distinct().size)
        prepared.forEach { assertEquals(text, java.io.File(java.net.URI(it.uri)).readText()) }
        org.junit.Assert.assertTrue(java.io.File(context.cacheDir, "subtitles").listFiles().orEmpty().none { it.extension == "tmp" })
    }
}
