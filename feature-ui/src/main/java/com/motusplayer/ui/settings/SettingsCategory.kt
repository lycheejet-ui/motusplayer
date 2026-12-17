package com.motusplayer.ui.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.GlobalSettings
import com.motusplayer.core.model.ThemeMode
import kotlin.math.roundToInt
import com.motusplayer.ui.R

/**
 * 设置页一级分类（CFG-01）。
 *
 * 每个枚举项对应一个二级详情页；[SettingsScreen] 只依赖本枚举做状态切换，
 * 不新增导航路由，避免设置页与 NavHost 路由表耦合。
 */
internal enum class SettingsCategory(
    @StringRes val titleRes: Int,
    val icon: ImageVector
) {
    APPEARANCE(R.string.settings_section_appearance, Icons.Rounded.Palette),
    PLAYBACK(R.string.settings_section_playback, Icons.Rounded.PlayCircleOutline),
    GESTURES(R.string.settings_section_gesture, Icons.Rounded.TouchApp),
    SUBTITLE(R.string.settings_section_subtitle, Icons.Rounded.Subtitles),
    CAR_MODE(R.string.settings_section_car_mode, Icons.Rounded.DirectionsCar),
    LIBRARY(R.string.settings_section_library, Icons.Rounded.FolderOff),
    ABOUT(R.string.settings_section_about, Icons.Rounded.Security);

    /**
     * 一级菜单右侧的当前值摘要。
     *
     * 用户不必逐个进入二级页即可确认关键配置，与分类本身共同解决
     * 「长列表来回翻找」的体验问题。
     */
    @Composable
    fun summary(settings: GlobalSettings): String = when (this) {
        APPEARANCE -> stringResource(
            R.string.settings_summary_appearance,
            stringResource(
                when (settings.themeMode) {
                    ThemeMode.SYSTEM -> R.string.settings_theme_system
                    ThemeMode.LIGHT -> R.string.settings_theme_light
                    ThemeMode.DARK -> R.string.settings_theme_dark
                }
            ),
            when {
                settings.amoledDark -> stringResource(R.string.settings_amoled_short)
                settings.dynamicColor -> stringResource(R.string.settings_dynamic_color)
                else -> stringResource(R.string.settings_material_standard)
            }
        )

        PLAYBACK -> stringResource(
            R.string.settings_summary_playback,
            stringResource(
                when (settings.engine ?: EngineKind.MPV) {
                    EngineKind.MPV -> R.string.settings_engine_mpv
                    EngineKind.MEDIA3 -> R.string.settings_engine_media3
                    EngineKind.SYSTEM -> R.string.settings_engine_system
                }
            ),
            stringResource(
                when (settings.decoder) {
                    DecoderMode.AUTO -> R.string.panel_decoder_auto
                    DecoderMode.HW -> R.string.panel_decoder_hw
                    DecoderMode.SW -> R.string.panel_decoder_sw
                }
            )
        )

        GESTURES -> {
            val enabledCount = listOf(
                settings.brightnessGestureEnabled,
                settings.volumeGestureEnabled,
                settings.seekGestureEnabled
            ).count { it }
            val state = when {
                settings.carModeEnabled -> stringResource(R.string.settings_car_mode)
                enabledCount > 0 -> stringResource(R.string.settings_gesture_on)
                else -> stringResource(R.string.settings_gesture_off)
            }
            stringResource(R.string.settings_summary_gestures, enabledCount, state)
        }

        SUBTITLE -> stringResource(
            R.string.settings_summary_subtitle,
            settings.subtitleEncodingOverride?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.panel_encoding_auto),
            "${settings.subtitleFontSizeSp.roundToInt()}sp"
        )

        CAR_MODE -> {
            val scale = "${(settings.uiScaleFactor * 100).roundToInt()}%"
            stringResource(
                if (settings.carModeEnabled) R.string.settings_summary_car_mode_on
                else R.string.settings_summary_car_mode_off,
                scale
            )
        }

        LIBRARY -> stringResource(
            R.string.settings_summary_library,
            settings.hiddenFolders.size
        )

        ABOUT -> stringResource(R.string.settings_summary_about)
    }
}
