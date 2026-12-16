package com.motusplayer.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.motusplayer.library.db.MediaEntity
import com.motusplayer.library.db.MotusDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class MediaDaoDeleteMissingTest {

    @Test
    fun `deleteMissing handles more than 1500 alive paths without SQLite variable limit error`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MotusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.mediaDao()
            val repo = MediaRepository(dao)

            val allItems = (1..1500).map { idx ->
                MediaEntity(
                    sourceId = LOCAL_SOURCE_ID,
                    path = "content://media/external/video/media/$idx",
                    displayName = "video_$idx.mp4",
                    folderPath = "/Movies",
                    mimeType = "video/mp4",
                    sizeBytes = 1024L,
                    durationMs = 60_000L,
                    width = 1920,
                    height = 1080,
                    dateAdded = idx.toLong(),
                    lastPlayedAt = 0L
                )
            }
            repo.upsertAll(allItems)
            assertEquals(1500, dao.countBySource(LOCAL_SOURCE_ID))

            // Keep 1,300 alive paths and delete 200 missing paths
            val alivePaths = (1..1300).map { "content://media/external/video/media/$it" }
            repo.deleteMissing(LOCAL_SOURCE_ID, alivePaths)

            assertEquals(1300, dao.countBySource(LOCAL_SOURCE_ID))
        } finally {
            db.close()
        }
    }

    @Test
    fun `successful scan preserves identity progress and file preferences`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MotusDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = db.mediaDao()
            val repository = MediaRepository(dao)
            val original = MediaEntity(sourceId = LOCAL_SOURCE_ID, path = "content://video/1",
                displayName = "old.mp4", folderPath = "/Old", lastPositionMs = 25_000,
                durationMs = 60_000, lastPlayedAt = 1234)
            val id = dao.upsert(original)
            dao.upsert(original.copy(id = 0, path = "content://video/missing"))
            dao.upsert(original.copy(id = 0, sourceId = "other", path = "content://video/other"))
            db.prefsDao().upsertFilePrefs(com.motusplayer.library.db.FilePrefsEntity(mediaId = id, speed = 1.5f))
            repository.synchronizeScan(LOCAL_SOURCE_ID, listOf(original.copy(
                displayName = "renamed.mp4", folderPath = "/New", width = 1920)))
            val updated = dao.findById(id)!!
            assertEquals("renamed.mp4", updated.displayName)
            assertEquals("/New", updated.folderPath)
            assertEquals(1920, updated.width)
            assertEquals(25_000L, updated.lastPositionMs)
            assertEquals(1234L, updated.lastPlayedAt)
            assertEquals(1.5f, db.prefsDao().filePrefs(id)!!.speed!!, 0f)
            assertEquals(1, dao.countBySource(LOCAL_SOURCE_ID))
            assertEquals(1, dao.countBySource("other"))
            repository.synchronizeScan(LOCAL_SOURCE_ID, emptyList())
            assertEquals(1, dao.countBySource(LOCAL_SOURCE_ID))
        } finally { db.close() }
    }
}
