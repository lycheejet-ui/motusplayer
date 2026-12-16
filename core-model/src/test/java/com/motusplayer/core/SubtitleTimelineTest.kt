package com.motusplayer.core

import com.motusplayer.core.model.SubtitleTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PLAYER_SPEC §7.3 SUB-04 — 字幕时间轴偏移。
 */
class SubtitleTimelineTest {

    private val srt = """
        1
        00:00:10,000 --> 00:00:12,500
        第一句

        2
        00:01:05,250 --> 00:01:07,000
        第二句
    """.trimIndent()

    @Test
    fun `延迟为正时整体后移`() {
        val shifted = SubtitleTimeline.shiftSrtLike(srt, 500L)
        assertTrue(shifted.contains("00:00:10,500 --> 00:00:13,000"))
        assertTrue(shifted.contains("00:01:05,750 --> 00:01:07,500"))
    }

    @Test
    fun `延迟为负时整体前移`() {
        val shifted = SubtitleTimeline.shiftSrtLike(srt, -2_000L)
        assertTrue(shifted.contains("00:00:08,000 --> 00:00:10,500"))
    }

    @Test
    fun `前移越过 0 时被裁剪到 0`() {
        val shifted = SubtitleTimeline.shiftSrtLike(srt, -60_000L)
        assertTrue(shifted.contains("00:00:00,000"))
    }

    @Test
    fun `延迟为 0 时原样返回`() {
        assertEquals(srt, SubtitleTimeline.shiftSrtLike(srt, 0L))
    }

    @Test
    fun `VTT 的点号分隔符被保留`() {
        val vtt = """
            WEBVTT

            00:00:05.000 --> 00:00:06.000
            hello
        """.trimIndent()
        val shifted = SubtitleTimeline.shiftSrtLike(vtt, 1_000L)
        assertTrue(shifted.contains("00:00:06.000 --> 00:00:07.000"))
    }

    @Test
    fun `ASS 只改前两个时间`() {
        val ass = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:10.00,0:00:12.50,Default,,0,0,0,,正文里提到 0:00:30.00 不应被改
        """.trimIndent()

        val shifted = SubtitleTimeline.shiftAss(ass, 1_000L)
        assertTrue(shifted.contains("0:00:11.00,0:00:13.50"))
        assertTrue(shifted.contains("0:00:30.00"))
    }

    @Test
    fun `非 Dialogue 行不受影响`() {
        val ass = """
            [Script Info]
            Title: 0:00:10.00
            [Events]
            Dialogue: 0,0:00:10.00,0:00:12.00,Default,,0,0,0,,text
        """.trimIndent()
        val shifted = SubtitleTimeline.shiftAss(ass, 500L)
        assertTrue(shifted.contains("Title: 0:00:10.00"))
    }

    @Test
    fun `按扩展名分派`() {
        val srtOut = SubtitleTimeline.shift(srt, "srt", 1_000L)
        assertTrue(srtOut.contains("00:00:11,000"))

        val vtt = "WEBVTT\n\n00:00:05.000 --> 00:00:06.000\nhi"
        val vttOut = SubtitleTimeline.shift(vtt, "vtt", 1_000L)
        assertTrue(vttOut.contains("00:00:06.000 --> 00:00:07.000"))

        val ass = "Dialogue: 0,0:00:10.00,0:00:12.00,Default,,0,0,0,,hi"
        val assOut = SubtitleTimeline.shift(ass, "ass", 1_000L)
        assertTrue(assOut.contains("0:00:11.00,0:00:13.00"))
        val ssaOut = SubtitleTimeline.shift(ass, "ssa", 500L)
        assertTrue(ssaOut.contains("0:00:10.50,0:00:12.50"))

        val unknownOut = SubtitleTimeline.shift(srt, "txt", 1_000L)
        assertTrue(unknownOut.contains("00:00:11,000"))
    }

    @Test
    fun `一位小时 VTT 和 SRT 时间戳保持小数分隔符`() {
        val vtt1h = "WEBVTT\n\n1:23:45.678 --> 1:23:48.000\nhello"
        val vttShifted = SubtitleTimeline.shiftSrtLike(vtt1h, 1_000L)
        assertTrue(vttShifted.contains("01:23:46.678 --> 01:23:49.000"))

        val srt1h = "1\n1:23:45,678 --> 1:23:48,000\nhi"
        val srtShifted = SubtitleTimeline.shiftSrtLike(srt1h, 500L)
        assertTrue(srtShifted.contains("01:23:46,178 --> 01:23:48,500"))
    }

    @Test
    fun `对话正文中的时间戳不会被偏移`() {
        val withDialogueTime = """
            1
            00:00:10,000 --> 00:00:12,000
            On 12:34:56,789 last Thursday he arrived.
        """.trimIndent()
        val shifted = SubtitleTimeline.shiftSrtLike(withDialogueTime, 2_000L)
        assertTrue(shifted.contains("00:00:12,000 --> 00:00:14,000"))
        assertTrue(shifted.contains("On 12:34:56,789 last Thursday he arrived."))
    }

    @Test
    fun `time output remains ASCII under Arabic locale`() {
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
            assertEquals("00:00:02,000 --> 00:00:03,000",
                SubtitleTimeline.shiftSrtLike("00:00:01,000 --> 00:00:02,000", 1_000))
            assertEquals("Dialogue: 0,0:00:02.00,0:00:03.00,Default,,0,0,0,,hello",
                SubtitleTimeline.shiftAss("Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,hello", 1_000))
        } finally {
            java.util.Locale.setDefault(previous)
        }
    }

    @Test
    fun `WebVTT accepts timestamps without hours`() {
        assertEquals("WEBVTT\n\n00:01:00.500 --> 00:01:02.250 align:start\nhello",
            SubtitleTimeline.shiftSrtLike("WEBVTT\n\n00:59.500 --> 01:01.250 align:start\nhello", 1_000))
    }

    @Test
    fun `large delays saturate without wrapping to zero`() {
        assertEquals("2562047788015:12:55,807 --> 2562047788015:12:55,807",
            SubtitleTimeline.shiftSrtLike("00:00:01,000 --> 00:00:02,000", Long.MAX_VALUE))
        assertEquals("00:00:00,000 --> 00:00:00,000",
            SubtitleTimeline.shiftSrtLike("00:00:01,000 --> 00:00:02,000", Long.MIN_VALUE))
    }
}
