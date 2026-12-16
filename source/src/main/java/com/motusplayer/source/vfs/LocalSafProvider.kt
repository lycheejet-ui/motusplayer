package com.motusplayer.source.vfs

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.documentfile.provider.DocumentFile
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 本地 SAF 目录（SRC-01）。
 *
 * 注意（§12 陷阱 4）：`DocumentFile` 遍历很慢。本实现用于"按需浏览 + 播放"，
 * 全量扫描由 `:library` 的 MediaStore 索引承担，不走这里。
 */
class LocalSafProvider(
    override val sourceId: String,
    private val context: Context,
    treeUri: Uri
) : VfsProvider {

    private val root: DocumentFile? = DocumentFile.fromTreeUri(context, treeUri)

    override suspend fun list(path: String): List<VfsEntry> {
        val dir = resolve(path) ?: throw VfsException("目录不存在: $path")
        if (!dir.isDirectory) throw VfsException("不是目录: $path")
        return dir.listFiles().map { it.toEntry(path) }
    }

    override suspend fun stat(path: String): VfsEntry {
        val doc = resolve(path) ?: throw VfsException("文件不存在: $path")
        return doc.toEntry(path.substringBeforeLast('/', ""))
    }

    override suspend fun open(path: String, offset: Long, length: Long?): InputStream {
        val doc = resolve(path) ?: throw VfsException("文件不存在: $path")
        val pfd = context.contentResolver.openFileDescriptor(doc.uri, "r")
            ?: throw VfsException("无法打开: $path")
        return openFromPfd(pfd, path, offset, length)
    }

    internal fun openFromPfd(
        pfd: ParcelFileDescriptor,
        path: String,
        offset: Long,
        length: Long?
    ): InputStream {
        // 用 FileChannel 直接定位，避免 skip() 在大偏移时逐字节读
        val fis = FileInputStream(pfd.fileDescriptor)
        try {
            if (offset > 0) fis.channel.position(offset)
        } catch (e: IOException) {
            runCatching { fis.close() }
            runCatching { pfd.close() }
            throw VfsException("定位失败: $path", e)
        } catch (e: Throwable) {
            runCatching { fis.close() }
            runCatching { pfd.close() }
            throw e
        }
        val safeStream = PfdClosingInputStream(fis, pfd)
        return if (length == null) safeStream else LimitedInputStream(safeStream, length)
    }

    override fun close() = Unit

    // ── 内部 ────────────────────────────────────────────────────────────

    private fun resolve(path: String): DocumentFile? {
        val rootDir = root ?: return null
        if (path.isBlank() || path == "/") return rootDir

        var current: DocumentFile = rootDir
        for (segment in path.trim('/').split('/')) {
            if (segment.isEmpty()) continue
            current = current.findFile(segment) ?: return null
        }
        return current
    }

    private fun DocumentFile.toEntry(parentPath: String): VfsEntry {
        val childPath = if (parentPath.isBlank() || parentPath == "/") {
            "/$name"
        } else {
            "${parentPath.trimEnd('/')}/$name"
        }
        return VfsEntry(
            path = childPath,
            name = name.orEmpty(),
            isDir = isDirectory,
            size = length(),
            mtime = lastModified()
        )
    }
}

/** 限定最多读取 [limit] 字节，供 Range 请求使用 */
internal class LimitedInputStream(
    private val delegate: InputStream,
    private var remaining: Long
) : InputStream() {

    override fun read(): Int {
        if (remaining <= 0) return -1
        val b = delegate.read()
        if (b >= 0) remaining--
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (remaining <= 0) return -1
        val toRead = minOf(len.toLong(), remaining).toInt()
        val n = delegate.read(b, off, toRead)
        if (n > 0) remaining -= n
        return n
    }

    override fun close() = delegate.close()
}

/** 关闭输入流时同时释放 [ParcelFileDescriptor]，防止 FD/PFD 泄漏 */
internal class PfdClosingInputStream(
    private val delegate: FileInputStream,
    private val pfd: ParcelFileDescriptor
) : InputStream() {

    private val closed = AtomicBoolean(false)

    override fun read(): Int = delegate.read()

    override fun read(b: ByteArray, off: Int, len: Int): Int = delegate.read(b, off, len)

    override fun available(): Int = delegate.available()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        var firstError: Throwable? = null
        try {
            delegate.close()
        } catch (t: Throwable) {
            firstError = t
        } finally {
            try {
                pfd.close()
            } catch (t: Throwable) {
                if (firstError == null) firstError = t
            }
        }
        if (firstError != null) throw firstError
    }
}
