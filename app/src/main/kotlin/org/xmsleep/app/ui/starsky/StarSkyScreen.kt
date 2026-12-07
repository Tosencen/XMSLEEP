package org.xmsleep.app.ui.starsky

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.*
import org.xmsleep.app.ui.components.FrostedPopup
import org.xmsleep.app.ui.components.FrostedGlassSheet
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.accompanist.swiperefresh.SwipeRefresh
import com.google.accompanist.swiperefresh.SwipeRefreshIndicator
import com.google.accompanist.swiperefresh.rememberSwipeRefreshState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.xmsleep.app.R
import androidx.compose.ui.res.stringResource
import org.xmsleep.app.quote.DailyImageProvider
import org.xmsleep.app.utils.Logger

/**
 * 星空页面 - 远程音频浏览和管理
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StarSkyScreen(
    modifier: Modifier = Modifier,
    activePreset: Int = 1,
    onScrollDetected: () -> Unit = {},
    onNavigateToLocalAudio: () -> Unit = {},
    importAudioLauncher: androidx.activity.compose.ManagedActivityResultLauncher<Array<String>, List<Uri>>? = null,
    pendingImportUris: List<Uri> = emptyList(),
    onPendingImportUrisConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    
    // 获取当前语言（不使用remember，确保语言切换后能更新）
    val currentLanguage = org.xmsleep.app.i18n.LanguageManager.getCurrentLanguage(context)
    val audioManager = remember { 
        org.xmsleep.app.audio.AudioManager.getInstance() 
    }
    val cacheManager = remember { 
        org.xmsleep.app.audio.AudioCacheManager.getInstance(context) 
    }
    val resourceManager = remember { 
        org.xmsleep.app.audio.AudioResourceManager.getInstance(context) 
    }
    
    // 状态 - 初始化时从缓存加载，避免切换tab时重复加载
    val initialCachedManifest = remember { resourceManager.getCachedManifest() }
    var remoteSounds by remember { 
        mutableStateOf(initialCachedManifest?.sounds ?: emptyList())
    }
    var remoteCategories by remember { 
        mutableStateOf(initialCachedManifest?.categories ?: emptyList())
    }
    
    // 获取分类显示名称的辅助函数
    fun getCategoryDisplayName(categoryId: String): String {
        val category = remoteCategories.find { it.id == categoryId }
        if (category != null) {
            return category.getLocalizedName(currentLanguage)
        }
        
        // 如果找不到分类，使用后备映射（确保不会显示英文）
        val fallbackMap = mapOf(
            "nature" to when (currentLanguage) {
                org.xmsleep.app.i18n.LanguageManager.Language.TRADITIONAL_CHINESE -> "自然"
                org.xmsleep.app.i18n.LanguageManager.Language.ENGLISH -> "Nature"
                org.xmsleep.app.i18n.LanguageManager.Language.KOREAN -> "자연"
                org.xmsleep.app.i18n.LanguageManager.Language.JAPANESE -> "自然"
                org.xmsleep.app.i18n.LanguageManager.Language.RUSSIAN -> "Природа"
                else -> "自然"
            },
            "rain" to when (currentLanguage) {
                org.xmsleep.app.i18n.LanguageManager.Language.TRADITIONAL_CHINESE -> "雨聲"
                org.xmsleep.app.i18n.LanguageManager.Language.ENGLISH -> "Rain"
                org.xmsleep.app.i18n.LanguageManager.Language.KOREAN -> "비"
                org.xmsleep.app.i18n.LanguageManager.Language.JAPANESE -> "雨"
                org.xmsleep.app.i18n.LanguageManager.Language.RUSSIAN -> "Дождь"
                else -> "雨声"
            },
            "urban" to when (currentLanguage) {
                org.xmsleep.app.i18n.LanguageManager.Language.TRADITIONAL_CHINESE -> "城市"
                org.xmsleep.app.i18n.LanguageManager.Language.ENGLISH -> "Urban"
                org.xmsleep.app.i18n.LanguageManager.Language.KOREAN -> "도시"
                org.xmsleep.app.i18n.LanguageManager.Language.JAPANESE -> "都市"
                org.xmsleep.app.i18n.LanguageManager.Language.RUSSIAN -> "Город"
                else -> "城市"
            },
            "places" to when (currentLanguage) {
                org.xmsleep.app.i18n.LanguageManager.Language.TRADITIONAL_CHINESE -> "場所"
                org.xmsleep.app.i18n.LanguageManager.Language.ENGLISH -> "Places"
                org.xmsleep.app.i18n.LanguageManager.Language.KOREAN -> "장소"
                org.xmsleep.app.i18n.LanguageManager.Language.JAPANESE -> "場所"
                org.xmsleep.app.i18n.LanguageManager.Language.RUSSIAN -> "Места"
                else -> "场所"
            },
            "transport" to when (currentLanguage) {
                org.xmsleep.app.i18n.LanguageManager.Language.TRADITIONAL_CHINESE -> "交通"
                org.xmsleep.app.i18n.LanguageManager.Language.ENGLISH -> "Transport"
                org.xmsleep.app.i18n.LanguageManager.Language.KOREAN -> "교통"
                org.xmsleep.app.i18n.LanguageManager.Language.JAPANESE -> "交通"
                org.xmsleep.app.i18n.LanguageManager.Language.RUSSIAN -> "Транспорт"
                else -> "交通"
            },
            "things" to when (currentLanguage) {
                org.xmsleep.app.i18n.LanguageManager.Language.TRADITIONAL_CHINESE -> "物品"
                org.xmsleep.app.i18n.LanguageManager.Language.ENGLISH -> "Things"
                org.xmsleep.app.i18n.LanguageManager.Language.KOREAN -> "물건"
                org.xmsleep.app.i18n.LanguageManager.Language.JAPANESE -> "物"
                org.xmsleep.app.i18n.LanguageManager.Language.RUSSIAN -> "Предметы"
                else -> "物品"
            },
            "noise" to when (currentLanguage) {
                org.xmsleep.app.i18n.LanguageManager.Language.TRADITIONAL_CHINESE -> "噪音"
                org.xmsleep.app.i18n.LanguageManager.Language.ENGLISH -> "Noise"
                org.xmsleep.app.i18n.LanguageManager.Language.KOREAN -> "소음"
                org.xmsleep.app.i18n.LanguageManager.Language.JAPANESE -> "ノイズ"
                org.xmsleep.app.i18n.LanguageManager.Language.RUSSIAN -> "Шум"
                else -> "噪音"
            },
            "animals" to when (currentLanguage) {
                org.xmsleep.app.i18n.LanguageManager.Language.TRADITIONAL_CHINESE -> "動物"
                org.xmsleep.app.i18n.LanguageManager.Language.ENGLISH -> "Animals"
                org.xmsleep.app.i18n.LanguageManager.Language.KOREAN -> "동물"
                org.xmsleep.app.i18n.LanguageManager.Language.JAPANESE -> "動物"
                org.xmsleep.app.i18n.LanguageManager.Language.RUSSIAN -> "Животные"
                else -> "动物"
            },
        )
        
        return fallbackMap[categoryId] ?: categoryId
    }
    
    // 获取音频显示名称的辅助函数
    fun getSoundDisplayName(sound: org.xmsleep.app.audio.model.SoundMetadata): String {
        return sound.getLocalizedName(currentLanguage)
    }
    
    // 调试：记录5个问题音频的状态
    LaunchedEffect(remoteSounds) {
        val problemSounds = listOf("lake", "field", "guzheng", "guitar", "light-piano")
        problemSounds.forEach { id ->
            val sound = remoteSounds.find { it.id == id }
            if (sound != null) {
                Logger.d("StarSkyScreen", "✓ 找到音频 $id: category=${sound.category}, source=${sound.source}, url=${sound.remoteUrl}")
            } else {
                Logger.e("StarSkyScreen", "✗ 未找到音频 $id")
            }
        }
        Logger.d("StarSkyScreen", "当前音频总数: ${remoteSounds.size}")
    }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var downloadingSounds by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    var downloadingButNoProgress by remember { mutableStateOf<Set<String>>(emptySet()) } // 正在下载但还没有收到进度
    var playingSounds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var columnsCount by remember { 
        mutableIntStateOf(org.xmsleep.app.preferences.PreferencesManager.getStarSkyColumnsCount(context)) 
    }
    var showVolumeDialog by remember { mutableStateOf(false) }
    var selectedSoundForVolume by remember { mutableStateOf<org.xmsleep.app.audio.model.SoundMetadata?>(null) }
    var volume by remember { mutableStateOf(1f) }
    var remoteFavorites by remember { 
        mutableStateOf(org.xmsleep.app.preferences.PreferencesManager.getRemoteFavorites(context).toMutableSet()) 
    }
    var remotePinned by remember(activePreset) { 
        mutableStateOf(org.xmsleep.app.preferences.PreferencesManager.getPresetRemotePinned(context, activePreset).toMutableSet()) 
    }
    
    // 每日一言状态
    var showDailyQuoteDialog by remember { mutableStateOf(false) }
    var dailyQuote by remember { mutableStateOf<org.xmsleep.app.quote.Quote?>(null) }
    var isLoadingQuote by remember { mutableStateOf(false) }
    var dailyImageUrl by remember { mutableStateOf<String?>(null) }
    var dailyImageCopyright by remember { mutableStateOf<String?>(null) }
    
    // 存储管理弹窗
    var showStorageDialog by remember { mutableStateOf(false) }

    // ========== 导入音频（繁星「本地」分类） ==========
    val importedAudios by org.xmsleep.app.audio.ImportedAudioManager.audios.collectAsState()
    val importedPinnedIds by org.xmsleep.app.audio.ImportedAudioManager.pinnedIds.collectAsState()
    val importedPlayingStates by audioManager.importedPlayingStates.collectAsState()

    var importedGuideDismissed by remember {
        mutableStateOf(org.xmsleep.app.preferences.PreferencesManager.getImportedGuideDismissed(context))
    }
    var isImporting by remember { mutableStateOf(false) }
    var importProgressText by remember { mutableStateOf("") }
    var importProgress by remember { mutableStateOf(0f) }
    var importCancelRequested by remember { mutableStateOf(false) }
    var pendingImports by remember {
        mutableStateOf<List<org.xmsleep.app.audio.model.ImportedAudio>>(emptyList())
    }
    var pendingImportIndex by remember { mutableStateOf(0) }
    var editingImported by remember { mutableStateOf<org.xmsleep.app.audio.model.ImportedAudio?>(null) }
    var deletingImported by remember { mutableStateOf<org.xmsleep.app.audio.model.ImportedAudio?>(null) }
    var selectedImportedForVolume by remember {
        mutableStateOf<org.xmsleep.app.audio.model.ImportedAudio?>(null)
    }
    var importedVolume by remember { mutableStateOf(0.5f) }

    val importFailureMessage: (org.xmsleep.app.audio.ImportedAudioManager.ImportFailureReason) -> String = { reason ->
        when (reason) {
            org.xmsleep.app.audio.ImportedAudioManager.ImportFailureReason.UNSUPPORTED_FORMAT ->
                context.getString(R.string.imported_unsupported_format)
            org.xmsleep.app.audio.ImportedAudioManager.ImportFailureReason.FILE_TOO_LARGE ->
                context.getString(R.string.imported_file_too_large)
            org.xmsleep.app.audio.ImportedAudioManager.ImportFailureReason.INSUFFICIENT_SPACE ->
                context.getString(R.string.imported_insufficient_space)
            org.xmsleep.app.audio.ImportedAudioManager.ImportFailureReason.UNREADABLE ->
                context.getString(R.string.imported_unreadable)
            org.xmsleep.app.audio.ImportedAudioManager.ImportFailureReason.COPY_FAILED ->
                context.getString(R.string.imported_copy_failed)
            org.xmsleep.app.audio.ImportedAudioManager.ImportFailureReason.CANCELLED ->
                context.getString(R.string.imported_import_cancelled)
        }
    }

    // 复制 + 解析，成功后进入确认弹窗（尚未入库）
    fun startImport(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val remaining = org.xmsleep.app.audio.ImportedAudioManager.remainingSlots()
        if (remaining <= 0) {
            Toast.makeText(context, context.getString(R.string.imported_limit_reached), Toast.LENGTH_SHORT).show()
            return
        }
        if (uris.size > remaining) {
            Toast.makeText(context, context.getString(R.string.imported_count_limit), Toast.LENGTH_SHORT).show()
        }
        val targets = uris.take(remaining)
        importCancelRequested = false
        scope.launch {
            isImporting = true
            val staged = mutableListOf<org.xmsleep.app.audio.model.ImportedAudio>()
            var failed = 0
            try {
            for (index in targets.indices) {
                if (importCancelRequested) break
                val uri = targets[index]
                importProgressText = "${context.getString(R.string.imported_importing)} ${index + 1}/${targets.size}"
                importProgress = 0f
                when (val outcome = org.xmsleep.app.audio.ImportedAudioManager.stageFromUri(
                    context,
                    uri,
                    onProgress = { importProgress = it },
                    isCancelled = { importCancelRequested }
                )) {
                    is org.xmsleep.app.audio.ImportedAudioManager.ImportOutcome.Success -> {
                        staged.add(
                            outcome.audio.copy(
                                iconKey = guessImportedIconKey(outcome.audio.originalName)
                            )
                        )
                    }
                    is org.xmsleep.app.audio.ImportedAudioManager.ImportOutcome.Failure -> {
                        if (outcome.reason ==
                            org.xmsleep.app.audio.ImportedAudioManager.ImportFailureReason.CANCELLED
                        ) {
                            break
                        }
                        failed++
                        Toast.makeText(
                            context,
                            importFailureMessage(outcome.reason),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // 页面销毁/切屏导致协程取消：清理已暂存但未入库的副本，避免留下孤儿文件
                staged.forEach { org.xmsleep.app.audio.ImportedAudioManager.discard(context, it) }
                throw e
            } finally {
                isImporting = false
            }
            if (importCancelRequested) {
                // 取消导入：清理已复制但未入库的副本
                staged.forEach { org.xmsleep.app.audio.ImportedAudioManager.discard(context, it) }
                Toast.makeText(
                    context,
                    context.getString(R.string.imported_import_cancelled),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            if (failed > 0 || staged.isNotEmpty()) {
                Toast.makeText(
                    context,
                    context.getString(R.string.imported_import_summary, staged.size, failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
            if (staged.isEmpty()) return@launch
            pendingImports = staged
            pendingImportIndex = 0
        }
    }

    fun advancePendingImport() {
        if (pendingImportIndex + 1 < pendingImports.size) {
            pendingImportIndex += 1
        } else {
            pendingImports = emptyList()
            pendingImportIndex = 0
        }
    }

    // 接收 Activity 层文件选择器返回的 Uri
    LaunchedEffect(pendingImportUris) {
        if (pendingImportUris.isNotEmpty()) {
            val uris = pendingImportUris
            onPendingImportUrisConsumed()
            startImport(uris)
        }
    }

    fun launchImportPicker() {
        val launcher = importAudioLauncher
        if (launcher == null) {
            Logger.w("StarSkyScreen", "未提供文件选择器 launcher，导入入口不可用")
            return
        }
        if (org.xmsleep.app.audio.ImportedAudioManager.isFull()) {
            Toast.makeText(context, context.getString(R.string.imported_limit_reached), Toast.LENGTH_SHORT).show()
        } else {
            launcher.launch(arrayOf("audio/*"))
        }
    }

    fun toggleImportedPlayback(audio: org.xmsleep.app.audio.model.ImportedAudio) {
        if (audioManager.isPlayingImportedSound(audio.id)) {
            audioManager.pauseImportedSound(audio.id)
        } else {
            audioManager.playImportedSound(context, audio)
        }
    }

    fun toggleImportedPin(audio: org.xmsleep.app.audio.model.ImportedAudio) {
        val pinned = importedPinnedIds.contains(audio.id)
        if (!pinned && importedPinnedIds.size >= org.xmsleep.app.audio.ImportedAudioManager.MAX_PINNED) {
            Toast.makeText(context, context.getString(R.string.imported_pin_limit), Toast.LENGTH_SHORT).show()
            return
        }
        org.xmsleep.app.audio.ImportedAudioManager.setPinned(context, audio.id, !pinned)
    }
    
    // 下拉刷新状态
    var isRefreshing by remember { mutableStateOf(false) }
    @Suppress("DEPRECATION")
    val swipeRefreshState = rememberSwipeRefreshState(isRefreshing)
    
    // 调试模式：记录加载日志
    var debugLogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var showDebugPanel by remember { mutableStateOf(false) }
    
    // 添加调试日志的辅助函数
    val addDebugLog: (String) -> Unit = { message ->
        val timestamp = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date())
        debugLogs = debugLogs + "[$timestamp] $message"
    }
    
    // 刷新函数
    val refreshData: () -> Unit = {
        scope.launch {
            isRefreshing = true
            addDebugLog("→ 用户触发下拉刷新...")
            try {
                val manifest = resourceManager.refreshRemoteManifest().getOrNull()
                if (manifest != null) {
                    remoteSounds = manifest.sounds
                    remoteCategories = manifest.categories
                    addDebugLog("✓ 刷新成功，分类数: ${manifest.categories.size}，音频数: ${manifest.sounds.size}")
                    Toast.makeText(context, context.getString(R.string.refresh_success), Toast.LENGTH_SHORT).show()
                } else {
                    addDebugLog("⚠ 刷新返回 null")
                    Toast.makeText(context, context.getString(R.string.refresh_failed), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                addDebugLog("✗ 刷新失败: ${e.message}")
                Toast.makeText(context, context.getString(R.string.refresh_failed) + ": ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                isRefreshing = false
            }
        }
    }
    
    // 监听 activePreset 变化，重新加载对应的远程音频固定状态
    LaunchedEffect(activePreset) {
        val newPinned = org.xmsleep.app.preferences.PreferencesManager.getPresetRemotePinned(context, activePreset).toMutableSet()
        remotePinned = newPinned
        Logger.d("StarSkyScreen", "切换到预设 $activePreset，远程固定音频数量: ${newPinned.size}")
    }
    
    
    // 监听播放状态变化
    // 原实现为 while(true) + delay(500) 轮询：每 500ms 遍历整个 remoteSounds 重新构造 Set，
    // 即使整夜状态毫无变化也持续唤醒协程做无效计算（助眠场景屏幕常亮，耗电可观）。
    // 改为直接订阅 remotePlayingStates 流：状态变化才计算，无变化零开销，且响应无 500ms 延迟。
    // 点击卡片时的乐观更新仍然有效——流是真实状态的权威来源，与原轮询"每 500ms 覆盖一次"语义等价。
    LaunchedEffect(remoteSounds) {
        audioManager.remotePlayingStates
            .map { states -> remoteSounds.filter { states[it.id] == true }.map { it.id }.toSet() }
            .distinctUntilChanged()
            .collect { playingSounds = it }
    }
    
    // 加载音频清单 - 优化：先显示缓存，后台刷新，避免重复加载
    LaunchedEffect(Unit) {
        // 如果已经有数据（从缓存初始化），不重新加载（避免切换tab时重复加载）
        if (remoteSounds.isNotEmpty() && remoteCategories.isNotEmpty()) {
            addDebugLog("✓ 已有缓存数据，跳过加载，直接后台刷新")
            Logger.d("StarSkyScreen", "已有缓存数据，跳过加载，直接后台刷新")
            // 有缓存数据，立即静默刷新（确保数据完整性，避免卡片延迟出现）
            try {
                addDebugLog("→ 开始后台刷新...")
                val refreshedManifest = resourceManager.refreshRemoteManifest().getOrNull()
                if (refreshedManifest != null) {
                    remoteSounds = refreshedManifest.sounds
                    remoteCategories = refreshedManifest.categories
                    addDebugLog("✓ 后台刷新成功，分类数: ${refreshedManifest.categories.size}，音频数: ${refreshedManifest.sounds.size}")
                    Logger.d("StarSkyScreen", "后台刷新清单成功，分类数量: ${refreshedManifest.categories.size}")
                }
            } catch (e: Exception) {
                // 后台刷新失败不影响显示
                addDebugLog("✗ 后台刷新失败: ${e.message}")
                Logger.e("StarSkyScreen", "后台刷新音频清单失败: ${e.message}")
            }
            return@LaunchedEffect
        }
        
        // 没有缓存数据，需要加载
        addDebugLog("→ 开始加载音频清单...")
        errorMessage = null
        
        // 第一步：先尝试从缓存加载（同步，快速），立即显示（不显示加载状态）
        val cachedManifest = resourceManager.getCachedManifest()
        if (cachedManifest != null) {
            remoteSounds = cachedManifest.sounds
            remoteCategories = cachedManifest.categories
            addDebugLog("✓ 从本地缓存加载，分类数: ${cachedManifest.categories.size}，音频数: ${cachedManifest.sounds.size}")
            Logger.d("StarSkyScreen", "从缓存加载清单，分类数量: ${cachedManifest.categories.size}")
            isLoading = false // 有缓存数据，不显示加载状态
        } else {
            // 完全没有缓存，显示加载状态
            addDebugLog("ℹ 没有本地缓存，显示加载状态...")
            isLoading = true
        }
        
        // 第二步：后台刷新网络数据（不阻塞UI）
        if (remoteSounds.isEmpty()) {
            // 没有数据，立即刷新
            addDebugLog("→ 开始从网络加载...")
            try {
                val refreshedManifest = resourceManager.refreshRemoteManifest().getOrNull()
                if (refreshedManifest != null) {
                    remoteSounds = refreshedManifest.sounds
                    remoteCategories = refreshedManifest.categories
                    addDebugLog("✓ 网络加载成功，分类数: ${refreshedManifest.categories.size}，音频数: ${refreshedManifest.sounds.size}")
                    Logger.d("StarSkyScreen", "成功刷新清单，分类数量: ${refreshedManifest.categories.size}")
                } else {
                    // 刷新返回 null，说明可能有网络问题但不是异常
                    addDebugLog("⚠ 网络返回 null，尝试默认数据...")
                    Logger.w("StarSkyScreen", "刷新清单返回null，尝试使用默认数据")
                    val defaultSounds = resourceManager.getRemoteSounds()
                    if (defaultSounds.isNotEmpty()) {
                        remoteSounds = defaultSounds
                        addDebugLog("✓ 使用默认数据，音频数: ${defaultSounds.size}")
                        Logger.d("StarSkyScreen", "使用默认远程音频数据，数量: ${defaultSounds.size}")
                    }
                }
            } catch (e: Exception) {
                // 刷新失败，尝试使用默认数据
                addDebugLog("✗ 网络加载失败: ${e.javaClass.simpleName}: ${e.message}")
                Logger.e("StarSkyScreen", "刷新音频清单异常: ${e.message}")
                try {
                    addDebugLog("→ 尝试使用默认数据...")
                    val defaultSounds = resourceManager.getRemoteSounds()
                    if (defaultSounds.isNotEmpty()) {
                        remoteSounds = defaultSounds
                        addDebugLog("✓ 使用默认数据，音频数: ${defaultSounds.size}")
                        Logger.d("StarSkyScreen", "异常后使用默认远程音频数据，数量: ${defaultSounds.size}")
                    } else if (remoteSounds.isEmpty()) {
                        // 既没有缓存也没有默认数据，才显示错误
                        addDebugLog("✗ 加载完全失败！")
                        errorMessage = e.message
                    }
                } catch (ex: Exception) {
                    if (remoteSounds.isEmpty()) {
                        addDebugLog("✗ 加载完全失败: ${ex.message}")
                        errorMessage = ex.message
                    }
                }
            } finally {
                isLoading = false
            }
        } else {
            // 有数据，立即静默刷新（确保数据完整性，避免卡片延迟出现）
            addDebugLog("→ 后台刷新...")
            try {
                val refreshedManifest = resourceManager.refreshRemoteManifest().getOrNull()
                if (refreshedManifest != null) {
                    remoteSounds = refreshedManifest.sounds
                    remoteCategories = refreshedManifest.categories
                    addDebugLog("✓ 后台刷新成功")
                    Logger.d("StarSkyScreen", "后台刷新清单成功，分类数量: ${refreshedManifest.categories.size}")
                }
            } catch (e: Exception) {
                // 后台刷新失败不影响显示
                addDebugLog("⚠ 后台刷新失败（不影响显示）: ${e.message}")
                Logger.e("StarSkyScreen", "后台刷新音频清单失败: ${e.message}")
            }
        }
    }
    
    // 按分类分组
    val soundsByCategory = remember(remoteSounds) {
        remoteSounds.groupBy { it.category }
    }
    
    // 获取分类列表（使用分类ID，按照JSON中的order字段排序）
    val categoryIds = remember(remoteSounds, remoteCategories) {
        val categoryIdsFromSounds = remoteSounds.map { it.category }.distinct().toSet()
        // 优先使用 remoteCategories 中的 order 字段排序
        if (remoteCategories.isNotEmpty()) {
            val sorted = remoteCategories
                .filter { it.id in categoryIdsFromSounds }
                .sortedBy { it.order }
                .map { it.id }
            Logger.d("StarSkyScreen", "分类排序: ${sorted.joinToString { it }}")
            Logger.d("StarSkyScreen", "分类详情: ${remoteCategories.map { "${it.id}: order=${it.order}" }.joinToString()}")
            sorted
        } else {
            // 如果没有分类信息，使用字符串排序作为后备
            Logger.w("StarSkyScreen", "remoteCategories 为空，使用字符串排序")
            categoryIdsFromSounds.sorted()
        }
    }
    
    // 保存每个分类的滚动状态，使用 remember 确保 tab 切换时保留
    // 使用 Map 来存储每个分类的滚动状态，key 是分类 ID（null 表示"全部"）
    val listStates = remember { mutableMapOf<String?, LazyListState>() }
    val gridStates = remember { mutableMapOf<String?, LazyGridState>() }
    
    Box(
        modifier = modifier
            .fillMaxSize()
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
        // 标题栏（包含标题和操作按钮）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = context.getString(R.string.star_sky),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            
            // 右侧按钮组
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 每日一言按钮
                IconButton(
                    onClick = {
                        // 立即显示弹窗
                        showDailyQuoteDialog = true
                        isLoadingQuote = true
                        dailyQuote = null
                        dailyImageUrl = null
                        dailyImageCopyright = null

                        // 异步加载名句 + 每日一图（并行）
                        scope.launch {
                            try {
                                val quoteManager = org.xmsleep.app.quote.QuoteManager.getInstance(context)
                                val quoteDeferred = async { quoteManager.getTodayQuote() }
                                val imageDeferred = async { DailyImageProvider.getTodayImage(random = true) }
                                dailyQuote = quoteDeferred.await()
                                val img = imageDeferred.await()
                                dailyImageUrl = img?.url
                                dailyImageCopyright = img?.copyright
                            } catch (e: Exception) {
                                Toast.makeText(context, context.getString(R.string.load_quote_failed), Toast.LENGTH_SHORT).show()
                                showDailyQuoteDialog = false
                            } finally {
                                isLoadingQuote = false
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = stringResource(R.string.cd_daily_quote),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                
                // 文件夹图标（本地音频）
                IconButton(
                    onClick = onNavigateToLocalAudio
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = stringResource(R.string.cd_local_audio),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                
                // 存储管理图标
                IconButton(
                    onClick = { showStorageDialog = true }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Inventory2,
                        contentDescription = stringResource(R.string.cd_storage),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        
        // 调试面板
        if (showDebugPanel) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.debug_log_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        
                        // 复制按钮
                        TextButton(
                            onClick = {
                                val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                val clip = android.content.ClipData.newPlainText("调试日志", debugLogs.joinToString("\n"))
                                clipboardManager.setPrimaryClip(clip)
                                Toast.makeText(context, context.getString(R.string.log_copied_to_clipboard), Toast.LENGTH_SHORT).show()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_log),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.action_copy),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        debugLogs.takeLast(10).forEach { log ->
                            Text(
                                text = log,
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    log.contains("✓") -> MaterialTheme.colorScheme.primary
                                    log.contains("✗") -> MaterialTheme.colorScheme.error
                                    log.contains("⚠") -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = 9.sp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
        
        // 加载状态
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(context.getString(R.string.loading), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        // 错误状态
        else if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
        horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = context.getString(R.string.starsky_load_failed, errorMessage),
                        color = MaterialTheme.colorScheme.error
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                isLoading = true
                                errorMessage = null
                                try {
                                    val manifest = resourceManager.refreshRemoteManifest().getOrNull()
                                    if (manifest != null) {
                                        remoteSounds = manifest.sounds
                                        remoteCategories = manifest.categories
                                    } else {
                                        val sounds = resourceManager.getRemoteSounds()
                                        remoteSounds = sounds
                                    }
                                } catch (e: Exception) {
                                    errorMessage = e.message
                                } finally {
                                    isLoading = false
                                }
                            }
                        }
                    ) {
                        Text(context.getString(R.string.retry))
                    }
                }
            }
        }
        
        // 音频列表
        else if (remoteSounds.isNotEmpty() || importedAudios.isNotEmpty()) {
            @Suppress("DEPRECATION")
            SwipeRefresh(
                state = swipeRefreshState,
                onRefresh = refreshData,
                modifier = Modifier.weight(1f),
                indicator = { state, trigger ->
                    SwipeRefreshIndicator(
                        state = state,
                        refreshTriggerDistance = trigger,
                        contentColor = MaterialTheme.colorScheme.primary,
                        backgroundColor = MaterialTheme.colorScheme.surface
                    )
                }
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
            // 构建所有分类列表（包括"全部"与注入的「本地」Tab）
            val allCategories = remember(categoryIds) { listOf(null) + categoryIds + IMPORTED_CATEGORY_ID }
            
            // 使用PagerState来管理页面状态，实现左右滑动
            val initialPage = remember(allCategories) { 
                allCategories.indexOfFirst { it == selectedCategory }.coerceAtLeast(0) 
            }
            val pagerState = rememberPagerState(
                initialPage = initialPage,
                pageCount = { allCategories.size }
            )
            
            // 单向同步：Pager → selectedCategory。
            // 注意：Tab 点击与引导条跳转都直接操作 pagerState，不经过 selectedCategory；
            // 这里绝不能反向用 selectedCategory 驱动 Pager，否则会与当前页状态形成竞态，
            // 导致程序化跳转被拉回途经的分类（真机上表现为跳到「动物」）
            LaunchedEffect(pagerState.currentPage) {
                val newCategory = allCategories.getOrNull(pagerState.currentPage)
                if (newCategory != selectedCategory) {
                    selectedCategory = newCategory
                }
            }
            
            // 分类筛选 - 使用Tab Row样式（传统标签页样式）
            if (allCategories.isNotEmpty()) {
                ScrollableTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    modifier = Modifier
                        .fillMaxWidth(),
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    edgePadding = 0.dp,
                    divider = {},
                    indicator = { _ ->
                    }
                ) {
                    allCategories.forEachIndexed { index, categoryId ->
                        val selected = pagerState.currentPage == index
                        Tab(
                            selected = selected,
                            onClick = { 
                                scope.launch { 
                                    pagerState.animateScrollToPage(index) 
                                }
                            },
                            modifier = Modifier.padding(horizontal = 4.dp),
                            text = {
                                Box {
                                    Text(
                                        text = when {
                                            categoryId == null ->
                                                context.getString(R.string.all_categories)
                                            categoryId == IMPORTED_CATEGORY_ID ->
                                                context.getString(R.string.imported_category)
                                            else -> getCategoryDisplayName(categoryId)
                                        },
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = if (selected) 16.sp else 14.sp,
                                        color = if (selected) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    )
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 6.dp, y = (-4).dp)
                                                .size(8.dp)
                                                .border(1.5.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
            
            // 音频列表 - 使用HorizontalPager实现左右滑动
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
                beyondViewportPageCount = 1,
                pageSpacing = 0.dp
            ) { pageIndex ->
                val category = allCategories[pageIndex]
                if (category == null) {
                    // "全部"类别下，按分类分组显示
                    val soundsByCategory = remoteSounds.groupBy { it.category }
                    val sortedCategories = categoryIds.filter { soundsByCategory.containsKey(it) }
                    
                    // 使用 remember 配合分类 ID 作为 key，确保 tab 切换时保留滚动状态
                    // 直接从 Map 中获取或创建状态，由于 listStates 在 remember 中保存，状态会在 tab 切换时保留
                    val lazyListState = listStates.getOrPut(null) { rememberLazyListState() }
                    
                    // 监听滚动状态，触发浮动按钮收缩
                    LaunchedEffect(lazyListState.isScrollInProgress) {
                        if (lazyListState.isScrollInProgress) {
                            onScrollDetected()
                        }
                    }
                    
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 140.dp), // 增加底部 padding 避开底部导航栏
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                    // 首次引导条（一次性，关闭后不再出现）
                    if (!importedGuideDismissed) {
                        item(key = "imported_guide_banner") {
                            ImportedGuideBanner(
                                onClick = { launchImportPicker() },
                                onDismiss = {
                                    importedGuideDismissed = true
                                    org.xmsleep.app.preferences.PreferencesManager
                                        .saveImportedGuideDismissed(context, true)
                                    // 引导用户直达「本地」分类，让用户知道导入入口在哪
                                    // 直接跳转 Pager：currentPage 的监听会把 selectedCategory
                                    // 同步到「本地」，避免经过 selectedCategory 引发双向同步竞态
                                    val targetIndex = allCategories.indexOfFirst { it == IMPORTED_CATEGORY_ID }
                                    if (targetIndex >= 0) {
                                        scope.launch { pagerState.scrollToPage(targetIndex) }
                                    }
                                    scope.launch { lazyListState.scrollToItem(0) }
                                }
                            )
                        }
                    }

                    sortedCategories.forEach { categoryId ->
                        val categorySounds = soundsByCategory[categoryId] ?: emptyList()
                        if (categorySounds.isNotEmpty()) {
                            // 分类标题
                            item(key = "category_$categoryId") {
                                Text(
                                    text = getCategoryDisplayName(categoryId),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                            
                            // 该分类下的卡片网格（使用非Lazy Grid避免嵌套滚动）
                            item(key = "grid_$categoryId") {
                                val screenWidth = LocalConfiguration.current.screenWidthDp.dp
                                val horizontalPadding = 32.dp
                                val spacing = 12.dp * (columnsCount - 1)
                                val cardWidth = (screenWidth - horizontalPadding - spacing) / columnsCount
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    categorySounds.chunked(columnsCount).forEach { rowSounds ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            rowSounds.forEach { sound ->
                                                Box(
                                                    modifier = Modifier.width(cardWidth)
                                                ) {
                                                    RemoteSoundCard(
                        sound = sound,
                        displayName = getSoundDisplayName(sound),
                        isPlaying = playingSounds.contains(sound.id),
                        downloadProgress = downloadingSounds[sound.id],
                        isDownloadingButNoProgress = downloadingButNoProgress.contains(sound.id),
                        columnsCount = columnsCount,
                        isPinned = remotePinned.contains(sound.id),
                        onPinnedChange = { isPinned ->
                            val newSet = remotePinned.toMutableSet()
                            if (isPinned) {
                                // 检查音频是否已下载
                                val cachedFile = cacheManager.getCachedFile(sound.id)
                                if (cachedFile == null) {
                                    // 未下载，不允许置顶
                                    Toast.makeText(context, context.getString(R.string.must_download_before_pin), Toast.LENGTH_SHORT).show()
                                } else {
                                    // 检查是否已达到最大数量（10个远程音频）
                                    if (newSet.size >= 10) {
                                        Toast.makeText(context, context.getString(R.string.preset_max_reached), Toast.LENGTH_SHORT).show()
                                    } else {
                                        newSet.add(sound.id)
                                        remotePinned = newSet
                                        Logger.d("StarSkyScreen", "保存到预设 $activePreset: ${sound.id}")
                                        org.xmsleep.app.preferences.PreferencesManager.savePresetRemotePinned(context, activePreset, newSet)
                                    }
                                }
                            } else {
                                newSet.remove(sound.id)
                                remotePinned = newSet
                                org.xmsleep.app.preferences.PreferencesManager.savePresetRemotePinned(context, activePreset, newSet)
                            }
                        },
                        onCardClick = {
                            scope.launch {
                                try {
                                    // 首先检查是否正在播放，如果正在播放则停止播放
                                    val currentlyPlaying = audioManager.isPlayingRemoteSound(sound.id)
                                    if (currentlyPlaying) {
                                        audioManager.pauseRemoteSound(sound.id)
                                        playingSounds = playingSounds - sound.id
                                        return@launch
                                    }
                                    
                                    // 如果未播放，检查是否需要下载
                                    val cachedFile = cacheManager.getCachedFile(sound.id)
                                    if (cachedFile == null && sound.remoteUrl != null) {
                                        // 开始下载，添加到"正在下载但还没有进度"集合
                                        downloadingButNoProgress = downloadingButNoProgress + sound.id
                                        // 开始下载
                                        val downloadFlow = cacheManager.downloadAudioWithProgress(
                                            sound.remoteUrl,
                                            sound.id
                                        )
                                        downloadFlow.collect { progress ->
                                            when (progress) {
                                                is org.xmsleep.app.audio.DownloadProgress.Progress -> {
                                                    val percent = progress.bytesRead.toFloat() / progress.contentLength
                                                    Logger.d("StarSkyScreen", "下载进度: ${sound.id} = $percent")
                                                    // 收到第一个进度更新，从"正在下载但还没有进度"集合中移除
                                                    downloadingButNoProgress = downloadingButNoProgress - sound.id
                                                    downloadingSounds = downloadingSounds.toMutableMap().apply {
                                                        put(sound.id, percent)
                                                    }
                                                }
                                                is org.xmsleep.app.audio.DownloadProgress.Success -> {
                                                    Logger.d("StarSkyScreen", "下载完成: ${sound.id}")
                                                    downloadingButNoProgress = downloadingButNoProgress - sound.id
                                                    downloadingSounds = downloadingSounds.toMutableMap().apply {
                                                        remove(sound.id)
                                                    }
                                                    // 下载完成后，增加缓冲时间再播放
                                                    val uri = resourceManager.getSoundUri(sound)
                                                    if (uri != null) {
                                                        // 延迟200ms确保文件系统写入完成
                                                        delay(200)
                                                        audioManager.playRemoteSound(context, sound, uri)
                                                        playingSounds = playingSounds + sound.id
                                                    } else {
                                                        Logger.e("StarSkyScreen", "下载完成后无法获取URI: ${sound.id}")
                                                        Toast.makeText(context, context.getString(R.string.play_failed_no_audio_file), Toast.LENGTH_SHORT).show()
                                                    }
                                                    return@collect
                                                }
                                                is org.xmsleep.app.audio.DownloadProgress.Error -> {
                                                    Logger.e("StarSkyScreen", "下载失败: ${sound.id} - ${progress.exception.message}")
                                                    downloadingButNoProgress = downloadingButNoProgress - sound.id
                                                    downloadingSounds = downloadingSounds.toMutableMap().apply {
                                                        remove(sound.id)
                                                    }
                                                    Toast.makeText(context, context.getString(R.string.download_failed) + ": ${progress.exception.message}", Toast.LENGTH_SHORT).show()
                                                    return@collect
                                                }
                                            }
                                        }
                                    } else {
                                        // 已缓存或直接播放
                                        val uri = resourceManager.getSoundUri(sound)
                                        if (uri != null) {
                                            audioManager.playRemoteSound(context, sound, uri)
                                            playingSounds = playingSounds + sound.id
                                        } else {
                                            Logger.e("StarSkyScreen", "无法获取URI: ${sound.id}")
                                            Toast.makeText(context, context.getString(R.string.starsky_play_failed_no_file), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } catch (e: Exception) {
                                    Logger.e("StarSkyScreen", "播放失败: ${e.message}")
                                    Toast.makeText(context, context.getString(R.string.play_failed, e.message ?: ""), Toast.LENGTH_SHORT).show()
                                }
                            }
                                            },
                                            onVolumeClick = {
                                                selectedSoundForVolume = sound
                                                volume = audioManager.getRemoteVolume(sound.id)
                                                showVolumeDialog = true
                                            }
                                        )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 导入音频分组（「本地」）：仅在有导入音频时显示，不放入口
                    if (importedAudios.isNotEmpty()) {
                        item(key = "category_imported") {
                            Text(
                                text = context.getString(R.string.imported_category),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }

                        item(key = "grid_imported") {
                            ImportedCardsGrid(
                                audios = importedAudios,
                                pinnedIds = importedPinnedIds,
                                playingStates = importedPlayingStates,
                                columnsCount = columnsCount,
                                onCardClick = { audio -> toggleImportedPlayback(audio) },
                                onVolumeClick = { audio ->
                                    selectedImportedForVolume = audio
                                    importedVolume = audioManager.getImportedVolume(audio.id)
                                },
                                onEdit = { editingImported = it },
                                onTogglePin = { audio -> toggleImportedPin(audio) },
                                onDelete = { deletingImported = it }
                            )
                        }
                    }
                }
                } else if (category == IMPORTED_CATEGORY_ID) {
                    ImportedAudioTabContent(
                        audios = importedAudios,
                        pinnedIds = importedPinnedIds,
                        playingStates = importedPlayingStates,
                        columnsCount = columnsCount,
                        onAdd = { launchImportPicker() },
                        onCardClick = { audio -> toggleImportedPlayback(audio) },
                        onVolumeClick = { audio ->
                            selectedImportedForVolume = audio
                            importedVolume = audioManager.getImportedVolume(audio.id)
                        },
                        onEdit = { editingImported = it },
                        onTogglePin = { audio -> toggleImportedPin(audio) },
                        onDelete = { deletingImported = it },
                        onScrollDetected = onScrollDetected
                    )
                } else {
                    // 其他分类，直接显示
                    val filteredSounds = remoteSounds.filter { it.category == category }
                    
                    // 使用 remember 配合分类 ID 作为 key，确保 tab 切换时保留滚动状态
                    // 直接从 Map 中获取或创建状态，由于 gridStates 在 remember 中保存，状态会在 tab 切换时保留
                    val lazyGridState = gridStates.getOrPut(category) { rememberLazyGridState() }
                    
                    // 监听滚动状态，触发浮动按钮收缩
                    LaunchedEffect(lazyGridState.isScrollInProgress) {
                        if (lazyGridState.isScrollInProgress) {
                            onScrollDetected()
                        }
                    }
                    
                    LazyVerticalGrid(
                        state = lazyGridState,
                        columns = GridCells.Fixed(columnsCount),
                        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 140.dp), // 增加底部 padding 避开底部导航栏
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                    items(filteredSounds.size) { index ->
                        val sound = filteredSounds[index]
                        RemoteSoundCard(
                            sound = sound,
                            displayName = getSoundDisplayName(sound),
                            isPlaying = playingSounds.contains(sound.id),
                            downloadProgress = downloadingSounds[sound.id],
                            isDownloadingButNoProgress = downloadingButNoProgress.contains(sound.id),
                            columnsCount = columnsCount,
                            isPinned = remotePinned.contains(sound.id),
                            onPinnedChange = { isPinned ->
                                val newSet = remotePinned.toMutableSet()
                                if (isPinned) {
                                    // 检查音频是否已下载
                                    val cachedFile = cacheManager.getCachedFile(sound.id)
                                    if (cachedFile == null) {
                                        // 未下载，不允许置顶
                                        Toast.makeText(context, context.getString(R.string.must_download_before_pin), Toast.LENGTH_SHORT).show()
                                    } else {
                                        // 检查是否已达到最大数量（10个远程音频）
                                        if (newSet.size >= 10) {
                                            Toast.makeText(context, context.getString(R.string.preset_max_reached), Toast.LENGTH_SHORT).show()
                                        } else {
                                            newSet.add(sound.id)
                                            remotePinned = newSet
                                            Logger.d("StarSkyScreen", "保存到预设 $activePreset: ${sound.id}")
                                            Logger.d("StarSkyScreen", "添加到第二个固定位置")
                                            org.xmsleep.app.preferences.PreferencesManager.savePresetRemotePinned(context, activePreset, newSet)
                                        }
                                    }
                                } else {
                                    newSet.remove(sound.id)
                                    remotePinned = newSet
                                    org.xmsleep.app.preferences.PreferencesManager.savePresetRemotePinned(context, activePreset, newSet)
                                }
                            },
                            onCardClick = {
                                scope.launch {
                                    try {
                                        // 首先检查是否正在播放，如果正在播放则停止播放
                                        val currentlyPlaying = audioManager.isPlayingRemoteSound(sound.id)
                                        if (currentlyPlaying) {
                                            audioManager.pauseRemoteSound(sound.id)
                                            playingSounds = playingSounds - sound.id
                                            return@launch
                                        }
                                        
                                        // 如果未播放，检查是否需要下载
                                        val cachedFile = cacheManager.getCachedFile(sound.id)
                                        if (cachedFile == null && sound.remoteUrl != null) {
                                            // 开始下载，添加到"正在下载但还没有进度"集合
                                            downloadingButNoProgress = downloadingButNoProgress + sound.id
                                            // 开始下载
                                            val downloadFlow = cacheManager.downloadAudioWithProgress(
                                                sound.remoteUrl,
                                                sound.id
                                            )
                                            downloadFlow.collect { progress ->
                                                when (progress) {
                                                    is org.xmsleep.app.audio.DownloadProgress.Progress -> {
                                                        val percent = progress.bytesRead.toFloat() / progress.contentLength
                                                        Logger.d("StarSkyScreen", "下载进度: ${sound.id} = $percent")
                                                        // 收到第一个进度更新，从"正在下载但还没有进度"集合中移除
                                                        downloadingButNoProgress = downloadingButNoProgress - sound.id
                                                        downloadingSounds = downloadingSounds.toMutableMap().apply {
                                                            put(sound.id, percent)
                                                        }
                                                    }
                                                    is org.xmsleep.app.audio.DownloadProgress.Success -> {
                                                        Logger.d("StarSkyScreen", "下载完成: ${sound.id}")
                                                        downloadingButNoProgress = downloadingButNoProgress - sound.id
                                                        downloadingSounds = downloadingSounds.toMutableMap().apply {
                                                            remove(sound.id)
                                                        }
                                                        // 下载完成后，增加缓冲时间再播放
                                                        val uri = resourceManager.getSoundUri(sound)
                                                        if (uri != null) {
                                                            // 延迟200ms确保文件系统写入完成
                                                            delay(200)
                                                            audioManager.playRemoteSound(context, sound, uri)
                                                            playingSounds = playingSounds + sound.id
                                                        } else {
                                                            Logger.e("StarSkyScreen", "下载完成后无法获取URI: ${sound.id}")
                                                            Toast.makeText(context, context.getString(R.string.play_failed_no_audio_file), Toast.LENGTH_SHORT).show()
                                                        }
                                                        return@collect
                                                    }
                                                    is org.xmsleep.app.audio.DownloadProgress.Error -> {
                                                        downloadingButNoProgress = downloadingButNoProgress - sound.id
                                                        Logger.e("StarSkyScreen", "下载失败: ${sound.id} - ${progress.exception.message}")
                                                        downloadingSounds = downloadingSounds.toMutableMap().apply {
                                                            remove(sound.id)
                                                        }
                                                        Toast.makeText(context, context.getString(R.string.download_failed) + ": ${progress.exception.message}", Toast.LENGTH_SHORT).show()
                                                        return@collect
                                                    }
                                                }
                                            }
                                        } else {
                                            // 已缓存或直接播放
                                            val uri = resourceManager.getSoundUri(sound)
                                            if (uri != null) {
                                                audioManager.playRemoteSound(context, sound, uri)
                                                playingSounds = playingSounds + sound.id
                                            } else {
                                                Logger.e("StarSkyScreen", "无法获取URI: ${sound.id}")
                                                Toast.makeText(context, context.getString(R.string.starsky_play_failed_no_file), Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    } catch (e: Exception) {
                                        Logger.e("StarSkyScreen", "播放失败: ${e.message}")
                                        Toast.makeText(context, context.getString(R.string.play_failed, e.message ?: ""), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onVolumeClick = {
                                selectedSoundForVolume = sound
                                volume = audioManager.getRemoteVolume(sound.id)
                                showVolumeDialog = true
                            }
                        )
                    }
                }
                }
            }
                }
            }
        }
        // 空状态
        else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Satellite,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    )
        Text(
            text = context.getString(R.string.star_sky_more_sounds_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
                }
            }
        }
        }
        
        // 音量调节弹窗
        FrostedPopup(visible = showVolumeDialog && selectedSoundForVolume != null) {
            val sound = selectedSoundForVolume!!
            FrostedGlassSheet(
                visible = true,
                onDismissRequest = { showVolumeDialog = false }
            ) {
                Text(
                    getSoundDisplayName(sound),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        context.getString(R.string.adjust_volume),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // 音量滑块
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Slider(
                            value = volume,
                            onValueChange = {
                                volume = it
                                // 实时应用到该声音
                                audioManager.setRemoteVolume(sound.id, volume)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            valueRange = 0f..1f,
                            steps = 19  // 0到100，步长5%
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "0%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${(volume * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "100%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    TextButton(onClick = { showVolumeDialog = false }) {
                        Text(context.getString(R.string.cancel))
                    }
                    TextButton(onClick = {
                        showVolumeDialog = false
                        Toast.makeText(context, context.getString(R.string.volume_adjusted), Toast.LENGTH_SHORT).show()
                    }) {
                        Text(context.getString(R.string.ok))
                    }
                }
            }
        }
        
        // 每日一言对话框
        if (showDailyQuoteDialog) {
            org.xmsleep.app.quote.DailyQuoteDialog(
                quote = dailyQuote,
                onDismiss = { showDailyQuoteDialog = false },
                onRefresh = {
                    // 刷新名句 + 每日一图
                    isLoadingQuote = true
                    dailyQuote = null
                    dailyImageUrl = null
                    dailyImageCopyright = null
                    scope.launch {
                        try {
                            val quoteManager = org.xmsleep.app.quote.QuoteManager.getInstance(context)
                            val quoteDeferred = async { quoteManager.getTodayQuote() }
                            val imageDeferred = async { DailyImageProvider.getTodayImage(random = true) }
                            dailyQuote = quoteDeferred.await()
                            val img = imageDeferred.await()
                            dailyImageUrl = img?.url
                            dailyImageCopyright = img?.copyright
                        } catch (e: Exception) {
                            Toast.makeText(context, context.getString(R.string.load_quote_failed), Toast.LENGTH_SHORT).show()
                        } finally {
                            isLoadingQuote = false
                        }
                    }
                },
                isLoading = isLoadingQuote,
                imageUrl = dailyImageUrl,
                imageCopyright = dailyImageCopyright
            )
        }
        
        // 存储管理对话框
        if (showStorageDialog) {
            StorageManagementDialog(
                remoteSounds = remoteSounds,
                remoteCategories = remoteCategories,
                cacheManager = cacheManager,
                onDismiss = { showStorageDialog = false }
            )
        }

        // 导入进度（支持取消，取消后清理已复制的副本）
        if (isImporting) {
            ImportedAudioProgressDialog(
                text = importProgressText,
                progress = importProgress,
                onCancel = { importCancelRequested = true }
            )
        }

        // 导入确认弹窗（逐个确认，多选时可「全部使用默认」）
        if (pendingImports.isNotEmpty()) {
            val pending = pendingImports[pendingImportIndex]
            ImportedAudioEditDialog(
                title = context.getString(R.string.imported_dialog_title_new),
                initialName = pending.displayName,
                initialIconKey = pending.iconKey,
                previewFile = org.xmsleep.app.audio.ImportedAudioManager.getFile(context, pending),
                showUseDefaultAll = pendingImports.size > 1,
                onConfirm = { name, iconKey ->
                    scope.launch {
                        val committed = org.xmsleep.app.audio.ImportedAudioManager.commit(
                            context,
                            pending.copy(
                                displayName = name.ifBlank { pending.originalName },
                                iconKey = iconKey
                            )
                        )
                        if (!committed) {
                            // 并发导入导致名额已满：清理暂存文件并提示
                            org.xmsleep.app.audio.ImportedAudioManager.discard(context, pending)
                            Toast.makeText(
                                context,
                                context.getString(R.string.imported_limit_reached),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        advancePendingImport()
                    }
                },
                onUseDefaultAll = {
                    scope.launch {
                        pendingImports.forEach { audio ->
                            if (!org.xmsleep.app.audio.ImportedAudioManager.commit(context, audio)) {
                                org.xmsleep.app.audio.ImportedAudioManager.discard(context, audio)
                            }
                        }
                        pendingImports = emptyList()
                        pendingImportIndex = 0
                    }
                },
                onDismiss = {
                    org.xmsleep.app.audio.ImportedAudioManager.discard(context, pending)
                    advancePendingImport()
                }
            )
        }

        // 编辑弹窗（改名 / 换图标 / 试听）
        editingImported?.let { audio ->
            ImportedAudioEditDialog(
                title = context.getString(R.string.imported_dialog_title_edit),
                initialName = audio.displayName,
                initialIconKey = audio.iconKey,
                previewFile = org.xmsleep.app.audio.ImportedAudioManager.getFile(context, audio),
                showUseDefaultAll = false,
                onConfirm = { name, iconKey ->
                    scope.launch {
                        org.xmsleep.app.audio.ImportedAudioManager.update(context, audio.id, name, iconKey)
                        audioManager.updateImportedTitle(
                            audio.id,
                            org.xmsleep.app.audio.ImportedAudioManager.sanitizeName(name)
                                .ifBlank { audio.originalName }
                        )
                        editingImported = null
                    }
                },
                onUseDefaultAll = {},
                onDismiss = { editingImported = null }
            )
        }

        // 删除确认（说明不会删除手机里的原文件）
        deletingImported?.let { audio ->
            ImportedAudioDeleteDialog(
                audio = audio,
                onConfirm = {
                    scope.launch {
                        audioManager.pauseImportedSound(audio.id)
                        audioManager.releaseImportedPlayer(audio.id)
                        org.xmsleep.app.audio.ImportedAudioManager.delete(context, audio.id)
                        deletingImported = null
                    }
                },
                onDismiss = { deletingImported = null }
            )
        }

        // 导入音频音量弹窗
        ImportedVolumePopup(
            visible = selectedImportedForVolume != null,
            title = selectedImportedForVolume?.displayName ?: "",
            volume = importedVolume,
            onVolumeChange = { newVolume ->
                importedVolume = newVolume
                selectedImportedForVolume?.let { audio ->
                    audioManager.setImportedVolume(audio.id, newVolume)
                }
            },
            onDismiss = { selectedImportedForVolume = null }
        )

    }
}
