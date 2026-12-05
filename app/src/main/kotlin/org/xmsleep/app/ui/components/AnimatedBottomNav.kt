package org.xmsleep.app.ui.components

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// 对齐 Android View DecelerateInterpolator(factor=1)，收尾比 FastOutSlowIn 更自然
private val NavDecelerateEasing = Easing { t -> 1f - (1f - t) * (1f - t) }

private const val PILL_LAYOUT_ID = "pill"
private fun itemLayoutId(id: Int) = "item_$id"

data class AnimatedNavItem(
    val id: Int,
    val icon: ImageVector,
    val label: String,
    val onLongClick: (() -> Unit)? = null,
)

/**
 * 胶囊底 + 滑入式底部导航。
 *
 * 借鉴 SmoothBottomBar 的核心机制：
 * - 单一 updateTransition 统管胶囊宽度 / 项宽度 / 文字透明度 / 图标颜色 / 胶囊位置，
 *   所有属性共享同一动画时钟，从机制上杜绝不同步。
 * - 标题宽度用 TextMeasurer 预测量并缓存，项宽度按内容计算而非写死，适配多语言。
 * - 文字只改 alpha 不改宽度，外层 clipToBounds 防止淡出文字溢出压到邻项。
 * - 自定义 Layout 手动定位胶囊与 item，胶囊 x 用插值动画实现平滑滑动。
 *
 * 外层 Haze 毛玻璃由调用方在 Surface 上处理，本组件只负责导航内容。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AnimatedBottomNav(
    items: List<AnimatedNavItem>,
    selectedId: Int,
    onItemSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = Color.White,
    unselectedColor: Color = Color.White.copy(alpha = 0.6f),
    pillColor: Color = Color.White.copy(alpha = 0.18f),
    textColor: Color = Color.White,
    iconSize: Dp = 20.dp,
    iconMargin: Dp = 4.dp,
    itemPadding: Dp = 20.dp,
    pillHeight: Dp = 48.dp,
    textSize: TextUnit = 10.sp,
    sideMargins: Dp = 0.dp,
    minSpacing: Dp = 4.dp,
    durationMillis: Int = 240,
) {
    if (items.isEmpty()) return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    // 标题宽度缓存：只在 items / textSize 变化时重算，不随动画逐帧测量
    val titleWidthById = remember(items, textSize) {
        items.associate { item ->
            item.id to textMeasurer.measure(
                text = item.label,
                style = TextStyle(fontSize = textSize, fontWeight = FontWeight.Bold),
            ).size.width.toFloat()
        }
    }
    val inactiveWidth = iconSize + itemPadding * 2
    fun activeWidth(id: Int): Dp {
        val titleWidthDp = with(density) { (titleWidthById[id] ?: 0f).toDp() }
        return iconSize + iconMargin + titleWidthDp + itemPadding * 2
    }

    val selectedIndex = items.indexOfFirst { it.id == selectedId }
    val validSelected = selectedIndex in items.indices

    val transition = updateTransition(targetState = selectedId, label = "AnimatedBottomNav")
    val dpSpec = tween<Dp>(durationMillis, easing = NavDecelerateEasing)
    val floatSpec = tween<Float>(durationMillis, easing = NavDecelerateEasing)
    val colorSpec = tween<Color>(durationMillis, easing = NavDecelerateEasing)

    // 胶囊宽度 = 当前选中项宽度，与项宽度共用同一 spec，不可能漂移
    val pillWidth by transition.animateDp(
        transitionSpec = { dpSpec },
        label = "pillWidth",
    ) { state ->
        val idx = items.indexOfFirst { it.id == state }
        if (idx in items.indices) activeWidth(state) else 0.dp
    }

    // 胶囊位置用浮点索引插值，让它在切换时平滑滑到下一项，而不是瞬移
    val selectedPosition by transition.animateFloat(
        transitionSpec = { floatSpec },
        label = "selectedPosition",
    ) { state ->
        val idx = items.indexOfFirst { it.id == state }
        if (idx >= 0) idx.toFloat() else 0f
    }

    Layout(
        modifier = modifier,
        content = {
            if (validSelected) {
                Box(
                    Modifier
                        .layoutId(PILL_LAYOUT_ID)
                        .width(pillWidth)
                        .height(pillHeight)
                        .background(pillColor, RoundedCornerShape(pillHeight / 2)),
                )
            }

            items.forEach { item ->
                val itemWidth by transition.animateDp(
                    transitionSpec = { dpSpec },
                    label = "width_${item.id}",
                ) { state -> if (state == item.id) activeWidth(item.id) else inactiveWidth }
                val itemAlpha by transition.animateFloat(
                    transitionSpec = { floatSpec },
                    label = "alpha_${item.id}",
                ) { state -> if (state == item.id) 1f else 0f }
                val itemTint by transition.animateColor(
                    transitionSpec = { colorSpec },
                    label = "tint_${item.id}",
                ) { state -> if (state == item.id) selectedColor else unselectedColor }

                NavItemContent(
                    item = item,
                    alpha = itemAlpha,
                    tint = itemTint,
                    titleWidthPx = titleWidthById[item.id] ?: 0f,
                    textColor = textColor,
                    iconSize = iconSize,
                    iconMargin = iconMargin,
                    textSize = textSize,
                    onClick = { onItemSelected(item.id) },
                    modifier = Modifier
                        .layoutId(itemLayoutId(item.id))
                        .width(itemWidth)
                        // 淡出中的文字不收缩，只淡出；裁掉溢出部分，避免压到邻项
                        .clipToBounds(),
                )
            }
        },
    ) { measurables, constraints ->
        val itemPlaceables = items.map { item ->
            measurables.first { it.layoutId == itemLayoutId(item.id) }.measure(Constraints())
        }
        val pillPlaceable = if (validSelected) {
            measurables.first { it.layoutId == PILL_LAYOUT_ID }.measure(Constraints())
        } else {
            null
        }

        val containerWidthPx = constraints.maxWidth
        val containerHeightPx = if (constraints.hasBoundedHeight) {
            constraints.maxHeight
        } else {
            pillHeight.roundToPx()
        }

        val itemWidthsPx = itemPlaceables.map { it.width }
        val sideMarginsPx = sideMargins.roundToPx()
        val itemSpacingPx = minSpacing.roundToPx()
        val contentWidthPx = itemWidthsPx.sum()
        val gapCount = (items.size - 1).coerceAtLeast(1)
        val gapPx = ((containerWidthPx - sideMarginsPx * 2 - contentWidthPx).toFloat() / gapCount)
            .coerceAtLeast(itemSpacingPx.toFloat())

        val logicalX = IntArray(items.size)
        var cursor = sideMarginsPx
        for (i in items.indices) {
            logicalX[i] = cursor
            cursor += itemWidthsPx[i] + gapPx.roundToInt()
        }

        layout(containerWidthPx, containerHeightPx) {
            // 先放胶囊（底层），再放 item（上层），否则实色胶囊会盖住图标和文字
            if (pillPlaceable != null) {
                // 浮点索引插值：切换时胶囊从旧项位置滑到新项位置
                val lower = selectedPosition.toInt().coerceIn(0, items.lastIndex)
                val upper = (lower + 1).coerceAtMost(items.lastIndex)
                val fraction = selectedPosition - lower
                val baseX = logicalX[lower] + (logicalX[upper] - logicalX[lower]) * fraction
                pillPlaceable.place(
                    x = baseX.roundToInt(),
                    y = (containerHeightPx - pillPlaceable.height) / 2,
                )
            }
            itemPlaceables.forEachIndexed { i, placeable ->
                placeable.place(logicalX[i], (containerHeightPx - placeable.height) / 2)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavItemContent(
    item: AnimatedNavItem,
    alpha: Float,
    tint: Color,
    titleWidthPx: Float,
    textColor: Color,
    iconSize: Dp,
    iconMargin: Dp,
    textSize: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    // 选中时图标向 start 侧让位，给文字腾空间；Dp offset 自动适配 RTL
    val iconShift = with(density) { (titleWidthPx / 2f * alpha).toDp() }

    Box(
        modifier = modifier
            .combinedClickable(
                // 去掉默认的矩形 ripple，按下时不会出现方块高亮
                interactionSource = null,
                indication = null,
                onClick = onClick,
                onLongClick = item.onLongClick,
                role = Role.Tab,
            )
            .semantics { contentDescription = item.label },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .offset(x = -iconShift)
                .size(iconSize),
        )

        BasicText(
            text = item.label,
            style = TextStyle(
                color = textColor.copy(alpha = alpha),
                fontSize = textSize,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.offset(x = iconSize / 2 + iconMargin),
        )
    }
}
