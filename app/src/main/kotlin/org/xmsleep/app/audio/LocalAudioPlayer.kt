package org.xmsleep.app.audio

import android.content.Context
import android.media.AudioFocusRequest
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.media.AudioManager as SystemAudioManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import org.xmsleep.app.R
import org.xmsleep.app.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * 播放模式枚举
 */
enum class PlayMode {
    SEQUENTIAL, // 顺序播放：播完当前播下一首，播完最后一首停止
    SHUFFLE,    // 随机播放：随机顺序播放所有，播完后重新洗牌
    REPEAT_ONE  // 单曲循环：无限循环当前一首
}

/**
 * 本地音频播放器单例
 *
 * 支持顺序/随机/单曲循环播放模式；与白噪音互斥（播放本地音频时自动停止白噪音，反之亦然）。
 *
 * 实现要点（均为“播放失败”类问题的根因修复）：
 * 1. 复用单个 ExoPlayer 实例，不再为每次点击/每次切歌创建-释放 MediaPlayer。
 *    旧实现每次播放都会新建 MediaPlayer，随即申请一个音频解码器；连续切换时上一个播放器的
 *    解码器还没有释放完，新的申请就会失败（系统日志：Failed to query component store for
 *    system resources: 6 / Codec2 "We have a failed config"），回调 onError(what=1, extra=UNKNOWN)，
 *    用户看到的就是“播放失败”。复用播放器后不再出现解码器申请风暴。
 * 2. 播放位置恢复只在播放器真正 READY 之后、且校验过时长的情况下执行；旧实现是在 onPrepared
 *    里无条件 seekTo(历史位置)，位置一旦越界（文件被替换 / 上次停在末尾）就会让解码器报错。
 * 3. 解码/IO 类错误自动重试（从 0 开始），重试成功则用户完全无感；只有确实无法播放的文件才提示，
 *    并且提示里带具体原因，不再是无信息量的“播放失败”。
 * 4. 所有播放器操作串行在主线程执行，避免 Binder 回调 / 协程切换导致的旧播放器状态覆盖新播放器。
 */
@UnstableApi
class LocalAudioPlayer private constructor() {

    private val TAG = "LocalAudioPlayer"

    companion object {
        /** 单次播放最多自动重试次数（含首次共 MAX_AUTO_RETRY + 1 次尝试） */
        private const val MAX_AUTO_RETRY = 2

        /** 恢复播放位置时，距离结尾不足该值则不恢复（视为“已播完”，从头开始） */
        private const val RESTORE_END_MARGIN_MS = 3_000L

        /** 准备超时看门狗：超过该时长仍未 READY 视为异常，走重试/失败 */
        private const val PREPARE_TIMEOUT_MS = 6_000L

        private const val DEFAULT_VOLUME = 0.5f

        @Volatile
        private var instance: LocalAudioPlayer? = null

        fun getInstance(): LocalAudioPlayer {
            return instance ?: synchronized(this) {
                instance ?: LocalAudioPlayer().also { instance = it }
            }
        }
    }

    // === 主线程调度 ===
    // ExoPlayer 必须在创建它的线程（主线程）上访问；本类的调用方可能来自
    // Compose 主线程、Service 主线程或音频焦点回调，统一在主线程串行化。
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    // === 播放引擎 ===
    private var player: ExoPlayer? = null

    /** 当前装载的音频 ID（播放中、准备中或已暂停），null 表示引擎空闲 */
    @Volatile
    private var currentAudioId: Long? = null

    /** 是否处于 prepare 中（尚未 READY） */
    private var preparing = false

    /**
     * 播放会话号：每次起播/停止都递增。异步回调（自动重试、准备看门狗）执行前校验会话号，
     * 避免“用户已经切到下一首，上一首的延迟重试却把播放器抢回去”的串台问题。
     */
    private var playSession = 0

    /** 待恢复的播放位置（仅在本轮起播的 READY 时消费一次） */
    private var pendingRestoreMs = 0L

    /** 本轮播放已自动重试次数 */
    private var retryCount = 0

    /** 本轮播放的错误回调（仅失败时使用） */
    private var currentOnError: ((String) -> Unit)? = null

    /** 准备超时看门狗 */
    private val prepareWatchdog = Runnable {
        if (preparing) {
            Logger.w(TAG, "准备超时: audioId=$currentAudioId，触发重试")
            val p = player ?: return@Runnable
            handlePlaybackError(p, null)
        }
    }

