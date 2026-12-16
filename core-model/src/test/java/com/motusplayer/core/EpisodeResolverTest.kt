package com.motusplayer.core

import com.motusplayer.core.model.EpisodePattern
import com.motusplayer.core.model.EpisodeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PLAYER_SPEC §8.6 / T-023 — 剧集识别用例。
 */
class EpisodeResolverTest {

    @Test
    fun `S01E02 形式`() {
        val info = EpisodeResolver.parseStrict("Show.Name.S01E02.1080p.mkv")
        assertNotNull(info)
        assertEquals(1, info!!.season)
        assertEquals(2, info.episode)
        assertEquals(EpisodePattern.SXXEXX, info.pattern)
    }

    @Test
    fun `小写 s01e12 形式`() {
        val info = EpisodeResolver.parseStrict("show.s01e12.web-dl.mp4")
        assertEquals(1, info!!.season)
        assertEquals(12, info.episode)
    }

    @Test
    fun `中文 第12集 形式`() {
        val info = EpisodeResolver.parseStrict("某动画 第12集 1080p.mp4")
        assertEquals(null, info!!.season)
        assertEquals(12, info.episode)
        assertEquals(EpisodePattern.CJK_EPISODE, info.pattern)
    }

    @Test
    fun `中文 第 3 话 形式`() {
        val info = EpisodeResolver.parseStrict("剧名 第 3 话.mkv")
        assertEquals(3, info!!.episode)
    }

    @Test
    fun `EP03 形式`() {
        val info = EpisodeResolver.parseStrict("Series EP03.mkv")
        assertEquals(3, info!!.episode)
        assertEquals(EpisodePattern.EP_PREFIX, info.pattern)
    }

    @Test
    fun `1080p 与 x265 不会被当成集数`() {
        // 严格规则不应命中
        assertNull(EpisodeResolver.parseStrict("Movie.1080p.x265.mkv"))
        // 孤立数字规则也必须剥离干扰项
        assertNull(EpisodeResolver.parseBare("Movie.1080p.x265.mkv"))
        assertNull(EpisodeResolver.parseBare("Movie.2160p.HEVC.10bit.mkv"))
    }

    @Test
    fun `年份不会被当成集数`() {
        assertNull(EpisodeResolver.parseBare("Blade.Runner.2049.2017.mkv"))
    }

    @Test
    fun `孤立数字规则命中真实集号`() {
        val info = EpisodeResolver.parseBare("动画 07 [1080p].mkv")
        assertEquals(7, info!!.episode)
        assertEquals(EpisodePattern.BARE_NUMBER, info.pattern)
    }

    @Test
    fun `同目录不足 3 个文件时不启用孤立数字规则`() {
        val names = listOf("a 01.mkv", "b 02.mkv")
        val resolved = EpisodeResolver.resolveDirectory(names)
        assertEquals(0, resolved.size)
    }

    @Test
    fun `同目录 3 个以上文件时启用孤立数字规则`() {
        val names = listOf("动画 01.mkv", "动画 02.mkv", "动画 03.mkv", "动画 04.mkv", "花絮 1080p.mkv")
        val resolved = EpisodeResolver.resolveDirectory(names)
        assertEquals(4, resolved.size)
        assertEquals(1, resolved["动画 01.mkv"]?.episode)
        assertEquals(2, resolved["动画 02.mkv"]?.episode)
        assertEquals(3, resolved["动画 03.mkv"]?.episode)
        assertEquals(4, resolved["动画 04.mkv"]?.episode)
        assertNull(resolved["花絮 1080p.mkv"])
    }

    @Test
    fun `混合目录下 S01E02 不会被回退规则误解成第一集`() {
        val names = listOf("Show.S01E02.mkv", "Show.S01E03.mkv", "04.mkv", "05.mkv", "06.mkv")
        val resolved = EpisodeResolver.resolveDirectory(names)
        assertEquals(1, resolved["Show.S01E02.mkv"]?.season)
        assertEquals(2, resolved["Show.S01E02.mkv"]?.episode)
        assertEquals(3, resolved["Show.S01E03.mkv"]?.episode)
        assertEquals(4, resolved["04.mkv"]?.episode)
    }

    @Test
    fun `跨季或混入无季标记文件时拒绝自动连播`() {
        val names = listOf("Show.S01E01.mkv", "Show.S01E02.mkv", "04.mkv", "05.mkv", "06.mkv")
        assertEquals("Show.S01E02.mkv", EpisodeResolver.nextEpisode("Show.S01E01.mkv", names))
        assertNull(EpisodeResolver.nextEpisode("Show.S01E02.mkv", names))
    }

    @Test
    fun `连播返回下一集`() {
        val names = listOf(
            "Show.S01E01.mkv",
            "Show.S01E02.mkv",
            "Show.S01E03.mkv"
        )
        assertEquals("Show.S01E02.mkv", EpisodeResolver.nextEpisode("Show.S01E01.mkv", names))
        assertEquals("Show.S01E03.mkv", EpisodeResolver.nextEpisode("Show.S01E02.mkv", names))
    }

    @Test
    fun `最后一集没有下一集`() {
        val names = listOf("Show.S01E01.mkv", "Show.S01E02.mkv")
        assertNull(EpisodeResolver.nextEpisode("Show.S01E02.mkv", names))
    }

    @Test
    fun `中文集号连播`() {
        val names = listOf("剧 第1集.mp4", "剧 第2集.mp4", "剧 第10集.mp4")
        assertEquals("剧 第2集.mp4", EpisodeResolver.nextEpisode("剧 第1集.mp4", names))
        // 第2集之后应是第10集（按数值排序，而非字典序）
        assertEquals("剧 第10集.mp4", EpisodeResolver.nextEpisode("剧 第2集.mp4", names))
    }
}
