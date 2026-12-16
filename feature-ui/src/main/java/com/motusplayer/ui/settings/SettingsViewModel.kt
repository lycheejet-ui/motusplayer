package com.motusplayer.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EndedBehavior
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.GlobalSettings
import com.motusplayer.core.model.ThemeMode
import com.motusplayer.core.model.clampUiScale
import com.motusplayer.settings.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 设置页（CFG-01 / CFG-02） */
class SettingsViewModel(
    private val repository: SettingsRepository
) : ViewModel() {

    val settings: StateFlow<GlobalSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, GlobalSettings())

    fun setEngine(engine: EngineKind?) = update { it.copy(engine = engine) }

    fun setDecoder(mode: DecoderMode) = update { it.copy(decoder = mode) }

    fun setDefaultSpeed(speed: Float) = update { it.copy(speed = speed) }

    fun setResume(enabled: Boolean) = update { it.copy(resumeEnabled = enabled) }

    fun setEndedBehavior(behavior: EndedBehavior) = update { it.copy(endedBehavior = behavior) }

    fun setDoubleTapSeek(ms: Long) = update { it.copy(doubleTapSeekMs = ms) }

    fun setSeekSpan(ms: Long) = update { it.copy(horizontalSeekSpanMs = ms) }

    fun setLongPressSpeed(speed: Float) = update { it.copy(longPressSpeed = speed) }

    fun setSubtitleLang(lang: String?) = update { it.copy(subtitleLang = lang) }

    fun setSubtitleSize(sp: Float) = update { it.copy(subtitleFontSizeSp = sp) }

    fun setSubtitleMargin(dp: Float) = update { it.copy(subtitleBottomMarginDp = dp) }

    fun setSubtitleOutline(dp: Float) = update { it.copy(subtitleOutlineWidthDp = dp) }

    fun setSubtitleEncoding(encoding: String?) =
        update { it.copy(subtitleEncodingOverride = encoding?.takeIf { e -> e.isNotBlank() }) }

    fun setFrameRateMatching(enabled: Boolean) = update { it.copy(frameRateMatching = enabled) }

    fun setAutoRotate(enabled: Boolean) = update { it.copy(autoRotateByVideoAspect = enabled) }

    fun setBackgroundAudio(enabled: Boolean) = update { it.copy(backgroundAudio = enabled) }

    fun setMpvGpuNext(enabled: Boolean) = update { it.copy(mpvGpuNext = enabled) }

    fun setMpvDeband(enabled: Boolean) = update { it.copy(mpvDeband = enabled) }

    fun setMpvInterpolation(enabled: Boolean) = update { it.copy(mpvInterpolation = enabled) }

    fun setGain(percent: Int) = update { it.copy(audioGainPercent = percent) }

    fun setTheme(mode: ThemeMode) = update { it.copy(themeMode = mode) }

    fun setAmoledDark(enabled: Boolean) = update { it.copy(amoledDark = enabled) }

    fun setDynamicColor(enabled: Boolean) = update { it.copy(dynamicColor = enabled) }

    fun unhideFolder(path: String) = update { it.copy(hiddenFolders = it.hiddenFolders - path) }

    fun setAspect(mode: AspectMode) = update { it.copy(aspectMode = mode) }

    // ── 车机模式 / 界面缩放（§UI Scale System）────────────────────────

    /**
     * 车机模式开关。缩放与手势的备份/恢复规则在 [com.motusplayer.core.model.CarModeRules]，
     * 仓储层负责落盘，避免同一规则出现两处实现。
     */
    fun setCarMode(enabled: Boolean) {
        viewModelScope.launch { repository.setCarMode(enabled) }
    }

    fun setUiScale(scale: Float) = update { it.copy(uiScaleFactor = clampUiScale(scale)) }

    fun setBrightnessGesture(enabled: Boolean) =
        update { it.copy(brightnessGestureEnabled = enabled) }

    fun setVolumeGesture(enabled: Boolean) = update { it.copy(volumeGestureEnabled = enabled) }

    fun setSeekGesture(enabled: Boolean) = update { it.copy(seekGestureEnabled = enabled) }

    fun exportJson(): String = repository.exportJson(settings.value)

    fun importJson(json: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            onResult(repository.importJson(json))
        }
    }

    private fun update(transform: (GlobalSettings) -> GlobalSettings) {
        viewModelScope.launch { repository.update(transform) }
    }
}
