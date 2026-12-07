package org.xmsleep.app.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import org.xmsleep.app.R
import org.xmsleep.app.analytics.AnalyticsLogger
import org.xmsleep.app.i18n.LanguageManager
import org.xmsleep.app.utils.Logger
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 全局音频管理器
 * 负责管理应用中的音频播放，支持多个音频同时播放
 *
 * 重构后：委托给各个子模块处理具体逻辑
 *  - AudioFocusManager  —— 音频焦点申请/放弃
 *  - LocalSoundPlayer   —— 本地内置声音播放逻辑
 *  - RemoteSoundPlayer  —— 远程在线声音播放逻辑
 *  - MusicServiceManager —— 服务管理、蓝牙/电话监听、最近播放
 */
class AudioManager private constructor() {

    companion object {
        private const val TAG = "AudioManager"
        private const val DEFAULT_VOLUME = 0.5f
        private const val DUCK_SCALE = 0.1f
        const val MAX_CONCURRENT_SOUNDS = 10 // 最多同时播放10个音频

        @Volatile
        private var instance: AudioManager? = null

        fun getInstance(): AudioManager {
            return instance ?: synchronized(this) {
                instance ?: AudioManager().also { instance = it }
            }
        }
    }

    // 声音类型枚举
    enum class Sound(val displayName: String) {
        NONE(""),
        UMBRELLA_RAIN("伞上雨声"),
        ROWING("划船"),
        OFFICE("办公室"),
        LIBRARY("图书馆"),
        HEAVY_RAIN("大雨"),
        TYPEWRITER("打字机"),
        THUNDER("打雷"),
        CLOCK("时钟"),
        FOREST_BIRDS("森林鸟鸣"),
        DRIFTING("漂流"),
        CAMPFIRE("篝火"),
        WIND("起风了"),
        KEYBOARD("键盘"),
        SNOW_WALKING("雪地徒步"),
        MORNING_COFFEE("早晨咖啡"),
        WINDMILL("风车")
    }

    // 子模块
    private val audioFocusManager = AudioFocusManager()
    private val localSoundPlayer = LocalSoundPlayer.getInstance()
    private val remoteSoundPlayer = RemoteSoundPlayer.getInstance()
    private val importedSoundPlayer = ImportedSoundPlayer.getInstance()
    private val musicServiceManager = MusicServiceManager.getInstance()

    // 播放顺序队列，用于限制最多同时播放的声音数量
    private val playingQueue = ConcurrentLinkedQueue<PlayingItem>()

    // 收听时长统计（匿名）：记录本次连续收听开始时间，息屏/后台播放同样计入
    private var listeningStartRealtime: Long = 0L

    private fun onListeningStarted() {
        if (listeningStartRealtime == 0L) {
            listeningStartRealtime = SystemClock.elapsedRealtime()
            AnalyticsLogger.logListeningStart()
        }
    }

    private fun onListeningStopped() {
        if (listeningStartRealtime != 0L) {
            val durationSeconds = (SystemClock.elapsedRealtime() - listeningStartRealtime) / 1000
            listeningStartRealtime = 0L
            if (durationSeconds > 0) {
                AnalyticsLogger.logListeningEnd(durationSeconds)
            }
        }
    }

    // 响应式状态：电台播放
    private val _radioPlaying = MutableStateFlow(false)
    val radioPlaying: StateFlow<Boolean> = _radioPlaying.asStateFlow()

    // 电台停止请求回调（由 RadioViewModel 注册）
    private var onStopRadioRequested: (() -> Unit)? = null

    fun setOnStopRadioRequested(callback: (() -> Unit)?) {
        onStopRadioRequested = callback
    }

    fun stopRadio() {
        onStopRadioRequested?.invoke()
    }

    // 电台恢复请求回调（由 RadioViewModel 注册）
    private var onRadioResumeRequested: (() -> Unit)? = null
    // 电台是否在暂停前正在播放（跨 MusicService 销毁持久化）
    private var _wasRadioPlaying = false

    fun setOnRadioResumeRequested(callback: (() -> Unit)?) {
        onRadioResumeRequested = callback
    }

    fun setRadioWasPlaying(wasPlaying: Boolean) {
        _wasRadioPlaying = wasPlaying
    }

    fun isRadioWasPlaying(): Boolean = _wasRadioPlaying

