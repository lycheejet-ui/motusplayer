package com.motusplayer.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.motusplayer.ui.R
import com.motusplayer.ui.theme.PlayerColors

/**
 * 车机模式边缘按钮（§UI Scale System 第 4 条）。
 *
 * 车机模式下触摸手势全部关闭，音量/亮度改由屏幕左右边缘的常驻按钮接管：
 * 左侧竖排 = 音量 +/−，右侧竖排 = 亮度 +/−。
 *
 * 尺寸刻意大于普通控制栏按钮（64dp 基础值），因为在车机上点击精度低；
 * 仅在 `carModeEnabled = true` 时由调用方渲染，普通模式不显示。
 */
@Composable
fun CarModeEdgeControls(
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onBrightnessUp: () -> Unit,
    onBrightnessDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EdgeButton(
                icon = Icons.Rounded.VolumeUp,
                desc = stringResource(R.string.car_mode_volume_up),
                onClick = onVolumeUp
            )
            EdgeButton(
                icon = Icons.Rounded.VolumeDown,
                desc = stringResource(R.string.car_mode_volume_down),
                onClick = onVolumeDown
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EdgeButton(
                icon = Icons.Rounded.BrightnessHigh,
                desc = stringResource(R.string.car_mode_brightness_up),
                onClick = onBrightnessUp
            )
            EdgeButton(
                icon = Icons.Rounded.BrightnessLow,
                desc = stringResource(R.string.car_mode_brightness_down),
                onClick = onBrightnessDown
            )
        }
    }
}

@Composable
private fun EdgeButton(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(64.dp),
        shape = RoundedCornerShape(16.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = PlayerColors.glassSurface
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = PlayerColors.text,
            modifier = Modifier.size(30.dp)
        )
    }
}
