package org.xmsleep.app

/**
 * 应用常量配置
 * 
 * 统一管理所有硬编码的常量值，便于维护和修改。
 * 避免在代码中直接使用字符串字面量，提高代码可读性和可维护性。
 * 
 * ## 使用示例
 * ```kotlin
 * // 使用 GitHub URL
 * val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Constants.GITHUB_URL))
 * 
 * // 使用 API 基础 URL
 * val url = "${Constants.GITHUB_API_BASE_URL}/repos/..."
 * 
 * // 使用 SharedPreferences Key
 * prefs.getString(Constants.PrefsKeys.DARK_MODE, "")
 * ```
 * 
 * @since 2.0.5
 * @author XMSLEEP Team
 */
object Constants {
    
    // ==================== 应用信息 ====================
    const val APP_NAME = "XMSLEEP"
    const val APP_PACKAGE = "org.xmsleep.app"
    
    // ==================== 外部链接 ====================
    const val GITHUB_URL = "https://github.com/Tosencen/XMSLEEP"
    const val TELEGRAM_URL = "https://t.me/xmsleep"
    
    // ==================== API 配置 ====================
    const val GITHUB_API_BASE_URL = "https://api.github.com"

    // GitHub Release 下载代理（按国内可达性排序，更新时依次尝试）
    // 注意：jsDelivr 不托管 GitHub Release 附件（404），故改用 Release 代理。
    // 代理地址需带末尾斜杠，拼接规则为 "$proxy$githubReleaseUrl"
    val GITHUB_PROXIES = listOf(
        "https://gh-proxy.com/",          // 国内可直连的 GitHub Release 加速代理（首选）
        "https://ghfast.top/",            // 备用加速代理（gh-proxy.com 不可达时兜底）
        "https://ghproxy.net/"            // 第三备份（速度偏慢，仅前两者都不可用时兜底）
    )
    
    // ==================== 仓库信息 ====================
    const val GITHUB_OWNER = "Tosencen"
    const val GITHUB_REPO = "XMSLEEP"
    
    // ==================== 缓存配置 ====================
    const val CACHE_MAX_SIZE_MB = 200L
    const val CACHE_DIR_NAME = "audio_cache"
    
    // ==================== 更新检查 ====================
    const val UPDATE_CHECK_INTERVAL_HOURS = 24
    
    // ==================== 默认配置 ====================
    const val DEFAULT_SOUND_COLUMNS = 2
    const val DEFAULT_VOLUME = 1.0f
    
    // ==================== 动画与交互 ====================
    /** 页面切换动画时长 (ms) */
    const val ANIM_PAGE_SWITCH_DURATION_MS = 300
    /** 滑动切换阈值比例 (占屏幕宽度的百分比) */
    const val SWIPE_THRESHOLD_RATIO = 0.35f
    /** 收缩动画延迟 (ms) */
    const val COLLAPSE_DELAY_MS = 100L
    /** UI 操作短延迟 (ms) */
    const val SHORT_DELAY_MS = 500L
    
    // ==================== SharedPreferences Keys ====================
    object PrefsKeys {
        const val PREFS_NAME = "app_prefs"
        
        const val DARK_MODE = "dark_mode"
        const val SELECTED_COLOR = "selected_color"
        const val USE_DYNAMIC_COLOR = "use_dynamic_color"
        const val USE_BLACK_BACKGROUND = "use_black_background"
        const val USE_MONOCHROME = "use_monochrome"
        const val HIDE_ANIMATION = "hide_animation"
        const val SOUND_CARDS_COLUMNS = "sound_cards_columns_count"
        const val LANGUAGE = "language"
        const val LAST_UPDATE_CHECK = "last_update_check"
        
        const val STAR_SKY_COLUMNS_COUNT = "star_sky_columns_count"
        const val QUICK_PLAY_EXPANDED = "quick_play_expanded"
        const val NOW_PLAYING_EXPANDED = "now_playing_expanded"
        const val REMOTE_FAVORITES = "remote_favorites"
        const val REMOTE_PINNED = "remote_pinned"
        const val MIGRATION_DONE = "migration_done"
        const val FLOATING_BUTTON_X = "floating_button_x"
        const val FLOATING_BUTTON_Y = "floating_button_y"
        const val FLOATING_BUTTON_IS_LEFT = "floating_button_is_left"
        const val FLOATING_BUTTON_EXPANDED = "floating_button_expanded"
        
