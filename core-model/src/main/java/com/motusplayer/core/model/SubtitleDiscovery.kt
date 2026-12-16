package com.motusplayer.core.model

// ═══════════════════════════════════════════════════════════════════════════
// PLAYER_SPEC §8.4 — 外挂字幕发现规则
//
// 规则（同目录，忽略大小写）：
//   1. 文件名主干与视频完全一致：name.srt|ass|ssa|vtt
//   2. 主干 + 语言后缀：name.zh.srt / name.chs.ass / name.zh-Hans.srt / name.en.srt
//   3. 同目录 Subs/ 或 Subtitles/ 子目录中的同名文件（P1）
// ═══════════════════════════════════════════════════════════════════════════

data class SubtitleCandidate(
    val name: String,
    /** 规范化后的语言标签，无法判断时为 null */
    val language: String?,
    /** 越小越优先：0 = 同名，1 = 带语言后缀 */
    val rank: Int,
    /** 是否来自 Subs/ 子目录 */
    val inSubsFolder: Boolean = false
)

object SubtitleDiscovery {

    val SUPPORTED_EXTENSIONS: List<String> = listOf("srt", "ass", "ssa", "vtt")

    private val LANG_ALIASES: Map<String, String> = mapOf(
        "zh" to "zh", "chi" to "zh", "zho" to "zh", "chinese" to "zh",
        "chs" to "zh-Hans", "zh-hans" to "zh-Hans", "zh-cn" to "zh-Hans",
        "sc" to "zh-Hans", "simplified" to "zh-Hans", "简" to "zh-Hans", "简体" to "zh-Hans",
        "cht" to "zh-Hant", "zh-hant" to "zh-Hant", "zh-tw" to "zh-Hant",
        "tc" to "zh-Hant", "traditional" to "zh-Hant", "繁" to "zh-Hant", "繁体" to "zh-Hant",
        "en" to "en", "eng" to "en", "english" to "en",
        "ja" to "ja", "jpn" to "ja", "jp" to "ja",
        "ko" to "ko", "kor" to "ko", "kr" to "ko",
        "fr" to "fr", "fra" to "fr", "fre" to "fr",
        "de" to "de", "deu" to "de", "ger" to "de",
        "es" to "es", "spa" to "es",
        "it" to "it", "ita" to "it",
        "pt" to "pt", "por" to "pt",
        "ru" to "ru", "rus" to "ru",
        "ar" to "ar", "ara" to "ar",
        "hi" to "hi", "hin" to "hi",
        "th" to "th", "tha" to "th",
        "vi" to "vi", "vie" to "vi"
    )

    /** ISO 639-1 / 常用 ISO 639-2 语言代码白名单，避免把 v2/hdr/aac 等后缀误识别为语言 */
    private val ISO_LANGUAGE_CODES: Set<String> = setOf(
        "zh", "en", "ja", "ko", "fr", "de", "es", "it", "pt", "ru", "ar", "hi", "th", "vi",
        "id", "ms", "nl", "pl", "sv", "no", "nb", "nn", "da", "fi", "cs", "sk", "hu", "ro",
        "bg", "uk", "el", "tr", "he", "iw", "fa", "ur", "bn", "ta", "te", "ml", "kn", "mr",
        "gu", "pa", "sr", "hr", "bs", "sl", "lt", "lv", "et", "is", "ga", "cy", "ca", "eu",
        "gl", "af", "sw", "tl", "fil", "my", "km", "lo", "mn", "ka", "hy", "az", "kk", "uz",
        "sq", "mk", "be", "mt", "sqi", "eng", "chi", "zho", "jpn", "kor", "fra", "fre", "deu",
        "ger", "spa", "ita", "por", "rus", "ara", "hin", "tha", "vie", "ind", "msa", "may",
        "nld", "dut", "pol", "swe", "nor", "nob", "nno", "dan", "fin", "ces", "cze", "slk",
        "slo", "hun", "ron", "rum", "bul", "ukr", "ell", "gre", "tur", "heb", "fas", "per",
        "urd", "ben", "tam", "tel", "mal", "kan", "mar", "guj", "pan", "srp", "hrv", "bos",
        "slv", "lit", "lav", "est", "isl", "ice", "gle", "cym", "wel", "cat", "eus", "baq",
        "glg", "afr", "swa", "tgl", "mya", "bur", "khm", "lao", "mon", "kat", "geo", "hye",
        "arm", "aze", "kaz", "uzb", "und", "mul"
    )

    /** 默认字幕语言偏好：简中 > 繁中 > 英（§7.3 SUB-03） */
    val DEFAULT_LANGUAGE_PREFERENCE: List<String> =
        listOf("zh-Hans", "zh-Hant", "zh", "en")

    fun extensionOf(name: String): String? {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext.takeIf { it in SUPPORTED_EXTENSIONS }
    }

    /** 规范化语言后缀；无法识别返回 null */
    fun normalizeLanguage(token: String?): String? {
        if (token.isNullOrBlank()) return null
        val t = token.trim().lowercase()
        return LANG_ALIASES[t] ?: t.takeIf { it in ISO_LANGUAGE_CODES }
    }

    /**
     * 对单个候选文件打分。
     *
     * @return 命中的 [SubtitleCandidate]；不匹配返回 null
     */
    fun evaluate(
        videoFileName: String,
        candidateName: String,
        inSubsFolder: Boolean = false
    ): SubtitleCandidate? {
        if (extensionOf(candidateName) == null) return null
        val videoStem = videoFileName.substringBeforeLast('.', videoFileName)
        val candidateStem = candidateName.substringBeforeLast('.', candidateName)

        // 规则 1：完全同名
        if (candidateStem.equals(videoStem, ignoreCase = true)) {
            return SubtitleCandidate(candidateName, null, rank = 0, inSubsFolder = inSubsFolder)
        }

        // 规则 2：主干 + "." + 语言后缀
        if (candidateStem.length > videoStem.length + 1 &&
            candidateStem.regionMatches(0, videoStem, 0, videoStem.length, ignoreCase = true) &&
            candidateStem[videoStem.length] == '.'
        ) {
            val suffix = candidateStem.substring(videoStem.length + 1)
            val language = normalizeLanguage(suffix) ?: return null
            return SubtitleCandidate(candidateName, language, rank = 1, inSubsFolder = inSubsFolder)
        }

        // 名称不匹配：不是该视频的字幕
        return null
    }

    /**
     * 在一组同目录文件名中筛选并按优先级排序。
     * 排序规则：rank 升序 → 语言偏好顺序 → 名称。
     */
    fun findCandidates(
        videoFileName: String,
        siblingNames: List<String>,
        languagePreference: List<String> = DEFAULT_LANGUAGE_PREFERENCE
    ): List<SubtitleCandidate> =
        siblingNames
            .mapNotNull { evaluate(videoFileName, it) }
            .sortedWith(
                compareBy(
                    { it.rank },
                    { languageRank(it.language, languagePreference) },
                    { it.name.lowercase() }
                )
            )

    /** 语言在偏好列表中的位置；未列入的排在最后 */
    fun languageRank(language: String?, preference: List<String>): Int {
        if (language == null) return 0          // 无语言标记的同名字幕优先级最高
        val idx = preference.indexOfFirst { it.equals(language, ignoreCase = true) }
        return if (idx >= 0) idx + 1 else preference.size + 1
    }
}
