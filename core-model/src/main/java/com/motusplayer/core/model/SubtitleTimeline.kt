package com.motusplayer.core.model

/**
 * 字幕时间轴偏移（SUB-04 的延迟实现方式）。
 *
 * ExoPlayer 与 mpv 的"字幕延迟"实现路径不同：
 * - mpv 有 `sub-delay` 属性；
 * - Media3 没有。
 *
 * 因此本项目统一采用"改写时间轴"的方案：外挂字幕在装载前把起止时间整体平移，
 * 两个内核都能生效，且行为一致、可单测。
 *
 * 纯函数，需单测。
 */
object SubtitleTimeline {

    /** SRT / VTT：`HH:MM:SS,mmm` 或 `H:MM:SS.mmm` */
    private val SRT_TIME = Regex("""(?<![\d:])(?:(\d{1,9}):)?(\d{2}):(\d{2})([.,])(\d{1,3})(?!\d)""")

    /** ASS / SSA：`H:MM:SS.cc` */
    private val ASS_TIME = Regex("""(?<![\d:])(\d{1,9}):(\d{2}):(\d{2})\.(\d{2})(?!\d)""")

    /**
     * 平移 SRT / VTT 时间轴。
     *
     * @param delayMs 正数=字幕延后出现，负数=提前
     */
    fun shiftSrtLike(text: String, delayMs: Long): String {
        if (delayMs == 0L) return text
        return text.lineSequence().joinToString("\n") { line ->
            if (!line.contains("-->")) return@joinToString line
            SRT_TIME.replace(line) { m ->
                val ms = toMillis(
                    h = m.groupValues[1], m = m.groupValues[2],
                    s = m.groupValues[3], frac = m.groupValues[5], fracDigits = 3
                )
                val sep = m.groupValues[4][0]
                formatSrt(shiftMillis(ms, delayMs), separator = sep)
            }
        }
    }

    /** 平移 ASS / SSA 的 `Dialogue:` 行时间 */
    fun shiftAss(text: String, delayMs: Long): String {
        if (delayMs == 0L) return text
        return text.lineSequence().joinToString("\n") { line ->
            if (!line.trimStart().startsWith("Dialogue:", ignoreCase = true)) return@joinToString line

            var index = 0
            ASS_TIME.replace(line) { m ->
                index++
                // 只改前两个时间（Start / End），正文里的时间样式不动
                if (index > 2) return@replace m.value
                val ms = toMillis(
                    h = m.groupValues[1], m = m.groupValues[2],
                    s = m.groupValues[3], frac = m.groupValues[4], fracDigits = 2
                )
                formatAss(shiftMillis(ms, delayMs))
            }
        }
    }

    /** 按扩展名分派 */
    fun shift(text: String, extension: String, delayMs: Long): String =
        when (extension.lowercase()) {
            "ass", "ssa" -> shiftAss(text, delayMs)
            else -> shiftSrtLike(text, delayMs)
        }

    // ── 内部 ────────────────────────────────────────────────────────────

    private fun toMillis(h: String, m: String, s: String, frac: String, fracDigits: Int): Long {
        val fraction = frac.padEnd(fracDigits, '0').take(fracDigits).toLongOrNull() ?: 0L
        val ms = if (fracDigits == 2) fraction * 10 else fraction
        return (h.toLongOrNull() ?: 0L) * 3_600_000L + m.toLong() * 60_000L + s.toLong() * 1_000L + ms
    }

    // Saturate positive overflow; timestamps and negative delays cannot underflow Long.
    private fun shiftMillis(ms: Long, delayMs: Long): Long =
        if (delayMs > 0 && ms > Long.MAX_VALUE - delayMs) Long.MAX_VALUE
        else (ms + delayMs).coerceAtLeast(0L)

    // Subtitle syntax always uses ASCII digits, regardless of the device locale.
    private fun twoDigits(value: Long): String = if (value < 10) "0$value" else value.toString()

    private fun formatSrt(ms: Long, separator: Char): String {
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        val s = (ms % 60_000) / 1_000
        val milli = ms % 1_000
        return "${h.toString().padStart(2, '0')}:${twoDigits(m)}:${twoDigits(s)}$separator${milli.toString().padStart(3, '0')}"
    }

    private fun formatAss(ms: Long): String {
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        val s = (ms % 60_000) / 1_000
        val cs = (ms % 1_000) / 10
        return "$h:${twoDigits(m)}:${twoDigits(s)}.${twoDigits(cs)}"
    }
}
