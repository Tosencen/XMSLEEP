package org.xmsleep.app.ui.components

import android.os.Build

/**
 * 背景模糊（backdrop blur）能力判定。
 *
 * 背景模糊依赖 Android 12（API 31）起的 RenderEffect / RenderNode 硬件模糊。
 * Haze 在 API 31 以下只会绘制底色，不会执行模糊，因此需要提前判断并降级，
 * 否则界面上会出现「一块实心色」这种看起来像坏掉的效果。
 *
 * 华为/鸿蒙是比较特殊的一类：其 Android 兼容层的版本号往往已经达标，
 * 但渲染管线在部分机型上不会真正输出模糊，或在高负载时直接跳过。
 * 这类机型统一按不支持处理，走不依赖 GPU 的实心导航栏形态。
 */
object BlurCapability {

    /** 当前设备是否能真正渲染背景模糊。 */
    val isSupported: Boolean by lazy { detect() }

    private fun detect(): Boolean {
        // API 31 以下没有任何硬件模糊能力
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return !isBlurRiskDevice()
    }

    private fun isBlurRiskDevice(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val isHuawei = manufacturer.contains("huawei") || brand.contains("huawei")
        if (isHuawei) {
            // 只有较新的鸿蒙基线（API 34+）模糊输出相对可靠，
            // 早期兼容层机型一律降级为实心导航栏
            return Build.VERSION.SDK_INT < 34
        }
        return false
    }
}