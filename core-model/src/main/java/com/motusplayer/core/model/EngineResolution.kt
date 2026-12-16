package com.motusplayer.core.model

// ═══════════════════════════════════════════════════════════════════════════
// PLAYER_SPEC §8.1 — 引擎选择与回退
// 选择函数为纯函数，需单测。
// ═══════════════════════════════════════════════════════════════════════════

/**
 * 引擎选择上下文。
 *
 * @param userRequestedHighQuality 用户在播放页显式开启"高画质模式"（VID-04）
 * @param hasAssEffectSubtitle 外挂字幕为 .ass/.ssa 且含 \pos/\move/\t 等覆盖标签
 */
data class EngineContext(
    val userRequestedHighQuality: Boolean = false,
    val hasAssEffectSubtitle: Boolean = false
)

/**
 * 引擎选择（§8.1 伪代码的纯函数实现）。
 *
 * 在规格基础上增加 [mpvAvailable]：当 libmpv 未集成或加载失败时，
 * 不能把用户推进一个必然失败的内核，必须回退 Media3。
 * 该参数不改变原伪代码语义，仅补上"内核不可用"这一现实分支。
 */
fun resolveEngine(
    prefs: EffectivePrefs,
    context: EngineContext,
    mpvAvailable: Boolean = true
): EngineKind {
    // 1. 显式偏好优先
    when (prefs.engine) {
        EngineKind.MEDIA3 -> return EngineKind.MEDIA3
        EngineKind.MPV -> return if (mpvAvailable) EngineKind.MPV else EngineKind.MEDIA3
        EngineKind.SYSTEM -> return EngineKind.SYSTEM
        null -> Unit
    }

    // 2. 高画质模式（着色器仅 mpv 支持）
    if (context.userRequestedHighQuality && mpvAvailable) return EngineKind.MPV

    // 3. 特效字幕必须走 libass
    if (context.hasAssEffectSubtitle && mpvAvailable) return EngineKind.MPV

    // 4. 默认硬解
    return EngineKind.MEDIA3
}

/**
 * 判定 ASS/SSA 是否含"特效覆盖标签"（§8.1 的 hasAssEffectSubtitle）。
 *
 * 仅看文本内容中的覆盖块 `{...}` 内是否出现定位/移动/动画/绘图命令。
 * 这是纯文本判断，不做完整解析，用于"是否需要 libass"的快速决策。
 */
object AssEffectDetector {

    private val EFFECT_TAGS = listOf(
        "\\pos(", "\\move(", "\\org(", "\\t(", "\\clip(", "\\iclip(",
        "\\fad(", "\\fade(", "\\k", "\\K", "\\kf", "\\ko",
        "\\be", "\\blur", "\\bord", "\\shad"
    )

    private val DRAWING_TAG = Regex("""\\p[0-9]+""")

    /** 只匹配覆盖块内的标签，避免正文误判 */
    private val OVERRIDE_BLOCK = Regex("""\{[^}]*}""")

    fun hasEffect(content: String): Boolean {
        val blocks = OVERRIDE_BLOCK.findAll(content).take(2000)
        for (block in blocks) {
            val text = block.value
            if (EFFECT_TAGS.any { text.contains(it) } || DRAWING_TAG.containsMatchIn(text)) return true
        }
        return false
    }
}
