package com.motusplayer.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

// ═══════════════════════════════════════════════════════════════════════════
// PLAYER_SPEC §6.1 / §6.2 — 内核契约
//
// 本模块为纯 Kotlin（§5.2 硬约束：不依赖 Android SDK）。
// 因此 §6.1 中直接使用 android.view.Surface / android.graphics.Bitmap 的签名
// 改为平台无关抽象：VideoSurface（渲染目标句柄）+ ImageData（截图像素数据）。
// 具体见 docs/V2_NOTES.md「§6.1 签名偏差说明」。
// ═══════════════════════════════════════════════════════════════════════════

enum class EngineKind { MEDIA3, MPV, SYSTEM }

enum class SeekMode { KEYFRAME, EXACT }

enum class DecoderMode { AUTO, HW, SW }

enum class TrackType { AUDIO, SUBTITLE, VIDEO }

enum class HdrKind { NONE, HDR10, HLG, DOLBY_VISION }

/** 画面比例模式（GES-07） */
enum class AspectMode { FIT, FILL, STRETCH, ORIGINAL, RATIO_16_9, RATIO_4_3 }

enum class Status { IDLE, PREPARING, READY, BUFFERING, PLAYING, PAUSED, ENDED, ERROR }

/** 播放结束行为（PLY-08） */
enum class EndedBehavior { STOP, NEXT_EPISODE, LOOP }

/**
 * 平台无关的渲染目标句柄。
 *
 * core-model 不能引用 Android 类型（§5.2 硬约束），因此这里用 [nativeSurfaceView]
 * 暴露平台原生对象；内核实现自行向下转型（Android 上为 `android.view.SurfaceView`）。
 */
interface VideoSurface {
    val nativeSurfaceView: Any?
}

/** 截图结果（替代 android.graphics.Bitmap，见文件头说明） */
class ImageData(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val mime: String = "image/jpeg"
) {
    val sizeBytes: Int get() = bytes.size
}

/** 内核错误分类，用于回退状态机判定（§8.1） */
enum class EngineErrorKind {
    /** 解码器初始化失败 */
    DECODER_INIT_FAILED,

    /** 不支持的容器 / 格式 */
    UNSUPPORTED_FORMAT,

    /** 渲染器异常 */
    RENDERER_ERROR,

    /** 数据源读取失败 */
    SOURCE_IO,

    UNKNOWN;

    /** 是否属于"应尝试切换内核"的错误（§8.1） */
    val isEngineFatal: Boolean
        get() = this == DECODER_INIT_FAILED ||
            this == UNSUPPORTED_FORMAT ||
            this == RENDERER_ERROR
}

/** 内核一次性事件 */
sealed interface EngineEvent {
    data class Error(
        val kind: EngineErrorKind,
        val message: String,
        val cause: Throwable? = null
    ) : EngineEvent

    data object Ended : EngineEvent

    data class TracksChanged(val tracks: TrackInfo) : EngineEvent

    data class VideoFormatChanged(
        val width: Int,
        val height: Int,
        val frameRate: Float?,
        val hdr: HdrKind
    ) : EngineEvent

    /** 内核特有事件（如 mpv 的属性通知），仅用于日志与调试 */
    data class EngineSpecific(val code: String, val detail: String) : EngineEvent
}

/**
 * 统一的播放内核接口。
 *
 * 实现约束（§8.1）：
 * - 所有回调必须切回主线程更新 [state] / [tracks]；
 * - [release] 之后不得再发出任何事件；
 * - [attachSurface] 与 detach（传入 null）必须成对，切换内核时复用同一个 [VideoSurface]。
 */
interface PlayerEngine {

    val kind: EngineKind

    val state: StateFlow<PlaybackState>

    val tracks: StateFlow<TrackInfo>

    /**
     * 当前应显示的字幕文本；null 表示当前时刻无字幕。
     *
     * 契约补充：§6.2 的 PlaybackState 未包含字幕文本，但 UI 需要与内核无关地
     * 渲染字幕（§5.2 禁止 UI 依赖 engine-*），故在此显式暴露。
     */
    val subtitleText: StateFlow<String?>

    val events: Flow<EngineEvent>

    /** 绑定 / 解绑渲染目标；传 null 表示 detach（§12 陷阱 1） */
    fun attachSurface(surface: VideoSurface?)

