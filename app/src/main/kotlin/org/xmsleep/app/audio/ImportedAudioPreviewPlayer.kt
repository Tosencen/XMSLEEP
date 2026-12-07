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
import kotlinx.coroutines.launch
import org.xmsleep.app.utils.Logger
import java.io.File

/**
 * 导入音频试听播放器。
 *
 * 仅用于导入确认/编辑弹窗内的试听：独立的一次性播放器，
 * 不计入"正在播放"、不写通知栏、不影响睡眠定时器。
 * 试听期间是否压低主混音由调用方通过 AudioManager 处理。
 */
object ImportedAudioPreviewPlayer {

    private const val TAG = "ImportedAudioPreview"
    private const val PREVIEW_DURATION_MS = 10_000L
    private const val PREVIEW_VOLUME = 0.8f

    // ExoPlayer 要求所有访问都在同一线程（默认主线程）。
    // 之前放在 Default 调度器上会抛 "Player is accessed on the wrong thread"，
    // 导致试听完全无效——所以这里必须用 Main。
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var player: ExoPlayer? = null
    private var autoStopJob: Job? = null

    /**
     * 开始试听，最多播放 [PREVIEW_DURATION_MS] 毫秒或播到用户手动停止。
     * @param onFinished 试听结束（播完、超时、出错）时回调，主线程
     */
    @UnstableApi
    fun start(context: Context, file: File, onFinished: () -> Unit) {
        // 先同步释放上一个播放器（必须在启动新协程之前完成）：
        // 否则 stop() 内部的 release 协程可能与新建 player 的协程交错，
        // 把刚创建的播放器一起 release 掉，导致「点了试听没声音」
        releaseCurrentPlayer()
        if (!file.exists()) {
            Logger.e(TAG, "试听文件不存在: ${file.absolutePath}")
            scope.launch { onFinished() }
            return
        }
        val appContext = context.applicationContext
        scope.launch {
            try {
                val created = ExoPlayer.Builder(appContext).build().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                            .build(),
                        false
                    )
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) {
                            Logger.e(TAG, "试听播放错误: ${error.message}")
                            stop()
                            scope.launch { onFinished() }
                        }
                    })
                }
                player = created
                created.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                created.volume = PREVIEW_VOLUME
                created.prepare()
                created.playWhenReady = true
                autoStopJob = launch {
                    delay(PREVIEW_DURATION_MS)
                    stop()
                    scope.launch { onFinished() }
                }
            } catch (e: Exception) {
                Logger.e(TAG, "试听失败", e)
                stop()
                scope.launch { onFinished() }
            }
        }
    }

    fun stop() {
        autoStopJob?.cancel()
        autoStopJob = null
        releaseCurrentPlayer()
    }

    /** 同步释放当前播放器：先摘掉引用再释放，避免与 start() 的新建流程交错 */
    private fun releaseCurrentPlayer() {
        val current = player
        player = null
        if (current != null) {
            runCatching {
                current.playWhenReady = false
                current.stop()
                current.release()
            }
        }
    }

    fun isPlaying(): Boolean = player?.isPlaying == true
}
