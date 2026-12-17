package com.motusplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EndedBehavior
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.MAX_GAIN_PERCENT
import com.motusplayer.ui.R

/**
 * 播放详情页（CFG-01）。
 *
 * 原先 13 个条目堆在同一张卡片里，是「大长条」的主要来源。
 * 现按决策关联性拆为四个小节：
 * 1. 内核与解码 —— 决定兼容性的第一层选择；
 * 2. 画面增强 —— 仅 MPV 生效的画质选项；
 * 3. 播放行为 —— 倍速、续播、结束行为；
 * 4. 音频与屏幕 —— 后台播放、音量增益、旋转与帧率匹配。
 */
@Composable
internal fun PlaybackDetail(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val engine = settings.engine ?: EngineKind.MPV
    // MPV 专属选项仅在选用 MPV 内核时可编辑，避免无效配置造成困惑
    val mpvOnly = engine == EngineKind.MPV

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // ── 内核与解码 ─────────────────────────────────────
        item { SettingsSectionHeader(stringResource(R.string.settings_group_engine)) }
        item {
            SettingsCard {
                ChipRow(label = stringResource(R.string.settings_engine)) {
                    EngineKind.entries.forEach { kind ->
                        FilterChip(
                            selected = engine == kind,
                            onClick = { viewModel.setEngine(kind) },
                            label = {
                                Text(
                                    when (kind) {
                                        EngineKind.MPV -> stringResource(R.string.settings_engine_mpv)
                                        EngineKind.MEDIA3 -> stringResource(R.string.settings_engine_media3)
                                        EngineKind.SYSTEM -> stringResource(R.string.settings_engine_system)
                                    }
                                )
                            }
                        )
                    }
                }
                SettingsDivider()
                ChipRow(label = stringResource(R.string.settings_decoder)) {
                    DecoderMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.decoder == mode,
                            onClick = { viewModel.setDecoder(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        DecoderMode.AUTO -> stringResource(R.string.panel_decoder_auto)
                                        DecoderMode.HW -> stringResource(R.string.panel_decoder_hw)
                                        DecoderMode.SW -> stringResource(R.string.panel_decoder_sw)
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }

        // ── 画面增强 ───────────────────────────────────────
        item { SettingsSectionHeader(stringResource(R.string.settings_group_picture)) }
        item {
            SettingsCard {
                SwitchRow(
                    label = stringResource(R.string.settings_frame_rate),
                    checked = settings.frameRateMatching,
                    onChange = viewModel::setFrameRateMatching
                )
                SettingsDivider()
                SwitchRow(
                    label = stringResource(R.string.settings_mpv_gpu_next),
                    description = stringResource(R.string.settings_mpv_gpu_next_desc),
                    checked = settings.mpvGpuNext,
                    onChange = viewModel::setMpvGpuNext,
                    enabled = mpvOnly
                )
                SettingsDivider()
                SwitchRow(
                    label = stringResource(R.string.settings_mpv_deband),
                    checked = settings.mpvDeband,
                    onChange = viewModel::setMpvDeband,
                    enabled = mpvOnly
                )
                SettingsDivider()
                SwitchRow(
                    label = stringResource(R.string.settings_mpv_interpolation),
                    checked = settings.mpvInterpolation,
                    onChange = viewModel::setMpvInterpolation,
                    enabled = mpvOnly
                )
            }
        }

        // ── 播放行为 ───────────────────────────────────────
        item { SettingsSectionHeader(stringResource(R.string.settings_group_playback_behaviour)) }
        item {
            SettingsCard {
                SliderRow(
                    label = stringResource(R.string.settings_default_speed),
                    value = settings.speed,
                    range = 0.25f..4f,
                    steps = 14,
                    display = "${settings.speed}x",
                    onChange = viewModel::setDefaultSpeed
                )
                SettingsDivider()
                SwitchRow(
                    label = stringResource(R.string.settings_resume),
                    checked = settings.resumeEnabled,
                    onChange = viewModel::setResume
                )
                SettingsDivider()
                ChipRow(label = stringResource(R.string.settings_ended_behavior)) {
                    EndedBehavior.entries.forEach { behavior ->
                        FilterChip(
                            selected = settings.endedBehavior == behavior,
                            onClick = { viewModel.setEndedBehavior(behavior) },
                            label = {
                                Text(
                                    when (behavior) {
                                        EndedBehavior.STOP -> stringResource(R.string.settings_ended_stop)
                                        EndedBehavior.NEXT_EPISODE -> stringResource(R.string.settings_ended_next)
                                        EndedBehavior.LOOP -> stringResource(R.string.settings_ended_loop)
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }

        // ── 音频与屏幕 ─────────────────────────────────────
        item { SettingsSectionHeader(stringResource(R.string.settings_group_audio)) }
        item {
            SettingsCard {
                SwitchRow(
                    label = stringResource(R.string.settings_background_audio),
                    description = stringResource(R.string.settings_background_audio_desc),
                    checked = settings.backgroundAudio,
                    onChange = viewModel::setBackgroundAudio
                )
                SettingsDivider()
                SliderRow(
                    label = stringResource(R.string.settings_audio_gain),
                    value = settings.audioGainPercent.toFloat(),
                    range = 100f..MAX_GAIN_PERCENT.toFloat(),
                    steps = 9,
                    display = "${settings.audioGainPercent}%",
                    onChange = { viewModel.setGain(it.toInt()) }
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_group_screen)) }
        item {
            SettingsCard {
                SwitchRow(
                    label = stringResource(R.string.settings_auto_rotate),
                    checked = settings.autoRotateByVideoAspect,
                    onChange = viewModel::setAutoRotate
                )
            }
        }
    }
}
