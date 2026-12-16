package com.motusplayer.source

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.motusplayer.source.vfs.LocalSafProvider
import com.motusplayer.source.vfs.VfsException
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class LocalSafProviderTest {

    @Test
    fun `closing stream from openFromPfd also closes ParcelFileDescriptor`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMovies")
        val provider = LocalSafProvider("test", context, treeUri)

        val temp = File.createTempFile("motus_pfd_test", ".bin").apply {
            writeBytes("motus-video-payload".toByteArray())
            deleteOnExit()
        }
        var closedFlag = false
        val rawPfd = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
        val trackingPfd = object : ParcelFileDescriptor(rawPfd) {
            override fun close() {
                closedFlag = true
                super.close()
            }
        }

        val stream = provider.openFromPfd(trackingPfd, "/sample.bin", offset = 6L, length = 5L)
        val bytes = stream.readBytes()
        assertFalse(closedFlag)
        stream.close()

        assertTrue("PFD must be closed when returned InputStream closes", closedFlag)
        assertTrue(bytes.decodeToString() == "video")
    }

    @Test
    fun `seek exception in openFromPfd closes ParcelFileDescriptor`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMovies")
        val provider = LocalSafProvider("test", context, treeUri)

        val temp = File.createTempFile("motus_pfd_err", ".bin").apply {
            writeBytes("abcdef".toByteArray())
            deleteOnExit()
        }
        val rawPfd = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
        var closedFlag = false
        val trackingPfd = object : ParcelFileDescriptor(rawPfd) {
            override fun close() {
                closedFlag = true
                super.close()
            }
        }
        // Invalidate underlying fd first so channel.position(10L) throws IOException inside openFromPfd
        trackingPfd.close()
        closedFlag = false

        try {
            provider.openFromPfd(trackingPfd, "/err.bin", offset = 10L, length = null)
            fail("Expected VfsException when underlying FD is closed")
        } catch (_: VfsException) {
            // expected
        }
        assertTrue("PFD must be closed on seek failure", closedFlag)
    }
}
