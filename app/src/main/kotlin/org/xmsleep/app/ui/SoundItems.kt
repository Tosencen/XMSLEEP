package org.xmsleep.app.ui

import android.content.Context
import androidx.compose.material3.ColorScheme
import org.xmsleep.app.R
import org.xmsleep.app.audio.AudioManager

/**
 * 构建 16 个内置声音模块的数据列表（使用字符串资源以支持语言切换）
 */
internal fun buildSoundItems(context: Context, colorScheme: ColorScheme): List<SoundItem> {
    return listOf(
        // 1. 早晨咖啡
        SoundItem(
            AudioManager.Sound.MORNING_COFFEE,
            context.getString(R.string.sound_morning_coffee),
            R.drawable.morning_coffee,
            colorScheme.primaryContainer
        ),
        // 2. 风车
        SoundItem(
            AudioManager.Sound.WINDMILL,
            context.getString(R.string.sound_windmill),
            R.drawable.windmill,
            colorScheme.tertiaryContainer
        ),
        // 3. 伞上雨声
        SoundItem(
            AudioManager.Sound.UMBRELLA_RAIN,
            context.getString(R.string.sound_umbrella_rain),
            R.drawable.umbrella_rain,
            colorScheme.primary
        ),
        // 4. 打字机
        SoundItem(
            AudioManager.Sound.TYPEWRITER,
            context.getString(R.string.sound_typewriter),
            R.drawable.typewriter,
            colorScheme.secondaryContainer
        ),
        // 5. 时钟
        SoundItem(
            AudioManager.Sound.CLOCK,
            context.getString(R.string.sound_clock),
            R.drawable.clock,
            colorScheme.errorContainer
        ),
        // 6. 划船
        SoundItem(
            AudioManager.Sound.ROWING,
            context.getString(R.string.sound_rowing),
            R.drawable.rowing,
            colorScheme.error
        ),
        // 7. 森林鸟鸣
        SoundItem(
            AudioManager.Sound.FOREST_BIRDS,
            context.getString(R.string.sound_forest_birds),
            R.drawable.forest_birds,
            colorScheme.primary
        ),
        // 8. 漂流
        SoundItem(
            AudioManager.Sound.DRIFTING,
            context.getString(R.string.sound_drifting),
            R.drawable.drifting,
            colorScheme.error
        ),
        // 9. 打雷
        SoundItem(
            AudioManager.Sound.THUNDER,
            context.getString(R.string.sound_thunder),
            R.drawable.thunder,
            colorScheme.tertiaryContainer
        ),
        // 10. 篝火
        SoundItem(
            AudioManager.Sound.CAMPFIRE,
            context.getString(R.string.sound_campfire),
            R.drawable.campfire,
            colorScheme.secondary
        ),
        // 11. 雪地徒步
        SoundItem(
            AudioManager.Sound.SNOW_WALKING,
            context.getString(R.string.sound_snow_walking),
            R.drawable.snow_walking,
            colorScheme.secondaryContainer
        ),
        // 12. 起风了
        SoundItem(
            AudioManager.Sound.WIND,
            context.getString(R.string.sound_wind),
            R.drawable.wind,
            colorScheme.tertiary
        ),
        // 13. 大雨
        SoundItem(
            AudioManager.Sound.HEAVY_RAIN,
            context.getString(R.string.sound_heavy_rain),
            R.drawable.heavy_rain,
            colorScheme.primaryContainer
        ),
        // 14. 图书馆
        SoundItem(
            AudioManager.Sound.LIBRARY,
            context.getString(R.string.sound_library),
            R.drawable.library,
            colorScheme.tertiary
        ),
        // 15. 键盘
        SoundItem(
            AudioManager.Sound.KEYBOARD,
            context.getString(R.string.sound_keyboard),
            R.drawable.keyboard,
            colorScheme.primaryContainer
        ),
        // 16. 办公室
        SoundItem(
            AudioManager.Sound.OFFICE,
            context.getString(R.string.sound_office),
            R.drawable.office,
            colorScheme.secondary
        )
    )
}
