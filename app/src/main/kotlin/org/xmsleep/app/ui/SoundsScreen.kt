package org.xmsleep.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import org.xmsleep.app.R
import org.xmsleep.app.preferences.PreferencesManager
import org.xmsleep.app.audio.AudioManager
import org.xmsleep.app.timer.TimerManager
import org.xmsleep.app.i18n.LanguageManager
import org.xmsleep.app.update.UpdateViewModel
import org.xmsleep.app.update.UpdateState
import org.xmsleep.app.update.UpdateDialog
import org.xmsleep.app.weather.WeatherData
import org.xmsleep.app.weather.WeatherSoundMapper
import org.xmsleep.app.utils.Logger
import org.xmsleep.app.ui.viewmodel.SoundsViewModel
import org.xmsleep.app.ui.components.FrostedPopup
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle



@Composable
fun SoundsScreen(
    modifier: Modifier = Modifier,
    hideAnimation: Boolean = false,
    backgroundSelection: BackgroundSelection = BackgroundSelection.None,
    onBackgroundSelectionChange: (BackgroundSelection) -> Unit = {},
    columnsCount: Int = 2,
    onColumnsCountChange: (Int) -> Unit = {},
    presetList: List<org.xmsleep.app.preferences.PresetPrefs.PresetEntry> = emptyList(),
    onPresetListChange: (List<org.xmsleep.app.preferences.PresetPrefs.PresetEntry>) -> Unit = {},
    presetSoundsMap: Map<Int, MutableSet<AudioManager.Sound>> = emptyMap(),
    pinnedSounds: MutableState<MutableSet<AudioManager.Sound>>,
    activePreset: Int = 1,
    onActivePresetChange: (Int) -> Unit = {},
    hasAnyPresetItems: Boolean = false,
    onNavigateToFlipClock: () -> Unit = {},
    onScrollDetected: () -> Unit = {},
    onQuickPlayExpand: () -> Unit = {},
    onShowDeveloperLetter: () -> Unit = {},
    updateViewModel: UpdateViewModel? = null,
    hazeState: dev.chrisbanes.haze.HazeState? = null,
    contentAlpha: Float = 1f,
    soundsViewModel: SoundsViewModel = viewModel()
) {
    var showPresetDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val audioManager = remember { AudioManager.getInstance() }
    val timerManager = remember { TimerManager.getInstance() }
    val resourceManager = remember { org.xmsleep.app.audio.AudioResourceManager.getInstance(context) }
    val cacheManager = remember { org.xmsleep.app.audio.AudioCacheManager.getInstance(context) }
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    
    // 更新相关状态
    val updateState by (updateViewModel?.updateState ?: MutableStateFlow(UpdateState.Idle)).collectAsStateWithLifecycle()
    var showUpdateDialog by remember { mutableStateOf(false) }
    
    // 判断是否显示更新图标（有新版本或已下载但未安装）
    val showUpdateIcon = remember(updateState) {
        updateState is UpdateState.HasUpdate || updateState is UpdateState.Downloaded
    }
    
    // 各声音的播放状态
    val playingStates = remember { mutableStateMapOf<AudioManager.Sound, Boolean>() }
    
    // 追踪每个声音是从哪个预设播放的（用于在预设弹窗中只显示当前预设的播放状态）
    val soundPlayingPreset = remember { mutableStateMapOf<AudioManager.Sound, Int>() }
    
    // 远程音频相关状态
    var remoteSounds by remember { mutableStateOf<List<org.xmsleep.app.audio.model.SoundMetadata>>(emptyList()) }
    val remotePinnedState = remember(activePreset) {
        mutableStateOf(org.xmsleep.app.preferences.PreferencesManager.getPresetRemotePinned(context, activePreset).toMutableSet())
    }
    var remotePinned by remotePinnedState
    
    // 监听 activePreset 变化，重新加载对应的远程音频固定状态
    LaunchedEffect(activePreset) {
        val newPinned = org.xmsleep.app.preferences.PreferencesManager.getPresetRemotePinned(context, activePreset).toMutableSet()
        remotePinned = newPinned
        Logger.d("SoundsScreen", "切换到预设 $activePreset，远程固定音频数量: ${newPinned.size}")
    }
    val downloadingSoundsState = remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    var downloadingSounds by downloadingSoundsState
    val playingRemoteSoundsState = remember { mutableStateOf<Set<String>>(emptySet()) }
    var playingRemoteSounds by playingRemoteSoundsState
    
    // 加载远程音频列表
    LaunchedEffect(Unit) {
        try {
            val sounds = resourceManager.getRemoteSounds()
            remoteSounds = sounds
        } catch (e: Exception) {
            Logger.e("SoundsScreen", "加载远程音频失败: ${e.message}")
        }
    }
    
    // 天气智能推荐状态
    var weatherEnabled by remember { mutableStateOf(WeatherSoundMapper.isEnabled(context)) }
    var currentWeather by remember { mutableStateOf<WeatherData?>(null) }
    
    // 使用 ViewModel 的响应式状态替代轮询
    LaunchedEffect(Unit) {
        soundsViewModel.weatherEnabled.collect { enabled ->
            weatherEnabled = enabled
            if (!enabled) {
                currentWeather = null
            }
        }
    }
    
    // 天气数据获取（首次加载）
    LaunchedEffect(weatherEnabled) {
        if (!weatherEnabled) {
            currentWeather = null
            return@LaunchedEffect
        }

        // 先尝试加载上次缓存的天气（立即显示，不依赖网络）
        val lastWeather = WeatherSoundMapper.getLastWeather(context)
        if (lastWeather != null) {
            currentWeather = lastWeather
        }

        // 若缓存有效，直接展示缓存，刷新交给下面的定期任务，避免首屏卡在请求上
        if (WeatherSoundMapper.isWeatherCacheValid(context)) return@LaunchedEffect

        // 缓存过期：后台静默刷新，失败时继续显示旧缓存（绝不清空）
        launch {
            fetchAndRefreshWeather(context)?.let { currentWeather = it }
        }
    }

    // 定期刷新天气数据（每10分钟），带错误退避
    LaunchedEffect(weatherEnabled) {
        if (!weatherEnabled) return@LaunchedEffect
        var consecutiveFailures = 0
        while (true) {
            // 错误退避：连续失败时逐步增加间隔（最多30分钟）
            val baseInterval = 10 * 60 * 1000L // 10分钟
            val backoff = minOf(consecutiveFailures * 5 * 60 * 1000L, 30 * 60 * 1000L)
            delay(baseInterval + backoff)

            val result = fetchAndRefreshWeather(context)
            if (result != null) {
                currentWeather = result
                consecutiveFailures = 0
            } else {
                consecutiveFailures++
            }
        }
    }
    
    // 监听远程音频置顶状态变化（使用 ViewModel 的响应式状态）
    LaunchedEffect(activePreset) {
        soundsViewModel.updatePresetRemotePinned(activePreset)
    }
    LaunchedEffect(Unit) {
        soundsViewModel.presetRemotePinned.collect { pinned ->
            remotePinned = pinned.toMutableSet()
        }
    }
    
    // 倒计时相关状态
    val isTimerActive by timerManager.isTimerActive.collectAsStateWithLifecycle()
    val timeLeftMillis by timerManager.timeLeftMillis.collectAsStateWithLifecycle()
    var showTimerDialog by remember { mutableStateOf(false) }
    
    // 检查是否有声音在播放
    val hasPlayingSound = remember {
        derivedStateOf {
            playingStates.values.any { it }
        }
    }.value
    
    // 14个声音模块的数据（使用字符串资源以支持语言切换）
    // 使用 configuration.locales 作为依赖，确保语言切换时重新创建
    val soundItems = remember(colorScheme, configuration.locales) {
        buildSoundItems(context, colorScheme)
    }
    
    // 初始化状态（只读取状态，不停止播放）
    LaunchedEffect(Unit) {
        // 初始化播放状态为实际播放状态
        soundItems.forEach { item ->
            playingStates[item.sound] = audioManager.isPlayingSound(item.sound)
        }
    }
    
    // 使用 ViewModel 的响应式状态替代本地播放状态轮询
    LaunchedEffect(Unit) {
        soundsViewModel.playingStates.collect { states ->
            states.forEach { (sound, isPlaying) ->
                if (playingStates[sound] != isPlaying) {
                    playingStates[sound] = isPlaying
                }
            }
        }
    }
    
    // 检查是否有任何声音在播放（使用 ViewModel 的响应式状态）
    var hasAnyPlayingSounds by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        soundsViewModel.hasAnyPlayingSounds.collect { hasPlaying ->
            hasAnyPlayingSounds = hasPlaying
            
            // 如果没有声音在播放且倒计时是激活状态，自动取消倒计时
            // 注意：临时暂停（拔耳机、媒体面板暂停）时不能取消，否则重新播放后倒计时会丢失
            if (!hasPlaying && isTimerActive && !audioManager.isPausedState) {
                timerManager.cancelTimer()
            }
        }
    }
    
    // 倒计时监听器
    val timerListener = remember {
        object : TimerManager.TimerListener {
            override fun onTimerTick(timeLeftMillis: Long) {
                // 状态已通过StateFlow更新，这里不需要额外操作
            }
            
            override fun onTimerFinished(durationMinutes: Int) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    try {
                        // 定时到点：淡出 30 秒后停止，避免突然中断
                        audioManager.fadeOutAndStopAll()

                        // 淡出期间先提示用户
                        android.widget.Toast.makeText(context, context.getString(R.string.countdown_ended_stopped), android.widget.Toast.LENGTH_SHORT).show()

                        // 淡出完成后更新所有播放状态
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            // 再次检查并强制停止任何仍在播放的声音
                            val stillPlaying = audioManager.hasAnyPlayingSounds()
                            if (stillPlaying) {
                                Logger.w("SoundsScreen", "倒计时结束后仍有声音在播放，进行二次停止")
                                audioManager.stopAllSounds()
                            }
                            // 更新UI状态
                            soundItems.forEach { item ->
                                playingStates[item.sound] = false
                            }
                            playingRemoteSounds = emptySet()
                        }, 32_000) // 等淡出完成后同步UI状态
                    } catch (e: Exception) {
                        Logger.e("SoundsScreen", "倒计时结束处理失败: ${e.message}", e)
                        // 即使出错也要尝试停止
                        try {
                            audioManager.stopAllSounds()
                        } catch (ex: Exception) {
                            Logger.e("SoundsScreen", "二次停止失败: ${ex.message}")
                        }
                    }
                }
            }
            
            override fun onTimerCancelled() {
                // 倒计时被用户取消，不停止音频播放
                Logger.d("SoundsScreen", "倒计时已取消，继续播放")
                // 什么都不做，让音频继续播放
            }
        }
    }
    
    // 添加倒计时监听器
    DisposableEffect(Unit) {
        timerManager.addListener(timerListener)
        onDispose {
            timerManager.removeListener(timerListener)
        }
    }

    // 滚动状态（用于检测是否正在滚动）
    val builtInScrollState = rememberLazyGridState()
    
    // 默认区域编辑模式状态
    val isDefaultAreaEditModeState = remember { mutableStateOf(false) }
    var isDefaultAreaEditMode by isDefaultAreaEditModeState
    
    // 是否正在滚动
    val isScrolling = builtInScrollState.isScrollInProgress
    
    // 监听滚动状态，触发浮动按钮收缩
    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            onScrollDetected()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = contentAlpha } // 应用透明度
            .then(
                // 当透明度为0时，禁用所有点击事件（除了灯泡按钮）
                if (contentAlpha == 0f) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        // 顶部标题、深色模式切换按钮和收藏按钮（天气模式下隐藏）
        if (!weatherEnabled) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧：标题和治愈句子
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "XMSLEEP",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                // 治愈句子（根据时段随机显示，应用启动时生成，页面切换时不刷新）
                val healingQuote = remember { 
                    org.xmsleep.app.quote.HealingQuoteManager.getRandomQuote(context) 
                }
                Text(
                    text = healingQuote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onShowDeveloperLetter() }
                )
            }
            
            // 右侧：更新图标和收藏按钮
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 更新图标（有新版本时显示，带小红点）
                if (showUpdateIcon) {
                    Box {
                        IconButton(
                            onClick = { showUpdateDialog = true }
                        ) {
                            Icon(
                                imageVector = Icons.Default.SystemUpdate,
                                contentDescription = context.getString(R.string.software_update),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        // 小红点Badge - 调整到图标右上角
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .align(Alignment.TopEnd)
                                .offset(x = (-8).dp, y = 8.dp) // 调整位置到图标内部右上角
                                .background(
                                    color = MaterialTheme.colorScheme.error,
                                    shape = CircleShape
                                )
                        )
                    }
                }
                
                // 番茄时钟按钮
                IconButton(
                    onClick = { onNavigateToFlipClock() }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.nutrition_24px),
                        contentDescription = context.getString(R.string.tomato_timer_title),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        }
        
        // 快捷播放展开/收缩状态（提前定义，以便在Column中使用）
        // 应用启动时始终收起，不管之前的状态
        var isQuickPlayExpanded by remember { 
            mutableStateOf(false) 
        }
        
        // 协程作用域（用于在pointerInput中更新状态）
        val scope = rememberCoroutineScope()
        
        // 内置页面内容（使用Box包装以支持FAB对齐和底部弹出区域）
        Box(modifier = Modifier.fillMaxSize()) {
            // 实时获取默认卡片列表（当前预设）
            val defaultItems = remember(activePreset, pinnedSounds.value) {
                soundItems.filter { pinnedSounds.value.contains(it.sound) }
            }
            
            // 实时获取远程音频置顶列表（当前预设）
            val defaultRemoteSounds = remember(activePreset, remoteSounds, remotePinned) {
                remoteSounds.filter { remotePinned.contains(it.id) }
            }
            
            // 只要任何预设有内容，预设模块就始终显示，让用户可以自由切换预设
            val hasDefaultItems = hasAnyPresetItems
            
            // 当默认区域没有内容时，自动退出编辑模式
            LaunchedEffect(defaultItems.isEmpty()) {
                if (defaultItems.isEmpty()) {
                    isDefaultAreaEditMode = false
                }
            }
            
            Column(
                modifier = Modifier
                    .fillMaxSize()
            ) {
                // 天气智能推荐卡片（天气模式下居中显示）
                if (weatherEnabled) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        WeatherCard(
                            currentWeather = currentWeather,
                            remoteSounds = remoteSounds,
                            context = context,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            onQuoteClick = onShowDeveloperLetter
                        )
                        
                        // 更新图标 + 预设按钮（天气模式下右上角显示）
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (showUpdateIcon) {
                                    Box {
                                        IconButton(
                                            onClick = { showUpdateDialog = true }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SystemUpdate,
                                                contentDescription = context.getString(R.string.software_update),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        // 小红点Badge
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .align(Alignment.TopEnd)
                                                .offset(x = (-8).dp, y = 8.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.error,
                                                    shape = CircleShape
                                                )
                                        )
                                    }
                                }
                                if (hasAnyPresetItems) {
                                    IconButton(
                                        onClick = { showPresetDialog = true }
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.grass_24px),
                                            contentDescription = context.getString(R.string.preset),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                
                                // 番茄时钟按钮
                                IconButton(
                                    onClick = { onNavigateToFlipClock() }
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.nutrition_24px),
                                        contentDescription = context.getString(R.string.tomato_timer_title),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
                
                // 标题和布局切换按钮 + 内置声音内容（天气模式下隐藏）
                if (!weatherEnabled) {
                // 标题和布局切换按钮（独立一行）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 标题区域
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = context.getString(R.string.white_noise_cards),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    
                    // 右侧按钮区域：预设按钮 + 布局切换按钮
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 预设按钮（只在有预设内容时显示，且天气推荐未开启）
                        if (hasAnyPresetItems && !weatherEnabled) {
                            IconButton(
                                onClick = { showPresetDialog = true } // 显示弹窗
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.grass_24px),
                                    contentDescription = context.getString(R.string.preset),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        
                        // 布局切换按钮（2列/3列/滑动）
                        IconButton(
                            onClick = { 
                                // 点击布局切换按钮时退出编辑模式
                                isDefaultAreaEditMode = false
                                // 循环切换：2 -> 3 -> 1 -> 2
                                val newCount = when (columnsCount) {
                                    2 -> 3
                                    3 -> 1
                                    else -> 2
                                }
                                onColumnsCountChange(newCount)
                            }
                        ) {
                            // 线性风格图标
                            val iconPainter = when (columnsCount) {
                                1 -> rememberVectorPainter(Icons.Outlined.ViewAgenda)
                                2 -> painterResource(R.drawable.grid_2col_24px)
                                else -> painterResource(R.drawable.view_apps_24px)
                            }
                            Icon(
                                painter = iconPainter,
                                contentDescription = when (columnsCount) {
                                    1 -> context.getString(R.string.switch_to_slide_layout)
                                    2 -> context.getString(R.string.switch_to_3_columns)
                                    else -> context.getString(R.string.switch_to_2_columns)
                                },
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            
            // 内置声音内容
            BuiltInSoundsContent(
                soundItems = soundItems,
                playingStates = playingStates,
                audioManager = audioManager,
                context = context,
                hideAnimation = hideAnimation,
                columnsCount = columnsCount,
                pinnedSounds = pinnedSounds,
                scrollState = builtInScrollState,
                onEditModeReset = { isDefaultAreaEditMode = false },
                onPinnedChange = { sound, isPinned ->
                    // 已在 onSoundPinChange 中处理，这里直接传递同样的逻辑
                    val currentSet = pinnedSounds.value.toMutableSet()
                    if (isPinned) {
                        val totalPinned = currentSet.size + remotePinned.size
                        if (totalPinned >= 10) {
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.preset_max_reached),
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            currentSet.add(sound)
                            pinnedSounds.value = currentSet
                            playingStates[sound] = audioManager.isPlayingSound(sound)
                        }
                    } else {
                        currentSet.remove(sound)
                        pinnedSounds.value = currentSet
                    }
                }
            )
        } // end if (!weatherEnabled || currentWeather == null) - 内置声音模块
        }
        
        // 实时检测快捷播放的播放状态（使用 ViewModel 的响应式状态）
        var defaultAreaSoundsPlaying by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            soundsViewModel.defaultAreaSoundsPlaying.collect { playing ->
                defaultAreaSoundsPlaying = playing
            }
        }
        LaunchedEffect(activePreset, pinnedSounds.value, defaultRemoteSounds) {
            soundsViewModel.updatePinnedSounds(pinnedSounds.value.toSet())
            soundsViewModel.updateDefaultRemoteSounds(defaultRemoteSounds)
        }
        
        // 预设弹窗
        if (showPresetDialog && hasDefaultItems) {
            PresetManagementDialog(
                onDismiss = { showPresetDialog = false; isDefaultAreaEditMode = false },
                isDefaultAreaEditMode = isDefaultAreaEditModeState,
                soundItems = soundItems,
                pinnedSounds = pinnedSounds,
                playingStates = playingStates,
                soundPlayingPreset = soundPlayingPreset,
                activePreset = activePreset,
                onActivePresetChange = onActivePresetChange,
                presetList = presetList,
                onPresetListChange = onPresetListChange,
                defaultRemoteSounds = defaultRemoteSounds,
                remotePinned = remotePinnedState,
                downloadingSounds = downloadingSoundsState,
                playingRemoteSounds = playingRemoteSoundsState,
                defaultAreaSoundsPlaying = defaultAreaSoundsPlaying
            )
        }
        
        // 倒计时FAB（滚动时滑出到边缘外）
        val timerFABOffsetX by animateDpAsState(
            targetValue = if (!isScrolling) 0.dp else 60.dp,
            animationSpec = tween(durationMillis = 300),
            label = "timerFABOffsetX"
        )
        
        // 预设播放FAB的偏移动画（滚动时滑出到边缘外）
        val presetPlayFABOffsetX by animateDpAsState(
            targetValue = if (!isScrolling) 0.dp else 60.dp,
            animationSpec = tween(durationMillis = 300),
            label = "presetPlayFABOffsetX"
        )
        
        // 底部导航栏高度（调整后的避让高度）
        val bottomNavBarHeight = 50.dp
        
        // 预设播放FAB的底部间距（在倒计时FAB上方，距离底部导航栏88dp）
        val presetPlayFABBottomPadding by animateDpAsState(
            targetValue = if (hasDefaultItems) {
                bottomNavBarHeight + 88.dp // 距离底部导航栏88dp（补偿底部导航栏上移）
            } else {
                0.dp // 没有预设时不显示
            },
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            label = "presetPlayFABBottomPadding"
        )
        
        // 倒计时FAB的底部间距
        val timerFABBottomPadding by animateDpAsState(
            targetValue = if (hasDefaultItems) {
                // 有预设时：在预设播放FAB下方，间隔16dp
                bottomNavBarHeight + 88.dp + 56.dp + 16.dp
            } else {
                // 没有预设时：距离底部导航栏88dp
                bottomNavBarHeight + 88.dp
            },
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            label = "timerFABBottomPadding"
        )
        
        // 预设播放FAB（只在有预设音频时显示，位于倒计时FAB上方）
        if (hasDefaultItems) {
            PresetPlayFAB(
                isPlaying = defaultAreaSoundsPlaying,
                onClick = {
                    if (defaultAreaSoundsPlaying) {
                        // 暂停所有快捷播放的声音（本地和远程）
                        pinnedSounds.value.forEach { sound ->
                            if (audioManager.isPlayingSound(sound)) {
                                audioManager.pauseSound(sound)
                                playingStates[sound] = false
                                soundPlayingPreset.remove(sound)
                            }
                        }
                        defaultRemoteSounds.forEach { sound ->
                            if (audioManager.isPlayingRemoteSound(sound.id)) {
                                audioManager.pauseRemoteSound(sound.id)
                            }
                        }
                    } else {
                        // 播放所有快捷播放的声音（本地和远程）
                        pinnedSounds.value.forEach { sound ->
                            if (!audioManager.isPlayingSound(sound)) {
                                soundPlayingPreset[sound] = activePreset // 记录从哪个预设播放
                                audioManager.playSound(context, sound)
                                // 立即更新状态，不延迟
                                playingStates[sound] = true
                            }
                        }
                        // 远程音频需要先下载，这里只播放已缓存的
                        scope.launch {
                            defaultRemoteSounds.filter { remotePinned.contains(it.id) }.forEach { sound ->
                                if (!audioManager.isPlayingRemoteSound(sound.id)) {
                                    val uri = resourceManager.getSoundUri(sound)
                                    if (uri != null) {
                                        audioManager.playRemoteSound(context, sound, uri)
                                    }
                                }
                            }
                        }
                        
                        // 检查是否设置了自动倒计时
                        val autoCountdownMinutes = org.xmsleep.app.preferences.PreferencesManager.getAutoCountdownMinutes(context)
                        if (autoCountdownMinutes > 0) {
                            // 自动启动倒计时
                            scope.launch {
                                delay(500) // 等待声音开始播放
                                timerManager.startTimer(autoCountdownMinutes)
                            }
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = presetPlayFABBottomPadding, end = 16.dp)
                    .offset { IntOffset(presetPlayFABOffsetX.roundToPx(), 0) }
            )
        }
        
        TimerFAB(
            isTimerActive = isTimerActive,
            timeLeftMillis = timeLeftMillis,
            onClick = { showTimerDialog = true },
            enabled = hasAnyPlayingSounds, // 只有在有声音播放时才可点击
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = timerFABBottomPadding, end = 16.dp)
                .offset { IntOffset(timerFABOffsetX.roundToPx(), 0) }
        )
    }
    }
    
    // 倒计时设置对话框
    FrostedPopup(visible = showTimerDialog) {
        TimerDialog(
            onDismiss = { showTimerDialog = false },
            onTimerSet = { minutes ->
                if (minutes > 0) {
                    // 只有在有声音播放时才允许设置倒计时
                    val hasPlaying = audioManager.hasAnyPlayingSounds()
                    if (hasPlaying) {
                        timerManager.startTimer(minutes)
                        android.widget.Toast.makeText(context, context.resources.getQuantityString(R.plurals.countdown_set_minutes, minutes, minutes), android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        android.widget.Toast.makeText(context, context.getString(R.string.please_play_sound_before_timer), android.widget.Toast.LENGTH_SHORT).show()
                    }
                } else {
                    timerManager.cancelTimer()
                    android.widget.Toast.makeText(context, context.getString(R.string.countdown_cancelled), android.widget.Toast.LENGTH_SHORT).show()
                }
                showTimerDialog = false
            },
            currentTimerMinutes = if (isTimerActive) timerManager.getCurrentTimerMinutes() else 0
        )
    }
    
    // 更新对话框
    if (showUpdateDialog && updateViewModel != null) {
        val currentLanguage = org.xmsleep.app.i18n.LanguageManager.getCurrentLanguage(context)
        UpdateDialog(
            onDismiss = { showUpdateDialog = false },
            updateViewModel = updateViewModel,
            currentLanguage = currentLanguage
        )
    }
}
