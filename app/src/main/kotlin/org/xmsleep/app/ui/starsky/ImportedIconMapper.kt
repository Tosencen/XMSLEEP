package org.xmsleep.app.ui.starsky

import androidx.compose.material.icons.filled.Water
import androidx.compose.material.icons.filled.Surfing
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Spoke
import androidx.compose.material.icons.filled.Sailing
import androidx.compose.material.icons.filled.NoiseAware
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Umbrella
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Anchor
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.Nature
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Cabin
import androidx.compose.material.icons.filled.Cottage
import androidx.compose.material.icons.filled.Chalet
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Subway
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.HotelClass
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.BakeryDining
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.SportsVolleyball
import androidx.compose.material.icons.filled.SportsGymnastics
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.RoomPreferences
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.EmojiNature
import androidx.compose.material.icons.filled.EmojiFoodBeverage
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Icecream
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 繁星「本地」分类的 Tab 哨兵 ID。
 *
 * 该分类在 UI 层注入，不写入远程清单缓存，避免刷新清单时被覆盖。
 */
const val IMPORTED_CATEGORY_ID = "__imported__"

/** 图标 key 失效时的兜底 key */
const val IMPORTED_ICON_KEY_GENERIC = "generic"

/** 每行显示的图标数量 */
const val ICON_ROW_SIZE = 6

/** 官方图标白名单：用户导入音频时从中选择 */
data class ImportedIconOption(val key: String, val icon: ImageVector)

/**
 * 可选图标列表（共 60 个）。
 *
 * key 一经发布不可更改：已保存的元数据按 key 还原图标，改名会导致老用户图标失效。
 */
val IMPORTED_ICON_OPTIONS: List<ImportedIconOption> = listOf(
    ImportedIconOption("rain", Icons.Default.Water),
    ImportedIconOption("waves", Icons.Default.Surfing),
    ImportedIconOption("forest", Icons.Default.Forest),
    ImportedIconOption("campfire", Icons.Default.LocalFireDepartment),
    ImportedIconOption("wind", Icons.Default.Air),
    ImportedIconOption("birds", Icons.Default.Spoke),
    ImportedIconOption("river", Icons.Default.Sailing),
    ImportedIconOption("noise", Icons.Default.NoiseAware),
    ImportedIconOption("music", Icons.Default.LibraryMusic),
    ImportedIconOption("piano", Icons.Default.Piano),
    ImportedIconOption("voice", Icons.Default.Radio),
    ImportedIconOption("meditation", Icons.Default.SelfImprovement),
    ImportedIconOption("umbrella", Icons.Default.Umbrella),
    ImportedIconOption("cloud", Icons.Default.Cloud),
    ImportedIconOption("snow", Icons.Default.AcUnit),
    ImportedIconOption("lightning", Icons.Default.Bolt),
    ImportedIconOption("anchor", Icons.Default.Anchor),
    ImportedIconOption("ocean", Icons.Default.Waves),
    ImportedIconOption("boat", Icons.Default.DirectionsBoat),
    ImportedIconOption("nature", Icons.Default.Nature),
    ImportedIconOption("crowd", Icons.Default.People),
    ImportedIconOption("pets", Icons.Default.Pets),
    ImportedIconOption("landscape", Icons.Default.Landscape),
    ImportedIconOption("terrain", Icons.Default.Terrain),
    ImportedIconOption("park", Icons.Default.Park),
    ImportedIconOption("cabin", Icons.Default.Cabin),
    ImportedIconOption("cottage", Icons.Default.Cottage),
    ImportedIconOption("chalet", Icons.Default.Chalet),
    ImportedIconOption("train", Icons.Default.Train),
    ImportedIconOption("subway", Icons.Default.Subway),
    ImportedIconOption("metro", Icons.Default.DirectionsSubway),
    ImportedIconOption("bus", Icons.Default.DirectionsBus),
    ImportedIconOption("hotel", Icons.Default.Hotel),
    ImportedIconOption("inn", Icons.Default.HotelClass),
    ImportedIconOption("meeting", Icons.Default.MeetingRoom),
    ImportedIconOption("restaurant", Icons.Default.Restaurant),
    ImportedIconOption("cafe", Icons.Default.LocalCafe),
    ImportedIconOption("bar", Icons.Default.LocalBar),
    ImportedIconOption("bakery", Icons.Default.BakeryDining),
    ImportedIconOption("pool", Icons.Default.Pool),
    ImportedIconOption("running", Icons.Default.DirectionsRun),
    ImportedIconOption("walking", Icons.Default.DirectionsWalk),
    ImportedIconOption("hiking", Icons.Default.Hiking),
    ImportedIconOption("basketball", Icons.Default.SportsBasketball),
    ImportedIconOption("football", Icons.Default.SportsFootball),
    ImportedIconOption("soccer", Icons.Default.SportsSoccer),
    ImportedIconOption("volleyball", Icons.Default.SportsVolleyball),
    ImportedIconOption("gym", Icons.Default.SportsGymnastics),
    ImportedIconOption("cycling", Icons.Default.DirectionsBike),
    ImportedIconOption("fitness", Icons.Default.FitnessCenter),
    ImportedIconOption("spa", Icons.Default.Spa),
    ImportedIconOption("chair", Icons.Default.Chair),
    ImportedIconOption("room", Icons.Default.RoomPreferences),
    ImportedIconOption("power", Icons.Default.OfflineBolt),
    ImportedIconOption("celebration", Icons.Default.Celebration),
    ImportedIconOption("flower", Icons.Default.LocalFlorist),
    ImportedIconOption("nature2", Icons.Default.EmojiNature),
    ImportedIconOption("drink", Icons.Default.EmojiFoodBeverage),
    ImportedIconOption("juice", Icons.Default.LocalDrink),
    ImportedIconOption("snowman", Icons.Default.Icecream),
)

