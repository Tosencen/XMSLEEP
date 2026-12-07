package org.xmsleep.app.audio

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.xmsleep.app.audio.model.ImportedAudio
import org.xmsleep.app.preferences.PreferencesManager
import org.xmsleep.app.utils.Logger
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * 导入音频播放器（繁星「本地」分类）
 *
 * 与 [LocalAudioPlayer] 不同，本播放器为每个音频维护独立实例，支持多个导入音频同时播放，
 * 并可与官方本地/远程声音叠加混音。
 *
 * 注意：不可复用 [LocalAudioPlayer]，它在起播时会主动暂停所有白噪音与远程声音。
 */
class ImportedSoundPlayer private constructor() {

    companion object {
        private const val TAG = "ImportedSoundPlayer"
        private const val DEFAULT_VOLUME = 0.5f

        /** 起播与循环衔接处的淡入时长 */
        private const val FADE_IN_MS = 400L
        private const val FADE_STEPS = 12

        @Volatile
        private var instance: ImportedSoundPlayer? = null

        fun getInstance(): ImportedSoundPlayer {
            return instance ?: synchronized(this) {
                instance ?: ImportedSoundPlayer().also { instance = it }
            }
        }
    }

    private val players = ConcurrentHashMap<String, ExoPlayer?>()
    private val playingStatesInternal = ConcurrentHashMap<String, Boolean>()
    private val volumeSettings = ConcurrentHashMap<String, Float>()
    private val volumeLoaded = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val titleCache = ConcurrentHashMap<String, String>()
    private val playingQueue = ConcurrentLinkedQueue<String>()
    private val fadeJobs = ConcurrentHashMap<String, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile
    private var fadeOutJob: Job? = null

    private val _playingStates = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val playingStates: StateFlow<Map<String, Boolean>> = _playingStates.asStateFlow()

    private val _hasAnyPlaying = MutableStateFlow(false)
    val hasAnyPlaying: StateFlow<Boolean> = _hasAnyPlaying.asStateFlow()

    /** 音频焦点丢失时的 duck 系数（与试听 duck 相互独立，避免互相覆盖） */
    @Volatile
    private var focusScale = 1f

    /** 试听导入音频时的 duck 系数 */
    @Volatile
    private var previewScale = 1f

    interface Callback {
        fun onImportedSoundPlaybackStateChanged(audioId: String, isPlaying: Boolean)
    }

    private var callback: Callback? = null
    private var applicationContext: Context? = null

    fun setCallback(callback: Callback) {
        this.callback = callback
    }

    fun setApplicationContext(context: Context) {
        if (applicationContext == null) {
            applicationContext = context.applicationContext
        }
    }

