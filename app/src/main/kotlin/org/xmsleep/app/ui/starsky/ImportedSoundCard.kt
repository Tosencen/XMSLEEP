package org.xmsleep.app.ui.starsky

import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.xmsleep.app.R
import org.xmsleep.app.audio.model.ImportedAudio

/**
 * 导入音频卡片。
 *
 * 视觉与繁星官方卡片一致，但不显示下载/云端状态角标（本地文件始终可用）。
 * 播放态与官方分类卡片一致：圆圈发光、图标变亮并做缩放呼吸，停止后复位。
 * 卡片上不显示三条竖线与音量图标，音量通过点击卡片名称调出。
 * 长按菜单提供编辑、置顶、删除。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImportedSoundCard(
    audio: ImportedAudio,
    isPlaying: Boolean,
    isPinned: Boolean,
    columnsCount: Int = 3,
    onCardClick: () -> Unit,
    onVolumeClick: () -> Unit,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }

    val cardHeight = if (columnsCount == 3) 110.dp else 120.dp
    val circleSize = if (columnsCount == 3) 60.dp else 72.dp
    val iconSize = if (columnsCount == 3) 36.dp else 45.dp

    val circleAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.4f,
        label = "circleAlpha"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.4f,
        label = "titleAlpha"
    )

    // 与官方分类卡片一致的播放呼吸动画：光圈 + 图标变亮 + 图标缩放
    val pulseInfiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseGlowAlpha by pulseInfiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = EaseInOutCubic),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseGlowAlpha"
    )
    val pulseIconAlpha by pulseInfiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = EaseInOutCubic),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseIconAlpha"
    )
    val pulseIconScale by pulseInfiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = EaseInOutCubic),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseIconScale"
    )
    val glowColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(cardHeight)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = { showMenu = true }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier.size(circleSize),
                    contentAlignment = Alignment.Center
                ) {
                    // 播放时的光圈
                    if (isPlaying) {
                        Box(
                            modifier = Modifier
                                .size(circleSize)
                                .graphicsLayer { this.alpha = pulseGlowAlpha }
                                .drawBehind {
                                    val radius = size.minDimension / 2f
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                glowColor.copy(alpha = 0.8f),
                                                glowColor.copy(alpha = 0.0f)
                                            ),
                                            radius = radius
                                        )
                                    )
                                }
                        )
                    }

                    // 主圆
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(
                                if (isPlaying) {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
                                }
                            )
                            .graphicsLayer(alpha = circleAlpha)
                    )

                    // 图标：播放时变亮并缩放呼吸，停止后复位
                    Icon(
                        imageVector = getImportedIcon(audio.iconKey),
                        contentDescription = audio.displayName,
                        modifier = Modifier
                            .size(iconSize)
                            .graphicsLayer {
                                if (isPlaying) {
                                    this.alpha = pulseIconAlpha
                                    this.scaleX = pulseIconScale
                                    this.scaleY = pulseIconScale
                                }
                            },
                        tint = if (isPlaying) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = audio.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .alpha(titleAlpha)
                        .clickable { onVolumeClick() },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(modifier = Modifier.align(Alignment.TopStart)) {
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.width(160.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    DropdownMenuItem(
                        text = { Text(context.getString(R.string.imported_menu_edit)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        onClick = {
                            showMenu = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                context.getString(
                                    if (isPinned) R.string.imported_menu_unpin else R.string.imported_menu_pin
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        onClick = {
                            showMenu = false
                            onTogglePin()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = context.getString(R.string.imported_menu_delete),
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            showMenu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

/**
 * 网格末尾的「添加」卡片，尺寸与普通卡片一致，位置始终在最后。
 */
@Composable
fun ImportedAddCard(
    enabled: Boolean,
    columnsCount: Int = 3,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val cardHeight = if (columnsCount == 3) 110.dp else 120.dp
    val circleSize = if (columnsCount == 3) 60.dp else 72.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(cardHeight)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(circleSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = if (enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = context.getString(R.string.imported_add_card),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 「本地」Tab 的空态引导卡：首次使用时唯一的功能说明位。
 */
@Composable
fun ImportedEmptyState(
    enabled: Boolean,
    onAdd: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.MusicNote,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = context.getString(R.string.imported_empty_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = context.getString(R.string.imported_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onAdd,
            enabled = enabled
        ) {
            Text(context.getString(R.string.imported_choose_files))
        }
    }
}

/**
 * 首次进入繁星页时的一次性引导条，显示在「全部」Tab 顶部。
 */
@Composable
fun ImportedGuideBanner(
    onClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = context.getString(R.string.imported_guide_banner),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onClick() }
            )
            TextButton(onClick = onDismiss) {
                Text(context.getString(R.string.imported_guide_dismiss))
            }
        }
    }
}