    // === 状态 ===
    private val _playingAudioIds = MutableStateFlow<Set<Long>>(emptySet())
    val playingAudioIds: StateFlow<Set<Long>> = _playingAudioIds.asStateFlow()

    private val _currentVolume = MutableStateFlow(DEFAULT_VOLUME)
    val currentVolume: StateFlow<Float> = _currentVolume.asStateFlow()

    // 每个音频的音量（audioId -> volume）
    private val volumeSettings = ConcurrentHashMap<Long, Float>()

    // 每个音频的 URI（audioId -> URI 字符串），用于恢复播放
    private val audioUriCache = ConcurrentHashMap<Long, String>()

    // === 播放模式相关 ===
    private val _playMode = MutableStateFlow(PlayMode.SEQUENTIAL)
    val playMode: StateFlow<PlayMode> = _playMode.asStateFlow()

    private val _playlist = MutableStateFlow<List<Long>>(emptyList())
    val playlist: StateFlow<List<Long>> = _playlist.asStateFlow()

    // 随机播放顺序（洗牌后的索引列表）
    private var shuffleOrder = mutableListOf<Int>()

    // 当前在播放列表中的位置
    private var currentPlayIndex = -1

    // 上下文引用（applicationContext，避免持有 Activity）
    private var appContext: Context? = null

    // === 音频焦点相关 ===
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    // 是否因焦点丢失而暂停（用于焦点恢复后自动续播）
    private var pausedByFocusLoss = false
    // 因焦点丢失而被暂停的音频 ID（线程安全）
    private val pausedAudioIds: MutableSet<Long> = Collections.synchronizedSet(mutableSetOf())
    // 因焦点丢失（CAN_DUCK）而被调低音量的标记
    private var ducked = false

    // 因通知栏暂停而保存的音频 ID（用于恢复播放，线程安全）
    private val lastPausedAudioIds: MutableSet<Long> = Collections.synchronizedSet(mutableSetOf())