    /**
     * 播放导入音频。已存在的播放器会从暂停位置继续播放。
     */
    @UnstableApi
    fun playImportedSound(
        context: Context,
        audio: ImportedAudio,
        file: File,
        maxConcurrentSounds: Int
    ): Boolean {
        val audioId = audio.id
        titleCache[audioId] = audio.displayName
        ensureVolumeLoaded(context, audioId)

        if (isPlayingImportedSound(audioId)) {
            Logger.d(TAG, "$audioId 已经在播放中")
            return true
        }

        if (playingQueue.size >= maxConcurrentSounds) {
            playingQueue.poll()?.let { oldest ->
                pauseImportedSound(oldest)
                Logger.d(TAG, "已达到最大播放数量，暂停最早播放的导入音频: $oldest")
            }
        }

        val existing = players[audioId]
        if (existing != null) {
            return try {
                existing.playWhenReady = true
                if (!playingQueue.contains(audioId)) playingQueue.offer(audioId)
                updatePlayingState(audioId, true)
                startFadeIn(audioId, existing)
                callback?.onImportedSoundPlaybackStateChanged(audioId, true)
                true
            } catch (e: Exception) {
                Logger.e(TAG, "继续播放 $audioId 失败", e)
                playingQueue.remove(audioId)
                updatePlayingState(audioId, false)
                false
            }
        }

        if (!file.exists()) {
            Logger.e(TAG, "导入音频文件不存在: ${file.absolutePath}")
            return false
        }

        val player = try {
            ExoPlayer.Builder(context).build().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    false
                )
                addListener(createListener(audioId))
            }
        } catch (e: Exception) {
            Logger.e(TAG, "初始化 $audioId 播放器失败", e)
            return false
        }
        players[audioId] = player

        return try {
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            player.repeatMode = Player.REPEAT_MODE_ONE
            player.volume = 0f
            player.prepare()
            player.playWhenReady = true

            playingQueue.offer(audioId)
            updatePlayingState(audioId, true)
            startFadeIn(audioId, player)
            callback?.onImportedSoundPlaybackStateChanged(audioId, true)
            Logger.d(TAG, "$audioId 开始播放")
            true
        } catch (e: Exception) {
            Logger.e(TAG, "播放 $audioId 失败", e)
            playingQueue.remove(audioId)
            updatePlayingState(audioId, false)
            false
        }
    }

    /**
     * 暂停导入音频（保留播放器与播放位置，便于继续播放）
     */
    fun pauseImportedSound(audioId: String) {
        fadeJobs.remove(audioId)?.cancel()
        try {
            players[audioId]?.pause()
        } catch (e: Exception) {
            Logger.w(TAG, "暂停 $audioId 时出错: ${e.message}")
        }
        playingQueue.remove(audioId)
        updatePlayingState(audioId, false)
        callback?.onImportedSoundPlaybackStateChanged(audioId, false)
    }

    fun pauseAllImportedSounds() {
        fadeOutJob?.cancel()
        fadeOutJob = null
        val ids = (players.keys.toList() + playingQueue.toList()).distinct()
        ids.forEach { pauseImportedSound(it) }
        playingQueue.clear()
    }

    /**
     * 停止并释放全部导入音频播放器
     */
    fun stopAllImportedSounds() {
        fadeOutJob?.cancel()
        fadeOutJob = null
        players.keys.toList().forEach { releaseImportedPlayer(it) }
        playingQueue.clear()
    }

    fun releaseImportedPlayer(audioId: String) {
        fadeJobs.remove(audioId)?.cancel()
        try {
            players[audioId]?.let { player ->
                player.playWhenReady = false
                player.stop()
                player.release()
            }
        } catch (e: Exception) {
            Logger.w(TAG, "释放 $audioId 播放器失败: ${e.message}")
        }
        players.remove(audioId)
        playingQueue.remove(audioId)
        updatePlayingState(audioId, false)
        callback?.onImportedSoundPlaybackStateChanged(audioId, false)
    }

    fun releaseAllImportedPlayers() {
        stopAllImportedSounds()
    }

    /**
     * 淡出并暂停所有导入音频（用于定时器到点平滑停止），不写入偏好设置
     */
    fun fadeOutAndPauseAll(durationMs: Long = 5_000L) {
        fadeOutJob?.cancel()
        fadeOutJob = scope.launch(Dispatchers.Main) {
            try {
                val playing = players.entries.filter { playingStatesInternal[it.key] == true }
                if (playing.isEmpty()) {
                    pauseAllImportedSounds()
                    return@launch
                }
                val originals = playing.associate { (audioId, _) -> audioId to effectiveVolume(audioId) }
                val steps = 60L
                val stepMs = (durationMs / steps).coerceAtLeast(50L)
                for (i in 1..steps) {
                    val factor = 1f - i.toFloat() / steps.toFloat()
                    playing.forEach { (audioId, player) ->
                        val original = originals[audioId] ?: DEFAULT_VOLUME
                        runCatching { player?.volume = (original * factor).coerceIn(0f, 1f) }
                    }
                    delay(stepMs)
                }
                pauseAllImportedSounds()
                Logger.d(TAG, "淡出完成，已暂停所有导入音频")
            } catch (e: Exception) {
                Logger.e(TAG, "淡出所有导入音频时发生错误: ${e.message}", e)
                pauseAllImportedSounds()
            }
        }
    }

    fun isPlayingImportedSound(audioId: String): Boolean = playingStatesInternal[audioId] == true

    fun hasAnyPlayingSounds(): Boolean = playingStatesInternal.values.any { it }

    fun getPlayingImportedSoundIds(): List<String> =
        playingStatesInternal.filter { it.value }.keys.toList()

    /** 正在播放的导入音频标题（用于通知栏） */
    fun getPlayingTitles(): List<String> =
        getPlayingImportedSoundIds().map { titleCache[it] ?: it }

    fun getTitle(audioId: String): String? = titleCache[audioId]

    /** 用户改名后同步通知栏标题 */
    fun updateTitle(audioId: String, title: String) {
        titleCache[audioId] = title
    }

    fun setImportedVolume(audioId: String, volume: Float) {
        val coerced = volume.coerceIn(0f, 1f)
        volumeSettings[audioId] = coerced
        runCatching { players[audioId]?.volume = effectiveVolume(audioId) }
        applicationContext?.let { context ->
            PreferencesManager.saveImportedSoundVolume(context, audioId, coerced)
        }
    }

    fun getImportedVolume(audioId: String): Float {
        if (!volumeLoaded.contains(audioId)) {
            applicationContext?.let { ensureVolumeLoaded(it, audioId) }
        }
        return volumeSettings[audioId] ?: DEFAULT_VOLUME
    }

    /** 临时压低所有导入音频（试听、音频焦点 duck），不写入偏好设置 */
    /** 音频焦点 duck：只改焦点系数，不影响试听 duck */
    fun setFocusVolumeScale(scale: Float) {
        focusScale = scale.coerceIn(0f, 1f)
        applyVolumes()
    }

    fun restoreFocusVolume() {
        focusScale = 1f
        applyVolumes()
    }

    /** 试听 duck：只改试听系数，不影响音频焦点 duck */
    fun setPreviewVolumeScale(scale: Float) {
        previewScale = scale.coerceIn(0f, 1f)
        applyVolumes()
    }

    fun restorePreviewVolume() {
        previewScale = 1f
        applyVolumes()
    }

    // === 内部实现 ===

    private fun updatePlayingState(audioId: String, isPlaying: Boolean) {
        playingStatesInternal[audioId] = isPlaying
        _playingStates.value = playingStatesInternal.toMap()
        _hasAnyPlaying.value = playingStatesInternal.values.any { it }
    }

    private fun effectiveVolume(audioId: String): Float =
        ((volumeSettings[audioId] ?: DEFAULT_VOLUME) * focusScale * previewScale).coerceIn(0f, 1f)

    private fun applyVolumes() {
        players.forEach { (audioId, player) ->
            runCatching { player?.volume = effectiveVolume(audioId) }
        }
    }

    private fun ensureVolumeLoaded(context: Context, audioId: String) {
        if (volumeLoaded.add(audioId)) {
            volumeSettings[audioId] =
                PreferencesManager.getImportedSoundVolume(context, audioId, DEFAULT_VOLUME)
        }
    }

    /**
     * 起播与循环衔接处做短淡入：用户音频不是无缝循环素材，直接循环会有明显断点
     */
    private fun startFadeIn(audioId: String, player: ExoPlayer) {
        fadeJobs.remove(audioId)?.cancel()
        val job = scope.launch(Dispatchers.Main) {
            try {
                player.volume = 0f
                val stepMs = (FADE_IN_MS / FADE_STEPS).coerceAtLeast(16L)
                for (i in 1..FADE_STEPS) {
                    delay(stepMs)
                    player.volume = (effectiveVolume(audioId) * i / FADE_STEPS).coerceIn(0f, 1f)
                }
            } catch (e: Exception) {
                Logger.w(TAG, "淡入 $audioId 失败: ${e.message}")
            } finally {
                runCatching { player.volume = effectiveVolume(audioId) }
            }
        }
        fadeJobs[audioId] = job
    }

    private fun createListener(audioId: String): Player.Listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            val player = players[audioId]
            when (state) {
                Player.STATE_READY -> {
                    if (player != null && playingQueue.contains(audioId)) {
                        updatePlayingState(audioId, player.playWhenReady)
                    }
                }
                Player.STATE_ENDED -> {
                    // 单曲循环兜底：重新从头播放
                    if (player != null && playingQueue.contains(audioId)) {
                        runCatching {
                            player.seekTo(0)
                            player.playWhenReady = true
                        }
                    }
                }
                Player.STATE_IDLE -> updatePlayingState(audioId, false)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val player = players[audioId]
            if (player != null && playingQueue.contains(audioId)) {
                updatePlayingState(audioId, isPlaying || player.playWhenReady)
            } else if (!isPlaying) {
                updatePlayingState(audioId, false)
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                players[audioId]?.let { startFadeIn(audioId, it) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Logger.e(TAG, "$audioId 播放错误: ${error.message}")
            playingQueue.remove(audioId)
            updatePlayingState(audioId, false)
            callback?.onImportedSoundPlaybackStateChanged(audioId, false)
        }
    }
}
