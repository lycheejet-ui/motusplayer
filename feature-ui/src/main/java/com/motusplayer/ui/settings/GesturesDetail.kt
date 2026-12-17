package com.motusplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motusplayer.ui.R

/**
 * 手势详情页。
 *
 * 车机模式下三个手势开关由 [com.motusplayer.core.model.CarModeRules] 强制关闭并备份，
 * 此处必须同步置灰，否则用户会误以为改动生效（关闭车机模式后被备份值覆盖）。
 * 顶部给出显式提示，说明锁定原因与解除路径。
 */
@Composable
internal fun GesturesDetail(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val locked = settings.carModeEnabled
    val lockedHint = stringResource(R.string.settings_gesture_locked_by_car_mode)

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (locked) {
            item {
                SettingsNotice(
                    icon = Icons.Rounded.Lock,
                    text = stringResource(R.string.settings_car_mode_bullet_gestures)
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_group_gesture_switches)) }
        item {
            SettingsCard {
                SwitchRow(
                    label = stringResource(R.string.settings_gesture_brightness),
                    description = if (locked) lockedHint else null,
                    checked = settings.brightnessGestureEnabled,
                    onChange = { if (!locked) viewModel.setBrightnessGesture(it) },
                    enabled = !locked
                )
                SettingsDivider()
                SwitchRow(
                    label = stringResource(R.string.settings_gesture_volume),
                    description = if (locked) lockedHint else null,
                    checked = settings.volumeGestureEnabled,
                    onChange = { if (!locked) viewModel.setVolumeGesture(it) },
                    enabled = !locked
                )
                SettingsDivider()
                SwitchRow(
                    label = stringResource(R.string.settings_gesture_seek),
                    description = if (locked) lockedHint else null,
                    checked = settings.seekGestureEnabled,
                    onChange = { if (!locked) viewModel.setSeekGesture(it) },
                    enabled = !locked
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_group_gesture_tuning)) }
        item {
            SettingsCard {
                SliderRow(
                    label = stringResource(R.string.settings_double_tap),
                    value = settings.doubleTapSeekMs / 1000f,
                    range = 5f..60f,
                    steps = 10,
                    display = stringResource(R.string.common_seconds, (settings.doubleTapSeekMs / 1000).toInt()),
                    onChange = { viewModel.setDoubleTapSeek((it * 1000).toLong()) }
                )
                SettingsDivider()
                SliderRow(
                    label = stringResource(R.string.settings_seek_span),
                    value = settings.horizontalSeekSpanMs / 1000f,
                    range = 30f..300f,
                    steps = 26,
                    display = stringResource(R.string.common_seconds, (settings.horizontalSeekSpanMs / 1000).toInt()),
                    onChange = { viewModel.setSeekSpan((it * 1000).toLong()) }
                )
                SettingsDivider()
                SliderRow(
                    label = stringResource(R.string.settings_long_press_speed),
                    value = settings.longPressSpeed,
                    range = 1.5f..4f,
                    steps = 9,
                    display = "${settings.longPressSpeed}x",
                    onChange = viewModel::setLongPressSpeed
                )
            }
        }
    }
}
