package com.motusplayer.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.motusplayer.core.model.AspectMode
import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.EngineKind
import com.motusplayer.core.model.PreparedSubtitle
import com.motusplayer.core.model.SleepTimerOption
import com.motusplayer.core.model.TrackInfo
import com.motusplayer.core.model.TrackKey
import com.motusplayer.core.model.VideoEq
import com.motusplayer.core.player.SleepTimerState
import com.motusplayer.library.MediaItem
import com.motusplayer.ui.R
import com.motusplayer.ui.common.formatDuration
import com.motusplayer.ui.theme.PlayerColors
import kotlin.math.abs

enum class PlayerPanelTab { SETTINGS, SUBTITLE, AUDIO, EPISODES }

/**
 * 自适应播放面板容器：
 * - 横屏：右侧半透明毛玻璃抽屉（不遮挡左侧主画面）
 * - 竖屏：圆角底部 ModalBottomSheet
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptivePlayerPanel(
    visible: Boolean,
    isLandscape: Boolean,
    activeTab: PlayerPanelTab,
    onSelectTab: (PlayerPanelTab) -> Unit,
    engineKind: EngineKind,
    tracks: TrackInfo,
    speed: Float,
    aspect: AspectMode,
    decoder: DecoderMode,
    activeDecoderName: String? = null,
    videoEq: VideoEq = VideoEq(),
    deband: Boolean = false,
    interpolation: Boolean = false,
    audioDelayMs: Long = 0L,
    backgroundAudio: Boolean,
    sleepTimer: SleepTimerState,
    subtitleDelayMs: Long,
    subtitleFontSizeSp: Float,
    subtitleBottomMarginDp: Float,
    subtitleEncoding: String?,
    externalSubtitles: List<PreparedSubtitle>,
    playlist: List<MediaItem>,
    currentMediaId: Long?,
    volumeGainPercent: Int,
    onSelectEngine: (EngineKind) -> Unit,
    onSpeed: (Float) -> Unit,
    onAspect: (AspectMode) -> Unit,
    onDecoder: (DecoderMode) -> Unit,
    onVideoEq: (VideoEq) -> Unit,
    onDeband: (Boolean) -> Unit,
    onInterpolation: (Boolean) -> Unit,
    onAudioDelay: (Long) -> Unit,
    onBackgroundAudio: (Boolean) -> Unit,
    onSleepTimer: (SleepTimerOption) -> Unit,
    onAudio: (TrackKey?) -> Unit,
    onVolumeGain: (Int) -> Unit,
    onSubtitle: (TrackKey?) -> Unit,
    onLoadExternalSubtitle: () -> Unit,
    onSubtitleDelay: (Long) -> Unit,
    onSubtitleFontSize: (Float) -> Unit,
    onSubtitleBottomMargin: (Float) -> Unit,
    onSubtitleEncoding: (String?) -> Unit,
    onSelectEpisode: (Long) -> Unit,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (isLandscape) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss
                        )
                )
            }

            AnimatedVisibility(
                visible = visible,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Surface(
                    color = PlayerColors.glassSurface,
                    contentColor = Color.White,
                    border = BorderStroke(1.dp, PlayerColors.glassBorder),
                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                    modifier = Modifier
                        .width(376.dp)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(top = 8.dp)
                    ) {
                        PanelHeaderBar(
                            activeTab = activeTab,
                            hasEpisodes = playlist.size > 1,
                            onSelectTab = onSelectTab,
                            onDismiss = onDismiss
                        )
                        PlayerPanelBody(
                            activeTab = activeTab,
                            engineKind = engineKind,
                            tracks = tracks,
                            speed = speed,
                            aspect = aspect,
                            decoder = decoder,
                            activeDecoderName = activeDecoderName,
                            videoEq = videoEq,
                            deband = deband,
                            interpolation = interpolation,
                            audioDelayMs = audioDelayMs,
                            backgroundAudio = backgroundAudio,
                            sleepTimer = sleepTimer,
                            subtitleDelayMs = subtitleDelayMs,
                            subtitleFontSizeSp = subtitleFontSizeSp,
                            subtitleBottomMarginDp = subtitleBottomMarginDp,
                            subtitleEncoding = subtitleEncoding,
                            externalSubtitles = externalSubtitles,
                            playlist = playlist,
                            currentMediaId = currentMediaId,
                            volumeGainPercent = volumeGainPercent,
                            onSelectEngine = onSelectEngine,
                            onSpeed = onSpeed,
                            onAspect = onAspect,
                            onDecoder = onDecoder,
                            onVideoEq = onVideoEq,
                            onDeband = onDeband,
                            onInterpolation = onInterpolation,
                            onAudioDelay = onAudioDelay,
                            onBackgroundAudio = onBackgroundAudio,
                            onSleepTimer = onSleepTimer,
                            onAudio = onAudio,
                            onVolumeGain = onVolumeGain,
                            onSubtitle = onSubtitle,
                            onLoadExternalSubtitle = onLoadExternalSubtitle,
                            onSubtitleDelay = onSubtitleDelay,
                            onSubtitleFontSize = onSubtitleFontSize,
                            onSubtitleBottomMargin = onSubtitleBottomMargin,
                            onSubtitleEncoding = onSubtitleEncoding,
                            onSelectEpisode = onSelectEpisode,
                            onSelectChapter = onSelectChapter
                        )
                    }
                }
            }
        }
    } else if (visible) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = Color(0xFF151920),
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(500.dp)
            ) {
                PanelHeaderBar(
                    activeTab = activeTab,
                    hasEpisodes = playlist.size > 1,
                    onSelectTab = onSelectTab,
                    onDismiss = onDismiss
                )
                PlayerPanelBody(
                    activeTab = activeTab,
                    engineKind = engineKind,
                    tracks = tracks,
                    speed = speed,
                    aspect = aspect,
                    decoder = decoder,
                    activeDecoderName = activeDecoderName,
                    videoEq = videoEq,
                    deband = deband,
                    interpolation = interpolation,
                    audioDelayMs = audioDelayMs,
                    backgroundAudio = backgroundAudio,
                    sleepTimer = sleepTimer,
                    subtitleDelayMs = subtitleDelayMs,
                    subtitleFontSizeSp = subtitleFontSizeSp,
                    subtitleBottomMarginDp = subtitleBottomMarginDp,
                    subtitleEncoding = subtitleEncoding,
                    externalSubtitles = externalSubtitles,
                    playlist = playlist,
                    currentMediaId = currentMediaId,
                    volumeGainPercent = volumeGainPercent,
                    onSelectEngine = onSelectEngine,
                    onSpeed = onSpeed,
                    onAspect = onAspect,
                    onDecoder = onDecoder,
                    onVideoEq = onVideoEq,
                    onDeband = onDeband,
                    onInterpolation = onInterpolation,
                    onAudioDelay = onAudioDelay,
                    onBackgroundAudio = onBackgroundAudio,
                    onSleepTimer = onSleepTimer,
                    onAudio = onAudio,
                    onVolumeGain = onVolumeGain,
                    onSubtitle = onSubtitle,
                    onLoadExternalSubtitle = onLoadExternalSubtitle,
                    onSubtitleDelay = onSubtitleDelay,
                    onSubtitleFontSize = onSubtitleFontSize,
                    onSubtitleBottomMargin = onSubtitleBottomMargin,
                    onSubtitleEncoding = onSubtitleEncoding,
                    onSelectEpisode = onSelectEpisode,
                    onSelectChapter = onSelectChapter
                )
            }
        }
    }
}

@Composable
private fun PanelHeaderBar(
    activeTab: PlayerPanelTab,
    hasEpisodes: Boolean,
    onSelectTab: (PlayerPanelTab) -> Unit,
    onDismiss: () -> Unit
) {
    val tabs = buildList {
        add(PlayerPanelTab.SETTINGS to stringResource(R.string.panel_tab_settings))
        add(PlayerPanelTab.SUBTITLE to stringResource(R.string.panel_tab_subtitle))
        add(PlayerPanelTab.AUDIO to stringResource(R.string.panel_tab_audio))
        if (hasEpisodes) add(PlayerPanelTab.EPISODES to stringResource(R.string.panel_tab_episodes))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tabs.forEach { (tab, label) ->
                val selected = tab == activeTab
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (selected) PlayerColors.accent else Color.White.copy(alpha = 0.1f),
                    contentColor = if (selected) Color(0xFF062621) else Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onSelectTab(tab) }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.panel_close), tint = Color.White)
        }
    }
    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerPanelBody(
    activeTab: PlayerPanelTab,
    engineKind: EngineKind,
    tracks: TrackInfo,
    speed: Float,
    aspect: AspectMode,
    decoder: DecoderMode,
    activeDecoderName: String? = null,
    videoEq: VideoEq,
    deband: Boolean,
    interpolation: Boolean,
    audioDelayMs: Long,
    backgroundAudio: Boolean,
    sleepTimer: SleepTimerState,
    subtitleDelayMs: Long,
    subtitleFontSizeSp: Float,
    subtitleBottomMarginDp: Float,
    subtitleEncoding: String?,
    externalSubtitles: List<PreparedSubtitle>,
    playlist: List<MediaItem>,
    currentMediaId: Long?,
    volumeGainPercent: Int,
    onSelectEngine: (EngineKind) -> Unit,
    onSpeed: (Float) -> Unit,
    onAspect: (AspectMode) -> Unit,
    onDecoder: (DecoderMode) -> Unit,
    onVideoEq: (VideoEq) -> Unit,
    onDeband: (Boolean) -> Unit,
    onInterpolation: (Boolean) -> Unit,
    onAudioDelay: (Long) -> Unit,
    onBackgroundAudio: (Boolean) -> Unit,
    onSleepTimer: (SleepTimerOption) -> Unit,
    onAudio: (TrackKey?) -> Unit,
    onVolumeGain: (Int) -> Unit,
    onSubtitle: (TrackKey?) -> Unit,
    onLoadExternalSubtitle: () -> Unit,
    onSubtitleDelay: (Long) -> Unit,
    onSubtitleFontSize: (Float) -> Unit,
    onSubtitleBottomMargin: (Float) -> Unit,
    onSubtitleEncoding: (String?) -> Unit,
    onSelectEpisode: (Long) -> Unit,
    onSelectChapter: (Int) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (activeTab) {
            PlayerPanelTab.SETTINGS -> {
                item { PanelSectionTitle(stringResource(R.string.panel_title_speed)) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SPEEDS.forEach { s ->
                            DarkFilterChip(
                                selected = abs(s - speed) < 0.01f,
                                label = "${s}x",
                                onClick = { onSpeed(s) }
                            )
                        }
                    }
                }

                item { PanelDivider() }
                item { PanelSectionTitle(stringResource(R.string.panel_title_aspect)) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AspectMode.entries.forEach { mode ->
                            DarkFilterChip(
                                selected = mode == aspect,
                                label = stringResource(mode.labelRes()),
                                onClick = { onAspect(mode) }
                            )
                        }
                    }
                }

                item { PanelDivider() }
                item { PanelSectionTitle(stringResource(R.string.panel_title_decoder)) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DecoderMode.entries.forEach { mode ->
                            DarkFilterChip(
                                selected = mode == decoder,
                                label = stringResource(
                                    when (mode) {
                                        DecoderMode.AUTO -> R.string.panel_decoder_auto
                                        DecoderMode.HW -> R.string.panel_decoder_hw
                                        DecoderMode.SW -> R.string.panel_decoder_sw
                                    }
                                ),
                                onClick = { onDecoder(mode) }
                            )
                        }
                    }
                    if (!activeDecoderName.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.panel_decoder_active, activeDecoderName),
                            style = MaterialTheme.typography.labelSmall,
                            color = PlayerColors.accent
                        )
                    }
                }

                item { PanelDivider() }
                item { PanelSectionTitle(stringResource(R.string.panel_title_engine)) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EngineKind.entries.forEach { kind ->
                            DarkFilterChip(
                                selected = kind == engineKind,
                                label = stringResource(
                                    when (kind) {
                                        EngineKind.MPV -> R.string.player_engine_mpv
                                        EngineKind.MEDIA3 -> R.string.player_engine_media3
                                        EngineKind.SYSTEM -> R.string.player_engine_system
                                    }
                                ),
                                onClick = { onSelectEngine(kind) }
                            )
                        }
                    }
                }

                if (engineKind == EngineKind.MPV) {
                    item { PanelDivider() }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PanelSectionTitle(
                                stringResource(R.string.panel_title_video_enhance),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onVideoEq(VideoEq()) }) {
                                Text(stringResource(R.string.panel_eq_reset), color = PlayerColors.gold)
                            }
                        }
                    }
                    item {
                        PanelSwitchRow(
                            label = stringResource(R.string.panel_deband),
                            desc = stringResource(R.string.panel_deband_desc),
                            checked = deband,
                            onChange = onDeband
                        )
                        Spacer(Modifier.height(6.dp))
                        PanelSwitchRow(
                            label = stringResource(R.string.panel_interpolation),
                            desc = stringResource(R.string.panel_interpolation_desc),
                            checked = interpolation,
                            onChange = onInterpolation
                        )
                        Spacer(Modifier.height(6.dp))
                        EqSlider(
                            label = stringResource(R.string.panel_eq_brightness),
                            value = videoEq.brightness,
                            onChange = { onVideoEq(videoEq.copy(brightness = it)) }
                        )
                        EqSlider(
                            label = stringResource(R.string.panel_eq_contrast),
                            value = videoEq.contrast,
                            onChange = { onVideoEq(videoEq.copy(contrast = it)) }
                        )
                        EqSlider(
                            label = stringResource(R.string.panel_eq_saturation),
                            value = videoEq.saturation,
                            onChange = { onVideoEq(videoEq.copy(saturation = it)) }
                        )
                        EqSlider(
                            label = stringResource(R.string.panel_eq_gamma),
                            value = videoEq.gamma,
                            onChange = { onVideoEq(videoEq.copy(gamma = it)) }
                        )
                    }
                }

                item { PanelDivider() }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PanelSectionTitle(stringResource(R.string.panel_title_sleep), modifier = Modifier.weight(1f))
                        if (sleepTimer.isActive && sleepTimer.remainingMs > 0L) {
                            Text(
                                text = formatDuration(sleepTimer.remainingMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = PlayerColors.accent
                            )
                        }
                    }
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SleepTimerOption.entries.forEach { opt ->
                            DarkFilterChip(
                                selected = sleepTimer.option == opt,
                                label = stringResource(opt.labelRes()),
                                onClick = { onSleepTimer(opt) }
                            )
                        }
                    }
                }

                item { PanelDivider() }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_background_audio),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White
                            )
                            Text(
                                text = stringResource(R.string.settings_background_audio_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                        Switch(
                            checked = backgroundAudio,
                            onCheckedChange = onBackgroundAudio,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF062621),
                                checkedTrackColor = PlayerColors.accent
                            )
                        )
                    }
                }
            }

            PlayerPanelTab.SUBTITLE -> {
                item {
                    FilledTonalButton(
                        onClick = onLoadExternalSubtitle,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.panel_subtitle_load))
                    }
                }

                item { PanelSectionTitle(stringResource(R.string.panel_title_subtitle)) }
                item {
                    DarkTrackRow(
                        label = stringResource(R.string.panel_subtitle_off),
                        selected = tracks.subtitles.none { it.selected },
                        onClick = { onSubtitle(null) }
                    )
                }
                items(tracks.subtitles) { entry ->
                    DarkTrackRow(
                        label = entry.key.displayLabel(),
                        selected = entry.selected,
                        onClick = { onSubtitle(entry.key) }
                    )
                }
                if (externalSubtitles.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.panel_subtitle_external),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                    items(externalSubtitles) { sub ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Subtitles,
                                contentDescription = null,
                                tint = PlayerColors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${sub.displayName} · ${sub.charset}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                item { PanelDivider() }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PanelSectionTitle(stringResource(R.string.panel_subtitle_delay), modifier = Modifier.weight(1f))
                        Text(
                            text = stringResource(R.string.panel_delay_value, subtitleDelayMs.toInt()),
                            style = MaterialTheme.typography.labelMedium,
                            color = PlayerColors.accent
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSubtitleDelay(subtitleDelayMs - 100L) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("100ms")
                        }
                        TextButton(onClick = { onSubtitleDelay(0L) }) {
                            Text(stringResource(R.string.panel_delay_reset), color = Color.White)
                        }
                        OutlinedButton(
                            onClick = { onSubtitleDelay(subtitleDelayMs + 100L) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("100ms")
                        }
                    }
                    Slider(
                        value = subtitleDelayMs.toFloat(),
                        onValueChange = { onSubtitleDelay(it.toLong()) },
                        valueRange = -5000f..5000f,
                        steps = 99,
                        colors = SliderDefaults.colors(
                            thumbColor = PlayerColors.accent,
                            activeTrackColor = PlayerColors.accent
                        )
                    )
                }

                item { PanelDivider() }
                item { PanelSectionTitle(stringResource(R.string.panel_subtitle_style)) }
                item {
                    Text(
                        text = "${stringResource(R.string.settings_subtitle_size)}: ${subtitleFontSizeSp.toInt()}sp",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Slider(
                        value = subtitleFontSizeSp,
                        onValueChange = onSubtitleFontSize,
                        valueRange = 12f..36f,
                        colors = SliderDefaults.colors(
                            thumbColor = PlayerColors.accent,
                            activeTrackColor = PlayerColors.accent
                        )
                    )
                    Text(
                        text = "${stringResource(R.string.settings_subtitle_margin)}: ${subtitleBottomMarginDp.toInt()}dp",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Slider(
                        value = subtitleBottomMarginDp,
                        onValueChange = onSubtitleBottomMargin,
                        valueRange = 8f..200f,
                        colors = SliderDefaults.colors(
                            thumbColor = PlayerColors.accent,
                            activeTrackColor = PlayerColors.accent
                        )
                    )
                }

                item { PanelSectionTitle(stringResource(R.string.panel_subtitle_encoding)) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ENCODINGS.forEach { (code, labelRes) ->
                            val label = if (labelRes != null) stringResource(labelRes) else code.orEmpty()
                            DarkFilterChip(
                                selected = subtitleEncoding.equals(code, ignoreCase = true) ||
                                    (code == null && subtitleEncoding.isNullOrBlank()),
                                label = label,
                                onClick = { onSubtitleEncoding(code) }
                            )
                        }
                    }
                }
            }

            PlayerPanelTab.AUDIO -> {
                item { PanelSectionTitle(stringResource(R.string.panel_title_audio)) }
                if (tracks.audio.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.panel_no_tracks),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                } else {
                    items(tracks.audio) { entry ->
                        DarkTrackRow(
                            label = entry.key.displayLabel(),
                            selected = entry.selected,
                            onClick = { onAudio(entry.key) }
                        )
                    }
                }

                item { PanelDivider() }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PanelSectionTitle(
                            stringResource(R.string.panel_title_volume_boost),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "$volumeGainPercent%",
                            style = MaterialTheme.typography.labelMedium,
                            color = PlayerColors.accent
                        )
                    }
                    Slider(
                        value = volumeGainPercent.toFloat(),
                        onValueChange = { onVolumeGain(it.toInt()) },
                        valueRange = 100f..200f,
                        steps = 9,
                        colors = SliderDefaults.colors(
                            thumbColor = PlayerColors.accent,
                            activeTrackColor = PlayerColors.accent
                        )
                    )
                }

                if (engineKind == EngineKind.MPV) {
                    item { PanelDivider() }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PanelSectionTitle(
                                stringResource(R.string.panel_audio_delay),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = stringResource(R.string.panel_delay_value, audioDelayMs.toInt()),
                                style = MaterialTheme.typography.labelMedium,
                                color = PlayerColors.accent
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onAudioDelay(audioDelayMs - 100L) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("100ms")
                            }
                            TextButton(onClick = { onAudioDelay(0L) }) {
                                Text(stringResource(R.string.panel_delay_reset), color = Color.White)
                            }
                            OutlinedButton(
                                onClick = { onAudioDelay(audioDelayMs + 100L) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("100ms")
                            }
                        }
                    }
                }
            }

            PlayerPanelTab.EPISODES -> {
                if (tracks.chapters.isNotEmpty()) {
                    item { PanelSectionTitle(stringResource(R.string.panel_chapters_title)) }
                    items(tracks.chapters.indices.toList()) { idx ->
                        val ch = tracks.chapters[idx]
                        val label = ch.title?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.panel_chapter_fallback, idx + 1)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .clickable { onSelectChapter(idx) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatDuration(ch.startMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = PlayerColors.gold
                            )
                        }
                    }
                    if (playlist.size > 1) {
                        item { PanelDivider() }
                    }
                }
                if (playlist.size <= 1 && tracks.chapters.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.player_no_episodes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                } else if (playlist.size > 1) {
                    items(playlist, key = { it.id }) { ep ->
                        val active = ep.id == currentMediaId
                        Surface(
                            color = if (active) PlayerColors.accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectEpisode(ep.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(96.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black)
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(ep.path)
                                            .videoFrameMillis(2_000L)
                                            .build(),
                                        contentDescription = ep.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (active) {
                                        Icon(
                                            Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = PlayerColors.accent,
                                            modifier = Modifier.align(Alignment.Center).size(26.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ep.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (active) PlayerColors.accent else Color.White,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (active) {
                                            "${stringResource(R.string.player_now_playing)} · ${formatDuration(ep.durationMs)}"
                                        } else {
                                            formatDuration(ep.durationMs)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.65f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

private val ENCODINGS: List<Pair<String?, Int?>> = listOf(
    null to R.string.panel_encoding_auto,
    "UTF-8" to null,
    "GBK" to null,
    "BIG5" to null,
    "Shift_JIS" to null
)

@Composable
private fun PanelSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = PlayerColors.accent,
        modifier = modifier.padding(top = 2.dp)
    )
}

@Composable
private fun PanelDivider() {
    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
}

@Composable
private fun PanelSwitchRow(
    label: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = Color.White)
            Text(text = desc, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.62f))
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF062621),
                checkedTrackColor = PlayerColors.accent
            )
        )
    }
}

@Composable
private fun EqSlider(
    label: String,
    value: Int,
    onChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (value > 0) "+$value" else "$value",
                style = MaterialTheme.typography.labelSmall,
                color = PlayerColors.accent
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = -50f..50f,
            colors = SliderDefaults.colors(
                thumbColor = PlayerColors.accent,
                activeTrackColor = PlayerColors.accent
            )
        )
    }
}

@Composable
private fun DarkFilterChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.White.copy(alpha = 0.08f),
            labelColor = Color.White,
            selectedContainerColor = PlayerColors.accent,
            selectedLabelColor = Color(0xFF062621)
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = Color.White.copy(alpha = 0.18f),
            selectedBorderColor = PlayerColors.accent
        )
    )
}

@Composable
private fun DarkTrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) PlayerColors.accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) PlayerColors.accent else Color.White,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = PlayerColors.accent)
        }
    }
}

private fun TrackKey.displayLabel(): String = buildString {
    append(label ?: language ?: codec ?: "Track ${indexInType + 1}")
    if (label != null && language != null) append(" · $language")
    val codecName = codec
    if (codecName != null) append(" · ${codecName.substringAfter('/')}")
}

fun AspectMode.labelRes(): Int = when (this) {
    AspectMode.FIT -> R.string.aspect_fit
    AspectMode.FILL -> R.string.aspect_fill
    AspectMode.STRETCH -> R.string.aspect_stretch
    AspectMode.ORIGINAL -> R.string.aspect_original
    AspectMode.RATIO_16_9 -> R.string.aspect_16_9
    AspectMode.RATIO_4_3 -> R.string.aspect_4_3
}

fun SleepTimerOption.labelRes(): Int = when (this) {
    SleepTimerOption.OFF -> R.string.sleep_off
    SleepTimerOption.MIN_15 -> R.string.sleep_15m
    SleepTimerOption.MIN_30 -> R.string.sleep_30m
    SleepTimerOption.MIN_45 -> R.string.sleep_45m
    SleepTimerOption.MIN_60 -> R.string.sleep_60m
    SleepTimerOption.END_OF_EPISODE -> R.string.sleep_end_of_episode
}
