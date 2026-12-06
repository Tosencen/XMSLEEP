package org.xmsleep.app.ui.settings

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.xmsleep.app.R
import androidx.compose.ui.res.stringResource
import org.xmsleep.app.audio.AudioManager
import org.xmsleep.app.i18n.LanguageManager
import org.xmsleep.app.Constants
import org.xmsleep.app.ui.components.AboutDialog
import org.xmsleep.app.ui.components.BackgroundSettingsSheet
import org.xmsleep.app.ui.components.LanguageSelectionDialog
import org.xmsleep.app.ui.BackgroundSelection
import org.xmsleep.app.preferences.PreferencesManager
import org.xmsleep.app.update.UpdateDialog
import org.xmsleep.app.ui.starsky.WeatherEditDialog
import org.xmsleep.app.utils.Logger
import org.xmsleep.app.weather.WeatherSourceConfig
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.xmsleep.app.ui.components.FrostedPopup
import org.xmsleep.app.ui.components.FrostedGlassSheet

/** 网页版在线播放器地址（GitHub Pages） */
private const val WEB_VERSION_URL = "https://tosencen.github.io/XMSLEEP/player.html"

/**
 * 设置页面 - 应用配置和管理
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    hideAnimation: Boolean = true,
    onHideAnimationChange: (Boolean) -> Unit = {},
    backgroundSelection: BackgroundSelection = BackgroundSelection.None,
    onBackgroundSelectionChange: (BackgroundSelection) -> Unit = {},
    paletteColors: List<androidx.compose.ui.graphics.Color> = emptyList(),
    currentColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    onColorChange: (androidx.compose.ui.graphics.Color) -> Unit = {},
    backgroundOpacity: Float = 0.2f,
    backgroundBlurRadius: Float = 0f,
    onBackgroundOpacityChange: (Float) -> Unit = {},
    onBackgroundBlurRadiusChange: (Float) -> Unit = {},
    updateViewModel: org.xmsleep.app.update.UpdateViewModel,
    currentLanguage: LanguageManager.Language,
    selectedLanguageCode: String,
    onLanguageCodeChange: (String) -> Unit,
    onNavigateToTheme: () -> Unit,
    onNavigateToQuoteHistory: () -> Unit = {},
    onNavigateToFlipClock: () -> Unit = {},
    onNavigateToDiary: () -> Unit = {},
    pinnedSounds: MutableState<MutableSet<AudioManager.Sound>>,
    locationPermissionLauncher: androidx.activity.compose.ManagedActivityResultLauncher<String, Boolean>,
    onScrollDetected: () -> Unit = {},
    onShowDeveloperLetter: () -> Unit = {},
    onEnterSimpleMode: () -> Unit = {},
    customBackgroundUri: String? = null,
    onPickCustomBackground: () -> Unit = {},
    customBackgroundThumbnail: String? = null,
    pendingCustomBgUri: String? = null,
    pendingCustomBgThumbnail: String? = null,
    pendingCustomBgColor: androidx.compose.ui.graphics.Color? = null,
    onCommitCustomBg: () -> Unit = {},
    onCancelCustomBg: () -> Unit = {},
    onCustomColorChange: (androidx.compose.ui.graphics.Color) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioManager = remember { org.xmsleep.app.audio.AudioManager.getInstance() }
    val timerManager = remember { org.xmsleep.app.timer.TimerManager.getInstance() }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showBackgroundDialog by remember { mutableStateOf(false) }
    var showBackgroundHintDialog by remember { mutableStateOf(false) }
    var showFeatureDialog by remember { mutableStateOf(false) }
    var showCommunityDialog by remember { mutableStateOf(false) }
    var showDonateDialog by remember { mutableStateOf(false) }
    var showAutoCountdownDialog by remember { mutableStateOf(false) }
    var autoCountdownMinutes by remember { 
        mutableIntStateOf(org.xmsleep.app.preferences.PreferencesManager.getAutoCountdownMinutes(context))
    }
    
    // 天气智能推荐状态
    var weatherEnabled by remember { mutableStateOf(org.xmsleep.app.weather.WeatherSoundMapper.isEnabled(context)) }
    var showWeatherSourceDialog by remember { mutableStateOf(false) }
    var weatherSourceSummary by remember { mutableStateOf(weatherSourceSummaryLabel(context)) }
    var hasLocationPermission by remember { 
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var showWeatherEditDialog by remember { mutableStateOf(false) }
    var currentWeatherCodeForDialog by remember { mutableIntStateOf(0) }
    
    // 天气开关处理
    val onWeatherToggle: (Boolean) -> Unit = { enabled ->
        weatherEnabled = enabled
        org.xmsleep.app.weather.WeatherSoundMapper.setEnabled(context, enabled)
        if (enabled && !hasLocationPermission) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }
    
    // 生命周期回前台时重查权限：授权对话框关闭（Activity resume）后即时刷新天气开关
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.lifecycle.compose.LifecycleResumeEffect(lifecycleOwner, Unit) {
        hasLocationPermission = androidx.core.content.ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }

    val updateState by updateViewModel.updateState.collectAsStateWithLifecycle()
    // 获取当前版本号
    val currentVersion = remember {
        try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            packageInfo?.versionName ?: "1.0.0"
        } catch (e: Exception) {
            "1.0.0"
        }
    }

    // 倒计时状态
    val isTimerActive by timerManager.isTimerActive.collectAsStateWithLifecycle()
    val timeLeftMillis by timerManager.timeLeftMillis.collectAsStateWithLifecycle()
    
    // 监听音频播放状态，自动取消倒计时
    LaunchedEffect(Unit) {
        while (true) {
            val hasAnyPlayingSounds = audioManager.hasAnyPlayingSounds()
            
            // 如果没有声音在播放且倒计时是激活状态，自动取消倒计时
            if (!hasAnyPlayingSounds && isTimerActive) {
                timerManager.cancelTimer()
            }
            
            delay(1000) // 每秒检查一次
        }
    }
    
    Box(
        modifier = modifier.fillMaxSize()
    ) {
        // 主内容层
        Column(
            modifier = Modifier
                .fillMaxSize()
        ) {
            // 固定标题
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        context.getString(R.string.settings),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        onClick = onEnterSimpleMode,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        contentColor = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            context.getString(R.string.simple_mode_button),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                if (weatherEnabled) {
                    Surface(
                        onClick = {
                            val lastWeather = org.xmsleep.app.weather.WeatherSoundMapper.getLastWeather(context)
                            currentWeatherCodeForDialog = lastWeather?.weatherCode ?: 0
                            showWeatherEditDialog = true
                        },
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Cloud,
                                contentDescription = stringResource(R.string.cd_weather_settings),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
        
        // 可滚动内容区域（LazyColumn：只组合可见条目，显著降低设置页首帧开销）
        val lazyState = rememberLazyListState()

        // 监听滚动状态，触发浮动按钮收缩
        var previousScrollKey by remember {
            mutableStateOf(lazyState.firstVisibleItemIndex to lazyState.firstVisibleItemScrollOffset)
        }
        LaunchedEffect(lazyState) {
            snapshotFlow { lazyState.firstVisibleItemIndex to lazyState.firstVisibleItemScrollOffset }
                .collect { key ->
                    if (key != previousScrollKey) {
                        onScrollDetected()
                        previousScrollKey = key
                    }
                }
        }

        LazyColumn(
            state = lazyState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp), // 减少水平padding，与SettingsCategory一致
            contentPadding = PaddingValues(bottom = 140.dp), // 底部 padding 避开底部导航栏
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        // 外观设置
        item(key = "appearance") {
        SettingsCategory(
            title = context.getString(R.string.appearance),
            items = listOf(
                SettingsCategoryItem(
                    icon = Icons.Default.Palette,
                    title = { Text(context.getString(R.string.theme_and_colors)) },
                    description = {
                        Text(
                            context.getString(R.string.appearance_mode_theme_color),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = onNavigateToTheme
                ),
                SettingsCategoryItem(
                    icon = Icons.Default.Wallpaper,
                    title = { Text(context.getString(R.string.background_settings)) },
                    description = {
                        Text(
                            context.getString(R.string.select_background),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        IconButton(onClick = { showBackgroundHintDialog = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                contentDescription = context.getString(R.string.background_hint_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    onClick = { showBackgroundDialog = true }
                ),
                SettingsCategoryItem(
                    icon = Icons.Default.AutoAwesome,
                    title = { Text(context.getString(R.string.feature_settings)) },
                    description = {
                        Text(
                            context.getString(R.string.feature_settings_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { showFeatureDialog = true }
                )
            )
        )
        }

        item(key = "gap1") { Spacer(Modifier.height(8.dp)) }

        item(key = "system") {
        // 系统设置
        SettingsCategory(
            title = context.getString(R.string.system),
            items = listOf(
                SettingsCategoryItem(
                    icon = Icons.Default.AccessTime,
                    title = { Text(context.getString(R.string.flip_clock)) },
                    description = {
                        Text(
                            context.getString(R.string.flip_clock_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { onNavigateToFlipClock() }
                ),
                SettingsCategoryItem(
                    icon = Icons.Outlined.Cloud,
                    title = { Text(context.getString(R.string.weather_smart_recommend)) },
                    description = {
                        Text(
                            context.getString(R.string.weather_smart_recommend_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = weatherEnabled,
                            onCheckedChange = onWeatherToggle
                        )
                    },
                    onClick = { onWeatherToggle(!weatherEnabled) }
                ),
                SettingsCategoryItem(
                    icon = Icons.Outlined.LightMode,
                    title = { Text(context.getString(R.string.weather_source_title)) },
                    description = {
                        Text(
                            weatherSourceSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { showWeatherSourceDialog = true }
                ),
                SettingsCategoryItem(
                    icon = Icons.Default.Timer,
                    title = { Text(context.getString(R.string.auto_countdown)) },
                    description = {
                        Text(
                            context.getString(R.string.auto_countdown_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        Text(
                            when (autoCountdownMinutes) {
                                0 -> context.getString(R.string.no_countdown)
                                30 -> context.getString(R.string.countdown_30_minutes)
                                45 -> context.getString(R.string.countdown_45_minutes)
                                60 -> context.getString(R.string.countdown_60_minutes)
                                120 -> context.getString(R.string.countdown_2_hours)
                                else -> context.resources.getQuantityString(R.plurals.minutes_only, autoCountdownMinutes, autoCountdownMinutes)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = { showAutoCountdownDialog = true }
                ),
                SettingsCategoryItem(
                    icon = Icons.Default.Translate,
                    title = { Text(context.getString(R.string.language)) },
                    description = {
                        Text(
                            context.getString(R.string.language_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        Text(
                            if (selectedLanguageCode == LanguageManager.SYSTEM_CODE) {
                                context.getString(R.string.language_follow_system)
                            } else {
                                currentLanguage.displayName
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = { showLanguageDialog = true }
                )
            )
        )
        }

        item(key = "gap2") { Spacer(Modifier.height(8.dp)) }

        item(key = "other") {
        // 其他
        SettingsCategory(
            title = context.getString(R.string.other),
            items = listOf(
                SettingsCategoryItem(
                    icon = Icons.Default.Public,
                    title = { Text(context.getString(R.string.web_version)) },
                    description = {
                        Text(
                            context.getString(R.string.web_version_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("XMSLEEP Web", WEB_VERSION_URL))
                                Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    onClick = {
                        // LocalContext 是语言化包装的 application context，跨 Activity 启动需 NEW_TASK
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(WEB_VERSION_URL))
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try {
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            Toast.makeText(context, context.getString(R.string.open_failed), Toast.LENGTH_SHORT).show()
                        }
                    }
                ),
                SettingsCategoryItem(
                    icon = Icons.Default.FormatQuote,
                    title = { Text(context.getString(R.string.daily_quote)) },
                    description = {
                        Text(
                            context.getString(R.string.daily_quote_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = onNavigateToQuoteHistory
                ),
                SettingsCategoryItem(
                    icon = Icons.Default.GraphicEq,
                    title = { Text(context.getString(R.string.diary)) },
                    description = {
                        Text(
                            context.getString(R.string.diary_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { onNavigateToDiary() }
                ),
                SettingsCategoryItem(
                    icon = painterResource(R.drawable.ic_telegram),
                    title = { Text(context.getString(R.string.join_group)) },
                    description = {
                        Text(
                            context.getString(R.string.join_group_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { showCommunityDialog = true }
                ),
                SettingsCategoryItem(
                    icon = Icons.Default.Coffee,
                    title = { Text(context.getString(R.string.buy_me_a_coffee)) },
                    description = {
                        Text(
                            context.getString(R.string.buy_me_a_coffee_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { showDonateDialog = true }
                )
            )
        )
        }

        item(key = "version") {
        // 底部版本信息和关于
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "v$currentVersion",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { showUpdateDialog = true }
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = context.getString(R.string.about_xmsleep),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { showAboutDialog = true }
            )
        }
        }
        }
    }

        // 软件更新对话框
        if (showUpdateDialog) {
            UpdateDialog(
                onDismiss = { showUpdateDialog = false },
                updateViewModel = updateViewModel,
                currentLanguage = currentLanguage
            )
        }

        // 特色功能弹窗
        FrostedPopup(visible = showFeatureDialog) {
            var showRecentPlayDialog by remember {
                mutableStateOf(PreferencesManager.getShowRecentPlayDialog(context))
            }
            var autoPlayEnabled by remember {
                mutableStateOf(PreferencesManager.getAutoPlayOnStart(context))
            }

            val hasPresetContent = remember {
                (1..3).any { i ->
                    PreferencesManager.getPresetLocalPinned(context, i).isNotEmpty() ||
                    PreferencesManager.getPresetRemotePinned(context, i).isNotEmpty()
                }
            }

            var showAutoPlayTip by remember { mutableStateOf(false) }

            FrostedGlassSheet(
                visible = true,
                onDismissRequest = { showFeatureDialog = false }
            ) {
                Text(
                    text = context.getString(R.string.feature_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                        // 启动时显示最近播放
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = context.getString(R.string.show_recent_play_dialog),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = context.getString(R.string.show_recent_play_dialog_description),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = showRecentPlayDialog,
                                onCheckedChange = { enabled ->
                                    showRecentPlayDialog = enabled
                                    PreferencesManager.saveShowRecentPlayDialog(context, enabled)
                                    if (enabled && autoPlayEnabled) {
                                        autoPlayEnabled = false
                                        PreferencesManager.setAutoPlayOnStart(context, false)
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        // HorizontalDivider()  // 注释掉横线
                        Spacer(modifier = Modifier.height(16.dp))

                        // 开启应用自动播放
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = context.getString(R.string.auto_play_on_start),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = context.getString(R.string.auto_play_on_start_description),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!hasPresetContent) {
                                    IconButton(onClick = { showAutoPlayTip = true }) {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = context.getString(R.string.tip),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                                Switch(
                                    checked = autoPlayEnabled,
                                    enabled = hasPresetContent,
                                    onCheckedChange = { enabled ->
                                        autoPlayEnabled = enabled
                                        PreferencesManager.setAutoPlayOnStart(context, enabled)
                                        if (enabled && showRecentPlayDialog) {
                                            showRecentPlayDialog = false
                                            PreferencesManager.saveShowRecentPlayDialog(context, false)
                                        }
                                    }
                                )
                            }
                        }

                        if (showAutoPlayTip) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = context.getString(R.string.auto_play_need_preset_tip),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        // HorizontalDivider()  // 注释掉横线
                        Spacer(modifier = Modifier.height(16.dp))

                        var showRadioTab by remember {
                            mutableStateOf(PreferencesManager.getShowRadioTab(context))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = context.getString(R.string.show_radio_tab),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = context.getString(R.string.show_radio_tab_description),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = showRadioTab,
                                onCheckedChange = { enabled ->
                                    showRadioTab = enabled
                                    PreferencesManager.setShowRadioTab(context, enabled)
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        var showBreathingTab by remember {
                            mutableStateOf(PreferencesManager.getShowBreathingTab(context))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = context.getString(R.string.show_breathing_tab),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = context.getString(R.string.show_breathing_tab_description),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = showBreathingTab,
                                onCheckedChange = { enabled ->
                                    showBreathingTab = enabled
                                    PreferencesManager.setShowBreathingTab(context, enabled)
                                }
                            )
                        }
                    }
                TextButton(
                    onClick = { showFeatureDialog = false },
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(top = 12.dp)
                ) {
                    Text(context.getString(R.string.ok))
                }
            }
        }

        // 社区对话框
        FrostedPopup(visible = showCommunityDialog) {
            FrostedGlassSheet(
                visible = true,
                onDismissRequest = { showCommunityDialog = false }
            ) {
                Text(
                    text = context.getString(R.string.community_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Column(
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                        // QQ 按钮
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showCommunityDialog = false
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("mqqapi://card/show_pslcard?src_type=internal&version=1&card_type=group&uin=805606877"))
                                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, context.getString(R.string.unable_to_open_link), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_qq),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = context.getString(R.string.join_qq),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Text(
                                        text = context.getString(R.string.join_qq_description),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        
                        // Telegram 按钮
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showCommunityDialog = false
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Constants.TELEGRAM_URL))
                                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, context.getString(R.string.unable_to_open_link_check_telegram), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_telegram),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = context.getString(R.string.join_telegram),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Text(
                                        text = context.getString(R.string.join_telegram_description),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        
                        // GitHub 按钮
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showCommunityDialog = false
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Constants.GITHUB_URL))
                                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, context.getString(R.string.unable_to_open_link), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_github),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = context.getString(R.string.open_github),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Text(
                                        text = context.getString(R.string.open_github_description),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                TextButton(
                    onClick = { showCommunityDialog = false },
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(top = 12.dp)
                ) {
                    Text(context.getString(R.string.cancel))
                }
            }
        }

        // 给晓满加油弹窗
        if (showDonateDialog) {
            DonateDialog(onDismiss = { showDonateDialog = false })
        }

        // 关于对话框（提升到顶层渲染：全页模糊 + tab 在遮罩下）
        FrostedPopup(visible = showAboutDialog) {
            AboutDialog(
                onDismiss = { showAboutDialog = false },
                currentLanguage = currentLanguage,
                context = context,
                onShowDeveloperLetter = onShowDeveloperLetter
            )
        }
    
        // 语言选择弹窗（提升到顶层渲染）
        FrostedPopup(visible = showLanguageDialog) {
            LanguageSelectionDialog(
                selectedCode = selectedLanguageCode,
                onCodeSelected = { code: String ->
                    LanguageManager.setLanguageCode(context, code)
                    onLanguageCodeChange(code) // 更新语言状态，触发实时切换
                    showLanguageDialog = false
                },
                onDismiss = { showLanguageDialog = false }
            )
        }

        // 天气数据源（和风 BYOK）弹窗
        if (showWeatherSourceDialog) {
            WeatherSourceDialog(
                context = context,
                onDismiss = {
                    showWeatherSourceDialog = false
                    weatherSourceSummary = weatherSourceSummaryLabel(context)
                }
            )
        }

        // 背景设置提示弹窗
        if (showBackgroundHintDialog) {
            FrostedPopup(visible = true) {
                FrostedGlassSheet(
                    visible = true,
                    onDismissRequest = { showBackgroundHintDialog = false }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = context.getString(R.string.background_hint_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        text = context.getString(R.string.background_hint_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                    Button(
                        onClick = { showBackgroundHintDialog = false },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                    ) {
                        Text(context.getString(R.string.got_it))
                    }
                }
            }
        }
        
        // 背景选择底部弹窗
        BackgroundSettingsSheet(
            show = showBackgroundDialog,
            currentSelection = backgroundSelection,
            paletteColors = paletteColors,
            currentColor = currentColor,
            currentOpacity = backgroundOpacity,
            currentBlurRadius = backgroundBlurRadius,
            customBackgroundUri = customBackgroundUri,
            customBackgroundThumbnail = customBackgroundThumbnail,
            pendingCustomBgUri = pendingCustomBgUri,
            pendingCustomBgThumbnail = pendingCustomBgThumbnail ?: customBackgroundThumbnail,
            pendingCustomBgColor = pendingCustomBgColor,
            hasPendingCustomBg = pendingCustomBgUri != null,
            onSelectionChange = { selection ->
                Logger.d("SettingsScreen", "选择变化（预览）: $selection")
                // 只更新内存状态用于预览，不保存到 SharedPreferences
                // 只有点击确认时才保存
            },
            onColorChange = {
                onColorChange(it)
            },
            onOpacityChange = onBackgroundOpacityChange,
            onBlurRadiusChange = onBackgroundBlurRadiusChange,
            onCustomBackgroundClick = { onPickCustomBackground() },
            onDismiss = {
                Logger.d("SettingsScreen", "取消背景设置")
                onCancelCustomBg()
                showBackgroundDialog = false
            },
            onConfirm = { settings ->
                Logger.d("SettingsScreen", "确认: selection=${settings.selection}, color=${settings.color}, pendingUri=$pendingCustomBgUri")
                // Apply all settings atomically
                onBackgroundSelectionChange(settings.selection)
                onColorChange(settings.color)
                onBackgroundOpacityChange(settings.opacity)
                onBackgroundBlurRadiusChange(settings.blurRadius)
                // Commit pending custom background if applicable
                if (settings.selection == BackgroundSelection.Custom && pendingCustomBgUri != null) {
                    onCommitCustomBg()
                }
                showBackgroundDialog = false
            },
            currentLanguage = currentLanguage
        )
        
        // 自动倒计时选择对话框
        if (showAutoCountdownDialog) {
            val countdownOptions = listOf(
                0 to context.getString(R.string.no_countdown),
                30 to context.getString(R.string.countdown_30_minutes),
                45 to context.getString(R.string.countdown_45_minutes),
                60 to context.getString(R.string.countdown_60_minutes),
                120 to context.getString(R.string.countdown_2_hours)
            )
            
            FrostedPopup(visible = true) {
                FrostedGlassSheet(
                    visible = true,
                    onDismissRequest = { showAutoCountdownDialog = false }
                ) {
                    Text(
                        text = context.getString(R.string.select_countdown_time),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        countdownOptions.forEach { (minutes, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        autoCountdownMinutes = minutes
                                        org.xmsleep.app.preferences.PreferencesManager.saveAutoCountdownMinutes(context, minutes)
                                        showAutoCountdownDialog = false
                                        Toast.makeText(
                                            context,
                                            "${context.getString(R.string.current_setting)}: $label",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = autoCountdownMinutes == minutes,
                                    onClick = {
                                        autoCountdownMinutes = minutes
                                        org.xmsleep.app.preferences.PreferencesManager.saveAutoCountdownMinutes(context, minutes)
                                        showAutoCountdownDialog = false
                                        Toast.makeText(
                                            context,
                                            "${context.getString(R.string.current_setting)}: $label",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showAutoCountdownDialog = false }) {
                            Text(context.getString(R.string.cancel))
                        }
                    }
                }
            }
        }
        
        // 天气编辑对话框
        if (showWeatherEditDialog) {
            val lastWeather = org.xmsleep.app.weather.WeatherSoundMapper.getLastWeather(context)
            val weatherCode = lastWeather?.weatherCode ?: currentWeatherCodeForDialog
            WeatherEditDialog(
                context = context,
                weatherCode = if (weatherCode != 0) weatherCode else 0,
                onDismiss = { showWeatherEditDialog = false },
                onRefreshWeather = {
                    // 刷新天气功能在设置页面不需要实现
                }
            )
        }
    }
}

@SuppressLint("Recycle")
internal fun copyToPrivateStorage(context: Context, uri: Uri): Pair<Uri?, Uri?> {
    return try {
        val mimeType = context.contentResolver.getType(uri) ?: "image/png"
        val ext = when {
            mimeType.contains("png") -> "png"
            mimeType.contains("gif") -> "gif"
            mimeType.contains("webp") -> "webp"
            mimeType.contains("mp4") -> "mp4"
            else -> "png"
        }
        val bgDir = java.io.File(context.filesDir, "custom_bg")
        bgDir.mkdirs()
        val fileName = "custom_bg_${System.currentTimeMillis()}.$ext"
        val destFile = java.io.File(bgDir, fileName)

        if (mimeType.contains("mp4")) {
            // 视频背景：重新封装去掉音轨（保证静音），失败则回退为直接复制
            val remuxed = remuxVideoWithoutAudio(context, uri, destFile)
            if (!remuxed) {
                Logger.d("SettingsScreen", "视频去声音失败，回退为直接复制")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    java.io.FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { input ->
                java.io.FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
        }

        val fileUri = android.net.Uri.fromFile(destFile)

        val thumbUri = if (mimeType.contains("mp4")) {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val bitmap = retriever.frameAtTime
                if (bitmap != null) {
                    val thumbFile = java.io.File(bgDir, "${fileName}_thumb.jpg")
                    java.io.FileOutputStream(thumbFile).use { out ->
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
                    }
                    bitmap.recycle()
                    android.net.Uri.fromFile(thumbFile)
                } else null
            } catch (_: Exception) { null }
            finally { try { retriever.release() } catch (_: Exception) {} }
        } else null

        Pair(fileUri, thumbUri)
    } catch (e: Exception) {
        Logger.e("SettingsScreen", "复制自定义背景文件失败", e)
        Pair(null, null)
    }
}

/**
 * 重新封装视频，仅保留视频轨（去掉音轨），保证背景视频静音
 * @return 是否成功（失败时调用方回退为直接复制原文件）
 */
