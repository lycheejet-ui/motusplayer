package com.motusplayer.core.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 应用级 IO 作用域，用于在 ViewModel `onCleared()` 时可靠完成进度落盘。
 */
class AppIoScope(
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
)
