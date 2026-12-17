package com.motusplayer.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motusplayer.ui.R

/**
 * 设置页（CFG-01 / CFG-02）—— 两级信息架构。
 *
 * 一级：分类入口列表（7 个分类，每项带图标与当前值摘要）。
 * 二级：单个分类的详情页，仅承载该分类的控件。
 *
 * 二级页通过内部 [selected] 状态切换而非新增导航路由：
 * - 避免把设置页的内部结构暴露给 NavHost；
 * - 系统返回键由 [BackHandler] 拦截，先回一级再退出设置，符合用户预期。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    versionName: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    // rememberSaveable：进程被回收或配置变更后仍停留在同一分类
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selectedName?.let { name ->
        SettingsCategory.entries.firstOrNull { it.name == name }
    }

    // 二级页时返回键先回一级，避免直接退出设置页
    BackHandler(enabled = selected != null) { selectedName = null }

    val isDetail = selected != null

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = selected?.let { stringResource(it.titleRes) }
                            ?: stringResource(R.string.settings_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (isDetail) selectedName = null else onBack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isDetail) {
                                stringResource(R.string.settings_back)
                            } else {
                                stringResource(R.string.player_back)
                            }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                // 进入二级页从右侧滑入，返回一级页反向滑出；两者都叠加淡入淡出
                val forward = targetState != null
                val offset = if (forward) 1 else -1
                val width = 56
                (slideInHorizontally(tween(260)) { w -> offset * w / width } + fadeIn(tween(200)))
                    .togetherWith(
                        slideOutHorizontally(tween(260)) { w -> -offset * w / width } + fadeOut(tween(160))
                    )
            },
            label = "settings-level",
            modifier = Modifier.padding(padding)
        ) { category ->
            if (category == null) {
                SettingsOverview(
                    settings = settings,
                    onOpen = { selectedName = it.name }
                )
            } else {
                SettingsDetailHost(
                    category = category,
                    viewModel = viewModel,
                    versionName = versionName
                )
            }
        }
    }
}

/**
 * 一级页：分类入口列表。
 *
 * 用单张卡片承载全部入口（内部用缩进分隔线切分），比 7 张独立卡片更紧凑，
 * 一屏内即可看完全部入口，这是消除「找半天」的关键。
 */
@Composable
private fun SettingsOverview(
    settings: com.motusplayer.core.model.GlobalSettings,
    onOpen: (SettingsCategory) -> Unit
) {
    val categories = SettingsCategory.entries
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        item {
            SettingsNavCard {
                categories.forEachIndexed { index, category ->
                    SettingsNavRow(
                        icon = category.icon,
                        title = stringResource(category.titleRes),
                        summary = category.summary(settings),
                        onClick = { onOpen(category) }
                    )
                    if (index != categories.lastIndex) SettingsNavDivider()
                }
            }
        }
    }
}

/** 二级页分发：保持 [SettingsScreen] 只做结构控制，具体控件在各自文件 */
@Composable
private fun SettingsDetailHost(
    category: SettingsCategory,
    viewModel: SettingsViewModel,
    versionName: String
) {
    when (category) {
        SettingsCategory.APPEARANCE -> AppearanceDetail(viewModel)
        SettingsCategory.PLAYBACK -> PlaybackDetail(viewModel)
        SettingsCategory.GESTURES -> GesturesDetail(viewModel)
        SettingsCategory.SUBTITLE -> SubtitleDetail(viewModel)
        SettingsCategory.CAR_MODE -> CarModeDetail(viewModel)
        SettingsCategory.LIBRARY -> LibraryDetail(viewModel)
        SettingsCategory.ABOUT -> AboutDetail(viewModel, versionName)
    }
}
