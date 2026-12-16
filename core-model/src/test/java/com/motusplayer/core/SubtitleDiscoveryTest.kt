package com.motusplayer.core

import com.motusplayer.core.model.SubtitleDiscovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PLAYER_SPEC §8.4 / T-014 — 外挂字幕发现规则。
 */
class SubtitleDiscoveryTest {

    private val video = "Movie.2024.1080p.mkv"

    @Test
    fun `完全同名的字幕命中且优先级最高`() {
        val c = SubtitleDiscovery.evaluate(video, "Movie.2024.1080p.srt")
        assertNotNull(c)
        assertEquals(0, c!!.rank)
        assertNull(c.language)
    }

    @Test
    fun `带语言后缀的字幕命中并解析语言`() {
        val c = SubtitleDiscovery.evaluate(video, "Movie.2024.1080p.chs.ass")
        assertNotNull(c)
        assertEquals(1, c!!.rank)
        assertEquals("zh-Hans", c.language)
    }

    @Test
    fun `zh-Hans 后缀被规范化`() {
        val c = SubtitleDiscovery.evaluate(video, "Movie.2024.1080p.zh-Hans.srt")
        assertEquals("zh-Hans", c!!.language)
    }

    @Test
    fun `大小写不敏感`() {
        assertNotNull(SubtitleDiscovery.evaluate(video, "movie.2024.1080p.SRT"))
        assertNotNull(SubtitleDiscovery.evaluate(video, "MOVIE.2024.1080P.srt"))
    }

    @Test
    fun `不支持的扩展名被忽略`() {
        assertNull(SubtitleDiscovery.evaluate(video, "Movie.2024.1080p.txt"))
        assertNull(SubtitleDiscovery.evaluate(video, "Movie.2024.1080p.sub"))
    }

    @Test
    fun `不同视频的字幕不匹配`() {
        assertNull(SubtitleDiscovery.evaluate(video, "Other.Movie.srt"))
    }

    @Test
    fun `排序 同名优先 然后按语言偏好`() {
        val siblings = listOf(
            "Movie.2024.1080p.en.srt",
            "Movie.2024.1080p.srt",
            "Movie.2024.1080p.cht.ass",
            "Movie.2024.1080p.chs.srt",
            "unrelated.txt"
        )
        val ordered = SubtitleDiscovery.findCandidates(video, siblings)

        assertEquals("Movie.2024.1080p.srt", ordered[0].name)        // rank 0
        assertEquals("Movie.2024.1080p.chs.srt", ordered[1].name)     // zh-Hans
        assertEquals("Movie.2024.1080p.cht.ass", ordered[2].name)     // zh-Hant
        assertEquals("Movie.2024.1080p.en.srt", ordered[3].name)      // en
        assertEquals(4, ordered.size)
    }

    @Test
    fun `默认语言偏好为 简中 繁中 英`() {
        assertEquals(
            listOf("zh-Hans", "zh-Hant", "zh", "en"),
            SubtitleDiscovery.DEFAULT_LANGUAGE_PREFERENCE
        )
    }

    @Test
    fun `支持四种字幕扩展名`() {
        assertEquals(
            listOf("srt", "ass", "ssa", "vtt"),
            SubtitleDiscovery.SUPPORTED_EXTENSIONS
        )
    }

    @Test
    fun `非语言标记不会被误认作语言标签`() {
        assertNull(SubtitleDiscovery.normalizeLanguage("v2"))
        assertNull(SubtitleDiscovery.normalizeLanguage("hdr"))
        assertNull(SubtitleDiscovery.normalizeLanguage("sdr"))
        assertNull(SubtitleDiscovery.normalizeLanguage("aac"))
        assertNull(SubtitleDiscovery.normalizeLanguage("dts"))
        assertNull(SubtitleDiscovery.evaluate(video, "Movie.2024.1080p.v2.srt"))
        assertNull(SubtitleDiscovery.evaluate(video, "Movie.2024.1080p.hdr.srt"))
        assertEquals("fr", SubtitleDiscovery.normalizeLanguage("fr"))
        assertEquals("de", SubtitleDiscovery.normalizeLanguage("deu"))
    }
}
