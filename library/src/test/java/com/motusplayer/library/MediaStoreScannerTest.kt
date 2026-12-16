package com.motusplayer.library

import android.content.ContentResolver
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.motusplayer.library.db.MotusDatabase
import com.motusplayer.library.scan.MediaStoreScanner
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MediaStoreScannerTest {

    @Test
    fun `normalizeFolderPathFromData handles API 26-28 DATA paths`() {
        assertEquals(
            "/Movies/Anime",
            MediaStoreScanner.normalizeFolderPathFromData("/storage/emulated/0/Movies/Anime/ep01.mkv")
        )
        assertEquals(
            "/",
            MediaStoreScanner.normalizeFolderPathFromData("/storage/emulated/0/movie.mp4")
        )
        assertEquals(
            "/Download",
            MediaStoreScanner.normalizeFolderPathFromData("/sdcard/Download/sample.mp4")
        )
    }

    @Test
    @Config(sdk = [28])
    fun `queryVideos succeeds on API 28 without RELATIVE_PATH column`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MotusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = MediaRepository(db.mediaDao())
            val scanner = MediaStoreScanner(context, repo)

            @Suppress("DEPRECATION")
            val cursor = MatrixCursor(
                arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATA,
                    MediaStore.Video.Media.MIME_TYPE,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT,
                    MediaStore.Video.Media.DATE_ADDED
                )
            ).apply {
                addRow(
                    arrayOf<Any?>(
                        101L,
                        "ep01.mp4",
                        120_000L,
                        1_024_000L,
                        "/storage/emulated/0/Movies/ep01.mp4",
                        "video/mp4",
                        1920,
                        1080,
                        1_700_000_000L
                    )
                )
            }

            registerContentProvider(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cursor)
            val items = scanner.queryVideos()
            assertEquals(1, items.size)
            assertEquals("ep01.mp4", items[0].displayName)
            assertEquals("/Movies", items[0].folderPath)
        } finally {
            db.close()
        }
    }

    @Test
    @Config(sdk = [29])
    fun `queryVideos succeeds on API 29 with RELATIVE_PATH column`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MotusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = MediaRepository(db.mediaDao())
            val scanner = MediaStoreScanner(context, repo)

            val cursor = MatrixCursor(
                arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.RELATIVE_PATH,
                    MediaStore.Video.Media.MIME_TYPE,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT,
                    MediaStore.Video.Media.DATE_ADDED
                )
            ).apply {
                addRow(
                    arrayOf<Any?>(
                        202L,
                        "ep02.mkv",
                        90_000L,
                        2_048_000L,
                        "Movies/Anime/",
                        "video/x-matroska",
                        1920,
                        1080,
                        1_700_000_000L
                    )
                )
            }

            registerContentProvider(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cursor)
            val items = scanner.queryVideos()
            assertEquals(1, items.size)
            assertEquals("ep02.mkv", items[0].displayName)
            assertEquals("/Movies/Anime", items[0].folderPath)
        } finally {
            db.close()
        }
    }


    @Test
    @Config(sdk = [29])
    fun `scan rolls back inserts metadata changes and deletions together`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MotusDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val repository = MediaRepository(db.mediaDao())
            val oldItems = listOf(1L, 2L, 9L).map { id ->
                com.motusplayer.library.db.MediaEntity(
                    sourceId = LOCAL_SOURCE_ID, path = "content://media/external/video/media/$id",
                    displayName = "old$id.mp4", folderPath = "/Movies", durationMs = 60_000,
                    lastPositionMs = 12_000, lastPlayedAt = 100
                )
            }
            repository.upsertAll(oldItems)
            db.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER reject_metadata BEFORE UPDATE ON media
                WHEN NEW.displayName = 'reject.mp4'
                BEGIN SELECT RAISE(ABORT, 'simulated metadata write failure'); END
            """.trimIndent())
            val cursor = MatrixCursor(arrayOf(
                MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION, MediaStore.Video.Media.RELATIVE_PATH
            )).apply {
                addRow(arrayOf(1L, "updated.mp4", 60_000L, "Movies/"))
                addRow(arrayOf(2L, "reject.mp4", 60_000L, "Movies/"))
                addRow(arrayOf(3L, "new.mp4", 60_000L, "Movies/"))
            }
            registerContentProvider(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cursor)
            try {
                MediaStoreScanner(context, repository).scan()
                org.junit.Assert.fail("injected storage failure must propagate")
            } catch (_: android.database.sqlite.SQLiteException) {
                // The entire scan must be rolled back, including the preceding insert.
            }
            assertEquals(3, db.mediaDao().countBySource(LOCAL_SOURCE_ID))
            val first = db.mediaDao().findByPath(LOCAL_SOURCE_ID, oldItems[0].path)!!
            assertEquals("old1.mp4", first.displayName)
            assertEquals(12_000L, first.lastPositionMs)
            org.junit.Assert.assertNull(db.mediaDao().findByPath(LOCAL_SOURCE_ID, "content://media/external/video/media/3"))
            org.junit.Assert.assertNotNull(db.mediaDao().findByPath(LOCAL_SOURCE_ID, oldItems[2].path))
            org.junit.Assert.assertTrue(cursor.isClosed)
        } finally { db.close() }
    }


    @Test
    @Config(sdk = [29])
    fun `query failures and cancellations are observable and release scan lock`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MotusDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val repository = MediaRepository(db.mediaDao())
            repository.upsertAll(listOf(com.motusplayer.library.db.MediaEntity(
                sourceId = LOCAL_SOURCE_ID, path = "content://video/saved",
                displayName = "saved.mp4", folderPath = "/Movies")))
            val scanner = MediaStoreScanner(context, repository)
            val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            for (failure in listOf<Exception>(SecurityException("permission revoked"),
                kotlinx.coroutines.CancellationException("cancelled"))) {
                registerContentProvider(context, uri, null) { throw failure }
                try {
                    scanner.scan()
                    org.junit.Assert.fail("provider failure must propagate")
                } catch (actual: Exception) {
                    assertEquals(failure.javaClass, actual.javaClass)
                    assertEquals(failure.message, actual.message)
                }
                assertEquals(1, db.mediaDao().countBySource(LOCAL_SOURCE_ID))
            }
            registerContentProvider(context, uri, null)
            try {
                scanner.scan()
                org.junit.Assert.fail("null cursor must not count as a successful empty scan")
            } catch (_: java.io.IOException) { }
            val malformed = MatrixCursor(arrayOf("unrelated_column"))
            registerContentProvider(context, uri, malformed)
            try {
                scanner.scan()
                org.junit.Assert.fail("missing columns must fail the scan")
            } catch (_: IllegalStateException) { }
            org.junit.Assert.assertTrue(malformed.isClosed)
            val empty = MatrixCursor(arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME))
            registerContentProvider(context, uri, empty)
            assertEquals(0, scanner.scan())
            assertEquals(1, db.mediaDao().countBySource(LOCAL_SOURCE_ID))
        } finally { db.close() }
    }

    private fun registerContentProvider(
        context: Context, uri: Uri, cursor: MatrixCursor?, failure: (() -> Nothing)? = null
    ) {
        val shadowResolver = Shadows.shadowOf(context.contentResolver as ContentResolver)
        val provider = object : android.content.ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?
            ): android.database.Cursor? {
                failure?.invoke()
                return cursor
            }

            override fun getType(uri: Uri): String? = null
            override fun insert(uri: Uri, values: android.content.ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun update(
                uri: Uri,
                values: android.content.ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?
            ) = 0
        }
        provider.attachInfo(context, null)
        @Suppress("DEPRECATION")
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(uri.authority, provider)
        checkNotNull(shadowResolver)
    }
}
