package com.motusplayer.core

import com.motusplayer.core.model.TrackEntry
import com.motusplayer.core.model.TrackKey
import com.motusplayer.core.model.TrackMatching
import com.motusplayer.core.model.TrackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PLAYER_SPEC §6.2 / T-042 — 跨内核 TrackKey 匹配。
 */
class TrackMatchingTest {

    private fun entry(
        type: TrackType = TrackType.AUDIO,
        lang: String? = null,
        label: String? = null,
        codec: String? = null,
        index: Int = 0,
        id: String = "id-$index"
    ) = TrackEntry(TrackKey(type, lang, label, codec, index), selected = false, engineId = id)

    @Test
    fun `优先按 language + label + codec 匹配`() {
        val desired = TrackKey(TrackType.AUDIO, "zh", "国语", "aac", 1)
        val candidates = listOf(
            entry(lang = "en", label = "English", codec = "aac", index = 0, id = "en"),
            entry(lang = "zh", label = "国语", codec = "aac", index = 1, id = "zh")
        )
        assertEquals("zh", TrackMatching.match(desired, candidates)?.engineId)
    }

    @Test
    fun `codec 不同时回退到 language + index`() {
        val desired = TrackKey(TrackType.AUDIO, "zh", "国语", "aac", 1)
        val candidates = listOf(
            entry(lang = "en", index = 0, id = "en"),
            entry(lang = "zh", label = "粤语", codec = "ac3", index = 1, id = "zh-ac3")
        )
        assertEquals("zh-ac3", TrackMatching.match(desired, candidates)?.engineId)
    }

    @Test
    fun `语言不匹配时按 indexInType 兜底`() {
        val desired = TrackKey(TrackType.AUDIO, "zh", null, null, 2)
        val candidates = listOf(
            entry(lang = "en", index = 0, id = "a"),
            entry(lang = "ja", index = 1, id = "b"),
            entry(lang = "fr", index = 2, id = "c")
        )
        assertEquals("c", TrackMatching.match(desired, candidates)?.engineId)
    }

    @Test
    fun `类型不同不参与匹配`() {
        val desired = TrackKey(TrackType.SUBTITLE, "zh", null, null, 0)
        val candidates = listOf(entry(type = TrackType.AUDIO, lang = "zh", index = 0))
        assertNull(TrackMatching.match(desired, candidates))
    }

    @Test
    fun `语言标签规范化保留完整标签`() {
        assertEquals("zh-cn", TrackMatching.normalizeLanguage("zh_CN"))
        assertEquals("zh-hans", TrackMatching.normalizeLanguage("ZH-Hans"))
        assertEquals("en-us", TrackMatching.normalizeLanguage("en-US"))
        assertNull(TrackMatching.normalizeLanguage(null))
        assertNull(TrackMatching.normalizeLanguage("  "))
    }

    @Test
    fun `主语言提取`() {
        assertEquals("zh", TrackMatching.primaryLanguage("zh-Hans"))
        assertEquals("zh", TrackMatching.primaryLanguage("zh_CN"))
        assertEquals("en", TrackMatching.primaryLanguage("en"))
        assertNull(TrackMatching.primaryLanguage(null))
    }

    @Test
    fun `同主语言但索引不同时回退到规则3按索引命中`() {
        // 期望 zh-CN(index 0)，候选 zh-Hans 在 index 1：规则 ② 要求主语言与索引同时匹配，故回退规则 ③ 命中 index 0
        val desired = TrackKey(TrackType.AUDIO, "zh-CN", null, null, 0)
        val candidates = listOf(
            entry(lang = "en", index = 0, id = "en"),
            entry(lang = "zh-Hans", index = 1, id = "hans")
        )
        // 索引不同 → 规则 ② 不成立，规则 ③ 命中 en（index 0）
        assertEquals("en", TrackMatching.match(desired, candidates)?.engineId)
    }

    @Test
    fun `同主语言且同索引时优先命中同语言`() {
        val desired = TrackKey(TrackType.AUDIO, "zh-CN", null, null, 1)
        val candidates = listOf(
            entry(lang = "en", index = 0, id = "en"),
            entry(lang = "zh-Hans", index = 1, id = "hans")
        )
        assertEquals("hans", TrackMatching.match(desired, candidates)?.engineId)
    }

    @Test
    fun `匹配不到时按语言偏好回退`() {
        val candidates = listOf(
            entry(type = TrackType.SUBTITLE, lang = "en", index = 0, id = "en"),
            entry(type = TrackType.SUBTITLE, lang = "zh-Hant", index = 1, id = "hant"),
            entry(type = TrackType.SUBTITLE, lang = "zh-Hans", index = 2, id = "hans")
        )
        val hit = TrackMatching.matchByLanguagePreference(
            preferredLanguages = listOf("zh-Hans", "zh-Hant", "en"),
            candidates = candidates,
            type = TrackType.SUBTITLE
        )
        assertEquals("hans", hit?.engineId)
    }

    @Test
    fun `语言偏好无命中时返回 null`() {
        val candidates = listOf(entry(type = TrackType.SUBTITLE, lang = "ja", index = 0, id = "ja"))
        assertNull(
            TrackMatching.matchByLanguagePreference(
                preferredLanguages = listOf("zh-Hans", "en"),
                candidates = candidates,
                type = TrackType.SUBTITLE
            )
        )
    }
}
