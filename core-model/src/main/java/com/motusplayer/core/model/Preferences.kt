package com.motusplayer.core.model

// ═══════════════════════════════════════════════════════════════════════════
// PLAYER_SPEC §6.3 / §6.4 — 三层偏好与解析
//
// 纯数据契约在此模块；Room 实体在 :library 模块（带 Entity 后缀）并负责映射。
// 解析函数为纯函数，必须有单测（T-003）。
// ═══════════════════════════════════════════════════════════════════════════

/**
 * 单文件覆盖（对应 §6.3 FilePrefs）。
 * 所有字段可空：null = 沿用上层（文件夹 → 全局）。
 */
data class FilePrefs(
    val engine: EngineKind? = null,
    val decoder: DecoderMode? = null,
    val speed: Float? = null,
    val audioLang: String? = null,
    val subtitleLang: String? = null,
    val subtitleDelayMs: Long? = null,
    val audioDelayMs: Long? = null,
    val aspectMode: AspectMode? = null
)

/**
 * 文件夹覆盖（对应 §6.3 FolderPrefs）。
 * [lastEpisodeMediaId] 记录该目录的连播进度（LIB-03）。
 */
data class FolderPrefs(
    val engine: EngineKind? = null,
    val decoder: DecoderMode? = null,
    val speed: Float? = null,
    val audioLang: String? = null,
    val subtitleLang: String? = null,
    val subtitleDelayMs: Long? = null,
    val audioDelayMs: Long? = null,
    val aspectMode: AspectMode? = null,
    val lastEpisodeMediaId: Long? = null
)

/**
 * 全局设置（DataStore 持久化，见 :settings）。
 *
 * 除 §6.4 参与三层解析的字段外，还承载手势步长、字幕样式、帧率匹配等
 * 全局可配置项（CFG-01）。
 */