private fun remuxVideoWithoutAudio(context: Context, uri: Uri, destFile: java.io.File): Boolean {
    val extractor = android.media.MediaExtractor()
    return try {
        extractor.setDataSource(context, uri, null)
        // 找到第一个视频轨
        val videoTrackIndex = (0 until extractor.trackCount).firstOrNull { i ->
            extractor.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME)
                ?.startsWith("video/") == true
        }
        if (videoTrackIndex == null) {
            false
        } else {
            val format = extractor.getTrackFormat(videoTrackIndex)
            val muxer = android.media.MediaMuxer(
                destFile.absolutePath,
                android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            )
            try {
                extractor.selectTrack(videoTrackIndex)
                val muxerTrackIndex = muxer.addTrack(format)
                muxer.start()
                val buffer = java.nio.ByteBuffer.allocate(1024 * 1024)
                val bufferInfo = android.media.MediaCodec.BufferInfo()
                var sawInputEOS = false
                while (!sawInputEOS) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) {
                        sawInputEOS = true
                    } else {
                    bufferInfo.offset = 0
                    bufferInfo.size = size
                    bufferInfo.presentationTimeUs = extractor.sampleTime
                    // MediaExtractor 的 SAMPLE_FLAG_SYNC 与 MediaCodec 的 BUFFER_FLAG_KEY_FRAME 数值相同（均为 1），
                    // 这里显式转换以避免 WrongConstant lint 错误
                    bufferInfo.flags = if (extractor.sampleFlags and android.media.MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                        android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                        extractor.advance()
                    }
                }
                muxer.stop()
                true
            } catch (e: Exception) {
                Logger.e("SettingsScreen", "视频去声音失败（保留原文件）", e)
                false
            } finally {
                try { muxer.release() } catch (_: Exception) {}
            }
        }
    } catch (e: Exception) {
        Logger.e("SettingsScreen", "视频去声音失败（保留原文件）", e)
        false
    } finally {
        try { extractor.release() } catch (_: Exception) {}
    }
}

/**
 * 天气数据源设置的摘要文案（设置页列表项展示用）
 */
private fun weatherSourceSummaryLabel(context: Context): String {
    return if (WeatherSourceConfig.isConfigured(context)) {
        context.getString(R.string.weather_source_configured, WeatherSourceConfig.maskedHost(context))
    } else {
        context.getString(R.string.weather_source_default)
    }
}
