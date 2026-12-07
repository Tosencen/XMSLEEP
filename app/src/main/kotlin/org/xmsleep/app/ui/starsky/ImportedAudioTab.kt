package org.xmsleep.app.ui.starsky

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import org.xmsleep.app.audio.ImportedAudioManager
import org.xmsleep.app.audio.model.ImportedAudio

/**
 * 「本地」Tab 内容：空态引导卡 / 卡片网格 + 末尾「添加」卡片。
 */
@Composable
fun ImportedAudioTabContent(
    audios: List<ImportedAudio>,
    pinnedIds: Set<String>,
    playingStates: Map<String, Boolean>,
    columnsCount: Int,
    onAdd: () -> Unit,
    onCardClick: (ImportedAudio) -> Unit,
    onVolumeClick: (ImportedAudio) -> Unit,
    onEdit: (ImportedAudio) -> Unit,
    onTogglePin: (ImportedAudio) -> Unit,
    onDelete: (ImportedAudio) -> Unit,
    onScrollDetected: () -> Unit
) {
    if (audios.isEmpty()) {
        ImportedEmptyState(
            enabled = audios.size < ImportedAudioManager.MAX_COUNT,
            onAdd = onAdd
        )
        return
    }

    val gridState = rememberLazyGridState()
    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            onScrollDetected()
        }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(columnsCount),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 140.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(audios.size) { index ->
            val audio = audios[index]
            ImportedSoundCard(
                audio = audio,
                isPlaying = playingStates[audio.id] == true,
                isPinned = pinnedIds.contains(audio.id),
                columnsCount = columnsCount,
                onCardClick = { onCardClick(audio) },
                onVolumeClick = { onVolumeClick(audio) },
                onEdit = { onEdit(audio) },
                onTogglePin = { onTogglePin(audio) },
                onDelete = { onDelete(audio) }
            )
        }

        item {
            ImportedAddCard(
                enabled = audios.size < ImportedAudioManager.MAX_COUNT,
                columnsCount = columnsCount,
                onClick = onAdd
            )
        }
    }
}

/**
 * 「全部」Tab 中本地分组的卡片网格（非懒加载，与官方分组保持一致的布局方式）。
 */
@Composable
fun ImportedCardsGrid(
    audios: List<ImportedAudio>,
    pinnedIds: Set<String>,
    playingStates: Map<String, Boolean>,
    columnsCount: Int,
    onCardClick: (ImportedAudio) -> Unit,
    onVolumeClick: (ImportedAudio) -> Unit,
    onEdit: (ImportedAudio) -> Unit,
    onTogglePin: (ImportedAudio) -> Unit,
    onDelete: (ImportedAudio) -> Unit
) {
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
        audios.chunked(columnsCount).forEach { rowAudios ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowAudios.forEach { audio ->
                    Box(modifier = Modifier.width(cardWidth)) {
                        ImportedSoundCard(
                            audio = audio,
                            isPlaying = playingStates[audio.id] == true,
                            isPinned = pinnedIds.contains(audio.id),
                            columnsCount = columnsCount,
                            onCardClick = { onCardClick(audio) },
                            onVolumeClick = { onVolumeClick(audio) },
                            onEdit = { onEdit(audio) },
                            onTogglePin = { onTogglePin(audio) },
                            onDelete = { onDelete(audio) }
                        )
                    }
                }
            }
        }
    }
}
