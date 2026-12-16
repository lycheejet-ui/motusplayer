package com.motusplayer.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.motusplayer.ui.home.FolderScreen
import com.motusplayer.ui.home.HomeScreen
import com.motusplayer.ui.home.HomeViewModel
import com.motusplayer.ui.player.PlayerScreen
import com.motusplayer.ui.player.PlayerViewModel
import com.motusplayer.ui.settings.SettingsScreen
import com.motusplayer.ui.settings.SettingsViewModel
import org.koin.androidx.compose.koinViewModel

/** 路由表 */
object AppRoutes {
    const val HOME = "home"
    const val FOLDER = "folder?path={path}"
    const val PLAYER = "player?mediaId={mediaId}&url={url}"
    const val SETTINGS = "settings"

    fun folder(path: String): String = "folder?path=${Uri.encode(path)}"

    fun player(mediaId: Long): String = "player?mediaId=$mediaId&url="

    fun playerUrl(url: String): String =
        "player?mediaId=-1&url=${Uri.encode(url)}"
}

/**
 * 应用导航宿主。
 */
@Composable
fun AppNavHost(
    versionName: String,
    initialUri: String? = null,
    onConsumeInitialUri: () -> Unit = {},
    isPartialMediaAccess: Boolean = false,
    onRequestFullMediaAccess: () -> Unit = {},
    navController: NavHostController = rememberNavController()
) {
    NavHost(navController = navController, startDestination = AppRoutes.HOME) {

        composable(AppRoutes.HOME) {
            val viewModel: HomeViewModel = koinViewModel()
            HomeScreen(
                viewModel = viewModel,
                isPartialMediaAccess = isPartialMediaAccess,
                onRequestFullMediaAccess = onRequestFullMediaAccess,
                onOpenMedia = { id -> navController.navigate(AppRoutes.player(id)) },
                onOpenExternalUri = { uri -> navController.navigate(AppRoutes.playerUrl(uri)) },
                onOpenFolder = { path -> navController.navigate(AppRoutes.folder(path)) },
                onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) }
            )
        }

        composable(
            route = AppRoutes.FOLDER,
            arguments = listOf(navArgument("path") { type = NavType.StringType; defaultValue = "/" })
        ) { entry ->
            val path = entry.arguments?.getString("path").orEmpty()
            val parentEntry = remember(entry) {
                runCatching { navController.getBackStackEntry(AppRoutes.HOME) }.getOrNull()
            }
            val homeViewModel: HomeViewModel = if (parentEntry != null) {
                koinViewModel(viewModelStoreOwner = parentEntry)
            } else {
                koinViewModel()
            }
            FolderScreen(
                folderPath = path,
                viewModel = homeViewModel,
                onOpenMedia = { id -> navController.navigate(AppRoutes.player(id)) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = AppRoutes.PLAYER,
            arguments = listOf(
                navArgument("mediaId") { type = NavType.LongType; defaultValue = -1L },
                navArgument("url") { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry ->
            val mediaId = entry.arguments?.getLong("mediaId") ?: -1L
            val url = entry.arguments?.getString("url").orEmpty()
            val viewModel: PlayerViewModel = koinViewModel()
            PlayerScreen(
                viewModel = viewModel,
                mediaId = mediaId.takeIf { it > 0 },
                url = url.takeIf { it.isNotBlank() },
                onBack = { navController.popBackStack() },
                onOpenMedia = { next ->
                    navController.navigate(AppRoutes.player(next)) {
                        popUpTo(AppRoutes.PLAYER) { inclusive = true }
                    }
                }
            )
        }

        composable(AppRoutes.SETTINGS) {
            val viewModel: SettingsViewModel = koinViewModel()
            SettingsScreen(
                viewModel = viewModel,
                versionName = versionName,
                onBack = { navController.popBackStack() }
            )
        }
    }

    // 从外部 Intent 或 SAF 打开本地视频文件
    LaunchedEffect(initialUri) {
        if (!initialUri.isNullOrBlank()) {
            navController.navigate(AppRoutes.playerUrl(initialUri))
            onConsumeInitialUri()
        }
    }
}
