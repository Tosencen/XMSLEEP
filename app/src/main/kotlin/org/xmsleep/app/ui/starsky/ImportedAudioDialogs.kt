package org.xmsleep.app.ui.starsky

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.xmsleep.app.R
import org.xmsleep.app.audio.AudioManager
import org.xmsleep.app.audio.ImportedAudioManager
import org.xmsleep.app.audio.ImportedAudioPreviewPlayer
import org.xmsleep.app.audio.model.ImportedAudio
import org.xmsleep.app.ui.components.FrostedGlassSheet
import org.xmsleep.app.ui.components.FrostedPopup
import java.io.File

/**
 * 导入确认 / 编辑弹窗（同一套 UI）。
 *
 * - 名称输入：限制长度、禁止换行，只改应用内显示名
 * - 图标选择：官方图标白名单，单选
 * - 试听：独立播放器，不计入正在播放、不写通知栏；试听期间压低主混音
 *
 * 外观统一走 [FrostedGlassSheet]（与音量弹窗、底部导航同一套毛玻璃/实心降级逻辑）。
 */
@Composable
fun ImportedAudioEditDialog(
    title: String,
    initialName: String,
    initialIconKey: String,
    previewFile: File?,
    showUseDefaultAll: Boolean,
    onConfirm: (name: String, iconKey: String) -> Unit,
    onUseDefaultAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val audioManager = remember { AudioManager.getInstance() }

    var name by remember { mutableStateOf(initialName) }
    var iconKey by remember { mutableStateOf(initialIconKey) }

    DisposableEffect(Unit) {
        onDispose {
            ImportedAudioPreviewPlayer.stop()
            audioManager.restoreAfterPreview()
        }
    }

    FrostedPopup(visible = true) {
        // 试听状态放在 content lambda 内部：FrostedPopup 会把 content 挂到宿主组合里渲染，
        // 状态若声明在外部，content 重组时读到的会是旧值，按钮文案不更新
        var isPreviewing by remember { mutableStateOf(false) }
        fun stopPreview() {
            ImportedAudioPreviewPlayer.stop()
            audioManager.restoreAfterPreview()
            isPreviewing = false
        }
        FrostedGlassSheet(
            visible = true,
            onDismissRequest = {
                stopPreview()
                onDismiss()
            }
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = ImportedAudioManager.sanitizeName(it) },
                    label = { Text(context.getString(R.string.imported_name_label)) },
                    placeholder = { Text(context.getString(R.string.imported_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = context.getString(R.string.imported_icon_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                IMPORTED_ICON_OPTIONS.chunked(ICON_ROW_SIZE).forEach { rowOptions ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowOptions.forEach { option ->
                            val selected = option.key == iconKey
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
                                        }
                                    )
                                    .clickable { iconKey = option.key },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = option.icon,
                                    contentDescription = option.key,
                                    modifier = Modifier.size(22.dp),
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                        repeat(ICON_ROW_SIZE - rowOptions.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // 底部按钮行：试听在左（与取消/确定同一水平线），其余靠右
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (previewFile != null) {
                    TextButton(
                        onClick = {
                            if (isPreviewing) {
                                stopPreview()
                            } else {
                                audioManager.duckForPreview()
                                ImportedAudioPreviewPlayer.start(context, previewFile) {
                                    isPreviewing = false
                                    audioManager.restoreAfterPreview()
                                }
                                isPreviewing = true
                            }
                        }
                    ) {
                        Text(
                            context.getString(
                                if (isPreviewing) R.string.imported_stop_preview else R.string.imported_preview
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (showUseDefaultAll) {
                    TextButton(
                        onClick = {
                            stopPreview()
                            onUseDefaultAll()
                        }
                    ) {
                        Text(context.getString(R.string.imported_use_default_all))
                    }
                }
                TextButton(
                    onClick = {
                        stopPreview()
                        onDismiss()
                    }
                ) {
                    Text(context.getString(R.string.imported_cancel))
                }
                TextButton(
                    onClick = {
                        stopPreview()
                        onConfirm(name, iconKey)
                    }
                ) {
                    Text(context.getString(R.string.imported_confirm))
                }
            }
        }
    }
}

/**
 * 删除确认弹窗：必须说明不会删除手机里的原文件。
 */
@Composable
fun ImportedAudioDeleteDialog(
    audio: ImportedAudio,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    FrostedPopup(visible = true) {
        FrostedGlassSheet(
            visible = true,
            onDismissRequest = onDismiss
        ) {
            Text(
                text = context.getString(R.string.imported_delete_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Text(
                text = context.getString(R.string.imported_delete_message, audio.displayName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) {
                    Text(context.getString(R.string.imported_cancel))
                }
                TextButton(onClick = onConfirm) {
                    Text(
                        text = context.getString(R.string.imported_delete_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

/**
 * 导入进度弹窗：显示当前文件序号与复制进度，支持取消。
 */
@Composable
fun ImportedAudioProgressDialog(
    text: String,
    progress: Float,
    onCancel: () -> Unit
) {
    val context = LocalContext.current

    FrostedPopup(visible = true) {
        FrostedGlassSheet(
            visible = true,
            onDismissRequest = {}
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                Text(text)
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onCancel) {
                    Text(context.getString(R.string.imported_cancel))
                }
            }
        }
    }
}

/**
 * 导入音频音量弹窗（与官方卡片音量弹窗视觉一致）。
 */
@Composable
fun ImportedVolumePopup(
    visible: Boolean,
    title: String,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    FrostedPopup(visible = visible) {
        FrostedGlassSheet(
            visible = true,
            onDismissRequest = onDismiss
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Slider(
                value = volume,
                onValueChange = onVolumeChange,
                modifier = Modifier.fillMaxWidth(),
                valueRange = 0f..1f,
                steps = 19
            )
        }
    }
}
