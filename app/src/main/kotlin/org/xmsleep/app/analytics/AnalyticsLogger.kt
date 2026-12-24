package org.xmsleep.app.analytics

/**
 * 匿名使用统计埋点接口。
 *
 * 本项目不包含 google-services.json，未启用 Firebase，因此当前为空实现：
 * 保留接口便于将来接入统计服务，调用方无需改动，R8 会将空方法内联消除。
 */
object AnalyticsLogger {

    fun initialize(context: android.content.Context) = Unit

    fun isEnabled(): Boolean = false

    /** 播放声音（内置/网络声音） */
    fun logSoundPlay(soundName: String) = Unit

    /** 番茄钟完成（phase: focus=专注结束，break=休息结束） */
    fun logTomatoComplete(phase: String, focusMinutes: Int) = Unit

    /** 设置倒计时 */
    fun logCountdownSet(minutes: Int) = Unit

    /** 开始收听（含息屏/后台播放） */
    fun logListeningStart() = Unit

    /** 结束收听，上报真实收听时长（秒） */
    fun logListeningEnd(durationSeconds: Long) = Unit
}
