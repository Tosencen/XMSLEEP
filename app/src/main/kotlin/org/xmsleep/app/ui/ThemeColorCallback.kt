package org.xmsleep.app.ui

import androidx.compose.ui.graphics.Color
import com.airbnb.lottie.value.LottieFrameInfo
import com.airbnb.lottie.value.LottieValueCallback
import com.materialkolor.hct.Hct
import com.materialkolor.ktx.toHct
import kotlin.math.abs
import org.xmsleep.app.audio.AudioManager

/**
 * 自定义颜色回调，根据原颜色的亮度和饱和度动态映射到主题色系或灰色系
 */
internal class ThemeColorCallback(
    private val darkColor: Int,
    private val mediumColor: Int,
    private val lightColor: Int,
    private val secondaryColor: Int,
    private val backgroundColor: Int,
    private val darkGrayColor: Int,
    private val mediumGrayColor: Int,
    private val lightGrayColor: Int,
    private val primaryHct: Hct,
    private val isDarkMode: Boolean
) : LottieValueCallback<Int>() {
    override fun getValue(frameInfo: LottieFrameInfo<Int>): Int {
        // LottieFrameInfo的value属性可能为null，使用startValue或endValue
        val originalColor = frameInfo.startValue ?: frameInfo.endValue ?: return mediumColor

        // 计算原颜色的亮度（使用相对亮度公式）
        val originalArgb = originalColor
        val r = (originalArgb ushr 16) and 0xFF
        val g = (originalArgb ushr 8) and 0xFF
        val b = originalArgb and 0xFF

        // 计算相对亮度（0-1之间的值）
        val luminance = (0.299 * r.toDouble() + 0.587 * g.toDouble() + 0.114 * b.toDouble()) / 255.0

        // 计算颜色的饱和度（用于识别背景）
        val max = maxOf(r, g, b).toDouble()
        val min = minOf(r, g, b).toDouble()
        val saturation = if (max == 0.0) 0.0 else (max - min) / max

        // 识别灰色系颜色（低饱和度但不是极端亮/暗的颜色）
        // 灰色系应该保持为灰色，而不是映射为彩色主题色
        val isGrayColor = saturation < 0.15 && luminance > 0.15 && luminance < 0.85

        // 如果是灰色系，使用对应的灰色
        if (isGrayColor) {
            // 根据原始亮度映射到灰色系
            return when {
                luminance < 0.35 -> darkGrayColor
                luminance < 0.65 -> mediumGrayColor
                else -> lightGrayColor
            }
        }

        // 识别背景元素：
        // 背景blob通常是浅色、低饱和度的填充色（没有描边的区域）
        // 浅色模式：高亮度（>0.7）、低饱和度（<0.5）
        // 深色模式：也要识别原本高亮度的背景（>0.6），通过饱和度和颜色特征判断
        val isLikelyBackground = if (isDarkMode) {
            // 深色模式：识别原本是浅色的背景blob
            // 高亮度（>0.6）且低饱和度（<0.5），这是典型的浅色背景特征
            // 即使原动画是浅色，在深色模式下也要映射为较暗的主题色背景
            (luminance > 0.6 && saturation >= 0.15 && saturation < 0.5) ||
            // 或者中等亮度但饱和度较低（可能是背景）
            (luminance >= 0.4 && saturation >= 0.15 && saturation < 0.3)
        } else {
            // 浅色模式：背景通常是高亮度、低饱和度的填充色
            luminance > 0.7 && saturation >= 0.15 && saturation < 0.5
        }

        // 如果识别为背景，使用对应的主题色
        if (isLikelyBackground) {
            return backgroundColor
        }

        // 根据亮度映射到不同的主题色深浅版本，形成清晰的分层
        // 深色模式下，人物的主要部分（帽子、衣服、头发）应该使用相对一致的中间色
        // 避免过亮导致的米黄色/beige感
        return when {
            // 非常暗的部分（亮度 < 0.25）- 使用深色（用于鞋子、阴影等）
            luminance < 0.25 -> darkColor
            // 暗到中等亮度（0.25 - 0.55）- 使用中间色（人物主要部分）
            // 这样可以让人物的帽子、衣服、头发颜色更协调
            luminance < 0.55 -> {
                // 如果原颜色比较接近主色调（通过色相判断），使用中间色
                // 否则使用secondary色作为变化
                try {
                    val originalHct = Color(originalArgb).toHct()
                    val hueDiff = abs(originalHct.hue - primaryHct.hue)
                    if (hueDiff < 30 || hueDiff > 330) {
                        // 色相接近主色，使用中间色（人物主要部分）
                        mediumColor
                    } else {
                        // 色相差异较大，使用secondary色
                        secondaryColor
                    }
                } catch (e: Exception) {
                    // 如果转换失败，使用中间色
                    mediumColor
                }
            }
            // 较亮的中间亮度（0.55 - 0.75）- 仍然主要使用中间色，保持人物颜色协调
            luminance < 0.75 -> {
                // 对于原本较亮的颜色，在深色模式下稍微提亮，但不要太亮
                if (isDarkMode) {
                    mediumColor // 深色模式下保持中等亮度，避免过亮
                } else {
                    lightColor // 浅色模式下可以使用较亮的颜色
                }
            }
            // 非常亮的部分（亮度 >= 0.75）- 使用浅色（用于高光、描边等）
            else -> lightColor
        }
    }
}

/**
 * 声音模块数据类
 */
data class SoundItem(
    val sound: AudioManager.Sound,
    val name: String,
    val animationRes: Int,
    val color: Color
)
