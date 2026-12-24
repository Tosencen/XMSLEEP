package org.xmsleep.app.ui

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import org.xmsleep.app.Constants
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.xmsleep.app.R
import org.xmsleep.app.audio.AudioManager
import org.xmsleep.app.i18n.LanguageManager
import org.xmsleep.app.navigation.ProvideNavigator
import org.xmsleep.app.navigation.rememberXMSleepNavigator
import org.xmsleep.app.theme.DarkModeOption
import org.xmsleep.app.ui.settings.SettingsScreen
import org.xmsleep.app.ui.settings.ThemeSettingsScreen
import org.xmsleep.app.ui.starsky.StarSkyScreen
import org.xmsleep.app.ui.breathing.BreathingListScreen
import org.xmsleep.app.ui.breathing.BreathingDetailScreen
import org.xmsleep.app.ui.meditation.MeditationPlayerScreen
import org.xmsleep.app.ui.flipclock.FlipClockScreen
import org.xmsleep.app.ui.tomato.TomatoTimerScreen
import org.xmsleep.app.utils.Logger
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import org.xmsleep.app.ui.components.LocalFrostedHazeState
import org.xmsleep.app.ui.components.BlurCapability
import org.xmsleep.app.ui.components.AnimatedBottomNav
import org.xmsleep.app.ui.components.AnimatedNavItem
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import org.xmsleep.app.preferences.PreferencesManager
import org.xmsleep.app.ui.viewmodel.MainViewModel
import org.xmsleep.app.ui.viewmodel.SoundsViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import android.content.Context
import android.content.SharedPreferences
import android.Manifest
import android.widget.Toast

