package org.xmsleep.app.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.xmsleep.app.audio.model.ImportedAudio
import org.xmsleep.app.preferences.AudioPrefs
import org.xmsleep.app.utils.Logger
import java.io.File
import java.util.UUID

/**
 * 繁星「本地」分类的导入音频管理器。
 *
 * 负责：文件复制与校验、时长解析、元数据持久化、置顶、删除、孤儿文件清理。
 * 播放由 [ImportedSoundPlayer] 负责，本类只管文件与元数据。
 */
object ImportedAudioManager {

    /** 最多导入的音频数量 */
    const val MAX_COUNT = 50

    /** 单个文件大小上限：200MB */
    const val MAX_FILE_SIZE_BYTES = 200L * 1024 * 1024

    /** 显示名长度上限 */
    const val MAX_NAME_LENGTH = 30

    /** 最多可置顶的导入音频数量 */
    const val MAX_PINNED = 10

    /** 允许的扩展名白名单 */
    val ALLOWED_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac")

    /** 默认图标 key，UI 层可按文件名关键词重新猜测 */
    const val DEFAULT_ICON_KEY = "generic"

    private const val TAG = "ImportedAudioManager"
    private const val DIR_NAME = "user_audio"
    private const val ID_PREFIX = "local_"
    private const val SPACE_SAFETY_FACTOR = 1.2
    private const val COPY_BUFFER_SIZE = 64 * 1024

    private val gson = Gson()
    // 启动期后台校验/清理用的作用域（单例生命周期，任务一次性）
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _audios = MutableStateFlow<List<ImportedAudio>>(emptyList())

    /** 已导入音频，按「置顶优先 + 导入时间倒序」排列 */
    val audios: StateFlow<List<ImportedAudio>> = _audios.asStateFlow()

    private val _pinnedIds = MutableStateFlow<Set<String>>(emptySet())
    val pinnedIds: StateFlow<Set<String>> = _pinnedIds.asStateFlow()

    @Volatile
    private var initialized = false

    /** 删除/清空前的回调：用于通知播放器释放对应实例，避免删除后仍在播放 */
    @Volatile
    private var deletionListener: ((Set<String>) -> Unit)? = null

    fun setDeletionListener(listener: ((Set<String>) -> Unit)?) {
        deletionListener = listener
    }

    /** 导入结果 */
    sealed class ImportOutcome {
        /** 复制并解析成功，尚未入库，等待用户确认名称与图标 */
        data class Success(val audio: ImportedAudio) : ImportOutcome()

        data class Failure(val reason: ImportFailureReason) : ImportOutcome()
    }

    enum class ImportFailureReason {
        UNSUPPORTED_FORMAT,
        FILE_TOO_LARGE,
        INSUFFICIENT_SPACE,
        UNREADABLE,
        COPY_FAILED,
        CANCELLED
    }

    /**
     * 进程内初始化一次：主线程只读取并发布元数据（保证 getById / UI 立即可用），
     * 文件存在性校验与孤儿清理放到 IO 线程，避免阻塞冷启动。
     */
    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val appContext = context.applicationContext
        val stored = readMetadata(appContext)
        publish(appContext, stored)