    fun resumeRadio() {
        onRadioResumeRequested?.invoke()
    }

    fun setRadioPlaying(isPlaying: Boolean) {
        _radioPlaying.value = isPlaying
        notifyServicePlayingStateChanged()
    }

    // 响应式状态：是否有任何声音正在播放（本地+远程+导入+电台+冥想+本地音频文件）
    val hasAnyPlayingSounds: StateFlow<Boolean> = combine(
        listOf<kotlinx.coroutines.flow.Flow<Any?>>(
            localSoundPlayer.hasAnyPlaying,
            remoteSoundPlayer.hasAnyPlaying,
            importedSoundPlayer.hasAnyPlaying,
            _radioPlaying,
            org.xmsleep.app.meditation.MeditationPlayerManager.getInstance().isPlaying,
            org.xmsleep.app.audio.LocalAudioPlayer.getInstance().playingAudioIds
        )
    ) { values ->
        values.any { value ->
            when (value) {
                is Boolean -> value
                is Collection<*> -> value.isNotEmpty()
                else -> false
            }
        }
    }.stateIn(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        started = kotlinx.coroutines.flow.SharingStarted.Eagerly,
        initialValue = false
    )

    // 是否为临时暂停状态（拔耳机/媒体面板暂停），区别于真正的停止。
    // 临时暂停时保留倒计时，避免被误判为停止而取消。
    val isPausedState: Boolean
        get() = musicServiceManager.isPausedState

    // 响应式状态：本地播放状态
    val localPlayingStates: StateFlow<Map<Sound, Boolean>>
        get() = localSoundPlayer.playingStates

    // 响应式状态：远程播放状态
    val remotePlayingStates: StateFlow<Map<String, Boolean>>
        get() = remoteSoundPlayer.playingStates

    var applicationContext: Context? = null
        private set

    // 音频输出切换（拔耳机/断开蓝牙）广播接收器
    private var audioBecomingNoisyReceiver: BroadcastReceiver? = null