/**
 * 主屏幕 - 包含底部导航和页面切换
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    darkMode: DarkModeOption,
    selectedColor: Color,
    useDynamicColor: Boolean,
    useBlackBackground: Boolean,
    useMonochrome: Boolean,
    hideAnimation: Boolean,
    backgroundSelection: org.xmsleep.app.ui.BackgroundSelection,
    soundCardsColumnsCount: Int,
    currentLanguage: LanguageManager.Language,
    audioPermissionLauncher: androidx.activity.compose.ManagedActivityResultLauncher<String, Boolean>,
    locationPermissionLauncher: androidx.activity.compose.ManagedActivityResultLauncher<String, Boolean>,
    onAudioPermissionGranted: () -> Unit,
    selectedLanguageCode: String,
    onLanguageCodeChange: (String) -> Unit,
    onDarkModeChange: (DarkModeOption) -> Unit,
    onColorChange: (Color) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onBlackBackgroundChange: (Boolean) -> Unit,
    onMonochromeChange: (Boolean) -> Unit,
    onHideAnimationChange: (Boolean) -> Unit,
    onBackgroundSelectionChange: (org.xmsleep.app.ui.BackgroundSelection) -> Unit,
    onSoundCardsColumnsCountChange: (Int) -> Unit,
    backgroundOpacity: Float = 0.2f,
    backgroundBlurRadius: Float = 0f,
    onBackgroundOpacityChange: (Float) -> Unit = {},
    onBackgroundBlurRadiusChange: (Float) -> Unit = {},
    paletteColors: List<androidx.compose.ui.graphics.Color>,
    mainViewModel: MainViewModel = viewModel(),
    soundsViewModel: SoundsViewModel = viewModel(),
    customBackgroundUri: String? = null,
    customBackgroundColor: Color? = null,
    customBackgroundThumbnail: String? = null,
    onPickCustomBackground: () -> Unit = {},
    pendingCustomBgUri: String? = null,
    pendingCustomBgThumbnail: String? = null,
    pendingCustomBgColor: Color? = null,
    onCommitCustomBg: () -> Unit = {},
    onCancelCustomBg: () -> Unit = {},
    onCustomColorChange: (Color) -> Unit = {},
    importAudioLauncher: androidx.activity.compose.ManagedActivityResultLauncher<Array<String>, List<android.net.Uri>>? = null,
    pendingImportUris: List<android.net.Uri> = emptyList(),
    onPendingImportUrisConsumed: () -> Unit = {}
) {
    // 使用Navigator接口来管理导航
    val navigator = rememberXMSleepNavigator()
    var selectedItem by remember { mutableIntStateOf(1) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    var simpleMode by remember { mutableStateOf(prefs.getBoolean(Constants.PrefsKeys.SIMPLE_MODE, false)) }
    LaunchedEffect(simpleMode) { prefs.edit().putBoolean(Constants.PrefsKeys.SIMPLE_MODE, simpleMode).apply() }
    val isDarkTheme = isSystemInDarkTheme()
    
    // 获取 Activity - 使用 LifecycleOwner
    // 注意：复用下面的 lifecycleOwner 变量
    var mainActivity by remember { mutableStateOf<android.app.Activity?>(null) }
    
    // lifecycleOwner 在下面声明，这里直接使用
    val lifecycleOwnerForActivity = LocalLifecycleOwner.current
    
    LaunchedEffect(lifecycleOwnerForActivity) {
        mainActivity = lifecycleOwnerForActivity as? android.app.Activity
    }
    
    // Haze状态用于毛玻璃效果
    val hazeState = remember { HazeState() }
    // 遮罩专用 Haze 状态：采样「内容层 + 底部导航栏」，让弹窗遮罩把 tab 也一起模糊
    // （导航栏自身的 hazeChild 用 hazeState，与本状态不同，避免 haze 源包含自身 child）
    val hazeMaskState = remember { HazeState() }
    // 屏内弹窗提升宿主：把 About/Language/Volume/Timer 等屏内弹窗提升到 Box B 之外渲染，
    // 使其 hazeChild 与 hazeMaskState 成为兄弟（全页模糊 + tab 在遮罩下，而不是被 tab 盖住）
    val frostedDialogHost = remember { org.xmsleep.app.ui.components.FrostedDialogHostState() }

    // 底部导航栏的背景色（用于毛玻璃效果）
    val navBarBackgroundColor = MaterialTheme.colorScheme.surface
    
    // 最近播放弹窗显示设置
    var showRecentPlayDialogSetting by remember { 
        mutableStateOf(org.xmsleep.app.preferences.PreferencesManager.getShowRecentPlayDialog(context))
    }
    
    val showRadioTab by rememberTabVisibility(
        context = context,
        prefsKey = Constants.PrefsKeys.SHOW_RADIO_TAB,
        onTabHidden = { if (selectedItem == 5) selectedItem = 1 }
    )

    val showBreathingTab by rememberTabVisibility(
        context = context,
        prefsKey = Constants.PrefsKeys.SHOW_BREATHING_TAB,
        onTabHidden = { if (selectedItem == 4) selectedItem = 1 }
    )
    
    // 本地音频权限相关
    val requiredPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    
    var showPermissionDialog by remember { mutableStateOf(false) }
    var permissionGrantedPending by remember { mutableStateOf(false) }
    
    // 监听权限授予状态，导航到本地音频页面
    LaunchedEffect(permissionGrantedPending) {
        if (permissionGrantedPending) {
            val hasPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                requiredPermission
            ) == PackageManager.PERMISSION_GRANTED
            
            if (hasPermission) {
                navigator.navController.navigate("local_audio")
                permissionGrantedPending = false
            }
        }
    }
    
    // 监听权限变化（当用户从设置返回时）
    val permissionLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var shouldCheckPermissionOnResume by remember { mutableStateOf(false) }
    DisposableEffect(permissionLifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && shouldCheckPermissionOnResume) {
                val hasPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    requiredPermission
                ) == PackageManager.PERMISSION_GRANTED
                
                if (hasPermission) {
                    // 权限已授予，进入页面
                    navigator.navController.navigate("local_audio")
                    shouldCheckPermissionOnResume = false
                }
            }
        }
        permissionLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            permissionLifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    
    // 用于触发浮动按钮收缩的状态
    var shouldCollapseFloatingButton by remember { mutableStateOf(false) }
    
    // 用于强制收缩悬浮播放按钮的状态（当底部预设模块展开时）
    var forceCollapseFloatingButton by remember { mutableStateOf(false) }

    // 开发者来信弹窗
    var showDeveloperLetter by remember { mutableStateOf(false) }
    
    // 设置页面内容隐藏状态（用于隐藏底部导航栏）
    var isSettingsContentHidden by remember { mutableStateOf(false) }
    
    // 自动更新检查（全局共享）
    val updateViewModel = remember { org.xmsleep.app.update.UpdateViewModel(context.applicationContext as android.app.Application) }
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
            val version = packageInfo?.versionName ?: "0.0.0"
            Logger.d("UpdateCheck", "读取到的版本号: $version")
            version
        } catch (e: Exception) {
            Logger.e("UpdateCheck", "读取版本号失败，使用默认值", e)
            "0.0.0" // 使用最低版本号作为默认值，确保能检测到更新
        }
    }
    
    // 每次进入主页时静默检查更新（不自动弹窗）
    LaunchedEffect(Unit) {
        Logger.d("UpdateCheck", "开始后台静默检查更新，当前版本: $currentVersion")
        // 静默检查更新，不弹窗，只更新状态和显示图标
        updateViewModel.startAutomaticCheckLatestVersion(currentVersion)
    }
    
    // 监听生命周期，当应用恢复时检查更新和待安装的文件
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val timerManager = remember { org.xmsleep.app.timer.TimerManager.getInstance() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                Logger.d("UpdateCheck", "Activity resumed, 检查更新和待安装文件")
                
                // 先检查是否有待安装的文件且权限已授予
                if (updateViewModel.checkPendingInstall()) {
                    Logger.d("UpdateCheck", "检测到待安装文件且权限已授予")
                    // 在协程中延迟一小段时间确保UI已准备好
                    scope.launch {
                        delay(Constants.SHORT_DELAY_MS)
                        // 自动重试安装
                        updateViewModel.autoRetryInstall()
                    }
                } else {
                    // 应用恢复时也检查更新（会受1小时间隔限制）
                    updateViewModel.startAutomaticCheckLatestVersion(currentVersion)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    
    // 动态预设管理
    var presetList by remember { mutableStateOf(PreferencesManager.getPresetList(context)) }
    var activePreset by remember {
        mutableIntStateOf(PreferencesManager.getActivePreset(context))
    }
    var presetSoundsMap by remember { mutableStateOf<Map<Int, MutableSet<AudioManager.Sound>>>(emptyMap()) }
    val pinnedSounds: MutableState<MutableSet<AudioManager.Sound>> = remember { mutableStateOf(mutableSetOf()) }

    // 初始化预设声音
    LaunchedEffect(presetList) {
        val map = mutableMapOf<Int, MutableSet<AudioManager.Sound>>()
        presetList.forEach { entry: org.xmsleep.app.preferences.PresetPrefs.PresetEntry ->
            val saved = PreferencesManager.getPresetLocalPinned(context, entry.id)
            map[entry.id] = saved.mapNotNull { name ->
                try { AudioManager.Sound.valueOf(name) } catch (e: Exception) { null }
            }.toMutableSet()
        }
        presetSoundsMap = map
        pinnedSounds.value = map[activePreset]?.toMutableSet() ?: mutableSetOf()
    }

    // 切换预设时更新 pinnedSounds
    LaunchedEffect(activePreset, presetSoundsMap) {
        pinnedSounds.value = presetSoundsMap[activePreset]?.toMutableSet() ?: mutableSetOf()
    }

    // 保存当前预设声音到 Preferences
    LaunchedEffect(pinnedSounds.value) {
        val newMap = presetSoundsMap.toMutableMap()
        newMap[activePreset] = pinnedSounds.value.toMutableSet()
        presetSoundsMap = newMap
        PreferencesManager.savePresetLocalPinned(context, activePreset, pinnedSounds.value.map { it.name }.toSet())
    }

    LaunchedEffect(activePreset) {
        PreferencesManager.saveActivePreset(context, activePreset)
    }

    val audioManager = remember { AudioManager.getInstance() }
    val hasPlayingSounds = remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        mainViewModel.hasAnyPlayingSounds.collect { isPlaying ->
            if (isPlaying != hasPlayingSounds.value) {
                hasPlayingSounds.value = isPlaying
                if (isPlaying) {
                    Logger.d("MainScreen", "检测到音频播放，启动MusicService")
                    audioManager.startMusicService(context)
                } else {
                    Logger.d("MainScreen", "所有音频已停止")
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            Logger.d("MainScreen", "MainScreen onDispose")
            if (!audioManager.hasAnyPlayingSounds()) {
                audioManager.stopMusicService(context)
            }
        }
    }

    // 检查所有预设是否有声音（决定是否显示预设模块）
    var allRemotePinned by remember { mutableStateOf(PreferencesManager.getAllPresetRemotePinned(context)) }
    LaunchedEffect(Unit) {
        mainViewModel.allPresetRemotePinned.collect { pinned ->
            allRemotePinned = pinned
        }
    }

    val defaultAreaHasSounds = remember {
        derivedStateOf {
            val hasLocal = presetSoundsMap.values.any { it.isNotEmpty() }
            hasLocal || allRemotePinned.isNotEmpty()
        }
    }

    LaunchedEffect(defaultAreaHasSounds.value, presetSoundsMap, allRemotePinned) {
        Logger.d("MainScreen", "预设模块显示状态变化: $defaultAreaHasSounds, 预设数=${presetList.size}, 远程固定=${allRemotePinned.size}")
    }

    // 更新 ViewModel 中当前预设的声音列表
    LaunchedEffect(activePreset, pinnedSounds.value) {
        mainViewModel.updatePresetSounds(pinnedSounds.value)
    }
    
    // 监听当前路由，判断是否在二级页面
    val currentBackStackEntry by navigator.navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    val secondaryRoutes = remember {
        setOf(
            "theme", "local_audio", "quoteHistory", "flipclock", "tomato_timer",
            "diary", "breathing_detail/{methodId}",
            "meditation/{categoryId}/{sessionId}", "meditation/{categoryId}"
        )
    }
    val isInSecondaryPage = currentRoute in secondaryRoutes
    val isMainRoute = !isInSecondaryPage  // 主页面 = 不在二级页面

    // 用于区分「从其他 tab 切到设置」与「从二级页面返回设置」：
    // 后者由 NavHost 的 popEnterTransition 提供淡入回位，设置页常驻层不能再播入场，
    // 否则返回时入场动画会重复叠加。
    // lastRoute 在 NavHost 之外，不随 composable("main") 重建而丢失。
    var lastRoute by remember { mutableStateOf<String?>(null) }
    val returnedFromSecondary = currentRoute == "main" && lastRoute in secondaryRoutes
    LaunchedEffect(currentRoute) {
        lastRoute = currentRoute
    }

    // 主 tab 的入场动画只在「用户主动切换 tab」时播放：
    // 冷启动（初始值相同）与从二级页返回（selectedItem 未变）都不应重播，
    // 否则返回时主内容会与 NavHost 的 popEnterTransition 叠加。
    var lastSelectedItem by remember { mutableIntStateOf(selectedItem) }
    val isTabSwitch = selectedItem != lastSelectedItem
    val isFlipClockPage = currentRoute == "flipclock"
    
    // 翻页时钟页面隐藏系统栏（延迟2秒执行）
    var systemBarHidden by remember { mutableStateOf(false) }
    LaunchedEffect(isFlipClockPage) {
        if (isFlipClockPage) {
            delay(2000) // 延迟2秒隐藏系统栏
            systemBarHidden = true
            mainActivity?.window?.let { window ->
                val windowInsetsController = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                windowInsetsController?.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars() or androidx.core.view.WindowInsetsCompat.Type.navigationBars())
                windowInsetsController?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            systemBarHidden = false
            mainActivity?.window?.let { window ->
                val windowInsetsController = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                windowInsetsController?.show(androidx.core.view.WindowInsetsCompat.Type.statusBars() or androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            }
        }
    }
    
    // 使用ProvideNavigator提供导航器给子组件
    ProvideNavigator(navigator) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalFrostedHazeState provides hazeMaskState
        ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 遮罩采样源：包住「内容层 + 底部导航栏」，让弹窗遮罩把 tab 也一起模糊
            // 内部内容层另有 haze(hazeState) 供导航栏自身 hazeChild 采样（不同 state，不冲突）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .haze(hazeMaskState)
            ) {
            // 内容 Haze 源：包住壁纸 + 内容层，导航栏 hazeChild 采样这里做模糊
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .haze(hazeState)
            ) {
            // 最底层：动画背景（如果用户选择了背景）
            if (!hideAnimation) {
                org.xmsleep.app.ui.components.AnimatedBackground(
                    backgroundSelection = backgroundSelection,
                    customBackgroundUri = customBackgroundUri,
                    customBackgroundColor = customBackgroundColor,
                    backgroundOpacity = backgroundOpacity,
                    backgroundBlurRadius = backgroundBlurRadius,
                    modifier = Modifier.fillMaxSize()
                )
            }
            
            // 内容层
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                Scaffold(
                    containerColor = Color.Transparent,
                    topBar = {},
                    floatingActionButton = {},
                    bottomBar = {} // 底部导航栏移到外面作为独立层
                ) { paddingValues ->
                    // NavHost 始终存在，用于处理二级页面导航
                    // 屏内弹窗（About/Language/Volume/Timer 等）若读取 hazeMaskState 会让
                    // hazeChild 成为其自身 haze 源（Box B）的后代 → RenderNode 成环 → RenderThread
                    // 无限递归 SIGSEGV。故在 NavHost 内把 Local 覆盖为 null：屏内弹窗降级为
                    // 半透明 scrim（不模糊、不崩溃）。需要真模糊的屏在此层内再 provide 自己的 HazeState。
                    // 同时 provide 弹窗宿主：屏内用 FrostedPopup 把弹窗提升到 Box B 之外渲染。
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalFrostedHazeState provides null,
                        org.xmsleep.app.ui.components.LocalFrostedDialogHost provides frostedDialogHost
                    ) {
                    // 设置层必须在 NavHost 之外：NavHost 的 AnimatedContent 在 pop 回 main 时
                    // 会 dispose 并重建整个 main composition，若设置层在其中会全量组合（~44ms）。
                    // 这里始终挂载，次级页由 NavHost(zIndex 2f) 盖在上面；设置页激活时
                    // 提升到 zIndex 3f 以便正常接收点击。
                    Box(modifier = Modifier.fillMaxSize()) {
                    var settingsVisited by rememberSaveable { mutableStateOf(false) }
                    if (selectedItem == 3) settingsVisited = true
                    // ① 设置页常驻层（NavHost 之外）：始终挂载，不随 NavHost 的 AnimatedContent dispose
                    if (settingsVisited) {
                        val settingsActive = selectedItem == 3
                        // 从其他 tab 激活时首帧就处于缩小态：remember(settingsActive) 让进度
                        // 激活瞬间为 0f（否则上次动画残留的 1f 会让设置页先在最终尺寸闪现一次）。
                        // 但从二级页面返回时为 1f，见下方 LaunchedEffect。
                        val settingsEnter = remember(settingsActive) {
                            androidx.compose.animation.core.Animatable(
                                if (returnedFromSecondary) 1f else 0f
                            )
                        }
                        LaunchedEffect(settingsActive) {
                            if (settingsActive) {
                                if (returnedFromSecondary) {
                                    // 从二级页返回：主页面已由 popEnterTransition 淡入回位，
                                    // 设置页直接停在最终态，避免再播一次入场
                                    settingsEnter.snapTo(1f)
                                } else {
                                    settingsEnter.snapTo(0f)
                                    settingsEnter.animateTo(
                                        1f,
                                        animationSpec = tween(220, easing = FastOutSlowInEasing)
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(if (settingsActive && isMainRoute && !simpleMode) 3f else 0f)
                                .alpha(if (settingsActive && isMainRoute && !simpleMode) 1f else 0f)
                                .graphicsLayer {
                                    // 纯绘制层缩放 + 淡入，不触发重新布局；隐藏时外层 alpha 已置 0
                                    val p = settingsEnter.value
                                    scaleX = 0.94f + 0.06f * p
                                    scaleY = 0.94f + 0.06f * p
                                    alpha = p
                                }
                        ) {
                            SettingsScreen(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(paddingValues),
                                hideAnimation = hideAnimation,
                                onHideAnimationChange = onHideAnimationChange,
                                backgroundSelection = backgroundSelection,
                                onBackgroundSelectionChange = onBackgroundSelectionChange,
                                paletteColors = paletteColors,
                                currentColor = selectedColor,
                                onColorChange = onColorChange,
                                backgroundOpacity = backgroundOpacity,
                                backgroundBlurRadius = backgroundBlurRadius,
                                onBackgroundOpacityChange = onBackgroundOpacityChange,
                                onBackgroundBlurRadiusChange = onBackgroundBlurRadiusChange,
                                updateViewModel = updateViewModel,
                                currentLanguage = currentLanguage,
                                selectedLanguageCode = selectedLanguageCode,
                                onLanguageCodeChange = onLanguageCodeChange,
                                customBackgroundUri = customBackgroundUri,
                                // remember 固定回调实例：切 tab 时参数全部相等，
                                // SettingsScreen 整树跳过（否则每次切换都全量重组设置页）
                                onScrollDetected = remember {
                                    {
                                        // 滚动时，触发浮动按钮收缩
                                        shouldCollapseFloatingButton = true
                                        scope.launch {
                                            delay(Constants.COLLAPSE_DELAY_MS) // 短暂延迟后重置
                                            shouldCollapseFloatingButton = false
                                        }
                                    }
                                },
                                onNavigateToTheme = remember {
                                    { navigator.navigateToTheme() }
                                },
                                onNavigateToQuoteHistory = remember {
                                    { navigator.navigateToQuoteHistory() }
                                },
                                onNavigateToFlipClock = remember {
                                    { navigator.navigateToFlipClock() }
                                },
                                onNavigateToDiary = remember {
                                    { navigator.navigateToDiary() }
                                },
                                pinnedSounds = pinnedSounds,
                                locationPermissionLauncher = locationPermissionLauncher,
                                onShowDeveloperLetter = remember { { showDeveloperLetter = true } },
                                onEnterSimpleMode = remember { { simpleMode = true } },
                                onPickCustomBackground = onPickCustomBackground,
                                customBackgroundThumbnail = customBackgroundThumbnail,
                                pendingCustomBgUri = pendingCustomBgUri,
                                pendingCustomBgThumbnail = pendingCustomBgThumbnail,
                                pendingCustomBgColor = pendingCustomBgColor,
                                onCommitCustomBg = onCommitCustomBg,
                                onCancelCustomBg = onCancelCustomBg,
                                onCustomColorChange = onCustomColorChange
                            )
                        }
                    }
                    // ② 输入屏蔽层：常驻挂载（避免挂/卸触发全量 measure），拦截穿透点击到已隐藏的设置行。
                    //    声明于 NavHost(zIndex 2f) 之下、设置层(zIndex 0f) 之上：
                    //    NavHost 内容先收到事件（正常点击/滑动不受影响），隐藏的设置行最后收到已被消费的事件（被拦截）。
                    if (settingsVisited) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(1f)
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false).consume()
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            event.changes.forEach { it.consume() }
                                            if (event.changes.none { it.pressed }) break
                                        }
                                    }
                                }
                        )
                    }
                    NavHost(
                        navController = navigator.navController,
                        startDestination = "main",
                        modifier = Modifier.fillMaxSize().zIndex(2f),
                        // 页面切换统一为「缩放 + 淡入淡出」，不带左右方向，共用 220ms 配方。
                        // 返回时新页（main）只淡入不缩放：main 内含设置页大列表，
                        // 逐帧缩放会重绘整棵树造成卡顿；缩小效果由旧页 scaleOut 承担。
                        enterTransition = {
                            androidx.compose.animation.scaleIn(
                                initialScale = 0.94f,
                                animationSpec = tween(220, easing = FastOutSlowInEasing)
                            ) + fadeIn(animationSpec = tween(220))
                        },
                        exitTransition = {
                            androidx.compose.animation.scaleOut(
                                targetScale = 0.94f,
                                animationSpec = tween(220, easing = FastOutSlowInEasing)
                            ) + fadeOut(animationSpec = tween(220))
                        },
                        popEnterTransition = { fadeIn(animationSpec = tween(220)) },
                        popExitTransition = {
                            androidx.compose.animation.scaleOut(
                                targetScale = 0.94f,
                                animationSpec = tween(220, easing = FastOutSlowInEasing)
                            ) + fadeOut(animationSpec = tween(220))
                        },
                        // navigation-compose 2.10 起，预测式返回（手势返回）走独立的
                        // predictivePop* 通道；补传成同一配方，避免默认 fadeIn + scaleOut(0.7)
                        // 与其余切换样式不一致。
                        predictivePopEnterTransition = { _ -> fadeIn(animationSpec = tween(220)) },
                        predictivePopExitTransition = { _ ->
                            androidx.compose.animation.scaleOut(
                                targetScale = 0.94f,
                                animationSpec = tween(220, easing = FastOutSlowInEasing)
                            ) + fadeOut(animationSpec = tween(220))
                        }
                    ) {
            // 主页面路由（显示 AnimatedContent）
            composable("main") {
                if (simpleMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {},
                                    onDragCancel = {}
                                ) { _, _ -> }
                            }
                    ) {
                        org.xmsleep.app.ui.starsky.StarSkySimpleContent(
                            modifier = Modifier.fillMaxSize(),
                            onExitSimpleMode = { simpleMode = false }
                        )
                    }
                    return@composable
                }
                Box(modifier = Modifier.fillMaxSize()) {
                // 冷启动时首页应直接显示，不播放入场动画。
                // 该标记必须放在 Crossfade 之外：Crossfade 的 content lambda 会随
                // targetState 变化整体重建，内部的 remember 会重置成「首次」。
                // 用 rememberSaveable：配置变化（旋转）后保持已渲染状态，只有真正的
                // 进程冷启动才重新置 true。
                var hasRenderedMainTab by rememberSaveable { mutableStateOf(false) }

                // 主页面：直接根据 selectedItem 切换内容（支持左右滑动切换）
                androidx.compose.animation.Crossfade(
                    targetState = selectedItem,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2f)
                        .pointerInput(Unit) {
                            var accumulatedDrag = 0f
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    val threshold = size.width * Constants.SWIPE_THRESHOLD_RATIO
                                    when {
                                        accumulatedDrag > threshold -> {
                                            when (selectedItem) {
                                                2 -> selectedItem = 1
                                                5 -> selectedItem = 2
                                                4 -> selectedItem =
                                                    if (showRadioTab) 5 else 2
                                                3 -> selectedItem =
                                                    if (showBreathingTab) 4
                                                    else if (showRadioTab) 5
                                                    else 2
                                            }
                                        }
                                        accumulatedDrag < -threshold -> {
                                            when (selectedItem) {
                                                1 -> selectedItem = 2
                                                2 -> selectedItem =
                                                    if (showRadioTab) 5
                                                    else if (showBreathingTab) 4
                                                    else 3
                                                5 -> selectedItem =
                                                    if (showBreathingTab) 4 else 3
                                                4 -> selectedItem = 3
                                            }
                                        }
                                    }
                                    accumulatedDrag = 0f
                                }
                            ) { change, dragAmount ->
                                accumulatedDrag += dragAmount
                            }
                        },
                    // 不做淡入淡出（旧页立即移除、新页立即挂载），缩放淡入由下方 graphicsLayer 独立完成，
                    // 避免 AnimatedContent/Crossfade 的双页共存造成主线程阻塞
                    animationSpec = tween(0),
                    label = "tab_switch"
                ) { currentTab ->
                    // 新页面缩放淡入：用 graphicsLayer 实现，不做双页共存，
                    // 避免 AnimatedContent 同时渲染新旧两页导致的严重掉帧
                    val enterProgress = remember { androidx.compose.animation.core.Animatable(1f) }
                    LaunchedEffect(currentTab) {
                        if (!hasRenderedMainTab || !isTabSwitch) {
                            // 冷启动首帧或从二级页面返回：直接停在最终态，不播入场
                            hasRenderedMainTab = true
                            enterProgress.snapTo(1f)
                            lastSelectedItem = selectedItem
                            return@LaunchedEffect
                        }
                        lastSelectedItem = selectedItem
                        enterProgress.snapTo(0f)
                        enterProgress.animateTo(
                            1f,
                            animationSpec = tween(220, easing = FastOutSlowInEasing)
                        )
                    }
                    // tab 切换时，触发浮动按钮收缩
                    LaunchedEffect(currentTab) {
                        shouldCollapseFloatingButton = true
                        delay(Constants.COLLAPSE_DELAY_MS) // 短暂延迟后重置
                        shouldCollapseFloatingButton = false
                    }
                    val enterModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // 纯绘制层缩放 + 淡入，避免触发重新布局
                            val p = enterProgress.value
                            scaleX = 0.94f + 0.06f * p
                            scaleY = 0.94f + 0.06f * p
                            alpha = p
                        }
                    Box(modifier = enterModifier) {
                    when (currentTab) {
                        1 -> {
                            // 白噪音页面
                            org.xmsleep.app.ui.SoundsScreen(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(paddingValues),
                                hideAnimation = hideAnimation,
                                backgroundSelection = backgroundSelection,
                                onBackgroundSelectionChange = onBackgroundSelectionChange,
                                columnsCount = soundCardsColumnsCount,
                                onColumnsCountChange = onSoundCardsColumnsCountChange,
                                presetList = presetList,
                                onPresetListChange = { presetList = it },
                                presetSoundsMap = presetSoundsMap,
                                pinnedSounds = pinnedSounds,
                                activePreset = activePreset,
                                onActivePresetChange = { newPreset -> activePreset = newPreset },
                                hasAnyPresetItems = defaultAreaHasSounds.value,
                                onNavigateToFlipClock = {
                                    navigator.navigateToTomatoTimer()
                                },
                                onScrollDetected = {
                                    // 滚动时，触发浮动按钮收缩
                                    shouldCollapseFloatingButton = true
                                    scope.launch {
                                        delay(Constants.COLLAPSE_DELAY_MS) // 短暂延迟后重置
                                        shouldCollapseFloatingButton = false
                                    }
                                },
                                onQuickPlayExpand = {
                                    // 当快捷播放展开时，强制收缩悬浮播放按钮
                                    forceCollapseFloatingButton = true
                                    // 短暂延迟后重置强制收缩状态
                                    scope.launch {
                                        delay(Constants.COLLAPSE_DELAY_MS)
                                        forceCollapseFloatingButton = false
                                    }
                                },
                                onShowDeveloperLetter = { showDeveloperLetter = true },
                                updateViewModel = updateViewModel,
                                soundsViewModel = soundsViewModel
                            )
                        }
                        2 -> {
                            // 星空页面
                            StarSkyScreen(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(paddingValues),
                                activePreset = activePreset,
                                onScrollDetected = {
                                    // 滚动时，触发浮动按钮收缩
                                    shouldCollapseFloatingButton = true
                                    scope.launch {
                                        delay(Constants.COLLAPSE_DELAY_MS) // 短暂延迟后重置
                                        shouldCollapseFloatingButton = false
                                    }
                                },
                                onNavigateToLocalAudio = {
                                    // 检查权限
                                    val hasPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        requiredPermission
                                    ) == PackageManager.PERMISSION_GRANTED
                                    
                                    if (hasPermission) {
                                        // 有权限，直接进入页面
                                        navigator.navController.navigate("local_audio")
                                    } else {
                                        // 没有权限，显示对话框
                                        showPermissionDialog = true
                                    }
                                },
                                importAudioLauncher = importAudioLauncher,
                                pendingImportUris = pendingImportUris,
                                onPendingImportUrisConsumed = onPendingImportUrisConsumed
                            )
                        }
                        5 -> {
                            // 电台页面
                            org.xmsleep.app.ui.radio.RadioScreen(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(paddingValues)
                            )
                        }
                        4 -> {
                            // 呼吸列表页面
                            BreathingListScreen(
                                onMethodClick = { methodId ->
                                    navigator.navigateToBreathingDetail(methodId)
                                },
                                onMeditationClick = { categoryId ->
                                    navigator.navigateToMeditation(categoryId)
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(paddingValues)
                            )
                        }
                        3 -> {
                            // 设置页已常驻缓存，改由 Crossfade 外层的缓存层渲染
                        }
                        else -> { /* 不应该到达这里 */ }
                    }
                    }
                }
                }
            }
            
            // 二级页面路由
            composable("theme") {
                ThemeSettingsScreen(
                    darkMode = darkMode,
                    selectedColor = selectedColor,
                    paletteColors = paletteColors,
                    useDynamicColor = useDynamicColor,
                    useBlackBackground = useBlackBackground,
                    useMonochrome = useMonochrome,
                    onDarkModeChange = onDarkModeChange,
                    onColorChange = onColorChange,
                    onDynamicColorChange = onDynamicColorChange,
                    onBlackBackgroundChange = onBlackBackgroundChange,
                    onMonochromeChange = onMonochromeChange,
                    onBack = { navigator.popBackStack() },
                    onScrollDetected = {
                        // 滚动时收缩悬浮按钮
                        shouldCollapseFloatingButton = true
                        scope.launch {
                            delay(Constants.COLLAPSE_DELAY_MS)
                            shouldCollapseFloatingButton = false
                        }
                    }
                )
            }
            
            composable("local_audio") {
                org.xmsleep.app.ui.LocalAudioScreen(
                    modifier = Modifier.fillMaxSize(),
                    onBack = { navigator.popBackStack() }
                )
            }
            
            composable("quoteHistory") {
                org.xmsleep.app.quote.QuoteHistoryScreen(
                    onBack = { navigator.popBackStack() },
                    onScrollDetected = {
                        // 滚动时收缩悬浮按钮
                        shouldCollapseFloatingButton = true
                    }
                )
            }
            
            composable("flipclock") {
                FlipClockScreen(
                    onBack = { navigator.popBackStack() },
                    activity = mainActivity
                )
            }
            
            composable("tomato_timer") {
                TomatoTimerScreen(
                    onBack = { navigator.popBackStack() }
                )
            }

            composable("diary") {
                org.xmsleep.app.diary.DiaryScreen(
                    onBack = { navigator.popBackStack() },
                    onScrollDetected = {
                        shouldCollapseFloatingButton = true
                    }
                )
            }
            
            composable("breathing_detail/{methodId}") { backStackEntry ->
                val methodId = backStackEntry.arguments?.getString("methodId") ?: "sleep_478"
                BreathingDetailScreen(
                    methodId = methodId,
                    activity = mainActivity,
                    onBack = { navigator.popBackStack() }
                )
            }

            composable("meditation/{categoryId}/{sessionId}") { backStackEntry ->
                val categoryId = backStackEntry.arguments?.getString("categoryId") ?: "meditation_sleep"
                val sessionId = backStackEntry.arguments?.getString("sessionId")
                org.xmsleep.app.ui.meditation.MeditationPlayerScreen(
                    categoryId = categoryId,
                    sessionId = sessionId,
                    onBack = { navigator.popBackStack() }
                )
            }

            composable("meditation/{categoryId}") { backStackEntry ->
                val categoryId = backStackEntry.arguments?.getString("categoryId") ?: "meditation_sleep"
                org.xmsleep.app.ui.meditation.MeditationPlayerScreen(
                    categoryId = categoryId,
                    onBack = { navigator.popBackStack() }
                )
            }
        }
                    } // 设置层容器 Box 闭合
                    } // CompositionLocalProvider(null) 闭合，屏蔽 hazeMaskState 进入屏内
                }
            }
            } // Haze 源闭合（壁纸 + 内容层）
            
            // 底部导航栏 - 作为独立层，应用毛玻璃效果
            // 只在主页面显示，且设置页面内容未隐藏时显示
            androidx.compose.animation.AnimatedVisibility(
                visible = isMainRoute && !isSettingsContentHidden && !simpleMode,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = androidx.compose.animation.fadeIn(animationSpec = tween(0)),
                exit = androidx.compose.animation.fadeOut(animationSpec = tween(0))
            ) {
                // 磨砂背景只在 Android 12+ 且非风险机型上真实可用。
                // 不可用时不做「实心色的浮动胶囊」，而是切换成贴底贯通的常规导航栏，
                // 让两种形态各自成立，用户不会觉得效果坏了。
                val navBlurEnabled = BlurCapability.isSupported
                val navBarShape = if (navBlurEnabled) {
                    androidx.compose.foundation.shape.RoundedCornerShape(40.dp)
                } else {
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        topStart = 28.dp,
                        topEnd = 28.dp
                    )
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (navBlurEnabled) {
                                Modifier
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(horizontal = 22.dp)
                                    .padding(bottom = 32.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(40.dp))
                                    .hazeChild(
                                        state = hazeState
                                    ) {
                                        blurRadius = 10.dp
                                        noiseFactor = 0.16f
                                        backgroundColor = navBarBackgroundColor
                                    }
                            } else {
                                Modifier
                            }
                        ),
                    color = if (navBlurEnabled) {
                        Color.Transparent
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shape = navBarShape,
                    border = if (navBlurEnabled) {
                        androidx.compose.foundation.BorderStroke(
                            width = 0.5.dp,
                            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                )
                            )
                        )
                    } else {
                        null
                    },
                    shadowElevation = if (navBlurEnabled) 0.dp else 10.dp,
                ) {
                    AnimatedBottomNav(
                        items = buildList {
                            // 白噪音 Tab（长按显示开发者信）
                            add(AnimatedNavItem(
                                id = 1,
                                icon = Icons.Default.LocalFlorist,
                                label = context.getString(R.string.tab_white_noise),
                                onLongClick = { showDeveloperLetter = true },
                            ))
                            // 繁星 Tab
                            add(AnimatedNavItem(
                                id = 2,
                                icon = Icons.Default.Satellite,
                                label = context.getString(R.string.tab_starsky),
                            ))
                            // 电台 Tab（可按设置显隐）
                            if (showRadioTab) {
                                add(AnimatedNavItem(
                                    id = 5,
                                    icon = Icons.Default.Radio,
                                    label = context.getString(R.string.tab_radio),
                                ))
                            }
                            // 呼吸 Tab（可按设置显隐）
                            if (showBreathingTab) {
                                add(AnimatedNavItem(
                                    id = 4,
                                    icon = Icons.Default.SelfImprovement,
                                    label = context.getString(R.string.tab_breathing),
                                ))
                            }
                            // 设置 Tab
                            add(AnimatedNavItem(
                                id = 3,
                                icon = Icons.Default.Settings,
                                label = context.getString(R.string.tab_settings),
                            ))
                        },
                        selectedId = selectedItem,
                        onItemSelected = { selectedItem = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (navBlurEnabled) {
                                    Modifier
                                } else {
                                    // 贴底形态：导航栏本体延伸到屏幕底部，内容避开系统导航条
                                    Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                }
                            )
                            .height(80.dp),
                        selectedColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        unselectedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        pillColor = MaterialTheme.colorScheme.primaryContainer,
                        textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        iconSize = 20.dp,
                        iconMargin = 4.dp,
                        itemPadding = 16.dp,
                        pillHeight = 48.dp,
                        textSize = 10.sp,
                        sideMargins = 16.dp,
                        minSpacing = 4.dp,
                        durationMillis = 220,
                    )
                }
            }
        }

        } // 外层 Box 闭合

        // 全局浮动播放按钮（新版本 - 吸附式交互）
        org.xmsleep.app.ui.FloatingPlayButtonNew(
            audioManager = audioManager,
            selectedTab = if (simpleMode) 2 else selectedItem, // 简化模式视为繁星页
            shouldCollapse = shouldCollapseFloatingButton, // 传递收缩标志
            activePreset = activePreset,
            forceCollapse = forceCollapseFloatingButton, // 传递强制收缩标志
            onExpandStateChange = { isExpanded ->
                // 当悬浮按钮展开时，收缩底部预设弹窗
                if (isExpanded) {
                    // 通过修改 PreferencesManager 中的快捷播放展开状态来收缩预设弹窗
                    org.xmsleep.app.preferences.PreferencesManager.saveQuickPlayExpanded(context, false)
                }
            },
            onAddToPreset = { localSounds, remoteSoundIds ->
                val newLocalSet = pinnedSounds.value.toMutableSet()
                newLocalSet.addAll(localSounds)
                pinnedSounds.value = newLocalSet

                val currentRemotePinned = PreferencesManager.getPresetRemotePinned(context, activePreset)
                val newRemoteSet = currentRemotePinned.toMutableSet()
                newRemoteSet.addAll(remoteSoundIds)
                PreferencesManager.savePresetRemotePinned(context, activePreset, newRemoteSet)

                val addedCount = localSounds.size + remoteSoundIds.size
                Toast.makeText(
                    context,
                    context.resources.getQuantityString(R.plurals.added_to_preset, addedCount, addedCount, activePreset),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
        
        // 最近播放弹窗 - 只在应用启动时显示一次（根据用户设置）
        var showRecentPlayDialog by remember { mutableStateOf(false) }
        
        // 使用静态变量确保只在应用启动时检查一次
        LaunchedEffect(Unit) {
            if (!hasCheckedRecentPlayOnLaunch) {
                hasCheckedRecentPlayOnLaunch = true

                // 1. 检查是否开启了自动播放功能
                val autoPlayEnabled = org.xmsleep.app.preferences.PreferencesManager.getAutoPlayOnStart(context)
                if (autoPlayEnabled) {
                    val soundsToPlay = pinnedSounds.value
                    val remotePinned = PreferencesManager.getPresetRemotePinned(context, activePreset)

                    if (soundsToPlay.isNotEmpty() || remotePinned.isNotEmpty()) {
                        val audioManager = org.xmsleep.app.audio.AudioManager.getInstance()

                        // 播放本地预设声音
                        soundsToPlay.forEach { sound ->
                            audioManager.playSound(context, sound)
                        }

                        // 播放远程预设声音（繁星页面音频）
                        if (remotePinned.isNotEmpty()) {
                            val resourceManager = org.xmsleep.app.audio.AudioResourceManager.getInstance(context)
                            val cachedManifest = resourceManager.getCachedManifest()
                            cachedManifest?.sounds?.filter { it.id in remotePinned }?.forEach { metadata ->
                                scope.launch {
                                    val uri = resourceManager.getSoundUri(metadata)
                                    if (uri != null) {
                                        audioManager.playRemoteSound(context, metadata, uri)
                                    }
                                }
                            }
                        }

                        // 检查是否设置了自动倒计时
                        val autoCountdownMinutes = org.xmsleep.app.preferences.PreferencesManager.getAutoCountdownMinutes(context)
                        if (autoCountdownMinutes > 0) {
                            scope.launch {
                                delay(Constants.SHORT_DELAY_MS)
                                timerManager.startTimer(autoCountdownMinutes)
                            }
                        }

                        Logger.d("MainScreen", "自动播放预设 $activePreset 音频: 本地 ${soundsToPlay.size}, 远程 ${remotePinned.size}")
                    }
                } else {
                    // 2. 如果没有开启自动播放，检查是否开启了最近播放弹窗
                    val shouldShow = org.xmsleep.app.preferences.PreferencesManager.getShowRecentPlayDialog(context)
                    if (shouldShow) {
                        val audioManager = org.xmsleep.app.audio.AudioManager.getInstance()
                        if (audioManager.hasRecentSounds(context)) {
                            delay(Constants.SHORT_DELAY_MS)
                            showRecentPlayDialog = true
                        }
                    }
                }
            }
        }
        
        if (showRecentPlayDialog) {
            org.xmsleep.app.ui.components.RecentPlayDialog(
                onDismiss = {
                    showRecentPlayDialog = false
                },
                onPlayRecent = {
                    val audioManager = org.xmsleep.app.audio.AudioManager.getInstance()
                    audioManager.playRecentSounds(context)
                    showRecentPlayDialog = false
                }
            )
        }

        // 毛玻璃浮层演示已上移到导航栏之前（见上方注释），保证 tab 不被遮罩盖住
        
        // 本地音频权限请求对话框（毛玻璃浮层）
        org.xmsleep.app.ui.components.FrostedGlassSheet(
            visible = showPermissionDialog,
            onDismissRequest = { showPermissionDialog = false }
        ) {
            Icon(
                Icons.Default.Folder,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = context.getString(R.string.storage_permission_required),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(
                text = context.getString(R.string.permission_denied_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
            ) {
                TextButton(onClick = { showPermissionDialog = false }) {
                    Text(context.getString(R.string.cancel))
                }
                TextButton(
                    onClick = {
                        Logger.d("MainScreen", "点击授予权限按钮")
                        showPermissionDialog = false
                        audioPermissionLauncher.launch(requiredPermission)
                        permissionGrantedPending = true
                        onAudioPermissionGranted()
                        Logger.d("MainScreen", "权限请求已发送: $requiredPermission")
                    }
                ) {
                    Text(context.getString(R.string.request_permission))
                }
            }
        }

        // 开发者来信弹窗
        if (showDeveloperLetter) {
            DeveloperLetterDialog(
                onDismiss = { showDeveloperLetter = false }
            )
        }

        // 屏内弹窗提升渲染层：画在导航栏之上（tab 在遮罩下），hazeChild 采样 hazeMaskState
        // 成为兄弟 → 全页模糊。放在最顶层，保证任何屏内弹窗都盖住 tab。
        frostedDialogHost.content?.let { hostedContent ->
            androidx.compose.runtime.CompositionLocalProvider(
                LocalFrostedHazeState provides hazeMaskState
            ) {
                hostedContent()
            }
        }
        } // CompositionLocalProvider 闭合
    }
}

/**
 * 监听 SharedPreferences 中 Tab 显隐偏好的变化，Tab 隐藏时自动执行回调
 */
@Composable
private fun rememberTabVisibility(
    context: Context,
    prefsKey: String,
    onTabHidden: () -> Unit = {}
): State<Boolean> {
    var showTab by remember {
        mutableStateOf(
            context.getSharedPreferences(Constants.PrefsKeys.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(prefsKey, true)
        )
    }

    val listener = remember {
        SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == prefsKey) {
                showTab = prefs.getBoolean(key, true)
            }
        }
    }

    DisposableEffect(Unit) {
        val prefs = context.getSharedPreferences(Constants.PrefsKeys.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    LaunchedEffect(showTab) {
        if (!showTab) {
            onTabHidden()
        }
    }

    return remember { derivedStateOf { showTab } }
}

private var hasCheckedRecentPlayOnLaunch = false

@Composable
private fun DeveloperLetterDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    org.xmsleep.app.ui.components.FrostedGlassSheet(
        visible = true,
        onDismissRequest = onDismiss
    ) {
        Icon(
            Icons.Default.Favorite,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = context.getString(R.string.developer_letter_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 16.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 400.dp)
                .padding(top = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = context.getString(R.string.developer_letter_content),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.End)
                .padding(top = 12.dp)
        ) {
            Text(context.getString(R.string.ok))
        }
    }
}
