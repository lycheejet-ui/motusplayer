package com.motusplayer.core.model

/**
 * 同目录候选文件（字幕发现用）。
 *
 * 放在 core-model 是因为它是纯数据类型；读取字节的方式由上层注入，
 * 从而本地（MediaStore）与远端（VFS）可共用同一套筛选与编码逻辑。
 */
class SiblingFile(
    val name: String,
    val readBytes: suspend () -> ByteArray
)

/** 已就绪的外挂字幕（UTF-8 本地缓存文件，时间轴已按延迟平移） */
data class PreparedSubtitle(
    val displayName: String,
    val language: String?,
    /** 传给内核的 file:// URI */
    val uri: String,
    val charset: String
)
