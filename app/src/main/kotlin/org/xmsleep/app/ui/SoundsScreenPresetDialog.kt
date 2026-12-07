package org.xmsleep.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.xmsleep.app.Constants
import org.xmsleep.app.R
import org.xmsleep.app.audio.AudioCacheManager
import org.xmsleep.app.audio.AudioManager
import org.xmsleep.app.audio.AudioResourceManager
import org.xmsleep.app.preferences.PreferencesManager
import org.xmsleep.app.preferences.PresetPrefs
import org.xmsleep.app.timer.TimerManager
import org.xmsleep.app.ui.components.FrostedGlassSheet
import org.xmsleep.app.ui.components.FrostedPopup

/**
 * 预设管理弹窗（主 Dialog + 重命名/新建预设两个 AlertDialog）
 *
 * 从 SoundsScreen 拆出，行为不变。外部通过 [onDismiss] 关闭弹窗。
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun PresetManagementDialog(
    onDismiss: () -> Unit,
    isDefaultAreaEditMode: MutableState<Boolean>,
    soundItems: List<SoundItem>,
    pinnedSounds: MutableState<MutableSet<AudioManager.Sound>>,
    playingStates: MutableMap<AudioManager.Sound, Boolean>,
    soundPlayingPreset: MutableMap<AudioManager.Sound, Int>,
    activePreset: Int,
    onActivePresetChange: (Int) -> Unit,
    presetList: List<PresetPrefs.PresetEntry>,
    onPresetListChange: (List<PresetPrefs.PresetEntry>) -> Unit,
    defaultRemoteSounds: List<org.xmsleep.app.audio.model.SoundMetadata>,
    remotePinned: MutableState<MutableSet<String>>,
    downloadingSounds: MutableState<Map<String, Float>>,
    playingRemoteSounds: MutableState<Set<String>>,
    defaultAreaSoundsPlaying: Boolean
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val audioManager = remember { AudioManager.getInstance() }
    val timerManager = remember { TimerManager.getInstance() }
    val resourceManager = remember { AudioResourceManager.getInstance(context) }
    val cacheManager = remember { AudioCacheManager.getInstance(context) }
    val currentLanguage = org.xmsleep.app.i18n.LanguageManager.getCurrentLanguage(context)

    fun getSoundDisplayName(sound: org.xmsleep.app.audio.model.SoundMetadata): String {
        return sound.getLocalizedName(currentLanguage)
    }

    var showRenameDialog by remember { mutableStateOf(false) }
    var renamePresetId by remember { mutableIntStateOf(activePreset) }
    var renamePresetName by remember { mutableStateOf("") }
    var showNewPresetDialog by remember { mutableStateOf(false) }
    var newPresetName by remember { mutableStateOf("") }
    // 「+」展开的完整预设列表（默认只展示前 2 个，其余收纳在这里）
    var showAllPresets by remember { mutableStateOf(false) }

    // 与其余弹窗统一走 FrostedGlassSheet：
    // 高版本毛玻璃，低版本降级为不透明实色（与底部导航栏同一策略）。
    // 原先使用原生 Dialog + Surface，既没有毛玻璃，低版本也仍是「弹窗实色 + 窗口变暗遮罩」，
    // 与其他弹窗观感不一致。
    FrostedPopup(visible = true) {
        FrostedGlassSheet(
            visible = true,
            onDismissRequest = { onDismiss() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
            ) {
                Row(
                    // 水平内边距由 FrostedGlassSheet 的 24dp 统一提供，
                    // 这里只留垂直间距，避免与外层叠加导致左右留白不一致
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = context.getString(R.string.preset),
                        style = MaterialTheme.typography.headlineSmall
                    )

                    if (isDefaultAreaEditMode.value) {
                        TextButton(
                            onClick = { isDefaultAreaEditMode.value = false }
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(context.getString(R.string.done))
                                Icon(
                                    imageVector = Icons.Default.Done,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { isDefaultAreaEditMode.value = true }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = context.getString(R.string.edit),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 480.dp)
                ) {
                    DefaultArea(
                        soundItems = soundItems,
                        pinnedSounds = pinnedSounds,
                        playingStates = playingStates,
                        soundPlayingPreset = soundPlayingPreset,
                        audioManager = audioManager,
                        context = context,
                        isEditMode = isDefaultAreaEditMode.value,
                        onEditModeChange = { isDefaultAreaEditMode.value = it },
                        isExpanded = true,
                        activePreset = activePreset,
                        onActivePresetChange = onActivePresetChange,
                        showEditButton = false,
                        onPinnedChange = { sound, isPinned ->
                            val currentSet = pinnedSounds.value.toMutableSet()
                            if (isPinned) {
                                currentSet.add(sound)
                                playingStates[sound] = audioManager.isPlayingSound(sound)
                                pinnedSounds.value = currentSet
                            } else {
                                currentSet.remove(sound)
                                pinnedSounds.value = currentSet
                            }
                        },
                        remoteSounds = defaultRemoteSounds,
                        remotePinned = remotePinned.value,
                        downloadingSounds = downloadingSounds.value,
                        playingRemoteSounds = playingRemoteSounds.value,
                        onRemotePinnedChange = { soundId, isPinned ->
                            val newSet = remotePinned.value.toMutableSet()
                            if (isPinned) {
                                newSet.add(soundId)
                            } else {
                                newSet.remove(soundId)
                            }
                            remotePinned.value = newSet
                            PreferencesManager.savePresetRemotePinned(context, activePreset, newSet)
                        },
                        onRemoteCardClick = { sound ->
                            scope.launch {
                                try {
                                    val cachedFile = cacheManager.getCachedFile(sound.id)
                                    if (cachedFile == null && sound.remoteUrl != null) {
                                        val downloadFlow = cacheManager.downloadAudioWithProgress(
                                            sound.remoteUrl,
                                            sound.id
                                        )
                                        downloadFlow.collect { progress ->
                                            when (progress) {
                                                is org.xmsleep.app.audio.DownloadProgress.Progress -> {
                                                    val percent = progress.bytesRead.toFloat() / progress.contentLength
                                                    downloadingSounds.value = downloadingSounds.value + (sound.id to percent)
                                                }
                                                is org.xmsleep.app.audio.DownloadProgress.Success -> {
                                                    downloadingSounds.value = downloadingSounds.value - sound.id
                                                    delay(200)
                                                    val uri = resourceManager.getSoundUri(sound)
                                                    if (uri != null) {
                                                        audioManager.playRemoteSound(context, sound, uri)
                                                        playingRemoteSounds.value = playingRemoteSounds.value + sound.id
                                                    }
                                                    return@collect
                                                }
                                                is org.xmsleep.app.audio.DownloadProgress.Error -> {
                                                    downloadingSounds.value = downloadingSounds.value - sound.id
                                                    android.widget.Toast.makeText(context, context.getString(R.string.download_failed) + ": ${progress.exception.message}", android.widget.Toast.LENGTH_SHORT).show()
                                                    return@collect
                                                }
                                            }
                                        }
                                    } else {
                                        val uri = resourceManager.getSoundUri(sound)
                                        if (uri != null) {
                                            if (audioManager.isPlayingRemoteSound(sound.id)) {
                                                audioManager.pauseRemoteSound(sound.id)
                                                playingRemoteSounds.value = playingRemoteSounds.value - sound.id
                                            } else {
                                                audioManager.playRemoteSound(context, sound, uri)
                                                playingRemoteSounds.value = playingRemoteSounds.value + sound.id
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    android.widget.Toast.makeText(context, context.getString(R.string.load_failed, e.message ?: ""), android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        getSoundDisplayName = { sound -> getSoundDisplayName(sound) },
                        scope = scope,
                        resourceManager = resourceManager,
                        presetList = presetList,
                        verticalLayout = true,
                        onAddPreset = {
                            val nextNum = presetList.size + 1
                            newPresetName = context.getString(R.string.preset_name_template, nextNum)
                            showNewPresetDialog = true
                        },
                        onShowAllPresets = { showAllPresets = true },
                        onRenamePreset = { id ->
                            val entry = presetList.find { it.id == id }
                            if (entry != null) {
                                renamePresetId = id
                                renamePresetName = entry.name
                                showRenameDialog = true
                            }
                        },
                        onDeletePreset = { id ->
                            if (presetList.size <= 1) return@DefaultArea
                            PreferencesManager.removePreset(context, id)
                            val updated = PreferencesManager.getPresetList(context)
                            onPresetListChange(updated)
                            if (activePreset == id && updated.isNotEmpty()) {
                                onActivePresetChange(updated.first().id)
                            }
                        }
                    )
                }

                Row(
                    // 同上：水平内边距交由 FrostedGlassSheet 统一处理
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            if (defaultAreaSoundsPlaying) {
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
                                        playingRemoteSounds.value = playingRemoteSounds.value - sound.id
                                    }
                                }
                            } else {
                                pinnedSounds.value.forEach { sound ->
                                    if (!audioManager.isPlayingSound(sound)) {
                                        soundPlayingPreset[sound] = activePreset
                                        audioManager.playSound(context, sound)
                                        playingStates[sound] = true
                                    }
                                }
                                scope.launch {
                                    defaultRemoteSounds.filter { remotePinned.value.contains(it.id) }.forEach { sound ->
                                        if (!audioManager.isPlayingRemoteSound(sound.id)) {
                                            val uri = resourceManager.getSoundUri(sound)
                                            if (uri != null) {
                                                audioManager.playRemoteSound(context, sound, uri)
                                                playingRemoteSounds.value = playingRemoteSounds.value + sound.id
                                            }
                                        }
                                    }
                                }

                                val autoCountdownMinutes = PreferencesManager.getAutoCountdownMinutes(context)
                                if (autoCountdownMinutes > 0) {
                                    scope.launch {
                                        delay(500)
                                        timerManager.startTimer(autoCountdownMinutes)
                                    }
                                }
                            }
                        }
                    ) {
                        Text(
                            text = if (defaultAreaSoundsPlaying) {
                                context.getString(R.string.pause_preset)
                            } else {
                                context.getString(R.string.play_preset)
                            }
                        )
                    }
                    TextButton(onClick = { onDismiss() }) {
                        Text(context.getString(R.string.close))
                    }
                }
            }
        }
    }

    if (showAllPresets) {
        FrostedPopup(visible = true) {
            FrostedGlassSheet(
                visible = true,
                onDismissRequest = { showAllPresets = false }
            ) {
                Text(
                    text = context.getString(R.string.preset),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presetList.forEach { entry ->
                        FilterChip(
                            onClick = {
                                onActivePresetChange(entry.id)
                                showAllPresets = false
                            },
                            label = { Text(entry.name) },
                            selected = activePreset == entry.id
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    if (presetList.size < Constants.PrefsKeys.MAX_PRESET_COUNT) {
                        TextButton(onClick = {
                            showAllPresets = false
                            val nextNum = presetList.size + 1
                            newPresetName = context.getString(R.string.preset_name_template, nextNum)
                            showNewPresetDialog = true
                        }) {
                            Text(context.getString(R.string.new_preset))
                        }
                    }
                    TextButton(onClick = { showAllPresets = false }) {
                        Text(context.getString(R.string.close))
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(context.getString(R.string.rename_preset)) },
            text = {
                OutlinedTextField(
                    value = renamePresetName,
                    onValueChange = { renamePresetName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renamePresetName.isNotBlank()) {
                        PreferencesManager.renamePreset(context, renamePresetId, renamePresetName)
                        onPresetListChange(PreferencesManager.getPresetList(context))
                    }
                    showRenameDialog = false
                }) {
                    Text(context.getString(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(context.getString(R.string.cancel))
                }
            }
        )
    }

    if (showNewPresetDialog) {
        AlertDialog(
            onDismissRequest = { showNewPresetDialog = false },
            title = { Text(context.getString(R.string.new_preset)) },
            text = {
                OutlinedTextField(
                    value = newPresetName,
                    onValueChange = { newPresetName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newPresetName.isNotBlank()) {
                        val id = PreferencesManager.addPreset(context, newPresetName)
                        onPresetListChange(PreferencesManager.getPresetList(context))
                        onActivePresetChange(id)
                    }
                    showNewPresetDialog = false
                }) {
                    Text(context.getString(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewPresetDialog = false }) {
                    Text(context.getString(R.string.cancel))
                }
            }
        )
    }
}
