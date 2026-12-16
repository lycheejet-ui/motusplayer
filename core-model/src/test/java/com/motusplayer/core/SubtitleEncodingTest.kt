package com.motusplayer.core

import com.motusplayer.core.model.SubtitleEncoding
import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PLAYER_SPEC §8.4 / T-014 — 字幕编码检测。
 *
 * 核心断言是"用检测结果解码后能还原原文"，而不是只看编码名。
 */
class SubtitleEncodingTest {

    private val simplified = """
        1
        00:00:01,000 --> 00:00:04,000
        这是中文字幕编码检测的测试样本，包含常用汉字与标点。

        2
        00:00:04,500 --> 00:00:08,000
        第二句：我们应该正确还原它。
    """.trimIndent()

    private val traditional = """
        1
        00:00:01,000 --> 00:00:04,000
        這是中文字幕編碼檢測的測試樣本，包含常用漢字與標點。

        2
        00:00:04,500 --> 00:00:08,000
        第二句：我們應該正確還原它。
    """.trimIndent()

    @Test
    fun `UTF-8 BOM 被识别`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            simplified.toByteArray(Charsets.UTF_8)
        val guess = SubtitleEncoding.detect(bytes)
        assertEquals("UTF-8", guess.charset)
        assertEquals("bom-utf8", guess.detectedBy)
    }

    @Test
    fun `严格 UTF-8 被识别`() {
        val bytes = simplified.toByteArray(Charsets.UTF_8)
        val guess = SubtitleEncoding.detect(bytes)
        assertEquals("UTF-8", guess.charset)
        assertEquals(simplified, SubtitleEncoding.decode(bytes, guess.charset))
    }

    @Test
    fun `GBK 编码可正确还原`() {
        val bytes = simplified.toByteArray(Charset.forName("GBK"))
        val guess = SubtitleEncoding.detect(bytes)
        assertEquals("GBK", guess.charset)
        assertEquals(simplified, SubtitleEncoding.decode(bytes, guess.charset))
    }

    @Test
    fun `Big5 编码可正确还原`() {
        val bytes = traditional.toByteArray(Charset.forName("Big5"))
        val guess = SubtitleEncoding.detect(bytes)
        assertEquals("Big5", guess.charset)
        assertEquals(traditional, SubtitleEncoding.decode(bytes, guess.charset))
    }

    @Test
    fun `UTF-16LE BOM 被识别并可完整还原`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            simplified.toByteArray(Charsets.UTF_16LE)
        val guess = SubtitleEncoding.detect(bytes)
        assertEquals("UTF-16LE", guess.charset)
        assertEquals(simplified, SubtitleEncoding.decode(bytes, guess.charset))
    }

    @Test
    fun `孤立游离损坏字节不会轻易触发 GBK 误判`() {
        // Big5 繁中文本头部夹杂一个孤立 0x81 后面跟 0x0A（非合法 GBK 尾字节），仍应按得分判成 Big5
        val big5Bytes = byteArrayOf(0x81.toByte(), 0x0A) + traditional.toByteArray(Charset.forName("Big5"))
        val guess = SubtitleEncoding.detect(big5Bytes)
        assertEquals("Big5", guess.charset)
    }

    @Test
    fun `手动覆盖优先于自动检测`() {
        val bytes = simplified.toByteArray(Charset.forName("GBK"))
        val guess = SubtitleEncoding.detect(bytes, override = "GBK")
        assertEquals("GBK", guess.charset)
        assertEquals("override", guess.detectedBy)
        assertEquals(1f, guess.confidence, 0.0001f)
    }

    @Test
    fun `无效覆盖值被忽略并回退自动检测`() {
        val bytes = simplified.toByteArray(Charsets.UTF_8)
        val guess = SubtitleEncoding.detect(bytes, override = "NOT-A-CHARSET")
        assertEquals("UTF-8", guess.charset)
    }

    @Test
    fun `纯 ASCII 走 UTF-8 且高置信度`() {
        val bytes = "1\n00:00:01,000 --> 00:00:02,000\nHello\n".toByteArray(Charsets.US_ASCII)
        val guess = SubtitleEncoding.detect(bytes)
        assertEquals("UTF-8", guess.charset)
        assertTrue(guess.confidence >= 0.9f)
    }

    @Test
    fun `空内容不抛异常`() {
        val guess = SubtitleEncoding.detect(ByteArray(0))
        assertEquals("UTF-8", guess.charset)
    }
}