    fun prepare(media: MediaSpec, startPositionMs: Long, startPaused: Boolean)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long, mode: SeekMode)

    /** 0.25..4.0，保持音调（PLY-02） */
    fun setSpeed(speed: Float)

    fun selectAudio(key: TrackKey?)

    /** null = 关闭字幕 */
    fun selectSubtitle(key: TrackKey?)

    fun addExternalSubtitle(uri: String, language: String?, label: String?)

    fun replaceExternalSubtitles(subtitles: List<ExternalSubtitleSpec>) {}

    fun setSubtitleDelay(ms: Long)

    fun setAudioDelay(ms: Long)

    fun setSubtitleStyle(style: SubStyle)

    /** 0..200，>100 为增益（AUD-03） */
    fun setVolumeGain(percent: Int)

    fun setVideoTransform(transform: VideoTransform)

    fun setVideoEq(eq: VideoEq) {}

    fun setDeband(enabled: Boolean) {}

    fun setInterpolation(enabled: Boolean) {}

    fun setGpuNext(enabled: Boolean) {}

    fun seekToChapter(index: Int) {}

    fun setDecoderMode(mode: DecoderMode)

    suspend fun screenshot(includeSubtitles: Boolean): ImageData?

    fun release()
}

// ── 值对象（§6.2）───────────────────────────────────────────────────────────

data class ExternalSubtitleSpec(
    val uri: String,
    val language: String? = null,
    val label: String? = null
)

data class MediaSpec(
    /** 仅本地：content:// 或 file://（V3 零网络，不再支持远端 URI） */
    val uri: String,
    val title: String,
    val sourceId: String? = null,
    /** 用于同目录字幕发现与剧集识别 */
    val relativePath: String? = null,
    val mimeHint: String? = null
)

data class PlaybackState(
    val status: Status = Status.IDLE,
    val positionMs: Long = 0L,
    /** 未知为 -1 */
    val durationMs: Long = -1L,
    val bufferedMs: Long = 0L,
    val speed: Float = 1f,
    val videoSize: Pair<Int, Int>? = null,
    /** 未知为 null */
    val frameRate: Float? = null,
    val hdr: HdrKind = HdrKind.NONE,
    val activeDecoderName: String? = null
)

/**
 * 剥离高频进度字段，得到"仅随状态变化"的等价状态。
 *
 * 播放推进时 [positionMs] / [bufferedMs] 每个 tick 都在变（MPV ~1Hz、Media3 4Hz）。
 * 若直接把它放进 UI 的聚合状态，`data class` 的相等性判断永远为假，
 * 整页会被每秒数次重组。此函数把这两个字段归零，使聚合状态只在
 * 真正的状态变化（暂停、切轨、结束…）时才产生新值。
 *
 * 不变式：
 * - 返回值与入参除 [positionMs] / [bufferedMs] 外完全一致；
 * - 幂等：`f(f(x)) == f(x)`；
 * - 入参本就无进度时原样返回（避免无意义的新对象与失效判等）。
 *
 * 读取真实进度请用 `PlaybackSession.position`（高频独立 Flow）。
 */
fun PlaybackState.withoutProgress(): PlaybackState =
    if (positionMs == 0L && bufferedMs == 0L) this
    else copy(positionMs = 0L, bufferedMs = 0L)

/**
 * 跨内核稳定的轨道标识（§6.2）。
 * 禁止用内核私有 ID 做持久化或跨内核恢复（§12 陷阱 5）。
 */
data class TrackKey(
    val type: TrackType,
    /** BCP-47 / ISO 639，规范化后小写 */
    val language: String? = null,
    val label: String? = null,
    val codec: String? = null,
    /** 该类型内的序号，作为兜底匹配 */
    val indexInType: Int = 0,
    val isExternal: Boolean = false
)

data class TrackInfo(
    val audio: List<TrackEntry> = emptyList(),
    val subtitles: List<TrackEntry> = emptyList(),
    val chapters: List<Chapter> = emptyList()
)

data class TrackEntry(
    val key: TrackKey,
    val selected: Boolean,
    val engineId: String
)

data class Chapter(val title: String?, val startMs: Long)

/** 字幕样式（SUB-04） */
data class SubStyle(
    val fontSizeSp: Float = 18f,
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val outlineColor: Int = 0xFF000000.toInt(),
    val outlineWidthDp: Float = 2f,
    val bottomMarginDp: Float = 48f,
    val bold: Boolean = true
)

/** 画面变换（GES-06 / GES-07） */
data class VideoTransform(
    val aspectMode: AspectMode = AspectMode.FIT,
    /** 1x–5x */
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f
)

/** 画面色彩均衡器（-100..100，默认 0） */
data class VideoEq(
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val gamma: Int = 0
) {
    fun clamped(): VideoEq = VideoEq(
        brightness = brightness.coerceIn(-100, 100),
        contrast = contrast.coerceIn(-100, 100),
        saturation = saturation.coerceIn(-100, 100),
        gamma = gamma.coerceIn(-100, 100)
    )
}