        const val PRESET1_LOCAL_PINNED = "preset1_local_pinned"
        const val PRESET2_LOCAL_PINNED = "preset2_local_pinned"
        const val PRESET3_LOCAL_PINNED = "preset3_local_pinned"
        const val PRESET1_REMOTE_PINNED = "preset1_remote_pinned"
        const val PRESET2_REMOTE_PINNED = "preset2_remote_pinned"
        const val PRESET3_REMOTE_PINNED = "preset3_remote_pinned"
        const val ACTIVE_PRESET = "active_preset"
        const val PRESET_LIST = "preset_list"
        const val PRESET_NAME_PREFIX = "preset_name_"
        const val PRESET_LOCAL_PREFIX = "preset_local_"
        const val PRESET_REMOTE_PREFIX = "preset_remote_"
        const val MAX_PRESET_COUNT = 10
        
        const val LOCAL_AUDIO_FAVORITES = "local_audio_favorites"
        const val LOCAL_AUDIO_FILTER_FOLDER = "local_audio_filter_folder"
        const val LOCAL_AUDIO_FILTER_DURATION = "local_audio_filter_duration"
        const val LOCAL_AUDIO_SORT = "local_audio_sort"
        const val LOCAL_AUDIO_ENABLED_FOLDERS = "local_audio_enabled_folders"
        const val LOCAL_AUDIO_HIDDEN_FOLDERS = "local_audio_hidden_folders"
        const val RECENT_LOCAL_SOUNDS = "recent_local_sounds"
        const val RECENT_REMOTE_SOUNDS = "recent_remote_sounds"
        const val RECENT_LOCAL_AUDIO_FILES = "recent_local_audio_files"
        const val LOCAL_AUDIO_PLAY_MODE = "local_audio_play_mode"
        const val LOCAL_AUDIO_POSITION = "local_audio_position"
        const val VOLUME_PREFIX = "volume_"

        const val IMPORTED_AUDIO_LIST = "imported_audio_list"
        const val IMPORTED_PINNED = "imported_pinned"
        const val IMPORTED_GUIDE_DISMISSED = "imported_audio_guide_dismissed"
        const val RECENT_IMPORTED_SOUNDS = "recent_imported_sounds"
        
        const val BACKGROUND_SELECTION = "background_animation_selection"
        const val CUSTOM_BACKGROUND_URI = "custom_background_uri"
        const val CUSTOM_BACKGROUND_THUMBNAIL = "custom_background_thumbnail"
        const val CUSTOM_BACKGROUND_COLOR = "custom_background_color"
        const val BACKGROUND_OPACITY = "background_opacity"
        const val BACKGROUND_BLUR_RADIUS = "background_blur_radius"
        const val AUTO_COUNTDOWN_MINUTES = "auto_countdown_minutes"
        const val LAST_TIMER_MINUTES = "last_timer_minutes"
        const val KEEP_SCREEN_ON = "keep_screen_on"

        // 番茄时钟设置
        const val TOMATO_RINGTONE = "tomato_ringtone"
        const val TOMATO_PULSE_ANIMATION = "tomato_pulse_animation"
        const val TOMATO_VIBRATE = "tomato_vibrate"
        
        // 最近播放弹窗开关
        const val SHOW_RECENT_PLAY_DIALOG = "show_recent_play_dialog"
        // 应用启动自动播放
        const val AUTO_PLAY_ON_START = "auto_play_on_start"
        // 一言一句小组件相关
        const val QUOTE_WIDGET_ADDED = "quote_widget_added"

        // 电台相关
        const val RADIO_STATION_ID = "radio_station_id"
        const val RADIO_VOLUME = "radio_volume"
        const val RADIO_LOTTIE_FILE = "radio_lottie_file"
        const val BILIBILI_PINNED_ROOMS = "bilibili_pinned_rooms"
        const val BILIBILI_PINNED_ROOMS_INFO = "bilibili_pinned_rooms_info"
        const val SHOW_RADIO_TAB = "show_radio_tab"
        const val SHOW_BREATHING_TAB = "show_breathing_tab"
        const val FLIP_CLOCK_SENSOR_ROTATION = "flip_clock_sensor_rotation"
        const val SIMPLE_MODE = "simple_mode"

        // 匿名设备唯一标识（用于共建/赞助时的去重与署名，不含真实身份）
        const val ANONYMOUS_DEVICE_ID = "anonymous_device_id"
        
        const val LANGUAGE_PREFS_NAME = "language_prefs"
        const val KEY_LANGUAGE = "language"
    }
    
    // ==================== Intent Actions ====================
    object Actions {
        const val VIEW_URL = "android.content.Intent.ACTION_VIEW"
    }
}