    private val audioFocusChangeListener = SystemAudioManager.OnAudioFocusChangeListener { focusChange ->
        // 该回调来自 Binder 线程，统一切回主线程操作播放器
        mainHandler.post {
            when (focusChange) {
                SystemAudioManager.AUDIOFOCUS_LOSS -> {
                    hasAudioFocus = false
                    pausedByFocusLoss = true
                    pausedAudioIds.clear()
                    currentAudioId?.let { pausedAudioIds.add(it) }
                    stopInternal(savePosition = true)
                }
                SystemAudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    pausedByFocusLoss = true
                    pausedAudioIds.clear()
                    currentAudioId?.let { pausedAudioIds.add(it) }
                    stopInternal(savePosition = true)
                }
                SystemAudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    ducked = true
                    try {
                        player?.volume = 0.1f
                    } catch (e: Exception) {
                        Logger.e(TAG, "降音失败", e)
                    }
                }
                SystemAudioManager.AUDIOFOCUS_GAIN -> {
                    hasAudioFocus = true
                    if (ducked) {
                        ducked = false
                        val id = currentAudioId
                        val volume = id?.let { volumeSettings[it] } ?: _currentVolume.value
                        try {
                            player?.volume = volume
                        } catch (e: Exception) {
                            Logger.e(TAG, "恢复音量失败", e)
                        }
                    }

                    // 恢复因瞬时焦点丢失而被暂停的音频
                    if (pausedByFocusLoss) {
                        pausedByFocusLoss = false
                        val idsToRestore = pausedAudioIds.toList()
                        pausedAudioIds.clear()
                        val context = appContext ?: return@post
                        idsToRestore.firstOrNull()?.let { audioId ->
                            audioUriCache[audioId]?.let { uri ->
                                playAudio(context, audioId, Uri.parse(uri)) {}
                            }
                        }
                    }
                }
            }
        }
    }

    // === 播放器监听 ===
    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            when (playbackState) {
                Player.STATE_READY -> {
                    preparing = false
                    mainHandler.removeCallbacks(prepareWatchdog)
                    retryCount = 0
                    // 已经被停止（currentAudioId 为空）时，READY 是上一次 prepare 的迟到回调，不能起播
                    if (currentAudioId == null) return
                    applyPendingRestore(p)
                    p.playWhenReady = true
                    publishPlayingState(true)
                    Logger.d(TAG, "音频已就绪并开始播放: audioId=$currentAudioId, 模式=${_playMode.value}")
                }
                Player.STATE_ENDED -> {
                    preparing = false
                    mainHandler.removeCallbacks(prepareWatchdog)
                    val audioId = currentAudioId ?: return
                    Logger.d(TAG, "音频播放完成: audioId=$audioId, 模式=${_playMode.value}")
                    // 自然播完：清掉断点，下次从头开始（旧实现会把“终点位置”留作下一次的起点）
                    clearSavedPosition(audioId)
                    publishPlayingState(false)
                    onAudioCompleted(audioId)
                }
                Player.STATE_IDLE -> {
                    // stop()/clearMediaItems() 会走到这里，状态由 stopInternal 统一维护，此处忽略
                }
                Player.STATE_BUFFERING -> {
                    // 本地文件几乎不会长时间缓冲；保持现有 UI 状态
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = player ?: return
            mainHandler.removeCallbacks(prepareWatchdog)
            handlePlaybackError(p, error)
        }
    }

    /**
     * 分发错误：可恢复错误自动重试（用户无感），确实无法播放才回调 onError。
     */
    private fun handlePlaybackError(p: ExoPlayer, error: PlaybackException?) {
        val audioId = currentAudioId ?: return
        val code = error?.errorCode ?: PlaybackException.ERROR_CODE_UNSPECIFIED
        Logger.e(
            TAG,
            "播放错误: audioId=$audioId, code=${error?.errorCodeName ?: "PREPARE_TIMEOUT"}, msg=${error?.message}"
        )

        val retryable = code != PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND &&
            code != PlaybackException.ERROR_CODE_IO_NO_PERMISSION

        if (retryable && retryCount < MAX_AUTO_RETRY) {
            retryCount++
            val session = playSession
            val delayMs = 200L * retryCount
            Logger.w(TAG, "自动重试播放 ($retryCount/$MAX_AUTO_RETRY): audioId=$audioId, ${delayMs}ms 后重试")
            preparing = true
            // 重试时从头播放：越界断点 / 首帧损坏是最常见的偶发失败原因
            pendingRestoreMs = 0L
            publishPlayingState(true)
            // 稍作延迟再重试：给解码器/文件句柄留出释放时间，立即重试往往还是同一个错误
            mainHandler.postDelayed({
                if (playSession != session || currentAudioId != audioId) return@postDelayed
                try {
                    p.playWhenReady = false
                    p.seekTo(0L)
                    p.prepare()
                    mainHandler.removeCallbacks(prepareWatchdog)
                    mainHandler.postDelayed(prepareWatchdog, PREPARE_TIMEOUT_MS)
                } catch (e: Exception) {
                    Logger.e(TAG, "重试播放失败: audioId=$audioId", e)
                    preparing = false
                    val callback = currentOnError
                    val message = describeFailure(code)
                    stopInternal(savePosition = false)
                    publishPlayingState(false)
                    callback?.invoke(message)
                }
            }, delayMs)
            return
        }

        // 确实无法播放：清理状态并给出可读原因
        val message = describeFailure(code)
        val callback = currentOnError
        stopInternal(savePosition = false)
        publishPlayingState(false)
        callback?.invoke(message)
    }

    /**
     * READY 之后恢复上次的播放位置。只在位置合法（未越界）时执行，避免旧实现中
     * “seekTo 到超过时长的位置”导致解码器直接报错。
     */
    private fun applyPendingRestore(p: ExoPlayer) {
        val restore = pendingRestoreMs
        pendingRestoreMs = 0L
        if (restore <= 0L) return
        val duration = p.duration
        if (duration <= 0L || duration == C.TIME_UNSET) return
        if (restore >= duration - RESTORE_END_MARGIN_MS) {
            Logger.d(TAG, "断点位置过于靠后，改为从头播放: $restore / $duration")
            return
        }
        try {
            p.seekTo(restore)
            Logger.d(TAG, "恢复播放位置: $restore / $duration")
        } catch (e: Exception) {
            Logger.w(TAG, "恢复播放位置失败: ${e.message}")
        }
    }

    /**
     * 把 PlaybackException 的错误码翻译成用户能看懂的原因（随应用语言本地化）
     */
    private fun describeFailure(code: Int): String {
        val reasonRes = when (code) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> R.string.audio_play_error_file
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED -> R.string.audio_play_error_decoder
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> R.string.audio_play_error_format
            else -> R.string.audio_play_error_unknown
        }
        val context = appContext ?: return "Play failed"
        return try {
            val localized = org.xmsleep.app.i18n.LanguageManager.createLocalizedContext(
                context,
                org.xmsleep.app.i18n.LanguageManager.getCurrentLanguage(context)
            )
            localized.getString(R.string.play_failed, localized.getString(reasonRes))
        } catch (e: Exception) {
            Logger.w(TAG, "本地化播放失败提示失败: ${e.message}")
            context.getString(R.string.play_failed, context.getString(reasonRes))
        }
    }

    // =========================================================================
    // region 播放控制
    // =========================================================================

    /**
     * 设置播放列表（由 UI 调用，传入当前可见的音频列表）
     * 切换筛选后播放列表会缩小：正在播的音频不打断，只把“下一首”的索引重定位到新列表；
     * 若当前音频不在新列表中，则索引置 -1，播完当前后从新列表第一首开始。
     */
    fun setPlaylist(audios: List<Pair<Long, Uri>>) {
        val previousCurrentId = _playlist.value.getOrNull(currentPlayIndex)
        _playlist.value = audios.map { it.first }
        audios.forEach { (id, uri) ->
            audioUriCache[id] = uri.toString()
        }
        currentPlayIndex = previousCurrentId?.let { id -> audios.indexOfFirst { it.first == id } } ?: -1
        rebuildShuffleOrder()
        Logger.d(TAG, "设置播放列表: ${audios.size} 首")
    }

    /**
     * 重建随机播放顺序（Fisher-Yates 洗牌）
     */
    private fun rebuildShuffleOrder() {
        val size = _playlist.value.size
        shuffleOrder = (0 until size).toMutableList()
        for (i in size - 1 downTo 1) {
            val j = Random.nextInt(i + 1)
            val temp = shuffleOrder[i]
            shuffleOrder[i] = shuffleOrder[j]
            shuffleOrder[j] = temp
        }
    }

    /**
     * 切换播放模式（顺序 → 随机 → 单曲循环 → 顺序）
     */
    fun cyclePlayMode(context: Context): PlayMode {
        val newMode = when (_playMode.value) {
            PlayMode.SEQUENTIAL -> PlayMode.SHUFFLE
            PlayMode.SHUFFLE -> PlayMode.REPEAT_ONE
            PlayMode.REPEAT_ONE -> PlayMode.SEQUENTIAL
        }
        setPlayMode(newMode, context)
        return newMode
    }

    private fun setPlayMode(mode: PlayMode, context: Context? = null) {
        val ctx = context ?: appContext
        _playMode.value = mode

        ctx?.let {
            org.xmsleep.app.preferences.PreferencesManager.saveLocalAudioPlayMode(it, mode.name)
        }

        if (mode == PlayMode.SHUFFLE) {
            rebuildShuffleOrder()
        }

        updateLoopingStates()

        Logger.d(TAG, "切换播放模式: $mode")
    }

    /**
     * 初始化：从偏好设置恢复播放模式
     */
    fun initPlayMode(context: Context) {
        appContext = context.applicationContext
        val savedMode = org.xmsleep.app.preferences.PreferencesManager.getLocalAudioPlayMode(context)
        _playMode.value = try {
            PlayMode.valueOf(savedMode)
        } catch (_: Exception) {
            PlayMode.SEQUENTIAL
        }
        Logger.d(TAG, "初始化播放模式: ${_playMode.value}")
    }

    /**
     * 更新播放器的循环状态
     */
    private fun updateLoopingStates() {
        try {
            player?.repeatMode = if (_playMode.value == PlayMode.REPEAT_ONE) {
                Player.REPEAT_MODE_ONE
            } else {
                Player.REPEAT_MODE_OFF
            }
        } catch (e: Exception) {
            Logger.e(TAG, "更新循环状态失败", e)
        }
    }

    /**
     * 播放或停止音频（点击切换）
     */
    fun toggleAudio(context: Context, audioId: Long, audioUri: Uri, onError: (String) -> Unit) {
        onMain {
            val active = currentAudioId == audioId && (preparing || player?.isPlaying == true)
            if (active) {
                stopAudio(audioId)
            } else {
                playAudio(context, audioId, audioUri, onError)
            }
        }
    }

    /**
     * 播放音频（会停止当前正在播放的其它音频）
     */
    fun playAudio(context: Context, audioId: Long, audioUri: Uri, onError: (String) -> Unit) {
        val ctx = context.applicationContext
        onMain {
            try {
                // 互斥：停止所有白噪音/远程音频（同时释放它们占用的解码器，降低解码器申请压力）
                try {
                    org.xmsleep.app.audio.AudioManager.getInstance().pauseAllSounds()
                } catch (e: Exception) {
                    Logger.e(TAG, "停止白噪音失败", e)
                }

                if (appContext == null) appContext = ctx

                // 缓存 URI / 音量
                audioUriCache[audioId] = audioUri.toString()
                if (!volumeSettings.containsKey(audioId)) {
                    volumeSettings[audioId] = org.xmsleep.app.preferences.PreferencesManager
                        .getLocalAudioVolume(ctx, audioId, _currentVolume.value)
                }

                // 播放列表维护
                if (!_playlist.value.contains(audioId)) {
                    _playlist.value = _playlist.value + audioId
                    rebuildShuffleOrder()
                }
                currentPlayIndex = _playlist.value.indexOf(audioId)

                // 用户手动开始播放时，清空通知栏暂停的恢复列表
                lastPausedAudioIds.clear()

                currentAudioId = audioId
                currentOnError = onError
                retryCount = 0

                startInternal(ctx, audioId, audioUri)
            } catch (e: Exception) {
                Logger.e(TAG, "播放失败: audioId=$audioId", e)
                val callback = currentOnError ?: onError
                val message = describeFailure(PlaybackException.ERROR_CODE_UNSPECIFIED)
                stopInternal(savePosition = false)
                publishPlayingState(false)
                callback(message)
            }
        }
    }

    /**
     * 真正启动一次播放：复用同一个播放器，只更换媒体项。
     */
    private fun startInternal(context: Context, audioId: Long, audioUri: Uri) {
        val p = ensurePlayer(context)
        requestAudioFocusIfNeeded()

        playSession++
        preparing = true
        publishPlayingState(true)
        mainHandler.removeCallbacks(prepareWatchdog)
        mainHandler.postDelayed(prepareWatchdog, PREPARE_TIMEOUT_MS)

        try {
            // 立即静音旧内容，避免切换瞬间两段音频叠在一起
            p.volume = 0f
            p.playWhenReady = false
            p.stop()
            p.repeatMode = if (_playMode.value == PlayMode.REPEAT_ONE) {
                Player.REPEAT_MODE_ONE
            } else {
                Player.REPEAT_MODE_OFF
            }

            val volume = volumeSettings[audioId] ?: _currentVolume.value
            p.volume = volume

            pendingRestoreMs = org.xmsleep.app.preferences.PreferencesManager
                .getLocalAudioPosition(context, audioId).toLong()

            p.setMediaItem(MediaItem.fromUri(audioUri))
            p.prepare()
            Logger.d(TAG, "开始准备音频: audioId=$audioId, uri=$audioUri, 断点=${pendingRestoreMs}ms")
        } catch (e: Exception) {
            Logger.e(TAG, "准备音频失败: audioId=$audioId", e)
            handlePlaybackError(p, null)
        }
    }

    /**
     * 获取（或按需创建）唯一的播放器实例
     */
    private fun ensurePlayer(context: Context): ExoPlayer {
        player?.let { return it }
        val ctx = context.applicationContext
        appContext = ctx
        val dataSourceFactory = DefaultDataSource.Factory(ctx)
        val created = ExoPlayer.Builder(ctx)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                // 音频焦点由本类自行管理（与白噪音/冥想共享同一套规则）
                false
            )
            .setHandleAudioBecomingNoisy(false)
            .build()
        created.addListener(playerListener)
        player = created
        Logger.d(TAG, "播放引擎已创建（复用单个 ExoPlayer 实例）")
        return created
    }

    /**
     * 音频播放完成回调 — 根据播放模式决定下一首
     */
    private fun onAudioCompleted(audioId: Long) {
        when (_playMode.value) {
            PlayMode.REPEAT_ONE -> {
                // isLooping 时不会走到这里；兜底重播
                val uri = audioUriCache[audioId]?.let { Uri.parse(it) } ?: return
                val context = appContext ?: return
                playAudio(context, audioId, uri) {}
            }
            PlayMode.SEQUENTIAL, PlayMode.SHUFFLE -> playNext()
        }
    }

    /**
     * 播放下一首
     */
    private fun playNext() {
        val list = _playlist.value
        if (list.isEmpty()) return
        val context = appContext ?: return

        if (currentPlayIndex < 0 || currentPlayIndex >= list.size) {
            val firstId = list[0]
            val firstUri = audioUriCache[firstId]?.let { Uri.parse(it) } ?: return
            playAudio(context, firstId, firstUri) {}
            return
        }

        val nextIndex = when (_playMode.value) {
            PlayMode.SHUFFLE -> {
                if (shuffleOrder.isEmpty()) return
                val currentShufflePos = shuffleOrder.indexOf(currentPlayIndex)
                val nextShufflePos = (currentShufflePos + 1) % shuffleOrder.size
                shuffleOrder[nextShufflePos]
            }
            PlayMode.SEQUENTIAL -> {
                val next = currentPlayIndex + 1
                if (next >= list.size) {
                    Logger.d(TAG, "顺序播放：已到末尾，停止")
                    stopAllAudios()
                    maybeStopServiceAfterPlaylistEnd()
                    return
                }
                next
            }
            PlayMode.REPEAT_ONE -> currentPlayIndex
        }

        if (nextIndex < 0 || nextIndex >= list.size) return

        val nextAudioId = list[nextIndex]
        val nextUri = audioUriCache[nextAudioId]?.let { Uri.parse(it) } ?: return

        Logger.d(TAG, "播放下一首: index=$nextIndex, audioId=$nextAudioId")
        playAudio(context, nextAudioId, nextUri) {}
    }

    /**
     * 顺序播放到末尾自然结束后，若没有其他声音/电台/冥想在播放且无暂停状态，
     * 延迟复查后停止音乐服务，移除通知栏遗留的「已暂停」通知。
     */
    private fun maybeStopServiceAfterPlaylistEnd() {
        val context = appContext ?: return
        val audioManager = org.xmsleep.app.audio.AudioManager.getInstance()
        val meditation = org.xmsleep.app.meditation.MeditationPlayerManager.getInstance()

        if (audioManager.hasAnyPlayingSounds()) return
        if (hasPausedAudios()) return
        if (meditation.isPaused.value) return
        if (audioManager.isRadioWasPlaying()) return

        mainHandler.postDelayed({
            if (audioManager.hasAnyPlayingSounds()) return@postDelayed
            if (hasPausedAudios()) return@postDelayed
            if (meditation.isPaused.value) return@postDelayed
            if (audioManager.isRadioWasPlaying()) return@postDelayed
            audioManager.stopMusicService(context)
            Logger.d(TAG, "播放列表已结束且无其他播放，停止音乐服务")
        }, 1000L)
    }

    /**
     * 停止指定音频
     */
    fun stopAudio(audioId: Long) {
        onMain {
            if (currentAudioId != audioId) return@onMain
            stopInternal(savePosition = true)
        }
    }

    /**
     * 停止当前播放并释放媒体项（保留播放器实例，供下次复用）
     */
    private fun stopInternal(savePosition: Boolean) {
        val p = player
        val audioId = currentAudioId

        playSession++
        preparing = false
        mainHandler.removeCallbacks(prepareWatchdog)

        if (p != null && audioId != null && savePosition) {
            val position = safeCurrentPosition(p)
            if (position > 0) {
                savePlaybackPosition(audioId, position)
            }
        }

        pendingRestoreMs = 0L
        retryCount = 0
        currentAudioId = null
        currentOnError = null

        try {
            p?.let {
                it.playWhenReady = false
                it.pause()
                it.stop()
                it.clearMediaItems()
            }
        } catch (e: Exception) {
            Logger.e(TAG, "停止播放器失败", e)
        }

        publishPlayingState(false)
        abandonAudioFocusIfIdle()

        Logger.d(TAG, "停止播放音频: audioId=$audioId")

        try {
            org.xmsleep.app.audio.AudioManager.getInstance().saveRecentPlayingSounds()
        } catch (e: Exception) {
            Logger.e(TAG, "保存最近播放记录失败: ${e.message}")
        }
    }

    /**
     * 安全读取当前位置（播放器未装载媒体时返回 0，不抛异常）
     */
    private fun safeCurrentPosition(p: ExoPlayer): Long {
        return try {
            val position = p.currentPosition
            val duration = p.duration
            if (position <= 0) 0L
            else if (duration > 0 && position > duration) duration
            else position
        } catch (_: Exception) {
            0L
        }
    }

    private fun savePlaybackPosition(audioId: Long, position: Long) {
        val context = appContext ?: return
        try {
            org.xmsleep.app.preferences.PreferencesManager
                .saveLocalAudioPosition(context, audioId, position.toInt())
        } catch (e: Exception) {
            Logger.w(TAG, "保存播放位置失败: ${e.message}")
        }
    }

    private fun clearSavedPosition(audioId: Long) {
        val context = appContext ?: return
        try {
            org.xmsleep.app.preferences.PreferencesManager.saveLocalAudioPosition(context, audioId, 0)
        } catch (e: Exception) {
            Logger.w(TAG, "清除播放位置失败: ${e.message}")
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * 淡出并停止本地音频（用于定时器到点平滑停止）
     * 只渐变播放器音量，不写入偏好设置。
     */
    fun fadeOutAndStopAll(durationMs: Long = 5_000L) {
        scope.launch(Dispatchers.Main) {
            val p = player
            val audioId = currentAudioId
            if (p == null || audioId == null) {
                stopAllAudios()
                return@launch
            }
            try {
                val original = volumeSettings[audioId] ?: _currentVolume.value
                val steps = 60L
                val stepMs = (durationMs / steps).coerceAtLeast(50L)
                for (i in 1..steps) {
                    val factor = 1f - i.toFloat() / steps.toFloat()
                    try {
                        p.volume = (original * factor).coerceIn(0f, 1f)
                    } catch (e: Exception) {
                        Logger.e(TAG, "淡出音频音量失败", e)
                        break
                    }
                    delay(stepMs)
                }
            } catch (e: Exception) {
                Logger.e(TAG, "淡出音频时发生错误: ${e.message}", e)
            }
            stopAllAudios()
            Logger.d(TAG, "淡出完成，已停止所有音频")
        }
    }

    /**
     * 停止所有音频
     */
    fun stopAllAudios() {
        onMain {
            try {
                stopInternal(savePosition = true)
            } catch (e: Exception) {
                Logger.e(TAG, "停止音频失败", e)
                currentAudioId = null
                preparing = false
                publishPlayingState(false)
            }
            Logger.d(TAG, "停止所有音频")
        }
    }

    // =========================================================================
    // region 音频焦点
    // =========================================================================

    private fun requestAudioFocusIfNeeded() {
        if (hasAudioFocus) return
        if (!requestAudioFocus()) {
            Logger.w(TAG, "无法获取音频焦点，仍尝试播放（部分机型不会授予焦点但不影响出声）")
        }
    }

    private fun requestAudioFocus(): Boolean {
        val context = appContext ?: return false
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? SystemAudioManager ?: return false
        return try {
            audioFocusRequest = AudioFocusRequest.Builder(SystemAudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build()
            val result = audioManager.requestAudioFocus(audioFocusRequest!!)
            hasAudioFocus = result == SystemAudioManager.AUDIOFOCUS_REQUEST_GRANTED
            hasAudioFocus
        } catch (e: Exception) {
            Logger.e(TAG, "请求音频焦点失败", e)
            false
        }
    }

    private fun abandonAudioFocusIfIdle() {
        if (currentAudioId != null) return
        val context = appContext ?: return
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? SystemAudioManager ?: return
        try {
            audioFocusRequest?.let {
                audioManager.abandonAudioFocusRequest(it)
            }
            audioFocusRequest = null
            hasAudioFocus = false
        } catch (e: Exception) {
            Logger.e(TAG, "释放音频焦点失败", e)
        }
    }

    // =========================================================================
    // region 音量 / 进度 / 状态
    // =========================================================================

    /**
     * 设置指定音频的音量
     */
    fun setVolume(audioId: Long, volume: Float) {
        val coercedVolume = volume.coerceIn(0f, 1f)
        volumeSettings[audioId] = coercedVolume
        if (currentAudioId == audioId) {
            try {
                player?.volume = coercedVolume
            } catch (e: Exception) {
                Logger.e(TAG, "设置音量失败: audioId=$audioId", e)
            }
        }

        try {
            val context = org.xmsleep.app.audio.AudioManager.getInstance().applicationContext
            context?.let {
                org.xmsleep.app.preferences.PreferencesManager.saveLocalAudioVolume(
                    it,
                    audioId,
                    coercedVolume
                )
            }
        } catch (e: Exception) {
            Logger.e(TAG, "保存音频音量失败: audioId=$audioId", e)
        }

        Logger.d(TAG, "设置音频音量: audioId=$audioId, volume=$coercedVolume")
    }

    /**
     * 获取指定音频的音量
     */
    fun getVolume(audioId: Long): Float {
        return volumeSettings[audioId] ?: _currentVolume.value
    }

    /**
     * 检查指定音频是否正在播放
     */
    fun isAudioPlaying(audioId: Long): Boolean {
        return try {
            currentAudioId == audioId && player?.isPlaying == true
        } catch (e: Exception) {
            Logger.e(TAG, "isAudioPlaying 检查失败: audioId=$audioId", e)
            false
        }
    }

    /**
     * 检查是否有活跃的音频（播放中或暂停中）
     */
    fun hasActiveAudio(): Boolean = currentAudioId != null

    /**
     * 获取指定音频的当前播放位置和总时长；时长未知时返回 null（UI 沿用列表里的元数据时长）
     */
    fun getAudioProgress(audioId: Long): Pair<Int, Int>? {
        return try {
            val p = player
            if (p == null || currentAudioId != audioId) return null
            val duration = p.duration
            if (duration <= 0 || duration == C.TIME_UNSET) return null
            val position = p.currentPosition.coerceIn(0L, duration)
            Pair(position.toInt(), duration.toInt())
        } catch (e: Exception) {
            Logger.e(TAG, "获取播放进度失败: audioId=$audioId", e)
            null
        }
    }

    /**
     * 跳转到指定播放位置
     */
    fun seekTo(audioId: Long, positionMs: Int) {
        onMain {
            if (currentAudioId != audioId) return@onMain
            val p = player ?: return@onMain
            try {
                val duration = p.duration
                val target = if (duration > 0 && duration != C.TIME_UNSET) {
                    positionMs.toLong().coerceIn(0L, duration)
                } else {
                    positionMs.toLong().coerceAtLeast(0L)
                }
                p.seekTo(target)
                Logger.d(TAG, "跳转到位置: audioId=$audioId, position=$target")
            } catch (e: Exception) {
                Logger.e(TAG, "跳转失败: audioId=$audioId, position=$positionMs", e)
            }
        }
    }

    /**
     * 更新正在播放的音频ID列表（引擎同一时间只播放一首，因此最多一个元素）
     */
    private fun publishPlayingState(playing: Boolean) {
        val audioId = currentAudioId
        val newValue = if (playing && audioId != null) setOf(audioId) else emptySet()
        if (_playingAudioIds.value != newValue) {
            _playingAudioIds.value = newValue
        }
        // 本地音频状态变化时同步到通知栏/媒体卡片
        try {
            org.xmsleep.app.audio.AudioManager.getInstance().notifyServicePlayingStateChanged()
        } catch (e: Exception) {
            Logger.e(TAG, "同步通知状态失败", e)
        }
    }

    /**
     * 暂停所有本地音频文件（保存播放位置），用于通知栏暂停
     */
    fun pauseAll() {
        onMain {
            lastPausedAudioIds.clear()
            currentAudioId?.let { lastPausedAudioIds.add(it) }
            stopInternal(savePosition = true)
        }
    }

    /**
     * 恢复通知栏暂停的本地音频文件
     * @return 是否恢复了至少一个音频
     */
    fun resumeAll(context: Context): Boolean {
        val ids = lastPausedAudioIds.toList()
        lastPausedAudioIds.clear()
        val audioId = ids.firstOrNull() ?: return false
        val uri = audioUriCache[audioId]?.let { Uri.parse(it) } ?: return false
        playAudio(context, audioId, uri) {}
        return true
    }

    /**
     * 是否有通知栏暂停的音频可恢复
     */
    fun hasPausedAudios(): Boolean = lastPausedAudioIds.isNotEmpty()

    /**
     * 获取当前正在播放的本地音频文件标题（用于通知栏/媒体卡片副标题）
     */
    fun getPlayingAudioTitles(): List<String> {
        val ids = _playingAudioIds.value.toList()
        if (ids.isEmpty()) return emptyList()
        val context = appContext ?: return emptyList()
        return try {
            val collection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL)
            } else {
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            val placeholders = ids.joinToString(",") { "?" }
            val titles = mutableMapOf<Long, String>()
            context.contentResolver.query(
                collection,
                arrayOf(android.provider.MediaStore.Audio.Media._ID, android.provider.MediaStore.Audio.Media.DISPLAY_NAME),
                "${android.provider.MediaStore.Audio.Media._ID} IN ($placeholders)",
                ids.map { it.toString() }.toTypedArray(),
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Audio.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    titles[cursor.getLong(idCol)] = cursor.getString(nameCol)?.substringBeforeLast(".") ?: ""
                }
            }
            ids.mapNotNull { titles[it]?.takeIf { t -> t.isNotEmpty() } }
        } catch (e: Exception) {
            Logger.e(TAG, "查询本地音频标题失败", e)
            emptyList()
        }
    }
}
