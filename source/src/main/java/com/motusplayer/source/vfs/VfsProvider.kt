package com.motusplayer.source.vfs

/**
 * 统一虚拟文件系统抽象（PLAYER_SPEC §8.2）。
 *
 * V3 起产品明确为纯本地零网络，仅本地 SAF 目录实现此接口（[LocalSafProvider]），
 * 不再有 SMB / WebDAV / SFTP 远端源。抽象保留，便于将来在**不引入网络**的前提下
 * 扩展其他本地存储形态。
 *
 * 实现约束：
 * - [open] 必须支持从 [offset] 读取（Range 语义），供分段读取与字幕装载使用；
 * - 所有方法都是挂起函数，禁止在主线程执行 IO（§11）；
 * - 失败时抛 [VfsException]，由调用方决定是否提示用户。
 */
interface VfsProvider {

    /** 源标识，与 Room 的 source.id 对应 */
    val sourceId: String

    suspend fun list(path: String): List<VfsEntry>

    suspend fun stat(path: String): VfsEntry

    /**
     * 打开文件流。
     *
     * @param offset 起始字节偏移，0 表示从头读
     * @param length 需要读取的字节数；null 表示读到结尾
     */
    suspend fun open(path: String, offset: Long, length: Long?): java.io.InputStream

    /** 释放底层资源 */
    fun close()
}

data class VfsEntry(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: Long
)

class VfsException(message: String, cause: Throwable? = null) : Exception(message, cause)
