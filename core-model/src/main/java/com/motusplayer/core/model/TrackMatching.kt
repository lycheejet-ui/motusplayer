package com.motusplayer.core.model

// ═══════════════════════════════════════════════════════════════════════════
// PLAYER_SPEC §6.2 — 跨内核轨道匹配
// 规则：TrackKey 依次按
//   ① (language + label + codec)      —— 语言按完整标签精确比较
//   ② (language + indexInType)        —— 语言按主语言比较（zh-Hans ≈ zh-Hant）
//   ③ indexInType
// 匹配不到则回退到偏好语言。纯函数，需单测。
//
// 设计要点：§6.2 要求"规范化后小写"，但**不能剥掉地区/文字子标签**——
// 否则 zh-Hans 与 zh-Hant 会被视为同一语言，简体偏好会误选到繁体字幕。
// 因此这里保留完整标签，仅在规则 ② 放宽到主语言。
// ═══════════════════════════════════════════════════════════════════════════

object TrackMatching {

    /** 规范化：去空白、小写、下划线转连字符；保留完整标签 */
    fun normalizeLanguage(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        return tag.trim().lowercase().replace('_', '-').ifBlank { null }
    }

    /** 主语言子标签（BCP-47 primary language） */
    fun primaryLanguage(tag: String?): String? =
        normalizeLanguage(tag)?.substringBefore('-')?.ifBlank { null }

    private fun exactLanguage(a: String?, b: String?): Boolean {
        val na = normalizeLanguage(a) ?: return false
        val nb = normalizeLanguage(b) ?: return false
        return na == nb
    }

    private fun samePrimaryLanguage(a: String?, b: String?): Boolean {
        val pa = primaryLanguage(a) ?: return false
        val pb = primaryLanguage(b) ?: return false
        return pa == pb
    }

    private fun labelMatches(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return a.trim().equals(b.trim(), ignoreCase = true)
    }

    private fun codecMatches(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return a.trim().equals(b.trim(), ignoreCase = true)
    }

    /**
     * 在候选轨道中按三级规则找到最匹配的一条。
     *
     * @param desired 期望恢复的轨道标识
     * @param candidates 新内核报告的候选轨道
     */
    fun match(desired: TrackKey, candidates: List<TrackEntry>): TrackEntry? {
        val sameType = candidates.filter { it.key.type == desired.type }
        if (sameType.isEmpty()) return null

        // ① language + label + codec（完整标签）
        sameType.firstOrNull {
            exactLanguage(it.key.language, desired.language) &&
                labelMatches(it.key.label, desired.label) &&
                codecMatches(it.key.codec, desired.codec)
        }?.let { return it }

        // ② language + indexInType（主语言即可）
        sameType.firstOrNull {
            samePrimaryLanguage(it.key.language, desired.language) &&
                it.key.indexInType == desired.indexInType
        }?.let { return it }

        // ③ indexInType
        sameType.firstOrNull { it.key.indexInType == desired.indexInType }?.let { return it }

        return null
    }

    /**
     * 匹配失败时按语言偏好顺序回退。
     *
     * 两轮扫描：先精确标签，再主语言。这样 `zh-Hans` 偏好不会被 `zh-Hant` 抢走。
     *
     * @param preferredLanguages 形如 ["zh-Hans", "zh-Hant", "en"]，按优先级排列
     */
    fun matchByLanguagePreference(
        preferredLanguages: List<String>,
        candidates: List<TrackEntry>,
        type: TrackType
    ): TrackEntry? {
        val sameType = candidates.filter { it.key.type == type }
        if (sameType.isEmpty()) return null

        // 第一轮：完整标签
        for (pref in preferredLanguages) {
            val p = normalizeLanguage(pref) ?: continue
            sameType.firstOrNull { normalizeLanguage(it.key.language) == p }?.let { return it }
        }

        // 第二轮：主语言
        for (pref in preferredLanguages) {
            val p = primaryLanguage(pref) ?: continue
            sameType.firstOrNull { primaryLanguage(it.key.language) == p }?.let { return it }
        }

        return null
    }
}
