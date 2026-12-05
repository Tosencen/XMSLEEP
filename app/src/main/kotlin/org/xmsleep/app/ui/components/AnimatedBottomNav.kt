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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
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
 * - 单一 updateTransition 统管胶囊宽度 / 胶囊位置 / 项宽度 / 文字透明度 / 图标颜色，
 *   所有属性共享同一动画时钟，从机制上杜绝不同步。
 * - 标题宽度用 TextMeasurer 预测量并缓存，项宽度按内容计算而非写死，适配多语言。
 * - 文字只改 alpha 不改宽度，外层 clipToBounds 防止淡出文字溢出压到邻项。
 * - 自定义 Layout 手动定位胶囊与 item。
 *
 * 针对窄屏（真机）额外做了两处修正：
 * 1. 宽度按容器可用空间求解：空间不足时自动压缩内边距并限制标题宽度，
 *    保证最长的标签选中时总宽也不超出容器，首尾始终留有 sideMargins，不会贴边。
 * 2. 胶囊位置按「该项被选中时的最终布局」计算，切换时从旧位置一次平滑滑到新位置，
 *    不会逐段经过中间项而出现走走停停的迟滞感。
 *
 * 外层 Haze 毛玻璃由调用方在 Surface 上处理，本组件只负责导航内容。
 */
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
    itemPadding: Dp = 16.dp,
    pillHeight: Dp = 48.dp,
    textSize: TextUnit = 10.sp,
    sideMargins: Dp = 16.dp,
    minSpacing: Dp = 4.dp,
    durationMillis: Int = 220,
) {
    if (items.isEmpty()) return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    // 标题宽度缓存：只在 items / textSize 变化时重算，不随动画逐帧测量
    val titleWidthsPx = remember(items, textSize, density) {
        items.associate { item ->
            item.id to with(density) {
                textMeasurer.measure(
                    text = item.label,
                    style = TextStyle(fontSize = textSize, fontWeight = FontWeight.Bold),
                ).size.width.toFloat()
            }
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val containerWidth = maxWidth
        val n = items.size
        val avail = containerWidth - sideMargins * 2

        val availPx = with(density) { avail.toPx() }
        val iconPx = with(density) { iconSize.toPx() }
        val iconMarginPx = with(density) { iconMargin.toPx() }
        val minSpacingPx = with(density) { minSpacing.toPx() }
        val itemPaddingPx = with(density) { itemPadding.toPx() }
        val maxTitlePx = titleWidthsPx.values.maxOrNull() ?: 0f

        // 正向求解：先按最长标题算出总需求，放不下时依次压缩
        //   ① 项内边距 → ② 项间距 → ③ 标题宽度（最后才裁标题）
        // 保证总宽始终不超过可用宽度，首尾 tab 不会被挤出容器（胶囊贴边）
        fun totalNeeded(pad: Float, gap: Float, title: Float): Float =
            (n - 1) * (iconPx + pad * 2) + (iconPx + iconMarginPx + title + pad * 2) +
                (n - 1) * gap

        var pad = itemPaddingPx
        var gap = minSpacingPx
        var title = maxTitlePx

        // ① 压缩项内边距
        while (pad > 0f && totalNeeded(pad, gap, title) > availPx) {
            pad -= 1f
        }
        // ② 压缩项间距
        while (gap > 0f && totalNeeded(pad, gap, title) > availPx) {
            gap -= 1f
        }
        // ③ 仍放不下才裁标题（极窄屏兜底）
        if (totalNeeded(pad, gap, title) > availPx) {
            title = (availPx - totalNeeded(pad, gap, 0f)).coerceAtLeast(0f)
        }
        val titleAllowancePx = title

        val inactiveWidthPx = iconPx + pad * 2
        val inactiveWidth = with(density) { inactiveWidthPx.toDp() }
        fun activeWidthPx(id: Int): Float =
            iconPx + iconMarginPx + minOf(titleWidthsPx[id] ?: 0f, titleAllowancePx) + pad * 2
        fun activeWidth(id: Int): Dp = with(density) { activeWidthPx(id).toDp() }

        // 间距按最长标题预留，切换时图标位置不跳动
        val reservedActiveWidthPx =
            iconPx + iconMarginPx + minOf(maxTitlePx, titleAllowancePx) + pad * 2
        // 剩余空间尽量平分给各项间距（不小于求解出的最小间距）
        val gapPx = if (n > 1) {
            ((availPx - reservedActiveWidthPx - inactiveWidthPx * (n - 1)) / (n - 1))
                .coerceAtLeast(gap)
        } else {
            0f
        }

        val transition = updateTransition(targetState = selectedId, label = "AnimatedBottomNav")
        val dpSpec = tween<Dp>(durationMillis, easing = NavDecelerateEasing)
        val floatSpec = tween<Float>(durationMillis, easing = NavDecelerateEasing)
        val colorSpec = tween<Color>(durationMillis, easing = NavDecelerateEasing)

        // 胶囊宽度 = 该项被选中时的宽度，与项宽度共用同一 spec，不可能漂移
        val pillWidthPx by transition.animateFloat(
            transitionSpec = { floatSpec },
            label = "pillWidth",
        ) { state ->
            val idx = items.indexOfFirst { it.id == state }
            if (idx in items.indices) activeWidthPx(state) else 0f
        }

        val containerWidthPx = with(density) { containerWidth.toPx() }
        val sidePx = with(density) { sideMargins.toPx() }

        // 某一项被选中时的最终布局（该项为 activeWidth，其余为 inactiveWidth）
        fun finalSlotX(activeIdx: Int): IntArray {
            val widths = IntArray(n) { i ->
                if (i == activeIdx) activeWidthPx(items[i].id).roundToInt() else inactiveWidthPx.roundToInt()
            }
            val total = widths.sum() + gapPx.roundToInt() * (n - 1)
            val start = sidePx.roundToInt() + (containerWidthPx.roundToInt() - total) / 2
            val xs = IntArray(n)
            var cursor = start
            for (i in 0 until n) {
                xs[i] = cursor
                cursor += widths[i] + gapPx.roundToInt()
            }
            return xs
        }

        // 胶囊位置：旧项最终位置 → 新项最终位置，一次平滑滑过，不逐段折返
        val pillX by transition.animateFloat(
            transitionSpec = { floatSpec },
            label = "pillX",
        ) { state ->
            val idx = items.indexOfFirst { it.id == state }
            if (idx in items.indices) finalSlotX(idx)[idx].toFloat() else 0f
        }

        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                Box(
                    Modifier
                        .layoutId(PILL_LAYOUT_ID)
                        .width(with(density) { pillWidthPx.toDp() })
                        .height(pillHeight)
                        .background(pillColor, RoundedCornerShape(pillHeight / 2)),
                )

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
                        titleWidthPx = titleWidthsPx[item.id] ?: 0f,
                        labelWidth = with(density) {
                            minOf(titleWidthsPx[item.id] ?: 0f, titleAllowancePx).toDp()
                        },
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
            val pillPlaceable = measurables.firstOrNull { it.layoutId == PILL_LAYOUT_ID }
                ?.measure(Constraints())

            val containerHeightPx = if (constraints.hasBoundedHeight) {
                constraints.maxHeight
            } else {
                with(density) { pillHeight.roundToPx() }
            }

            // 用动画中的实际宽度排布，整行在可用空间内居中
            val itemWidthsPx = itemPlaceables.map { it.width }
            val totalPx = itemWidthsPx.sum() + gapPx.roundToInt() * (n - 1)
            val startX = sidePx.roundToInt() + (containerWidthPx.roundToInt() - totalPx) / 2

            val slotX = IntArray(n)
            var cursor = startX
            for (i in 0 until n) {
                slotX[i] = cursor
                cursor += itemWidthsPx[i] + gapPx.roundToInt()
            }

            layout(containerWidthPx.roundToInt(), containerHeightPx) {
                // 先放胶囊（底层），再放 item（上层），否则实色胶囊会盖住图标和文字
                if (pillPlaceable != null) {
                    pillPlaceable.place(
                        x = pillX.roundToInt(),
                        y = (containerHeightPx - pillPlaceable.height) / 2,
                    )
                }
                itemPlaceables.forEachIndexed { i, placeable ->
                    placeable.place(slotX[i], (containerHeightPx - placeable.height) / 2)
                }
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
    labelWidth: Dp,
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

        Box(
            modifier = Modifier
                .offset(x = iconSize / 2 + iconMargin)
                .width(labelWidth)
                .clipToBounds(),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicText(
                text = item.label,
                style = TextStyle(
                    color = textColor.copy(alpha = alpha),
                    fontSize = textSize,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
