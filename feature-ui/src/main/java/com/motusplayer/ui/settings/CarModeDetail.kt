package com.motusplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motusplayer.core.model.MAX_UI_SCALE
import com.motusplayer.core.model.MIN_UI_SCALE
import kotlin.math.roundToInt
import com.motusplayer.ui.R

/**
 * 车机模式详情页（§UI Scale System / Coding Rule #9）。
 *
 * 语义约束：
 * - 车机模式开启时缩放由模式独占，滑块只读，避免覆盖 `previousScaleFactor`；
 * - 关闭车机模式恢复的是**备份的缩放值**，不是硬编码 1.0f，故文案明确提示。
 */
@Composable
internal fun CarModeDetail(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item { SettingsSectionHeader(stringResource(R.string.settings_group_car_mode)) }
        item {
            SettingsCard {
                SwitchRow(
                    label = stringResource(R.string.settings_car_mode),
                    description = stringResource(
                        if (settings.carModeEnabled) R.string.settings_car_mode_on
                        else R.string.settings_car_mode_off
                    ),
                    checked = settings.carModeEnabled,
                    onChange = viewModel::setCarMode
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_group_scale)) }
        item {
            SettingsCard {
                SliderRow(
                    label = stringResource(R.string.settings_ui_scale),
                    value = settings.uiScaleFactor,
                    range = MIN_UI_SCALE..MAX_UI_SCALE,
                    steps = 11,
                    display = "${(settings.uiScaleFactor * 100).roundToInt()}%",
                    onChange = { if (!settings.carModeEnabled) viewModel.setUiScale(it) },
                    enabled = !settings.carModeEnabled
                )
                Text(
                    text = stringResource(R.string.settings_ui_scale_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (settings.carModeEnabled) {
            item {
                SettingsCard { CarModeBullets() }
            }
        }
    }
}

/** 车机模式生效后的行为清单，让用户在开启前就知道会改变什么 */
@Composable
private fun CarModeBullets() {
    val bullets = listOf(
        R.string.settings_car_mode_bullet_gestures,
        R.string.settings_car_mode_bullet_bar,
        R.string.settings_car_mode_bullet_volume,
        R.string.settings_car_mode_bullet_brightness,
        R.string.settings_car_mode_bullet_scale
    )
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        bullets.forEach { res ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 3.dp)
            ) {
                Text(
                    text = "·",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(res),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.settings_car_mode_restore_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary
        )
    }
}
