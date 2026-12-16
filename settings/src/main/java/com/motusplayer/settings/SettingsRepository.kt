package com.motusplayer.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.CarModeRules
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EndedBehavior
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.GlobalSettings
import com.motusplayer.core.model.LibrarySortBy
import com.motusplayer.core.model.LibraryTab
import com.motusplayer.core.model.LibraryViewMode
import com.motusplayer.core.model.MAX_GAIN_PERCENT
import com.motusplayer.core.model.ThemeMode
import com.motusplayer.core.model.clampSpeed
import com.motusplayer.core.model.clampUiScale
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences>
        by preferencesDataStore(name = "motus_v2_settings")

/**
 * 全局设置（CFG-01）+ 配置导入导出（CFG-02）。
 *
 * DataStore 单例由 `by preferencesDataStore` 委托保证（同一 Context 只创建一次）。
 */
class SettingsRepository(private val context: Context) {

    val settings: Flow<GlobalSettings> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toSettings() }

    suspend fun current(): GlobalSettings = settings.first()

    /** Transform only settings; apply UI/engine side effects after this transaction commits. */
    suspend fun update(transform: (GlobalSettings) -> GlobalSettings) {
        context.dataStore.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs[K_ENGINE] = next.engine?.name ?: ""
            prefs[K_DECODER] = next.decoder.name
            prefs[K_SPEED] = clampSpeed(next.speed)
            prefs[K_AUDIO_LANG] = next.audioLang ?: ""
            prefs[K_SUBTITLE_LANG] = next.subtitleLang ?: ""
            prefs[K_SUB_DELAY] = next.subtitleDelayMs
            prefs[K_AUDIO_DELAY] = next.audioDelayMs
            prefs[K_ASPECT] = next.aspectMode.name

            prefs[K_DOUBLE_TAP] = next.doubleTapSeekMs
            prefs[K_SEEK_SPAN] = next.horizontalSeekSpanMs
            prefs[K_LONG_PRESS_SPEED] = next.longPressSpeed
            prefs[K_TOUCH_LOCK] = next.touchLockEnabled

            prefs[K_SUB_FONT] = next.subtitleFontSizeSp
            prefs[K_SUB_MARGIN] = next.subtitleBottomMarginDp
            prefs[K_SUB_OUTLINE] = next.subtitleOutlineWidthDp
            prefs[K_SUB_ENCODING] = next.subtitleEncodingOverride ?: ""

            prefs[K_FRAME_RATE] = next.frameRateMatching
            prefs[K_AUTO_ROTATE] = next.autoRotateByVideoAspect
            prefs[K_GAIN] = next.audioGainPercent
            prefs[K_AC3_SW] = next.ac3ForceSoftware
            prefs[K_MPV_GPU_NEXT] = next.mpvGpuNext
            prefs[K_MPV_DEBAND] = next.mpvDeband
            prefs[K_MPV_INTERPOLATION] = next.mpvInterpolation

            prefs[K_RESUME] = next.resumeEnabled
            prefs[K_ENDED] = next.endedBehavior.name
            prefs[K_AUTO_NEXT] = next.autoNextEpisode

            prefs[K_BG_AUDIO] = next.backgroundAudio
            prefs[K_THEME] = next.themeMode.name
            prefs[K_HDR_BADGE] = next.showHdrBadge
            prefs[K_AMOLED] = next.amoledDark
            prefs[K_DYNAMIC_COLOR] = next.dynamicColor
            prefs[K_HIDDEN_FOLDERS] = next.hiddenFolders
            prefs[K_LIB_VIEW] = next.libraryViewMode.name
            prefs[K_LIB_SORT] = next.librarySortBy.name
            prefs[K_LIB_ASC] = next.librarySortAscending
            prefs[K_LIB_TAB] = next.libraryTab.name

            prefs[K_UI_SCALE] = clampUiScale(next.uiScaleFactor)
            prefs[K_PREV_SCALE] = clampUiScale(next.previousScaleFactor)
            prefs[K_CAR_MODE] = next.carModeEnabled
            prefs[K_GEST_BRIGHTNESS] = next.brightnessGestureEnabled
            prefs[K_GEST_VOLUME] = next.volumeGestureEnabled
            prefs[K_GEST_SEEK] = next.seekGestureEnabled
            prefs[K_PREV_GEST_BRIGHTNESS] = next.prevBrightnessGesture
            prefs[K_PREV_GEST_VOLUME] = next.prevVolumeGesture
            prefs[K_PREV_GEST_SEEK] = next.prevSeekGesture
        }
    }

    /**
     * 车机模式开关（规格「UI Scale System」/ Coding Rule #9）。
     *
     * 开启备份缩放与三个手势开关并缩放置 1.6f；关闭恢复备份值。
     * 规则本身是 [com.motusplayer.core.model.CarModeRules] 里的纯函数，此处只负责落盘。
     */
    suspend fun setCarMode(enabled: Boolean) {
        update { CarModeRules.toggle(it, enabled) }
    }

    // ── 配置导入 / 导出（CFG-02）──────────────────────────────────────

    fun exportJson(settings: GlobalSettings): String = JSONObject().apply {
        put("version", 2)
        put("engine", settings.engine?.name ?: "")
        put("decoder", settings.decoder.name)
        put("speed", settings.speed.toDouble())
        put("audioLang", settings.audioLang ?: "")
        put("subtitleLang", settings.subtitleLang ?: "")
        put("subtitleDelayMs", settings.subtitleDelayMs)
        put("aspectMode", settings.aspectMode.name)
        put("doubleTapSeekMs", settings.doubleTapSeekMs)
        put("horizontalSeekSpanMs", settings.horizontalSeekSpanMs)
        put("subtitleFontSizeSp", settings.subtitleFontSizeSp.toDouble())
        put("subtitleBottomMarginDp", settings.subtitleBottomMarginDp.toDouble())
        put("frameRateMatching", settings.frameRateMatching)
        put("autoRotateByVideoAspect", settings.autoRotateByVideoAspect)
        put("audioGainPercent", settings.audioGainPercent)
        put("mpvGpuNext", settings.mpvGpuNext)
        put("mpvDeband", settings.mpvDeband)
        put("mpvInterpolation", settings.mpvInterpolation)
        put("resumeEnabled", settings.resumeEnabled)
        put("endedBehavior", settings.endedBehavior.name)
        put("autoNextEpisode", settings.autoNextEpisode)
        put("backgroundAudio", settings.backgroundAudio)
        put("themeMode", settings.themeMode.name)
        put("amoledDark", settings.amoledDark)
        put("dynamicColor", settings.dynamicColor)
        put("uiScaleFactor", settings.uiScaleFactor.toDouble())
        put("brightnessGestureEnabled", settings.brightnessGestureEnabled)
        put("volumeGestureEnabled", settings.volumeGestureEnabled)
        put("seekGestureEnabled", settings.seekGestureEnabled)
    }.toString(2)

    /**
     * 导入配置。字段缺失或非法时保留当前值，**不整份丢弃**（避免导入失败导致设置清空）。
     * @return 是否成功解析
     */
    suspend fun importJson(json: String): Boolean {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return false
        update { s ->
            s.copy(
                engine = obj.optString("engine").takeIf { it.isNotBlank() }
                    ?.let { runCatching { EngineKind.valueOf(it) }.getOrNull() } ?: s.engine,
                decoder = obj.optString("decoder").takeIf { it.isNotBlank() }
                    ?.let { runCatching { DecoderMode.valueOf(it) }.getOrNull() } ?: s.decoder,
                speed = obj.optDouble("speed", s.speed.toDouble()).toFloat().let(::clampSpeed),
                audioLang = obj.optString("audioLang").ifBlank { s.audioLang },
                subtitleLang = obj.optString("subtitleLang").ifBlank { s.subtitleLang },
                aspectMode = obj.optString("aspectMode").takeIf { it.isNotBlank() }
                    ?.let { runCatching { AspectMode.valueOf(it) }.getOrNull() } ?: s.aspectMode,
                doubleTapSeekMs = obj.optLong("doubleTapSeekMs", s.doubleTapSeekMs),
                horizontalSeekSpanMs = obj.optLong("horizontalSeekSpanMs", s.horizontalSeekSpanMs),
                subtitleFontSizeSp = obj.optDouble("subtitleFontSizeSp", s.subtitleFontSizeSp.toDouble()).toFloat(),
                subtitleBottomMarginDp = obj.optDouble("subtitleBottomMarginDp", s.subtitleBottomMarginDp.toDouble()).toFloat(),
                frameRateMatching = obj.optBoolean("frameRateMatching", s.frameRateMatching),
                autoRotateByVideoAspect = obj.optBoolean("autoRotateByVideoAspect", s.autoRotateByVideoAspect),
                audioGainPercent = obj.optInt("audioGainPercent", s.audioGainPercent)
                    .coerceIn(0, MAX_GAIN_PERCENT),
                mpvGpuNext = obj.optBoolean("mpvGpuNext", s.mpvGpuNext),
                mpvDeband = obj.optBoolean("mpvDeband", s.mpvDeband),
                mpvInterpolation = obj.optBoolean("mpvInterpolation", s.mpvInterpolation),
                resumeEnabled = obj.optBoolean("resumeEnabled", s.resumeEnabled),
                endedBehavior = obj.optString("endedBehavior").takeIf { it.isNotBlank() }
                    ?.let { runCatching { EndedBehavior.valueOf(it) }.getOrNull() } ?: s.endedBehavior,
                autoNextEpisode = obj.optBoolean("autoNextEpisode", s.autoNextEpisode),
                backgroundAudio = obj.optBoolean("backgroundAudio", s.backgroundAudio),
                themeMode = obj.optString("themeMode").takeIf { it.isNotBlank() }
                    ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: s.themeMode,
                amoledDark = obj.optBoolean("amoledDark", s.amoledDark),
                dynamicColor = obj.optBoolean("dynamicColor", s.dynamicColor),
                // 导入不写 carModeEnabled：车机模式是运行态，由开关独占管理
                uiScaleFactor = clampUiScale(
                    obj.optDouble("uiScaleFactor", s.uiScaleFactor.toDouble()).toFloat()
                ),
                brightnessGestureEnabled = obj.optBoolean(
                    "brightnessGestureEnabled", s.brightnessGestureEnabled
                ),
                volumeGestureEnabled = obj.optBoolean(
                    "volumeGestureEnabled", s.volumeGestureEnabled
                ),
                seekGestureEnabled = obj.optBoolean("seekGestureEnabled", s.seekGestureEnabled)
            )
        }
        return true
    }

    // ── 映射 ────────────────────────────────────────────────────────────

    private fun Preferences.toSettings(): GlobalSettings = GlobalSettings(
        engine = this[K_ENGINE]?.takeIf { it.isNotBlank() }
            ?.let { runCatching { EngineKind.valueOf(it) }.getOrNull() }
            ?: EngineKind.MPV,
        decoder = this[K_DECODER]?.let { runCatching { DecoderMode.valueOf(it) }.getOrNull() }
            ?: DecoderMode.AUTO,
        speed = clampSpeed(this[K_SPEED] ?: 1f),
        audioLang = this[K_AUDIO_LANG]?.takeIf { it.isNotBlank() },
        subtitleLang = this[K_SUBTITLE_LANG]?.takeIf { it.isNotBlank() },
        subtitleDelayMs = this[K_SUB_DELAY] ?: 0L,
        audioDelayMs = this[K_AUDIO_DELAY] ?: 0L,
        aspectMode = this[K_ASPECT]?.let { runCatching { AspectMode.valueOf(it) }.getOrNull() }
            ?: AspectMode.FIT,

        doubleTapSeekMs = this[K_DOUBLE_TAP] ?: 10_000L,
        horizontalSeekSpanMs = this[K_SEEK_SPAN] ?: 120_000L,
        longPressSpeed = this[K_LONG_PRESS_SPEED] ?: 2f,
        touchLockEnabled = this[K_TOUCH_LOCK] ?: false,

        subtitleFontSizeSp = this[K_SUB_FONT] ?: 18f,
        subtitleBottomMarginDp = this[K_SUB_MARGIN] ?: 48f,
        subtitleOutlineWidthDp = this[K_SUB_OUTLINE] ?: 2f,
        subtitleEncodingOverride = this[K_SUB_ENCODING]?.takeIf { it.isNotBlank() },

        frameRateMatching = this[K_FRAME_RATE] ?: true,
        autoRotateByVideoAspect = this[K_AUTO_ROTATE] ?: true,
        audioGainPercent = (this[K_GAIN] ?: 100).coerceIn(0, MAX_GAIN_PERCENT),
        ac3ForceSoftware = this[K_AC3_SW] ?: false,
        mpvGpuNext = this[K_MPV_GPU_NEXT] ?: false,
        mpvDeband = this[K_MPV_DEBAND] ?: false,
        mpvInterpolation = this[K_MPV_INTERPOLATION] ?: false,

        resumeEnabled = this[K_RESUME] ?: true,
        endedBehavior = this[K_ENDED]?.let { runCatching { EndedBehavior.valueOf(it) }.getOrNull() }
            ?: EndedBehavior.STOP,
        autoNextEpisode = this[K_AUTO_NEXT] ?: true,

        backgroundAudio = this[K_BG_AUDIO] ?: true,
        themeMode = this[K_THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.DARK,
        showHdrBadge = this[K_HDR_BADGE] ?: true,
        amoledDark = this[K_AMOLED] ?: false,
        dynamicColor = this[K_DYNAMIC_COLOR] ?: false,

        hiddenFolders = this[K_HIDDEN_FOLDERS] ?: emptySet(),
        libraryViewMode = this[K_LIB_VIEW]?.let { runCatching { LibraryViewMode.valueOf(it) }.getOrNull() }
            ?: LibraryViewMode.LIST,
        librarySortBy = this[K_LIB_SORT]?.let { runCatching { LibrarySortBy.valueOf(it) }.getOrNull() }
            ?: LibrarySortBy.DATE_ADDED,
        librarySortAscending = this[K_LIB_ASC] ?: false,
        libraryTab = this[K_LIB_TAB]?.let { runCatching { LibraryTab.valueOf(it) }.getOrNull() }
            ?: LibraryTab.FOLDERS,

        uiScaleFactor = clampUiScale(this[K_UI_SCALE] ?: 1f),
        previousScaleFactor = clampUiScale(this[K_PREV_SCALE] ?: 1f),
        carModeEnabled = this[K_CAR_MODE] ?: false,
        brightnessGestureEnabled = this[K_GEST_BRIGHTNESS] ?: true,
        volumeGestureEnabled = this[K_GEST_VOLUME] ?: true,
        seekGestureEnabled = this[K_GEST_SEEK] ?: true,
        prevBrightnessGesture = this[K_PREV_GEST_BRIGHTNESS] ?: true,
        prevVolumeGesture = this[K_PREV_GEST_VOLUME] ?: true,
        prevSeekGesture = this[K_PREV_GEST_SEEK] ?: true
    )

    private companion object {
        val K_ENGINE = stringPreferencesKey("engine")
        val K_DECODER = stringPreferencesKey("decoder")
        val K_SPEED = floatPreferencesKey("speed")
        val K_AUDIO_LANG = stringPreferencesKey("audio_lang")
        val K_SUBTITLE_LANG = stringPreferencesKey("subtitle_lang")
        val K_SUB_DELAY = longPreferencesKey("subtitle_delay")
        val K_AUDIO_DELAY = longPreferencesKey("audio_delay")
        val K_ASPECT = stringPreferencesKey("aspect_mode")

        val K_DOUBLE_TAP = longPreferencesKey("double_tap_seek")
        val K_SEEK_SPAN = longPreferencesKey("seek_span")
        val K_LONG_PRESS_SPEED = floatPreferencesKey("long_press_speed")
        val K_TOUCH_LOCK = booleanPreferencesKey("touch_lock")

        val K_SUB_FONT = floatPreferencesKey("sub_font")
        val K_SUB_MARGIN = floatPreferencesKey("sub_margin")
        val K_SUB_OUTLINE = floatPreferencesKey("sub_outline")
        val K_SUB_ENCODING = stringPreferencesKey("sub_encoding")

        val K_FRAME_RATE = booleanPreferencesKey("frame_rate")
        val K_AUTO_ROTATE = booleanPreferencesKey("auto_rotate")
        val K_GAIN = intPreferencesKey("gain")
        val K_AC3_SW = booleanPreferencesKey("ac3_sw")
        val K_MPV_GPU_NEXT = booleanPreferencesKey("mpv_gpu_next")
        val K_MPV_DEBAND = booleanPreferencesKey("mpv_deband")
        val K_MPV_INTERPOLATION = booleanPreferencesKey("mpv_interpolation")

        val K_RESUME = booleanPreferencesKey("resume")
        val K_ENDED = stringPreferencesKey("ended")
        val K_AUTO_NEXT = booleanPreferencesKey("auto_next")

        val K_BG_AUDIO = booleanPreferencesKey("bg_audio")
        val K_THEME = stringPreferencesKey("theme")
        val K_HDR_BADGE = booleanPreferencesKey("hdr_badge")
        val K_AMOLED = booleanPreferencesKey("amoled_dark")
        val K_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")

        val K_HIDDEN_FOLDERS = stringSetPreferencesKey("hidden_folders")
        val K_LIB_VIEW = stringPreferencesKey("library_view_mode")
        val K_LIB_SORT = stringPreferencesKey("library_sort_by")
        val K_LIB_ASC = booleanPreferencesKey("library_sort_asc")
        val K_LIB_TAB = stringPreferencesKey("library_tab")

        val K_UI_SCALE = floatPreferencesKey("ui_scale")
        val K_PREV_SCALE = floatPreferencesKey("previous_ui_scale")
        val K_CAR_MODE = booleanPreferencesKey("car_mode")
        val K_GEST_BRIGHTNESS = booleanPreferencesKey("gesture_brightness")
        val K_GEST_VOLUME = booleanPreferencesKey("gesture_volume")
        val K_GEST_SEEK = booleanPreferencesKey("gesture_seek")
        val K_PREV_GEST_BRIGHTNESS = booleanPreferencesKey("prev_gesture_brightness")
        val K_PREV_GEST_VOLUME = booleanPreferencesKey("prev_gesture_volume")
        val K_PREV_GEST_SEEK = booleanPreferencesKey("prev_gesture_seek")
    }
}
