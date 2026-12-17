package com.motusplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import com.motusplayer.ui.R

/** 可选字幕编码：null 表示自动检测（SUB-02） */
private val DEFAULT_CHARSETS: List<Pair<String?, Int?>> = listOf(
    null to R.string.panel_encoding_auto,
    "UTF-8" to null,
    "GBK" to null,
    "BIG5" to null,
    "Shift_JIS" to null
)

/**
 * 字幕详情页：实时预览 + 文字样式 + 字符编码。
 *
 * 预览框直接使用当前的字号与描边参数渲染样例文本，用户调整滑块即可看到效果，
 * 无需进入播放页验证。
 */
@Composable
internal fun SubtitleDetail(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            SubtitlePreviewStage {
                Text(
                    text = stringResource(R.string.settings_subtitle_preview),
                    color = Color.White,
                    fontSize = settings.subtitleFontSizeSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black,
                            offset = Offset(
                                settings.subtitleOutlineWidthDp,
                                settings.subtitleOutlineWidthDp
                            ),
                            blurRadius = settings.subtitleOutlineWidthDp * 2.5f
                        )
                    )
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${settings.subtitleFontSizeSp.toInt()}sp · ${settings.subtitleBottomMarginDp.toInt()}dp",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_group_subtitle_style)) }
        item {
            SettingsCard {
                SliderRow(
                    label = stringResource(R.string.settings_subtitle_size),
                    value = settings.subtitleFontSizeSp,
                    range = 12f..36f,
                    steps = 11,
                    display = "${settings.subtitleFontSizeSp.toInt()}sp",
                    onChange = viewModel::setSubtitleSize
                )
                SettingsDivider()
                SliderRow(
                    label = stringResource(R.string.settings_subtitle_margin),
                    value = settings.subtitleBottomMarginDp,
                    range = 8f..200f,
                    steps = 23,
                    display = "${settings.subtitleBottomMarginDp.toInt()}dp",
                    onChange = viewModel::setSubtitleMargin
                )
                SettingsDivider()
                SliderRow(
                    label = stringResource(R.string.settings_subtitle_outline),
                    value = settings.subtitleOutlineWidthDp,
                    range = 0f..5f,
                    steps = 9,
                    display = "${String.format(Locale.US, "%.1f", settings.subtitleOutlineWidthDp)}dp",
                    onChange = viewModel::setSubtitleOutline
                )
            }
        }

        item { SettingsSectionHeader(stringResource(R.string.settings_group_subtitle_encoding)) }
        item {
            SettingsCard {
                ChipRow(label = stringResource(R.string.settings_subtitle_encoding)) {
                    DEFAULT_CHARSETS.forEach { (code, labelRes) ->
                        val label = if (labelRes != null) stringResource(labelRes) else code.orEmpty()
                        FilterChip(
                            selected = settings.subtitleEncodingOverride
                                .equals(code, ignoreCase = true) ||
                                (code == null && settings.subtitleEncodingOverride.isNullOrBlank()),
                            onClick = { viewModel.setSubtitleEncoding(code) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    }
}