/** 按 key 取图标，key 失效时兜底为通用图标 */
fun getImportedIcon(key: String?): ImageVector =
    IMPORTED_ICON_OPTIONS.firstOrNull { it.key == key }?.icon ?: Icons.Default.MusicNote

/**
 * 按文件名关键词猜测图标 key：导入时给一个合理的默认图标，用户可在编辑弹窗里改。
 *
 * 关键词表按优先级从高到低匹配，命中即返回；都不中则用通用图标。
 */
fun guessImportedIconKey(fileName: String): String {
    val name = fileName.lowercase()
    val rules: List<Pair<String, String>> = listOf(
        "rain" to "rain", "storm" to "lightning", "thunder" to "lightning",
        "wave" to "ocean", "sea" to "ocean", "ocean" to "ocean", "surf" to "waves",
        "river" to "river", "stream" to "river", "creek" to "river",
        "wind" to "wind", "breeze" to "wind", "air" to "wind",
        "fire" to "campfire", "campfire" to "campfire", "bonfire" to "campfire",
        "forest" to "forest", "tree" to "forest", "wood" to "forest",
        "bird" to "birds", "seagull" to "birds", "owl" to "birds",
        "night" to "night", "star" to "star", "space" to "star",
        "train" to "train", "rail" to "train", "metro" to "metro", "subway" to "subway",
        "car" to "car", "bus" to "bus", "plane" to "plane", "flight" to "plane",
        "cafe" to "cafe", "coffee" to "cafe", "restaurant" to "restaurant",
        "bar" to "bar", "pub" to "bar", "hotel" to "hotel",
        "pool" to "pool", "swim" to "pool",
        "run" to "running", "walk" to "walking", "hike" to "hiking",
        "piano" to "piano", "guitar" to "piano", "instrument" to "piano",
        "voice" to "voice", "vocal" to "voice", "talk" to "voice",
        "meditat" to "meditation", "yoga" to "meditation", "zen" to "meditation",
        "music" to "music", "song" to "music", "melody" to "music",
        "snow" to "snow", "winter" to "snow", "ice" to "snow",
        "cloud" to "cloud", "thunder" to "cloud",
        "nature" to "nature", "leaf" to "nature", "garden" to "flower",
        "flower" to "flower", "plant" to "flower",
        "white noise" to "noise", "noise" to "noise", "static" to "noise",
        "sport" to "gym", "gym" to "gym", "workout" to "fitness",
        "spa" to "spa", "massage" to "spa", "calm" to "spa",
        "drink" to "juice", "juice" to "juice", "coffee shop" to "cafe",
    )
    for ((keyword, key) in rules) {
        if (name.contains(keyword)) return key
    }
    return IMPORTED_ICON_KEY_GENERIC
}
