package com.motusplayer.ui.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EndedBehavior
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.MAX_UI_SCALE
import com.motusplayer.core.model.MIN_UI_SCALE
import com.motusplayer.core.model.ThemeMode
import kotlin.math.roundToInt
import com.motusplayer.ui.R

/**
 * 现代 Material 3 分组卡片式设置页（中英双语，零网络声明）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    versionName: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var importText by remember { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var showHiddenDialog by remember { mutableStateOf(false) }
    var resultHint by remember { mutableStateOf<String?>(null) }

    val okText = stringResource(R.string.common_ok)
    val importDone = stringResource(R.string.settings_import_done)
    val importFailed = stringResource(R.string.settings_import_failed)
    val exportDone = stringResource(R.string.settings_export_done)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.player_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── 外观 ────────────────────────────────────────────
            item {
                SettingsGroupCard(
                    icon = Icons.Rounded.Palette,
                    title = stringResource(R.string.settings_section_appearance)
                ) {
                    ChipRow(label = stringResource(R.string.settings_theme)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setTheme(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
                                            ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
                                            ThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
                                        }
                                    )
                                }
                            )
                        }
                    }
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_amoled),
                        description = stringResource(R.string.settings_amoled_desc),
                        checked = settings.amoledDark,
                        onChange = viewModel::setAmoledDark
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsDivider()
                        SwitchRow(
                            label = stringResource(R.string.settings_dynamic_color),
                            description = stringResource(R.string.settings_dynamic_color_desc),
                            checked = settings.dynamicColor,
                            onChange = viewModel::setDynamicColor
                        )
                    }
                }
            }

            // ── 播放 ────────────────────────────────────────────
            item {
                SettingsGroupCard(
                    icon = Icons.Rounded.PlayCircleOutline,
                    title = stringResource(R.string.settings_section_playback)
                ) {
                    ChipRow(label = stringResource(R.string.settings_engine)) {
                        EngineKind.entries.forEach { kind ->
                            FilterChip(
                                selected = (settings.engine ?: EngineKind.MPV) == kind,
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
                    SettingsDivider()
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
                        EndedBehavior.entries.forEach { b ->
                            FilterChip(
                                selected = settings.endedBehavior == b,
                                onClick = { viewModel.setEndedBehavior(b) },
                                label = {
                                    Text(
                                        when (b) {
                                            EndedBehavior.STOP -> stringResource(R.string.settings_ended_stop)
                                            EndedBehavior.NEXT_EPISODE -> stringResource(R.string.settings_ended_next)
                                            EndedBehavior.LOOP -> stringResource(R.string.settings_ended_loop)
                                        }
                                    )
                                }
                            )
                        }
                    }
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_background_audio),
                        description = stringResource(R.string.settings_background_audio_desc),
                        icon = Icons.Rounded.Headphones,
                        checked = settings.backgroundAudio,
                        onChange = viewModel::setBackgroundAudio
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_auto_rotate),
                        checked = settings.autoRotateByVideoAspect,
                        onChange = viewModel::setAutoRotate
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_frame_rate),
                        checked = settings.frameRateMatching,
                        onChange = viewModel::setFrameRateMatching
                    )
                    SettingsDivider()
                    SliderRow(
                        label = stringResource(R.string.settings_audio_gain),
                        value = settings.audioGainPercent.toFloat(),
                        range = 100f..200f,
                        steps = 9,
                        display = "${settings.audioGainPercent}%",
                        onChange = { viewModel.setGain(it.toInt()) }
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_mpv_gpu_next),
                        description = stringResource(R.string.settings_mpv_gpu_next_desc),
                        checked = settings.mpvGpuNext,
                        onChange = viewModel::setMpvGpuNext
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_mpv_deband),
                        checked = settings.mpvDeband,
                        onChange = viewModel::setMpvDeband
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_mpv_interpolation),
                        checked = settings.mpvInterpolation,
                        onChange = viewModel::setMpvInterpolation
                    )
                }
            }

            // ── 车机模式（§UI Scale System / Coding Rule #9）─────
            item {
                SettingsGroupCard(
                    icon = Icons.Rounded.DirectionsCar,
                    title = stringResource(R.string.settings_section_car_mode)
                ) {
                    SwitchRow(
                        label = stringResource(R.string.settings_car_mode),
                        description = stringResource(
                            if (settings.carModeEnabled) R.string.settings_car_mode_on
                            else R.string.settings_car_mode_off
                        ),
                        checked = settings.carModeEnabled,
                        onChange = viewModel::setCarMode
                    )
                    SettingsDivider()
                    SliderRow(
                        label = stringResource(R.string.settings_ui_scale),
                        value = settings.uiScaleFactor,
                        range = MIN_UI_SCALE..MAX_UI_SCALE,
                        steps = 11,
                        display = "${(settings.uiScaleFactor * 100).roundToInt()}%",
                        // 车机模式下缩放由模式独占，滑块只读，避免覆盖 previousScaleFactor 语义
                        onChange = { if (!settings.carModeEnabled) viewModel.setUiScale(it) }
                    )
                    if (settings.carModeEnabled) {
                        SettingsDivider()
                        CarModeBullets()
                    }
                }
            }

            // ── 手势 ────────────────────────────────────────────
            item {
                SettingsGroupCard(
                    icon = Icons.Rounded.TouchApp,
                    title = stringResource(R.string.settings_section_gesture)
                ) {
                    val gestureLocked = settings.carModeEnabled
                    val lockedHint = stringResource(R.string.settings_gesture_locked_by_car_mode)
                    SwitchRow(
                        label = stringResource(R.string.settings_gesture_brightness),
                        description = if (gestureLocked) lockedHint else null,
                        checked = settings.brightnessGestureEnabled,
                        onChange = { if (!gestureLocked) viewModel.setBrightnessGesture(it) }
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_gesture_volume),
                        description = if (gestureLocked) lockedHint else null,
                        checked = settings.volumeGestureEnabled,
                        onChange = { if (!gestureLocked) viewModel.setVolumeGesture(it) }
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_gesture_seek),
                        description = if (gestureLocked) lockedHint else null,
                        checked = settings.seekGestureEnabled,
                        onChange = { if (!gestureLocked) viewModel.setSeekGesture(it) }
                    )
                    SettingsDivider()
                    SliderRow(
                        label = stringResource(R.string.settings_double_tap),
                        value = (settings.doubleTapSeekMs / 1000f),
                        range = 5f..60f,
                        steps = 10,
                        display = stringResource(R.string.common_seconds, (settings.doubleTapSeekMs / 1000).toInt()),
                        onChange = { viewModel.setDoubleTapSeek((it * 1000).toLong()) }
                    )
                    SettingsDivider()
                    SliderRow(
                        label = stringResource(R.string.settings_seek_span),
                        value = (settings.horizontalSeekSpanMs / 1000f),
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

            // ── 字幕 ────────────────────────────────────────────
            item {
                SettingsGroupCard(
                    icon = Icons.Rounded.Subtitles,
                    title = stringResource(R.string.settings_section_subtitle)
                ) {
                    // 实时字幕预览框
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF12161C))
                            .padding(vertical = 18.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.settings_subtitle_preview),
                            color = Color.White,
                            fontSize = settings.subtitleFontSizeSp.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            style = TextStyle(
                                shadow = Shadow(
                                    color = Color.Black,
                                    offset = Offset(settings.subtitleOutlineWidthDp, settings.subtitleOutlineWidthDp),
                                    blurRadius = settings.subtitleOutlineWidthDp * 2.5f
                                )
                            )
                        )
                    }
                    Spacer(Modifier.height(6.dp))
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
                        display = "${"%.1f".format(settings.subtitleOutlineWidthDp)}dp",
                        onChange = viewModel::setSubtitleOutline
                    )
                    SettingsDivider()
                    ChipRow(label = stringResource(R.string.settings_subtitle_encoding)) {
                        DEFAULT_CHARSETS.forEach { (code, labelRes) ->
                            val label = if (labelRes != null) stringResource(labelRes) else code.orEmpty()
                            FilterChip(
                                selected = settings.subtitleEncodingOverride.equals(code, ignoreCase = true) ||
                                    (code == null && settings.subtitleEncodingOverride.isNullOrBlank()),
                                onClick = { viewModel.setSubtitleEncoding(code) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            // ── 媒体库 ──────────────────────────────────────────
            item {
                SettingsGroupCard(
                    icon = Icons.Rounded.FolderOff,
                    title = stringResource(R.string.settings_section_library)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = settings.hiddenFolders.isNotEmpty()) {
                                showHiddenDialog = true
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_hidden_folders),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (settings.hiddenFolders.isEmpty()) {
                                stringResource(R.string.settings_hidden_folders_none)
                            } else {
                                stringResource(R.string.settings_hidden_folders_count, settings.hiddenFolders.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // ── 备份与关于 ──────────────────────────────────────
            item {
                SettingsGroupCard(
                    icon = Icons.Rounded.Security,
                    title = stringResource(R.string.settings_section_about)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(viewModel.exportJson()))
                            resultHint = exportDone
                        }) { Text(stringResource(R.string.settings_export)) }

                        TextButton(onClick = { showImport = !showImport }) {
                            Text(stringResource(R.string.settings_import))
                        }
                    }

                    if (showImport) {
                        OutlinedTextField(
                            value = importText,
                            onValueChange = { importText = it },
                            label = { Text("JSON") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(onClick = {
                            viewModel.importJson(importText) { ok ->
                                resultHint = if (ok) importDone else importFailed
                            }
                            showImport = false
                        }) { Text(okText) }
                    }

                    resultHint?.let { hint ->
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }

                    SettingsDivider()
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_version, versionName),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.settings_offline_badge),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }

    if (showHiddenDialog) {
        AlertDialog(
            onDismissRequest = { showHiddenDialog = false },
            title = { Text(stringResource(R.string.settings_hidden_folders)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    settings.hiddenFolders.sorted().forEach { path ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = path.trimStart('/').ifBlank { "/" },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.unhideFolder(path) }) {
                                Text(stringResource(R.string.settings_hidden_folders_restore))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHiddenDialog = false }) {
                    Text(stringResource(R.string.common_ok))
                }
            }
        )
    }
}

private val DEFAULT_CHARSETS: List<Pair<String?, Int?>> = listOf(
    null to R.string.panel_encoding_auto,
    "UTF-8" to null,
    "GBK" to null,
    "BIG5" to null,
    "Shift_JIS" to null
)

@Composable
private fun SettingsGroupCard(
    icon: ImageVector,
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                content = content
            )
        }
    }
}

@Composable
private fun CarModeBullets() {
    val bullets = listOf(
        R.string.settings_car_mode_bullet_gestures,
        R.string.settings_car_mode_bullet_bar,
        R.string.settings_car_mode_bullet_volume,
        R.string.settings_car_mode_bullet_brightness,
        R.string.settings_car_mode_bullet_scale
    )
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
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
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_car_mode_restore_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 6.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    description: String? = null,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(
    label: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 6.dp)
        ) { content() }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    display: String,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                text = display,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps
        )
    }
}