data class GlobalSettings(
    // ── 参与三层解析的字段 ──────────────────────────────
    val engine: EngineKind? = EngineKind.MPV,
    val decoder: DecoderMode = DecoderMode.AUTO,
    val speed: Float = 1f,
    val audioLang: String? = null,
    val subtitleLang: String? = null,
    val subtitleDelayMs: Long = 0L,
    val audioDelayMs: Long = 0L,
    val aspectMode: AspectMode = AspectMode.FIT,

    // ── 手势（§8.3，均可配置）──────────────────────────
    val doubleTapSeekMs: Long = 10_000L,
    /** 整屏宽度对应的 seek 跨度，默认 120s */
    val horizontalSeekSpanMs: Long = 120_000L,
    val verticalSwipeLeftRatio: Float = 0.4f,
    val verticalSwipeRightRatio: Float = 0.4f,
    val gestureDeadZoneDp: Float = 24f,
    val gestureThresholdDp: Float = 16f,
    val longPressSpeed: Float = 2f,
    val touchLockEnabled: Boolean = false,

    // ── 字幕 ────────────────────────────────────────────
    val subtitleFontSizeSp: Float = 18f,
    val subtitleBottomMarginDp: Float = 48f,
    val subtitleOutlineWidthDp: Float = 2f,
    /** 手动覆盖编码（SUB-02），null = 自动检测 */
    val subtitleEncodingOverride: String? = null,
    val subtitleDelayStepMs: Long = 100L,

    // ── 画面 / 音频 ─────────────────────────────────────
    val frameRateMatching: Boolean = true,
    val autoRotateByVideoAspect: Boolean = true,
    val audioGainPercent: Int = 100,
    val ac3ForceSoftware: Boolean = false,
    val mpvGpuNext: Boolean = false,
    val mpvDeband: Boolean = false,
    val mpvInterpolation: Boolean = false,

    // ── 播放行为 ────────────────────────────────────────
    val resumeEnabled: Boolean = true,
    val endedBehavior: EndedBehavior = EndedBehavior.STOP,
    val autoNextEpisode: Boolean = true,

    // ── 后台播放 ────────────────────────────────────────
    val backgroundAudio: Boolean = true,

    // ── 界面 ────────────────────────────────────────────
    val themeMode: ThemeMode = ThemeMode.DARK,
    val showHdrBadge: Boolean = true,
    val amoledDark: Boolean = false,
    val dynamicColor: Boolean = false,

    // ── 界面缩放 / 车机模式（§UI Scale System）──────────
    /** 控件缩放系数，[MIN_UI_SCALE]–[MAX_UI_SCALE]，默认 1.0；所有控件尺寸乘此值 */
    val uiScaleFactor: Float = 1f,
    /** 车机模式开启前的缩放备份（Coding Rule #9：关闭时恢复此值，禁止硬编码 1.0f） */
    val previousScaleFactor: Float = 1f,
    val carModeEnabled: Boolean = false,

    // ── 手势开关（车机模式会临时关闭并备份）──────────────
    val brightnessGestureEnabled: Boolean = true,
    val volumeGestureEnabled: Boolean = true,
    val seekGestureEnabled: Boolean = true,
    /** 车机模式开启前的三个手势开关备份，用于关闭时精确还原 */
    val prevBrightnessGesture: Boolean = true,
    val prevVolumeGesture: Boolean = true,
    val prevSeekGesture: Boolean = true,

    // ── 媒体库 ──────────────────────────────────────────
    val hiddenFolders: Set<String> = emptySet(),
    val libraryViewMode: LibraryViewMode = LibraryViewMode.LIST,
    val librarySortBy: LibrarySortBy = LibrarySortBy.DATE_ADDED,
    val librarySortAscending: Boolean = false,
    val libraryTab: LibraryTab = LibraryTab.FOLDERS
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class LibraryViewMode { LIST, GRID }

enum class LibrarySortBy { NAME, DATE_ADDED, DURATION, SIZE }

enum class LibraryTab { FOLDERS, ALL_VIDEOS }

enum class SleepTimerOption(val minutes: Int) {
    OFF(0),
    MIN_15(15),
    MIN_30(30),
    MIN_45(45),
    MIN_60(60),
    END_OF_EPISODE(-1)
}

/**
 * 三层解析结果：所有字段均已确定，可直接驱动内核与 UI。
 */
data class EffectivePrefs(
    val engine: EngineKind?,
    val decoder: DecoderMode,
    val speed: Float,
    val audioLang: String?,
    val subtitleLang: String?,
    val subtitleDelayMs: Long,
    val audioDelayMs: Long,
    val aspectMode: AspectMode
)

/**
 * 三层偏好解析（§6.4）：
 * ```
 * effective(field) = FilePrefs.field ?: FolderPrefs.field ?: GlobalSettings.field
 * ```
 *
 * 纯函数，无副作用，可单测。
 */
fun resolveEffective(
    file: FilePrefs?,
    folder: FolderPrefs?,
    global: GlobalSettings
): EffectivePrefs = EffectivePrefs(
    engine = file?.engine ?: folder?.engine ?: global.engine,
    decoder = file?.decoder ?: folder?.decoder ?: global.decoder,
    speed = (file?.speed ?: folder?.speed ?: global.speed).coerceIn(MIN_SPEED, MAX_SPEED),
    audioLang = file?.audioLang ?: folder?.audioLang ?: global.audioLang,
    subtitleLang = file?.subtitleLang ?: folder?.subtitleLang ?: global.subtitleLang,
    subtitleDelayMs = (file?.subtitleDelayMs ?: folder?.subtitleDelayMs ?: global.subtitleDelayMs)
        .coerceIn(MIN_SUBTITLE_DELAY_MS, MAX_SUBTITLE_DELAY_MS),
    audioDelayMs = (file?.audioDelayMs ?: folder?.audioDelayMs ?: global.audioDelayMs)
        .coerceIn(MIN_AUDIO_DELAY_MS, MAX_AUDIO_DELAY_MS),
    aspectMode = file?.aspectMode ?: folder?.aspectMode ?: global.aspectMode
)

/** 倍速上下限（PLY-02） */
const val MIN_SPEED = 0.25f
const val MAX_SPEED = 4.0f

/** 字幕与音频延迟上下限 */
const val MIN_SUBTITLE_DELAY_MS = -10_000L
const val MAX_SUBTITLE_DELAY_MS = 10_000L
const val MIN_AUDIO_DELAY_MS = -5_000L
const val MAX_AUDIO_DELAY_MS = 5_000L

/** 把任意倍速收敛到合法区间 */
fun clampSpeed(speed: Float): Float = speed.coerceIn(MIN_SPEED, MAX_SPEED)

/** 音量增益上限（AUD-03） */
const val MAX_GAIN_PERCENT = 200

// ═══════════════════════════════════════════════════════════════════════════
// UI Scale System / 车机模式（PLAYER_SPEC「UI Scale System」）
// ═══════════════════════════════════════════════════════════════════════════

/** 界面缩放下限 */
const val MIN_UI_SCALE = 0.8f

/** 界面缩放上限 */
const val MAX_UI_SCALE = 2.0f

/** 车机模式固定缩放（规格要求 1.6f） */
const val CAR_MODE_SCALE = 1.6f

/** 把任意缩放系数收敛到合法区间 */
fun clampUiScale(scale: Float): Float = scale.coerceIn(MIN_UI_SCALE, MAX_UI_SCALE)

/**
 * 车机模式开关的纯函数实现（规格「UI Scale System」/ Coding Rule #9）。
 *
 * 开启：备份当前缩放与三个手势开关 → 缩放置 [CAR_MODE_SCALE] → 三个手势全关。
 * 关闭：恢复备份的缩放（**不是**硬编码 1.0f）与备份的手势开关状态。
 *
 * 幂等：状态已是目标值时返回原对象，避免重复写 DataStore 与无谓重组。
 */
object CarModeRules {

    fun toggle(settings: GlobalSettings, enabled: Boolean): GlobalSettings = when {
        enabled && !settings.carModeEnabled -> settings.copy(
            previousScaleFactor = clampUiScale(settings.uiScaleFactor),
            uiScaleFactor = CAR_MODE_SCALE,
            prevBrightnessGesture = settings.brightnessGestureEnabled,
            prevVolumeGesture = settings.volumeGestureEnabled,
            prevSeekGesture = settings.seekGestureEnabled,
            brightnessGestureEnabled = false,
            volumeGestureEnabled = false,
            seekGestureEnabled = false,
            carModeEnabled = true
        )

        !enabled && settings.carModeEnabled -> settings.copy(
            uiScaleFactor = clampUiScale(settings.previousScaleFactor),
            brightnessGestureEnabled = settings.prevBrightnessGesture,
            volumeGestureEnabled = settings.prevVolumeGesture,
            seekGestureEnabled = settings.prevSeekGesture,
            carModeEnabled = false
        )

        else -> settings
    }
}

