package com.motusplayer.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class SettingsRepositoryTest {
    @Test
    fun `concurrent updates preserve every read modify write`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = SettingsRepository(context)
        repository.update { it.copy(audioDelayMs = 0L) }
        List(100) {
            launch { repository.update { it.copy(audioDelayMs = it.audioDelayMs + 1L) } }
        }.joinAll()
        assertEquals(100L, repository.current().audioDelayMs)
    }

    @Test
    fun `failed transform leaves committed settings intact`() = runTest {
        val repository = SettingsRepository(ApplicationProvider.getApplicationContext<Context>())
        repository.update { it.copy(audioDelayMs = 432L) }
        val before = repository.current()
        try {
            repository.update { throw IllegalStateException("failed update") }
            org.junit.Assert.fail("failed transforms must propagate")
        } catch (_: IllegalStateException) { }
        assertEquals(before, repository.current())
    }
}
