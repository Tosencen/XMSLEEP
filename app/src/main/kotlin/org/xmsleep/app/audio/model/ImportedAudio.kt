package org.xmsleep.app.audio.model

/**
 * 用户导入到繁星「本地」分类的音频元数据。
 *
 * 音频文件复制到应用私有目录 filesDir/user_audio/ 下，元数据持久化在 SharedPreferences 中。
 * displayName 只存在于应用内，不会修改原文件，也不修改私有目录内的文件名。
 */
data class ImportedAudio(
    /** 唯一 ID，统一使用 local_ 前缀，避免与远程 sound.id 冲突 */
    val id: String,
    /** 用户可修改的显示名 */
    val displayName: String,
    /** 图标白名单 key，失效时由 UI 兜底为通用图标 */
    val iconKey: String,
    /** 私有目录内的文件名 */
    val fileName: String,
    /** 时长（毫秒） */
    val durationMs: Long,
    /** 文件大小（字节） */
    val sizeBytes: Long,
    /** 导入时间戳（毫秒） */
    val importedAt: Long,
    /** 原始文件名，仅用于兜底展示，不参与路径拼接 */
    val originalName: String
)