    private val audioBecomingNoisyListener = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                Logger.d(TAG, "检测到音频输出切换（拔耳机/断开蓝牙），暂停所有音频")
                pauseAllSounds()
            }
        }
    }

    private fun registerAudioBecomingNoisyReceiver(context: Context) {
        if (audioBecomingNoisyReceiver != null) return
        try {
            val filter = IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            context.registerReceiver(audioBecomingNoisyListener, filter)
            audioBecomingNoisyReceiver = audioBecomingNoisyListener
            Logger.d(TAG, "音频输出切换监听已注册")
        } catch (e: Exception) {
            Logger.e(TAG, "注册音频输出切换监听失败: ${e.message}")
        }
    }

    private fun unregisterAudioBecomingNoisyReceiver() {
        try {
            audioBecomingNoisyReceiver?.let { receiver ->
                applicationContext?.unregisterReceiver(receiver)
            }
        } catch (e: Exception) {
            Logger.e(TAG, "注销音频输出切换监听失败: ${e.message}")
        } finally {
            audioBecomingNoisyReceiver = null
        }
    }

    // 音频焦点变化回调
    private val audioFocusCallback = object : AudioFocusManager.Callback {
        override fun onAudioFocusLost() {
            pauseAllSounds()
        }

        override fun onAudioFocusLostTransient() {
            pauseAllSounds()
        }

        override fun onAudioFocusLostCanDuck() {
            // 降低音量（覆盖本地内置、远程、导入三条通道，不写入偏好设置）
            duckAllPlayers(DUCK_SCALE)
        }

        override fun onAudioFocusGained() {
            // 恢复音量
            restoreAllPlayerVolumes()
            musicServiceManager.onAudioFocusGained()
        }
    }

    // 本地播放器回调
    private val localPlayerCallback = object : LocalSoundPlayer.Callback {
        override fun onSoundPlaybackStateChanged(sound: Sound, isPlaying: Boolean) {
            if (isPlaying) {
                playingQueue.offer(PlayingItem.LocalSound(sound))
            } else {
                playingQueue.remove(PlayingItem.LocalSound(sound))
                if (playingQueue.isEmpty()) {
                    onListeningStopped()
                }
            }
            notifyServicePlayingStateChanged()
        }
    }

    // 远程播放器回调
    private val remotePlayerCallback = object : RemoteSoundPlayer.Callback {
        override fun onRemoteSoundPlaybackStateChanged(soundId: String, isPlaying: Boolean) {
            if (isPlaying) {
                playingQueue.offer(PlayingItem.RemoteSound(soundId))
            } else {
                playingQueue.remove(PlayingItem.RemoteSound(soundId))
                if (playingQueue.isEmpty()) {
                    onListeningStopped()
                }
            }
            notifyServicePlayingStateChanged()
        }
    }

    // 导入音频播放器回调
    private val importedPlayerCallback = object : ImportedSoundPlayer.Callback {
        override fun onImportedSoundPlaybackStateChanged(audioId: String, isPlaying: Boolean) {
            if (isPlaying) {
                playingQueue.offer(PlayingItem.ImportedSound(audioId))
            } else {
                playingQueue.remove(PlayingItem.ImportedSound(audioId))
                if (playingQueue.isEmpty()) {
                    onListeningStopped()
                }
            }
            notifyServicePlayingStateChanged()
        }
    }

    // 音乐服务管理器回调
    private val musicServiceCallback = object : MusicServiceManager.Callback {
        override fun onPlayRecentSoundsRequested() {
            // 处理最近播放请求
        }
    }

    init {
        audioFocusManager.setCallback(audioFocusCallback)
        localSoundPlayer.setCallback(localPlayerCallback)
        remoteSoundPlayer.setCallback(remotePlayerCallback)
        importedSoundPlayer.setCallback(importedPlayerCallback)
        // 导入音频被删除/清空时释放对应播放器，避免删除后仍在播放、通知栏残留
        ImportedAudioManager.setDeletionListener { ids ->
            ids.forEach { importedSoundPlayer.releaseImportedPlayer(it) }
            saveRecentPlayingSounds()
            notifyServicePlayingStateChanged()
        }
        musicServiceManager.setCallback(musicServiceCallback)
    }

    // =========================================================================
    // region 公共播放控制 API
    // =========================================================================

    /**
     * 播放指定类型的声音
     */
    @UnstableApi
    fun playSound(context: Context, sound: Sound) {
        stopRadio()
        // 互斥：停止本地音频
        try {
            org.xmsleep.app.audio.LocalAudioPlayer.getInstance().stopAllAudios()
        } catch (e: Exception) {
            Logger.e(TAG, "停止本地音频失败", e)
        }
        // 互斥：停止冥想播放
        org.xmsleep.app.meditation.MeditationPlayerManager.getInstance().stop()
        musicServiceManager.setPausedState(false)
        Logger.d(TAG, "playSound 被调用: ${sound.name}")

        initializeIfNeeded(context)

        if (sound == Sound.NONE) {
            Logger.w(TAG, "声音类型为 NONE，取消播放")
            return
        }

        if (!audioFocusManager.hasAudioFocus() && !audioFocusManager.requestAudioFocus(context)) {
            Logger.w(TAG, "无法获取音频焦点，取消播放")
            return
        }

        if (localSoundPlayer.isPlayingSound(sound)) {
            Logger.d(TAG, "${sound.name} 已经在播放中")
            return
        }

        // 埋点：播放声音 + 收听开始（首次播放时启动计时，含息屏/后台）
        onListeningStarted()
        AnalyticsLogger.logSoundPlay(sound.name)

        // 检查是否已达到最大播放数量
        if (playingQueue.size >= MAX_CONCURRENT_SOUNDS) {
            val oldestItem = playingQueue.poll()
            when (oldestItem) {
                is PlayingItem.LocalSound -> {
                    localSoundPlayer.pauseSound(oldestItem.sound)
                    Logger.d(TAG, "已达到最大播放数量，停止最早播放的本地声音: ${oldestItem.sound.name}")
                }
                is PlayingItem.RemoteSound -> {
                    remoteSoundPlayer.pauseRemoteSound(oldestItem.soundId)
                    Logger.d(TAG, "已达到最大播放数量，停止最早播放的远程声音: ${oldestItem.soundId}")
                }
                is PlayingItem.ImportedSound -> {
                    importedSoundPlayer.pauseImportedSound(oldestItem.audioId)
                    Logger.d(TAG, "已达到最大播放数量，暂停最早播放的导入音频: ${oldestItem.audioId}")
                }
            }
        }

        localSoundPlayer.playSound(context, sound, MAX_CONCURRENT_SOUNDS)
    }

    /**
     * 暂停指定声音的播放
     */
    fun pauseSound(sound: Sound = Sound.NONE) {
        try {
            if (sound == Sound.NONE) {
                pauseAllSounds()
                return
            }

            localSoundPlayer.pauseSound(sound)
            saveRecentPlayingSounds()
        } catch (e: Exception) {
            Logger.e(TAG, "暂停 ${sound.name} 失败: ${e.message}")
        }
    }

    /**
     * 暂停所有声音（不触发电台停止）
     */
    fun pauseSoundsOnly() {
        musicServiceManager.setPausedState(true)
        try {
            saveRecentPlayingSounds()

            localSoundPlayer.pauseAllSounds()
            remoteSoundPlayer.pauseAllRemoteSounds()
            importedSoundPlayer.pauseAllImportedSounds()

            playingQueue.clear()
            onListeningStopped()
            notifyServicePlayingStateChanged()

            Logger.d(TAG, "所有声音已暂停（电台除外）")
        } catch (e: Exception) {
            Logger.e(TAG, "暂停所有声音时发生错误: ${e.message}")
        }
    }

    /**
     * 暂停所有声音（含电台）
     */
    fun pauseAllSounds() {
        musicServiceManager.setPausedState(true)
        try {
            saveRecentPlayingSounds()

            localSoundPlayer.pauseAllSounds()
            remoteSoundPlayer.pauseAllRemoteSounds()
            importedSoundPlayer.pauseAllImportedSounds()
            onStopRadioRequested?.invoke()

            playingQueue.clear()
            onListeningStopped()
            notifyServicePlayingStateChanged()

            Logger.d(TAG, "所有声音已暂停")
        } catch (e: Exception) {
            Logger.e(TAG, "暂停所有声音时发生错误: ${e.message}")
        }
    }

    /**
     * 淡出并停止所有声音（用于定时器到点平滑停止）
     * 本地声音/远程声音/本地音频文件在 durationMs 内渐弱到静音后停止；
     * 电台与冥想随最终 stopAllSounds 一并停止。
     * @param durationMs 淡出时长（默认 5 秒）
     */
    fun fadeOutAndStopAll(durationMs: Long = 5_000L) {
        // 播放器必须在主线程访问，整个淡出流程走 Main dispatcher
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try {
                localSoundPlayer.fadeOutAndStopAll(durationMs)
                remoteSoundPlayer.fadeOutAndPauseAll(durationMs)
                importedSoundPlayer.fadeOutAndPauseAll(durationMs)
                org.xmsleep.app.audio.LocalAudioPlayer.getInstance().fadeOutAndStopAll(durationMs)
                // 等待所有淡出协程完成（每个内部都延时 durationMs）
                delay(durationMs + 2_000L)
                stopAllSounds()
                Logger.d(TAG, "淡出流程完成，所有声音已停止")
            } catch (e: Exception) {
                Logger.e(TAG, "淡出所有声音时发生错误: ${e.message}", e)
                stopAllSounds()
            }
        }
    }

    /**
     * 立即停止所有声音播放
     */
    fun stopAllSounds() {
        musicServiceManager.setPausedState(false)
        try {
            Logger.d(TAG, "开始停止所有声音...")

            localSoundPlayer.stopAllSounds()
            remoteSoundPlayer.pauseAllRemoteSounds()
            importedSoundPlayer.stopAllImportedSounds()
            onStopRadioRequested?.invoke()
            // 停止冥想播放
            org.xmsleep.app.meditation.MeditationPlayerManager.getInstance().stop()

            playingQueue.clear()
            onListeningStopped()
            notifyServicePlayingStateChanged()

            Logger.d(TAG, "停止所有声音完成")
        } catch (e: Exception) {
            Logger.e(TAG, "停止所有声音时发生错误: ${e.message}", e)
        }
    }

    /**
     * 检查指定声音是否正在播放
     */
    fun isPlayingSound(sound: Sound): Boolean {
        return localSoundPlayer.isPlayingSound(sound)
    }

    /**
     * 设置音量
     */
    fun setVolume(sound: Sound, volume: Float) {
        localSoundPlayer.setVolume(sound, volume)
    }

    /**
     * 获取音量
     */
    fun getVolume(sound: Sound): Float {
        return localSoundPlayer.getVolume(sound)
    }

    /**
     * 释放指定声音的播放器资源
     */
    fun releasePlayer(sound: Sound) {
        localSoundPlayer.releasePlayer(sound)
    }

    /**
     * 释放所有播放器资源
     */
    fun releaseAllPlayers() {
        try {
            saveRecentPlayingSounds()

            localSoundPlayer.releaseAllPlayers()
            remoteSoundPlayer.releaseAllRemotePlayers()
            importedSoundPlayer.releaseAllImportedPlayers()

            unregisterAudioBecomingNoisyReceiver()
            // 原写法 `abandonAudioFocus(applicationContext ?: return)`：context 为 null 时会直接 return，
            // 导致后续的 musicServiceManager.release() 与 onListeningStopped() 被跳过，
            // 清理流程半途中断（播放器已释放，但服务与收听记录未收尾）。
            // 改为：缺少 context 时仅跳过这一步，其余清理照常执行。
            val ctx = applicationContext
            if (ctx != null) {
                audioFocusManager.abandonAudioFocus(ctx)
            } else {
                Logger.w(TAG, "applicationContext 为空，跳过放弃音频焦点，继续其余清理")
            }
            musicServiceManager.release()
            onListeningStopped()

            applicationContext = null
            Logger.d(TAG, "已释放所有播放器资源")
        } catch (e: Exception) {
            Logger.e(TAG, "释放所有播放器资源失败: ${e.message}")
        }
    }

    // =========================================================================
    // endregion
    // =========================================================================

    // =========================================================================
    // region 蓝牙耳机 & MusicService & 最近播放
    // =========================================================================

    /**
     * 保存当前正在播放的声音列表
     */
    fun saveRecentPlayingSounds() {
        musicServiceManager.saveRecentPlayingSounds(
            localSoundPlayer,
            remoteSoundPlayer,
            importedSoundPlayer
        )
    }

    /**
     * 播放最近播放的声音
     */
    fun playRecentSounds(context: Context) {
        musicServiceManager.playRecentSounds(context)
    }

    /**
     * 检查是否有最近播放的声音
     */
    fun hasRecentSounds(context: Context): Boolean {
        return musicServiceManager.hasRecentSounds(context)
    }

    /**
     * 获取正在播放的声音列表
     */
    fun getPlayingSounds(): List<Sound> {
        return localSoundPlayer.getPlayingSounds()
    }

    /**
     * 检查是否有任何声音正在播放
     */
    fun hasAnyPlayingSounds(): Boolean {
        return localSoundPlayer.hasAnyPlayingSounds() ||
            remoteSoundPlayer.hasAnyPlayingSounds() ||
            importedSoundPlayer.hasAnyPlayingSounds() ||
            _radioPlaying.value ||
            org.xmsleep.app.meditation.MeditationPlayerManager.getInstance().isPlaying.value ||
            org.xmsleep.app.audio.LocalAudioPlayer.getInstance().playingAudioIds.value.isNotEmpty()
    }

    /**
     * 启动音乐服务
     */
    fun startMusicService(context: Context) {
        musicServiceManager.startMusicService(context)
    }

    /**
     * 停止音乐服务
     */
    fun stopMusicService(context: Context) {
        musicServiceManager.stopMusicService(context)
    }

    /**
     * 获取当前活跃声音的描述列表（用于 MediaSession metadata）
     */
    fun getActiveSoundDescriptions(): List<String> {
        return musicServiceManager.getActiveSoundDescriptions(playingQueue)
    }

    /**
     * 通知服务播放状态已改变
     * （公开：MeditationPlayerManager 在冥想状态变化时也会调用，让通知栏/媒体卡片反映冥想播放）
     */
    fun notifyServicePlayingStateChanged() {
        val meditation = org.xmsleep.app.meditation.MeditationPlayerManager.getInstance()
        val meditationPlaying = meditation.isPlaying.value
        val localAudioPlayer = org.xmsleep.app.audio.LocalAudioPlayer.getInstance()
        val localAudioIds = localAudioPlayer.playingAudioIds.value
        val isPlaying = hasAnyPlayingSounds() || localAudioIds.isNotEmpty()
        val localCount = localSoundPlayer.getPlayingSounds().size
        val remoteCount = remoteSoundPlayer.getPlayingRemoteSoundIds().size
        val radioCount = if (_radioPlaying.value) 1 else 0
        val meditationCount = if (meditationPlaying) 1 else 0
        val localAudioCount = localAudioIds.size
        val importedCount = importedSoundPlayer.getPlayingImportedSoundIds().size
        val totalCount = localCount + remoteCount + radioCount + meditationCount + localAudioCount + importedCount
        val descriptions = getActiveSoundDescriptions()
        val allDescriptions = buildList {
            addAll(descriptions)
            if (_radioPlaying.value) {
                add("电台噪音")
            }
            if (meditationPlaying) {
                add(meditation.currentTitle.value ?: localizedString(R.string.meditation))
            }
            addAll(localAudioPlayer.getPlayingAudioTitles())
            addAll(importedSoundPlayer.getPlayingTitles())
        }

        musicServiceManager.notifyServicePlayingStateChanged(isPlaying, totalCount, allDescriptions)
    }

    /**
     * 获取跟随应用语言的字符串（AudioManager 非 UI 上下文，需手动本地化）
     */
    private fun localizedString(resId: Int): String {
        val ctx = applicationContext ?: return ""
        val lc = LanguageManager.createLocalizedContext(ctx, LanguageManager.getCurrentLanguage(ctx))
        return lc.getString(resId)
    }

    // =========================================================================
    // endregion
    // =========================================================================

    // =========================================================================
    // region 远程在线声音播放
    // =========================================================================

    /**
     * 播放网络音频
     */
    @UnstableApi
    fun playRemoteSound(
        context: Context,
        metadata: org.xmsleep.app.audio.model.SoundMetadata,
        uri: android.net.Uri
    ) {
        stopRadio()
        // 互斥：停止本地音频
        try {
            org.xmsleep.app.audio.LocalAudioPlayer.getInstance().stopAllAudios()
        } catch (e: Exception) {
            Logger.e(TAG, "停止本地音频失败", e)
        }
        // 互斥：停止冥想播放
        org.xmsleep.app.meditation.MeditationPlayerManager.getInstance().stop()
        musicServiceManager.setPausedState(false)
        initializeIfNeeded(context)

        if (!audioFocusManager.hasAudioFocus() && !audioFocusManager.requestAudioFocus(context)) {
            Logger.w(TAG, "无法获取音频焦点，取消播放")
            return
        }

        // 埋点：播放网络声音 + 收听开始
        onListeningStarted()
        AnalyticsLogger.logSoundPlay("remote:${metadata.id}")

        remoteSoundPlayer.playRemoteSound(context, metadata, uri, MAX_CONCURRENT_SOUNDS)
    }

    /**
     * 暂停网络音频
     */
    fun pauseRemoteSound(soundId: String) {
        remoteSoundPlayer.pauseRemoteSound(soundId)
        saveRecentPlayingSounds()
    }

    /**
     * 检查网络音频是否正在播放
     */
    fun isPlayingRemoteSound(soundId: String): Boolean {
        return remoteSoundPlayer.isPlayingRemoteSound(soundId)
    }

    /**
     * 设置网络音频音量
     */
    fun setRemoteVolume(soundId: String, volume: Float) {
        remoteSoundPlayer.setRemoteVolume(soundId, volume)
    }

    /**
     * 获取网络音频音量
     */
    fun getRemoteVolume(soundId: String): Float {
        return remoteSoundPlayer.getRemoteVolume(soundId)
    }

    /**
     * 释放网络音频播放器
     */
    fun releaseRemotePlayer(soundId: String) {
        remoteSoundPlayer.releaseRemotePlayer(soundId)
    }

    /**
     * 释放所有网络音频播放器
     */
    fun releaseAllRemotePlayers() {
        remoteSoundPlayer.releaseAllRemotePlayers()
    }

    /**
     * 获取正在播放的远程声音ID列表
     */
    fun getPlayingRemoteSoundIds(): List<String> {
        return remoteSoundPlayer.getPlayingRemoteSoundIds()
    }

    /**
     * 获取远程音频的元数据和URI（用于恢复播放）
     */
    fun getRemoteMetadata(soundId: String): Pair<org.xmsleep.app.audio.model.SoundMetadata, android.net.Uri>? {
        return remoteSoundPlayer.getRemoteMetadata(soundId)
    }

    // =========================================================================
    // endregion
    // =========================================================================

    // =========================================================================
    // region 导入音频（繁星「本地」分类）
    // =========================================================================

    /** 导入音频播放状态（用于 UI 观察） */
    val importedPlayingStates: StateFlow<Map<String, Boolean>>
        get() = importedSoundPlayer.playingStates

    /**
     * 播放导入音频（可与官方本地/远程声音叠加混音）
     */
    @UnstableApi
    fun playImportedSound(context: Context, audio: org.xmsleep.app.audio.model.ImportedAudio) {
        stopRadio()
        // 互斥：停止设备本地音频与冥想（与官方声音播放保持一致）
        try {
            org.xmsleep.app.audio.LocalAudioPlayer.getInstance().stopAllAudios()
        } catch (e: Exception) {
            Logger.e(TAG, "停止本地音频失败", e)
        }
        org.xmsleep.app.meditation.MeditationPlayerManager.getInstance().stop()
        musicServiceManager.setPausedState(false)
        initializeIfNeeded(context)

        if (!audioFocusManager.hasAudioFocus() && !audioFocusManager.requestAudioFocus(context)) {
            Logger.w(TAG, "无法获取音频焦点，取消播放")
            return
        }

        val file = ImportedAudioManager.getFile(context, audio)
        if (!file.exists()) {
            Logger.w(TAG, "导入音频文件不存在: ${audio.id}")
            return
        }

        onListeningStarted()
        AnalyticsLogger.logSoundPlay("imported:${audio.id}")

        importedSoundPlayer.playImportedSound(context, audio, file, MAX_CONCURRENT_SOUNDS)
    }

    fun pauseImportedSound(audioId: String) {
        importedSoundPlayer.pauseImportedSound(audioId)
        saveRecentPlayingSounds()
    }

    fun isPlayingImportedSound(audioId: String): Boolean =
        importedSoundPlayer.isPlayingImportedSound(audioId)

    fun setImportedVolume(audioId: String, volume: Float) {
        importedSoundPlayer.setImportedVolume(audioId, volume)
    }

    fun getImportedVolume(audioId: String): Float = importedSoundPlayer.getImportedVolume(audioId)

    fun getPlayingImportedSoundIds(): List<String> = importedSoundPlayer.getPlayingImportedSoundIds()

    fun releaseImportedPlayer(audioId: String) {
        importedSoundPlayer.releaseImportedPlayer(audioId)
    }

    /** 用户改名后同步通知栏标题 */
    fun updateImportedTitle(audioId: String, title: String) {
        importedSoundPlayer.updateTitle(audioId, title)
    }

    /** 试听期间临时压低主混音（不写入偏好设置，与音频焦点 duck 相互独立） */
    fun duckForPreview() {
        localSoundPlayer.setPreviewVolumeScale(DUCK_SCALE)
        remoteSoundPlayer.setPreviewVolumeScale(DUCK_SCALE)
        importedSoundPlayer.setPreviewVolumeScale(DUCK_SCALE)
    }

    /** 试听结束恢复主混音音量（不影响仍在生效的音频焦点 duck） */
    fun restoreAfterPreview() {
        localSoundPlayer.restorePreviewVolume()
        remoteSoundPlayer.restorePreviewVolume()
        importedSoundPlayer.restorePreviewVolume()
    }

    /** 音频焦点丢失时 duck（不写入偏好设置，与试听 duck 相互独立） */
    private fun duckAllPlayers(scale: Float) {
        localSoundPlayer.setFocusVolumeScale(scale)
        remoteSoundPlayer.setFocusVolumeScale(scale)
        importedSoundPlayer.setFocusVolumeScale(scale)
    }

    /** 音频焦点恢复时只恢复焦点 duck，不影响试听 duck */
    private fun restoreAllPlayerVolumes() {
        localSoundPlayer.restoreFocusVolume()
        remoteSoundPlayer.restoreFocusVolume()
        importedSoundPlayer.restoreFocusVolume()
    }

    // =========================================================================
    // endregion
    // =========================================================================

    private fun initializeIfNeeded(context: Context) {
        if (applicationContext == null) {
            applicationContext = context.applicationContext
            localSoundPlayer.setApplicationContext(context)
            remoteSoundPlayer.setApplicationContext(context)
            importedSoundPlayer.setApplicationContext(context)
            musicServiceManager.setApplicationContext(context)

            registerAudioBecomingNoisyReceiver(context)

            musicServiceManager.initializeBluetoothHeadsetListener(context) {
                pauseAllSounds()
            }
            musicServiceManager.registerPhoneStateListener(context)
        }
    }
}