        scope.launch {
            val valid = stored.filter { File(getDir(appContext), it.fileName).exists() }
            if (valid.size != stored.size) {
                Logger.w(TAG, "移除 ${stored.size - valid.size} 个文件已丢失的导入音频")
                writeMetadata(appContext, valid)
                publish(appContext, valid)
            }
            cleanupOrphans(appContext, valid.map { it.fileName }.toSet())
        }
    }

    /** 重新从存储读取（不做孤儿清理，避免误删正在导入的副本） */
    fun refresh(context: Context) {
        val appContext = context.applicationContext
        publish(appContext, readMetadata(appContext))
    }

    fun getDir(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getFile(context: Context, audio: ImportedAudio): File = File(getDir(context), audio.fileName)

    fun getById(id: String): ImportedAudio? = _audios.value.firstOrNull { it.id == id }

    fun count(): Int = _audios.value.size

    fun isFull(): Boolean = _audios.value.size >= MAX_COUNT

    fun remainingSlots(): Int = (MAX_COUNT - _audios.value.size).coerceAtLeast(0)

    fun totalSizeBytes(): Long = _audios.value.sumOf { it.sizeBytes }

    fun availableSpaceBytes(context: Context): Long =
        StatFs(getDir(context).absolutePath).availableBytes

    /** 剩余空间是否足够容纳指定大小的文件（含 20% 余量） */
    fun hasEnoughSpace(context: Context, bytes: Long): Boolean {
        if (bytes <= 0L) return true
        // 先除后乘，避免 bytes * 1.2 在极端值下溢出为负数导致误判
        val needed = bytes + bytes / 5
        return availableSpaceBytes(context) >= needed
    }

    /**
     * 把外部 Uri 指向的音频复制进私有目录并解析时长。
     * 成功后音频尚未入库，需调用 [commit] 才会出现在列表中；放弃导入请调用 [discard]。
     */
    suspend fun stageFromUri(
        context: Context,
        uri: Uri,
        onProgress: ((Float) -> Unit)? = null,
        isCancelled: (() -> Boolean)? = null
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        try {
            val (rawName, declaredSize) = queryUriMeta(appContext, uri)
            val extension = rawName?.substringAfterLast('.', "")?.lowercase().orEmpty()
            if (extension !in ALLOWED_EXTENSIONS) {
                return@withContext ImportOutcome.Failure(ImportFailureReason.UNSUPPORTED_FORMAT)
            }
            if (declaredSize > MAX_FILE_SIZE_BYTES) {
                return@withContext ImportOutcome.Failure(ImportFailureReason.FILE_TOO_LARGE)
            }
            if (!hasEnoughSpace(appContext, declaredSize)) {
                return@withContext ImportOutcome.Failure(ImportFailureReason.INSUFFICIENT_SPACE)
            }

            val id = ID_PREFIX + UUID.randomUUID().toString().replace("-", "")
            val fileName = "$id.$extension"
            val target = File(getDir(appContext), fileName)

            when (copyTo(appContext, uri, target, declaredSize, onProgress, isCancelled)) {
                CopyResult.TOO_LARGE -> {
                    target.delete()
                    return@withContext ImportOutcome.Failure(ImportFailureReason.FILE_TOO_LARGE)
                }
                CopyResult.CANCELLED -> {
                    target.delete()
                    return@withContext ImportOutcome.Failure(ImportFailureReason.CANCELLED)
                }
                CopyResult.FAILED -> {
                    target.delete()
                    return@withContext ImportOutcome.Failure(ImportFailureReason.COPY_FAILED)
                }
                CopyResult.SUCCESS -> Unit
            }

            val duration = readDuration(target)
            if (duration <= 0L) {
                target.delete()
                return@withContext ImportOutcome.Failure(ImportFailureReason.UNREADABLE)
            }

            val originalName = rawName ?: fileName
            ImportOutcome.Success(
                ImportedAudio(
                    id = id,
                    displayName = sanitizeName(originalName.substringBeforeLast('.', originalName))
                        .ifBlank { originalName },
                    iconKey = DEFAULT_ICON_KEY,
                    fileName = fileName,
                    durationMs = duration,
                    sizeBytes = target.length(),
                    importedAt = System.currentTimeMillis(),
                    originalName = originalName
                )
            )
        } catch (e: Exception) {
            Logger.e(TAG, "导入音频失败", e)
            ImportOutcome.Failure(ImportFailureReason.COPY_FAILED)
        }
    }

    /**
     * 用户确认名称与图标后正式入库。
     * @return true 入库成功；false 已达数量上限（调用方需提示并清理暂存文件）
     */
    suspend fun commit(context: Context, audio: ImportedAudio): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val current = readMetadata(appContext)
        if (current.size >= MAX_COUNT && current.none { it.id == audio.id }) {
            Logger.w(TAG, "入库失败：已达最大数量 $MAX_COUNT")
            return@withContext false
        }
        val list = current.filterNot { it.id == audio.id } + audio
        writeMetadata(appContext, list)
        publish(appContext, list)
        true
    }

    /** 放弃导入：删除已复制但未入库的副本 */
    fun discard(context: Context, audio: ImportedAudio) {
        runCatching { getFile(context, audio).delete() }
    }

    /** 修改显示名与图标（只改应用内元数据） */
    suspend fun update(context: Context, id: String, displayName: String, iconKey: String) =
        withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            val list = readMetadata(appContext)
            val updated = list.map { audio ->
                if (audio.id != id) {
                    audio
                } else {
                    val finalName = sanitizeName(displayName).ifBlank { audio.originalName }
                    audio.copy(displayName = finalName, iconKey = iconKey)
                }
            }
            writeMetadata(appContext, updated)
            publish(appContext, updated)
        }

    /** 删除导入音频：删除应用内副本与元数据，不影响手机里的原文件 */
    suspend fun delete(context: Context, id: String) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        deletionListener?.invoke(setOf(id))
        val list = readMetadata(appContext)
        list.firstOrNull { it.id == id }?.let { runCatching { getFile(appContext, it).delete() } }
        val remaining = list.filterNot { it.id == id }
        writeMetadata(appContext, remaining)
        val pinned = AudioPrefs.getImportedPinned(appContext) - id
        AudioPrefs.saveImportedPinned(appContext, pinned)
        publish(appContext, remaining)
    }

    /** 清空全部导入音频 */
    suspend fun clearAll(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        deletionListener?.invoke(readMetadata(appContext).map { it.id }.toSet())
        readMetadata(appContext).forEach { runCatching { getFile(appContext, it).delete() } }
        writeMetadata(appContext, emptyList())
        AudioPrefs.saveImportedPinned(appContext, emptySet())
        publish(appContext, emptyList())
    }

    /** @return true 设置成功；false 已达置顶上限 */
    fun setPinned(context: Context, id: String, pinned: Boolean): Boolean {
        val appContext = context.applicationContext
        val current = AudioPrefs.getImportedPinned(appContext)
        if (pinned && id !in current && current.size >= MAX_PINNED) {
            Logger.w(TAG, "置顶失败：已达最大置顶数 $MAX_PINNED")
            return false
        }
        val updated = if (pinned) current + id else current - id
        AudioPrefs.saveImportedPinned(appContext, updated)
        _pinnedIds.value = updated
        _audios.value = sort(_audios.value, updated)
        return true
    }

    /** 规范化显示名：去掉换行与首尾空格，限制长度 */
    fun sanitizeName(name: String): String =
        name.replace('\n', ' ').replace('\r', ' ').trim().take(MAX_NAME_LENGTH)

    // === 内部实现 ===

    private fun publish(context: Context, list: List<ImportedAudio>) {
        val pinned = AudioPrefs.getImportedPinned(context)
        _pinnedIds.value = pinned
        _audios.value = sort(list, pinned)
    }

    private fun sort(list: List<ImportedAudio>, pinned: Set<String>): List<ImportedAudio> =
        list.sortedWith(
            compareByDescending<ImportedAudio> { it.id in pinned }
                .thenByDescending { it.importedAt }
        )

    private fun readMetadata(context: Context): List<ImportedAudio> {
        val json = AudioPrefs.getImportedAudios(context)
        if (json.isBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<ImportedAudio>>() {}.type
            gson.fromJson<List<ImportedAudio>>(json, type) ?: emptyList()
        } catch (e: Exception) {
            Logger.e(TAG, "解析导入音频元数据失败: ${e.message}")
            emptyList()
        }
    }

    private fun writeMetadata(context: Context, list: List<ImportedAudio>) {
        AudioPrefs.saveImportedAudios(context, gson.toJson(list))
    }

    private fun cleanupOrphans(context: Context, referenced: Set<String>) {
        // 只清理 5 分钟前的文件，避免误删正在 stage（复制中尚未入库）的导入副本
        val cutoff = System.currentTimeMillis() - 5 * 60 * 1000L
        getDir(context).listFiles()?.forEach { file ->
            if (file.isFile && file.name !in referenced && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    private fun queryUriMeta(context: Context, uri: Uri): Pair<String?, Long> {
        var name: String? = null
        var size = -1L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        name = cursor.getString(nameIndex)
                    }
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e(TAG, "读取文件信息失败: ${e.message}")
        }
        return name to size
    }

    private enum class CopyResult { SUCCESS, TOO_LARGE, CANCELLED, FAILED }

    /** 复制文件，支持进度回调与取消；超过大小上限或被取消时中止 */
    private fun copyTo(
        context: Context,
        uri: Uri,
        target: File,
        expectedSize: Long,
        onProgress: ((Float) -> Unit)?,
        isCancelled: (() -> Boolean)?
    ): CopyResult {
        val input = context.contentResolver.openInputStream(uri) ?: return CopyResult.FAILED
        input.use { source ->
            target.outputStream().use { sink ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    if (isCancelled?.invoke() == true) return CopyResult.CANCELLED
                    val read = source.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_FILE_SIZE_BYTES) return CopyResult.TOO_LARGE
                    sink.write(buffer, 0, read)
                    if (expectedSize > 0L) {
                        onProgress?.invoke((total.toFloat() / expectedSize).coerceIn(0f, 1f))
                    }
                }
                sink.flush()
            }
        }
        return CopyResult.SUCCESS
    }

    private fun readDuration(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            Logger.e(TAG, "读取音频时长失败: ${e.message}")
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }
}
