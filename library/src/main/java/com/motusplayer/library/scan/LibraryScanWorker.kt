package com.motusplayer.library.scan

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.motusplayer.library.MediaRepository
import kotlinx.coroutines.CancellationException

/**
 * 后台增量扫描（T-020）。
 *
 * 由 app 在启动或用户下拉刷新时以 OneTimeWorkRequest 触发，
 * 避免在主线程做 IO（§11）。
 */
class LibraryScanWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        val repository = MediaRepository(applicationContext)
        MediaStoreScanner(applicationContext, repository).scan()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: SecurityException) {
        Result.failure()
    } catch (_: Exception) {
        Result.retry()
    }

    companion object {
        const val NAME = "library-scan"
    }
}
