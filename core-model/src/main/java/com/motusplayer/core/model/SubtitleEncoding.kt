package com.motusplayer.core.model

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

// ═══════════════════════════════════════════════════════════════════════════
// PLAYER_SPEC §8.4 — 字幕编码检测
//
// 检测顺序：BOM → 严格 UTF-8 校验 → 中文场景在 GBK / Big5 中择优。
// 结果可手动覆盖并按文件记忆（SUB-02）。
//
// 实现说明：规格建议 juniversalchardet 或 ICU CharsetDetector。
// 本实现改为"零依赖的结构化判定"：
//   1. 能减少一个第三方依赖；
//   2. 纯 Kotlin，可在 JVM 单测里稳定复现（ICU 在单测环境不可用）；
//   3. 对字幕这类长文本，GBK/Big5 的字节结构差异已足够判别。
// 已知局限：极短文本（< 8 字节）或纯 ASCII 时置信度低，此时按 UTF-8 处理。
// ═══════════════════════════════════════════════════════════════════════════

data class CharsetGuess(
    /** 可直接传给 [Charset.forName] 的名称 */
    val charset: String,
    /** 0f–1f */
    val confidence: Float,
    /** 判定依据，便于日志与问题定位 */
    val detectedBy: String
)

object SubtitleEncoding {

    const val UTF8 = "UTF-8"
    const val GBK = "GBK"
    const val BIG5 = "Big5"
    const val UTF16LE = "UTF-16LE"
    const val UTF16BE = "UTF-16BE"

    /** 手动覆盖优先；为 null 或不可用时回退自动检测 */
    fun detect(bytes: ByteArray, override: String? = null): CharsetGuess {
        if (!override.isNullOrBlank()) {
            val usable = runCatching { Charset.forName(override) }.isSuccess
            if (usable) return CharsetGuess(override, 1f, "override")
        }

        if (bytes.isEmpty()) return CharsetGuess(UTF8, 1f, "empty")

        // ① BOM
        bom(bytes)?.let { return it }

        // ② 严格 UTF-8
        if (isValidUtf8(bytes)) {
            // 纯 ASCII 也走这里；对纯 ASCII 而言 UTF-8 恒成立
            val ascii = bytes.all { it >= 0 && it < 0x80 }
            return CharsetGuess(UTF8, if (ascii) 1f else 0.95f, if (ascii) "ascii" else "utf8-strict")
        }

        // ③ GBK / Big5 择优
        return chooseGbkorBig5(bytes)
    }

    /** 按给定编码解码并剥除前导 BOM；失败时用替换字符兜底，保证不抛异常打断播放 */
    fun decode(bytes: ByteArray, charsetName: String): String =
        runCatching { String(bytes, Charset.forName(charsetName)) }
            .getOrElse { String(bytes, Charsets.UTF_8) }
            .removePrefix("\uFEFF")

    // ── 内部实现 ────────────────────────────────────────────────────────

    private fun bom(bytes: ByteArray): CharsetGuess? {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) return CharsetGuess(UTF8, 1f, "bom-utf8")

        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) return CharsetGuess(UTF16LE, 1f, "bom-utf16le")
            if (b0 == 0xFE && b1 == 0xFF) return CharsetGuess(UTF16BE, 1f, "bom-utf16be")
        }
        return null
    }

    private fun isValidUtf8(bytes: ByteArray): Boolean = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
        true
    } catch (_: CharacterCodingException) {
        false
    }

    private fun chooseGbkorBig5(bytes: ByteArray): CharsetGuess {
        val gbkText = runCatching { String(bytes, Charset.forName(GBK)) }.getOrNull()
        val big5Text = runCatching { String(bytes, Charset.forName(BIG5)) }.getOrNull()

        val gbkScore = gbkText?.let { score(it) } ?: Int.MIN_VALUE
        val big5Score = big5Text?.let { score(it) } ?: Int.MIN_VALUE

        // 结构信号：Big5 首字节恒 ≥ 0xA1；出现 0x81–0xA0 首字节则只可能是 GBK 系
        val lead = leadingByteStats(bytes)
        val structuralGbk = lead.hasLowLead

        val preferGbk = when {
            gbkText == null -> false
            big5Text == null -> true
            structuralGbk -> true
            else -> gbkScore >= big5Score
        }

        val total = maxOf(gbkScore, big5Score).coerceAtLeast(0)
        val best = if (preferGbk) gbkScore else big5Score
        val confidence = if (total == 0) 0.3f
        else (best.toFloat() / total).coerceIn(0.3f, 0.95f)

        return if (preferGbk) {
            CharsetGuess(GBK, confidence, if (structuralGbk) "gbk-structural" else "gbk-score")
        } else {
            CharsetGuess(BIG5, confidence, "big5-score")
        }
    }

    private class LeadStats(val hasLowLead: Boolean)

    /**
     * 扫描双字节序列的首字节分布，并校验合法 GBK 尾字节（0x40..0xFE 且非 0x7F），
     * 避免单个游离损坏字节误触发 GBK 判定。
     */
    private fun leadingByteStats(bytes: ByteArray): LeadStats {
        var validLowLeadPairs = 0
        var invalidHighBytes = 0
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b < 0x80 -> i += 1
                b in 0x81..0xA0 -> {
                    val trail = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else -1
                    if (trail in 0x40..0xFE && trail != 0x7F) {
                        validLowLeadPairs++
                        i += 2
                    } else {
                        invalidHighBytes++
                        i += 1
                    }
                }
                b in 0xA1..0xFE -> {
                    val trail = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else -1
                    if (trail in 0x40..0xFE && trail != 0x7F) {
                        i += 2
                    } else {
                        invalidHighBytes++
                        i += 1
                    }
                }
                else -> {
                    invalidHighBytes++
                    i += 1
                }
            }
        }
        return LeadStats(hasLowLead = validLowLeadPairs > 0 && validLowLeadPairs > invalidHighBytes)
    }

    /**
     * 可读性打分：越像正常中文字幕得分越高。
     */
    private fun score(text: String): Int {
        var s = 0
        for (ch in text) {
            val c = ch.code
            s += when {
                ch == '\uFFFD' -> -20                    // 解码失败替换符
                c < 0x80 -> 1                            // ASCII
                c in 0x4E00..0x9FFF -> 3                 // CJK 统一汉字
                c in 0x3000..0x303F -> 3                 // CJK 标点
                c in 0xFF00..0xFFEF -> 2                 // 全角字符
                c in 0x3400..0x4DBF -> 1                 // 扩展 A 区（罕见，低权重）
                c in 0xE000..0xF8FF -> -5                // 私用区，几乎必为误解码
                c in 0xD800..0xDFFF -> -5                // 孤立代理项
                else -> 0
            }
        }
        return s
    }
}
