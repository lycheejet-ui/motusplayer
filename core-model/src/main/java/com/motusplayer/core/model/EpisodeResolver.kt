package com.motusplayer.core.model

// ═══════════════════════════════════════════════════════════════════════════
// PLAYER_SPEC §8.6 — 剧集识别与连播
// 纯函数，需单测（S01E02 / 第12集 / EP03 / 含 1080p、2160p、x265 的干扰名）。
// ═══════════════════════════════════════════════════════════════════════════

enum class EpisodePattern { SXXEXX, CJK_EPISODE, EP_PREFIX, BARE_NUMBER }

data class EpisodeInfo(
    val season: Int?,
    val episode: Int,
    val pattern: EpisodePattern
) : Comparable<EpisodeInfo> {
    override fun compareTo(other: EpisodeInfo): Int {
        val s = (season ?: 0).compareTo(other.season ?: 0)
        return if (s != 0) s else episode.compareTo(other.episode)
    }
}

object EpisodeResolver {

    private val SXXEXX = Regex("""[Ss](\d{1,2})\s*[Ee](\d{1,3})""")
    private val CJK_EPISODE = Regex("""第\s*(\d{1,3})\s*[集话話]""")
    private val EP_PREFIX = Regex("""(?<![A-Za-z])(?:EP|E)\s*(\d{1,3})(?!\d)""", RegexOption.IGNORE_CASE)

    // ── 干扰项剥离（仅用于"孤立数字"规则）──────────────────────────────
    private val RESOLUTION = Regex("""\d{3,4}\s*[pPiI]""")
    private val CODEC = Regex("""(?i)(?:x|h)\.?26[45]|hevc|avc|av1|vp9""")
    private val BIT_DEPTH = Regex("""(?i)\d{1,2}\s?bits?""")
    private val AUDIO = Regex("""(?i)(?:aac|ac3|eac3|dts|ddp|truehd|atmos|flac|opus|mp3)""")
    private val MISC = Regex(
        """(?i)web[- ]?dl|webrip|bluray|blu-ray|bdrip|hdtv|remux|hdr10\+?|hdr|dolby|vision|proper|repack|uhd|fhd|4k|8k|10bit|h265"""
    )
    private val YEAR = Regex("""(?<!\d)(?:19|20)\d{2}(?!\d)""")
    private val BARE_NUMBER = Regex("""(?<!\d)(\d{2,3})(?!\d)""")

    /** 去掉扩展名 */
    fun stem(fileName: String): String =
        fileName.substringBeforeLast('.', fileName)

    /**
     * 严格规则（1–3）：只认显式的季集/集数标记，不猜孤立数字。
     */
    fun parseStrict(fileName: String): EpisodeInfo? {
        val stem = stem(fileName)

        SXXEXX.find(stem)?.let { m ->
            val season = m.groupValues[1].toIntOrNull() ?: return@let
            val episode = m.groupValues[2].toIntOrNull() ?: return@let
            return EpisodeInfo(season, episode, EpisodePattern.SXXEXX)
        }

        CJK_EPISODE.find(stem)?.let { m ->
            val episode = m.groupValues[1].toIntOrNull() ?: return@let
            return EpisodeInfo(null, episode, EpisodePattern.CJK_EPISODE)
        }

        EP_PREFIX.find(stem)?.let { m ->
            val episode = m.groupValues[1].toIntOrNull() ?: return@let
            return EpisodeInfo(null, episode, EpisodePattern.EP_PREFIX)
        }

        return null
    }

    /**
     * 规则 4：孤立的 2–3 位数字。
     * 先剥离分辨率/编码/年份等干扰项，再取第一个候选。
     */
    fun parseBare(fileName: String): EpisodeInfo? {
        parseStrict(fileName)?.let { return it }

        var s = stem(fileName)
        s = RESOLUTION.replace(s, " ")
        s = CODEC.replace(s, " ")
        s = BIT_DEPTH.replace(s, " ")
        s = AUDIO.replace(s, " ")
        s = MISC.replace(s, " ")
        s = YEAR.replace(s, " ")

        BARE_NUMBER.find(s)?.let { m ->
            val episode = m.groupValues[1].toIntOrNull() ?: return null
            return EpisodeInfo(null, episode, EpisodePattern.BARE_NUMBER)
        }
        return null
    }

    /**
     * 目录级解析：孤立数字规则仅在"同目录 ≥ 3 个文件均能匹配"时启用（§8.6）。
     *
     * @return 文件名 → 剧集信息（仅包含成功识别的文件）
     */
    fun resolveDirectory(fileNames: List<String>): Map<String, EpisodeInfo> {
        val strict = fileNames.mapNotNull { name ->
            parseStrict(name)?.let { name to it }
        }.toMap()
        if (strict.size >= 3) return strict

        val bare = fileNames.mapNotNull { name ->
            parseBare(name)?.let { name to it }
        }.toMap()
        if (bare.size >= 3) return bare

        return strict
    }

    /**
     * 同目录内按（季, 集）升序找到下一项。
     *
     * @return 下一集的文件名；已是最后一集或无法识别时返回 null
     */
    fun nextEpisode(currentFileName: String, siblingNames: List<String>): String? {
        val resolved = resolveDirectory(siblingNames)
        if (resolved.isEmpty()) return null

        val current = resolved[currentFileName] ?: return null
        val ordered = resolved.entries
            .sortedWith(compareBy({ it.value.season ?: 0 }, { it.value.episode }))
            .map { it.key to it.value }

        val index = ordered.indexOfFirst { it.first == currentFileName }
        if (index < 0 || index + 1 >= ordered.size) return null

        val next = ordered[index + 1].second
        // 季切换或季标记状态不一致时不连播（避免从 S01E10 跳到 S02E01 或无季标记文件）
        if (current.season != next.season) return null
        return ordered[index + 1].first
    }
}
