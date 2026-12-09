@file:OptIn(UnstableSpwWorkshopApi::class, ExperimentalComposeUiApi::class)

package com.spwmods.waerwak.listenstats

import com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spwmods.waerwak.listenstats.stats.MissingStore
import com.spwmods.waerwak.listenstats.ui.GlassMaterial
import com.spwmods.waerwak.listenstats.ui.GlassPanel
import com.spwmods.waerwak.listenstats.ui.LocalSaltPalette
import com.spwmods.waerwak.listenstats.ui.SaltDesign
import com.spwmods.waerwak.listenstats.ui.rememberCover
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** SaltUI 分组的标题行：强调色竖条 + 标题 */
@Composable
internal fun GroupHeader(title: String) {
    Row(
        Modifier.padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = SaltDesign.shapeInner,
            color = LocalSaltPalette.current.highlight,
            modifier = Modifier.size(width = 3.dp, height = 16.dp)
        ) {}
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            fontSize = SaltDesign.fontSizeSectionTitle,
            fontWeight = SaltDesign.weightSectionTitle,
            color = LocalSaltPalette.current.text
        )
    }
}


/** 单曲行徽章：已判定缺失就是「缺失」，否则空串（不占位） */
internal fun missingBadgeOf(key: String): String =
    if (MissingStore.isMissingKey(key)) "缺失" else ""

/** 聚合行徽章：全缺 → 全部缺失；缺一部分 → 部分缺失 */
internal fun missingGroupBadge(missing: Int, total: Int): String = when {
    missing <= 0 -> ""
    total > 0 && missing >= total -> "全部缺失"
    else -> "部分缺失"
}


/**
 * 「缺失」胶囊徽章
 *
 * 强调色 14% 铺底 + 强调色文字，字号比歌名小一档（歌名 13sp → 这里 11sp），
 * 高度靠垂直 padding 撑，圆角取高度一半做成胶囊。
 */
@Composable
internal fun MissingBadge(text: String) {
    val accent = LocalSaltPalette.current.highlight
    Box(
        Modifier
            .drawBehind {
                drawRoundRect(
                    color = accent.copy(alpha = 0.14f),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    size = size
                )
            }
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text(
            text,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            color = accent
        )
    }
}


/** 标题 + 可选徽章的一行；标题过长只吃掉剩余宽度，不挤掉徽章 */
@Composable
internal fun TitleWithBadge(title: String, badge: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            fontSize = SaltDesign.fontSizeMain,
            lineHeight = 17.sp,
            color = LocalSaltPalette.current.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (badge.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            MissingBadge(badge)
        }
    }
}


/** 紧凑版条目（窄列用）：封面 + 标题/副标题 + 右侧单值 */
@Composable
internal fun CompactListRow(
    coverId: String,
    title: String,
    summary: String,
    value: String,
    badge: String = "",
    trackKey: String = "",
    onClick: ((String) -> Unit)? = null,
    /** 双击曲目：直接播放（与排行页一致） */
    onDoubleClick: (() -> Unit)? = null
) {
    val content: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackCover(coverId, 30.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                TitleWithBadge(title, badge)
                if (summary.isNotBlank()) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        summary,
                        fontSize = SaltDesign.fontSizeSub,
                        lineHeight = 14.sp,
                        color = LocalSaltPalette.current.subText
                    )
                }
            }
            Text(value, fontSize = SaltDesign.fontSizeSub, color = LocalSaltPalette.current.subText)
        }
    }
    if (trackKey.isNotBlank() && onClick != null) {
        TappableRowSurface(
            onTap = { onClick(trackKey) },
            onDoubleTap = onDoubleClick
        ) { content() }
    } else {
        Box(Modifier.fillMaxWidth()) { content() }
    }
}


/** SaltUI 风格的圆角分组容器（RoundedColumn 的简化版） */
@Composable
internal fun SaltGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalSaltPalette.current
    // 分组卡片描边：宿主 8 种外观组合都有 1px 边框，颜色由调色板按样式分档
    val border = if (p.cardBorder.alpha > 0f) {
        BorderStroke(1.dp, SolidColor(p.cardBorder))
    } else {
        null
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SaltDesign.shapeLarge,
        color = p.subBackground,
        border = border
    ) {
        Column(
            Modifier.padding(horizontal = SaltDesign.padding, vertical = SaltDesign.subPadding),
            content = content
        )
    }
}


/** 行分隔线：SPW 原版无行间分隔线，只保留等高空白（1dp 占位避免行距跳动） */
@Composable
internal fun RowDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp))
}

// ---------------------------------------------------------------- Tab: 排行（歌曲 / 专辑 / 艺术家 合并）


/** 可滚动区域（宿主裁掉了 verticalScroll / LazyColumn，这里用滚轮 + 偏移自实现）
 *  [resetKey] 变化时重置滚动位置（每个 Tab 各自独立） */
@Composable
internal fun ScrollArea(
    resetKey: Any,
    content: @Composable () -> Unit
) {
    var viewportH by remember { mutableStateOf(0) }
    var contentH by remember { mutableStateOf(0) }
    var offsetY by remember(resetKey) { mutableStateOf(0f) }

    Surface(Modifier.fillMaxSize(), color = Color.Transparent) {
        Box(
            Modifier.fillMaxSize()
                .onGloballyPositioned {
                    val h = it.size.height
                    // 只在尺寸真变了时写，避免布局回调里反复触发重组
                    if (h != viewportH) {
                        viewportH = h
                        // 窗口拉高后超出量变小：偏移要跟着收敛，否则底部会留白
                        val max = scrollMax(h, contentH)
                        if (offsetY > max) offsetY = max
                    }
                }
                .onPointerEvent(PointerEventType.Scroll) { event ->
                    // 注意：onPointerEvent 的回调会被 pointerInput 冻结在首次组合，
                    // 所以这里必须从 State 实时读取，不能用组合期的局部变量
                    val vh = viewportH
                    val max = scrollMax(viewportH, contentH)
                    if (max > 0f) {
                        val stepNow = if (vh > 0) (vh / 4f).coerceAtLeast(60f) else 60f
                        val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                        offsetY = (offsetY + dy * stepNow).coerceIn(0f, max)
                    }
                }
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        // 以无界高度测量（允许溢出），但报告高度不超过父约束，并从 (0,0) 放置
                        val placeable = measurable.measure(
                            constraints.copy(maxHeight = Constraints.Infinity)
                        )
                        layout(placeable.width, placeable.height.coerceAtMost(constraints.maxHeight)) {
                            placeable.place(0, 0)
                        }
                    }
                    .graphicsLayer {
                        val max = scrollMax(viewportH, contentH)
                        val off = if (offsetY > max) max else if (offsetY < 0f) 0f else offsetY
                        translationY = -off
                    }
            ) {
                Box(
                    Modifier.fillMaxWidth().onSizeChanged {
                        contentH = it.height
                        // 内容变短（刷新/切页）时同样收敛偏移
                        val max = scrollMax(viewportH, it.height)
                        if (offsetY > max) offsetY = max
                    }
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * 可滚动的最大偏移
 *
 * 只要内容比视口高就允许滚动，差多少滚多少（内容完全放得下时才禁用）。
 * 曾经用「差值不到 60px 视为不可滚」的死区，导致窗口只裁掉底部半截时
 * 无法滚动、底部内容永远看不全；现在只保留 1px 容差，用来吸收两层测量
 * 之间的像素取整误差。
 */
internal fun scrollMax(viewportH: Int, contentH: Int): Float {
    if (viewportH <= 0 || contentH <= 0) return 0f
    val raw = (contentH - viewportH).toFloat()
    return if (raw > 1f) raw else 0f
}

/**
 * 弹层骨架：宽度固定、高度不超过可视区域，超出部分可滚动
 *
 * 与 [ScrollArea] 的差别：
 *  - 高度按内容自适应（内容少时收紧，不拉满）；
 *  - 用「布局平移」而不是 graphicsLayer，滚动后按钮/列表项的点击位置不会错位；
 *  - 可视区上下各留 48px，窗口再短也能露出弹层顶部和底部按钮。
 *
 * [resetKey] 变化时滚动位置复位（例如曲目详情里换了一首歌）。
 */
@Composable
internal fun DialogPanel(
    width: Dp,
    onDismiss: () -> Unit,
    resetKey: Any = Unit,
    glassLevel: Int = 1,
    content: @Composable () -> Unit
) {
    val p = LocalSaltPalette.current
    val density = LocalDensity.current
    // 液态玻璃：与宿主右键菜单同一材质，拿不到源/API 时保持原不透明底。
    // 玻璃生效时必须把阴影归零：Compose Desktop 会把 shadowElevation 画进形状内部，
    // 在玻璃面上表现为「框里又一层实色」（宿主菜单用的是自绘阴影，不是 Material 阴影）。
    val glass = if (GlassMaterial.apiAvailable) GlassPanel.glassSurface(15f, glassLevel) else null
    var viewportH by remember { mutableStateOf(0) }
    var viewportW by remember { mutableStateOf(0) }
    var contentH by remember { mutableStateOf(0) }
    var frameH by remember { mutableStateOf(0) }
    var offsetY by remember(resetKey) { mutableStateOf(0f) }

    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned {
                viewportH = it.size.height
                viewportW = it.size.width
            }
            .dismissOnOutsidePress(onDismiss),
        contentAlignment = Alignment.Center
    ) {
        // 高度上限：可视区上下各留 48px。首帧还没测到视口时先取保守值，测到后自动重排
        val maxHPx = if (viewportH > 0) (viewportH - 96).coerceAtLeast(160) else 480
        val maxWPx = if (viewportW > 0) (viewportW - 32).coerceAtLeast(240) else 100000
        val widthPx = with(density) { width.toPx() }
        val targetW = if (widthPx > maxWPx) maxWPx.toFloat() else widthPx

        Surface(
            shape = SaltDesign.shapeLarge,
            color = if (glass == null) p.dialogSurface else Color.Transparent,
            shadowElevation = if (glass == null) 18.dp else 0.dp,
            modifier = Modifier.consumePress()
                .onPointerEvent(PointerEventType.Scroll) { event ->
                    // 与 ScrollArea 一样：回调可能被冻结在首次组合，尺寸必须从 State 实时读
                    val max = scrollMax(frameH, contentH)
                    if (max > 0f) {
                        val step = if (frameH > 0) (frameH / 4f).coerceAtLeast(60f) else 60f
                        val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                        offsetY = (offsetY + dy * step).coerceIn(0f, max)
                    }
                }
        ) {
            Box(
                Modifier
                    .width(with(density) { targetW.toDp() })
                    .then(glass ?: Modifier)
                    .graphicsLayer { clip = true }
                    .onSizeChanged { frameH = it.height }
                    .layout { measurable, constraints ->
                        val cap = if (maxHPx < constraints.maxHeight) maxHPx else constraints.maxHeight
                        val placeable = measurable.measure(
                            constraints.copy(maxHeight = Constraints.Infinity)
                        )
                        val viewport = placeable.height.coerceAtMost(cap)
                        layout(placeable.width, viewport) {
                            // 用 place 做平移：命中区域跟随内容，滚到底也能点到按钮
                            val max = scrollMax(viewport, placeable.height)
                            val off = if (offsetY > max) max else if (offsetY < 0f) 0f else offsetY
                            placeable.place(0, -off.roundToInt())
                        }
                    }
            ) {
                // 本层内容标成采样源（层级 glassLevel）：上层弹窗的玻璃才能模糊到它
                val contentMarker = if (glass == null) Modifier
                    else (GlassPanel.contentSourceMarker(glassLevel) ?: Modifier)
                Box(Modifier.fillMaxWidth().then(contentMarker).onSizeChanged { contentH = it.height }) {
                    content()
                }
            }
        }
    }
}


/** SaltUI Item：左侧标题 + 右侧值 */
@Composable
internal fun ItemRow(title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().height(30.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            fontSize = SaltDesign.fontSizeMain,
            color = LocalSaltPalette.current.text,
            modifier = Modifier.weight(1f)
        )
        Text(value, fontSize = SaltDesign.fontSizeSub, color = LocalSaltPalette.current.subText)
    }
}

// ---------------------------------------------------------------- 通用小组件


/**
 * 排序方向小三角
 *
 * 始终占住 12dp：不显示时留空，避免切换排序列时文本左右跳动。
 */
@Composable
internal fun SortArrowSlot(active: Boolean, up: Boolean, color: Color) {
    Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
        if (active) {
            Box(
                Modifier.size(9.dp).drawBehind {
                    val s = size.minDimension
                    val path = Path()
                    if (up) {
                        path.moveTo(s * 0.10f, s * 0.68f)
                        path.lineTo(s * 0.5f, s * 0.30f)
                        path.lineTo(s * 0.90f, s * 0.68f)
                    } else {
                        path.moveTo(s * 0.10f, s * 0.32f)
                        path.lineTo(s * 0.5f, s * 0.70f)
                        path.lineTo(s * 0.90f, s * 0.32f)
                    }
                    path.close()
                    drawPath(path, color)
                }
            )
        }
    }
}


/** 可点击的数值列头（带排序箭头） */
@Composable
internal fun SortHeaderCell(
    label: String,
    key: Int,
    width: androidx.compose.ui.unit.Dp,
    currentSort: Int,
    asc: Boolean,
    onSort: (Int) -> Unit
) {
    val p = LocalSaltPalette.current
    Surface(
        onClick = { onSort(key) },
        color = Color.Transparent,
        modifier = Modifier.width(width)
    ) {
        Row(
            Modifier.fillMaxWidth().height(36.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                fontSize = 16.sp,
                color = if (currentSort == key) p.highlight else p.subText
            )
            SortArrowSlot(currentSort == key, asc, p.highlight)
        }
    }
}


/**
 * SaltUI Item 风格的表头：强调色竖条 + 大标题 + 可点击排序的数值列
 *
 * 点击「曲目」按名称排序，点击数值列按对应字段排序；同一列再点一次切换升/降序。
 */
@Composable
internal fun ListHeader(
    mainTitle: String,
    currentSort: Int,
    asc: Boolean,
    onSort: (Int) -> Unit
) {
    val p = LocalSaltPalette.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalMinimumInteractiveComponentSize provides 0.dp
    ) {
        Row(
            Modifier.fillMaxWidth().height(36.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = { onSort(4) },
                color = Color.Transparent,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    Modifier.fillMaxWidth().height(36.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = SaltDesign.shapeSmall,
                        color = p.highlight,
                        modifier = Modifier.size(width = 4.dp, height = 18.dp)
                    ) {}
                    Spacer(Modifier.width(10.dp))
                    Text(
                        mainTitle,
                        fontSize = 20.sp,
                        color = if (currentSort == 4) p.highlight else p.text
                    )
                    SortArrowSlot(currentSort == 4, asc, p.highlight)
                }
            }
            SortHeaderCell("时长", 0, 60.dp, currentSort, asc, onSort)
            SortHeaderCell("次数", 1, 52.dp, currentSort, asc, onSort)
            SortHeaderCell("跳过", 2, 52.dp, currentSort, asc, onSort)
            SortHeaderCell("上次播放", 3, 116.dp, currentSort, asc, onSort)
        }
    }
    Spacer(Modifier.height(6.dp))
}


/** 曲目封面（无封面时显示占位音符） */
@Composable
internal fun TrackCover(coverId: String, diameter: androidx.compose.ui.unit.Dp) {
    val p = LocalSaltPalette.current
    val bitmap = rememberCover(coverId)
    Surface(
        shape = SaltDesign.shapeCover,
        color = p.subBackground,
        modifier = Modifier.size(diameter)
    ) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                if (bitmap != null) {
                    drawImage(
                        image = bitmap,
                        dstSize = IntSize(size.width.toInt(), size.height.toInt())
                    )
                } else {
                    val s = size.minDimension
                    val c = p.subText.copy(alpha = 0.30f)
                    drawCircle(c, radius = s * 0.13f, center = Offset(s * 0.38f, s * 0.68f))
                    drawRect(c, Offset(s * 0.46f, s * 0.24f), Size(s * 0.07f, s * 0.46f))
                    drawRect(c, Offset(s * 0.46f, s * 0.24f), Size(s * 0.24f, s * 0.08f))
                }
            }
        ) {}
    }
}


/** 双击判定窗口（单击详情同样延迟这么久，等双击窗口结束） */
internal const val DOUBLE_TAP_MS = 200L

/**
 * 列表行的点击容器
 *
 * - 无双击行为：交给 Material3 Surface(onClick)，自带涟漪与悬停状态
 * - 有双击行为：自己判双击（宿主裁掉了 detectTapGestures），单击延迟到窗口结束
 *   才执行；双击分支额外补一层悬停背景，视觉与其它列表行一致
 */
@Composable
internal fun TappableRowSurface(
    onTap: () -> Unit,
    onDoubleTap: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    if (onDoubleTap == null) {
        Surface(
            onClick = onTap,
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth()
        ) { content() }
        return
    }
    var hovered by remember { mutableStateOf(false) }
    val palette = LocalSaltPalette.current
    val background = if (hovered) palette.highlight.copy(alpha = 0.08f) else Color.Transparent
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var pending by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lastTapAt = remember { longArrayOf(0L) }
    Surface(
        color = background,
        modifier = Modifier.fillMaxWidth()
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .onPointerEvent(PointerEventType.Press) {
                val now = System.currentTimeMillis()
                if (now - lastTapAt[0] < DOUBLE_TAP_MS) {
                    lastTapAt[0] = 0L
                    pending?.cancel()
                    pending = null
                    onDoubleTap()
                } else {
                    lastTapAt[0] = now
                    pending?.cancel()
                    pending = scope.launch {
                        kotlinx.coroutines.delay(DOUBLE_TAP_MS)
                        onTap()
                    }
                }
            }
    ) { content() }
}

/** SaltUI Item 风格的两行条目：序号 + 封面 + 标题/副标题 + 右侧数值列 */
@Composable
internal fun ListRow(
    rank: Int,
    coverId: String,
    title: String,
    summary: String,
    count: String,
    duration: String,
    skip: String,
    lastPlayed: String = "",
    trackKey: String,
    badge: String = "",
    onClick: (String) -> Unit,
    onRowClick: (() -> Unit)? = null,
    /** 双击曲目（仅歌曲行提供）：用于直接播放 */
    onDoubleClick: (() -> Unit)? = null
) {
    val rowContent: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                rank.toString(),
                fontSize = SaltDesign.fontSizeSub,
                color = LocalSaltPalette.current.subText,
                modifier = Modifier.width(24.dp)
            )
            TrackCover(coverId, 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                TitleWithBadge(title, badge)
                Spacer(Modifier.height(1.dp))
                Text(
                    summary,
                    fontSize = SaltDesign.fontSizeSub,
                    lineHeight = 14.sp,
                    color = LocalSaltPalette.current.subText
                )
            }
            Box(Modifier.width(60.dp), contentAlignment = Alignment.CenterEnd) {
                Text(duration, fontSize = SaltDesign.fontSizeSub, color = LocalSaltPalette.current.subText)
            }
            Box(Modifier.width(52.dp), contentAlignment = Alignment.CenterEnd) {
                Text(count, fontSize = SaltDesign.fontSizeSub, color = LocalSaltPalette.current.text)
            }
            Box(Modifier.width(52.dp), contentAlignment = Alignment.CenterEnd) {
                Text(skip, fontSize = SaltDesign.fontSizeSub, color = LocalSaltPalette.current.subText)
            }
            if (lastPlayed.isNotEmpty()) {
                Box(Modifier.width(116.dp), contentAlignment = Alignment.CenterEnd) {
                    Text(lastPlayed, fontSize = SaltDesign.fontSizeSub, color = LocalSaltPalette.current.subText)
                }
            }
        }
    }
    val primaryTap: (() -> Unit)? = if (onRowClick != null) {
        onRowClick
    } else if (trackKey.isNotBlank()) {
        { onClick(trackKey) }
    } else {
        null
    }
    if (primaryTap == null) {
        Box(Modifier.fillMaxWidth()) { rowContent() }
    } else if (onDoubleClick != null) {
        // 双击播放：单击延迟到双击窗口结束后才打开详情
        TappableRowSurface(onTap = primaryTap, onDoubleTap = onDoubleClick) { rowContent() }
    } else {
        TappableRowSurface(onTap = primaryTap) { rowContent() }
    }
}

@Composable
internal fun Pager(
    page: Int,
    pageCount: Int,
    onPage: (Int) -> Unit,
    total: Int,
    pageSize: Int = 10,
    onPageSize: ((Int) -> Unit)? = null
) {
    var sizeOpen by remember { mutableStateOf(false) }
    // 页码越界（搜索结果变短 / 每页条数变大）会让列表空掉却显示「3 / 1」，这里统一夹取并纠偏
    val safePage = if (pageCount <= 0) 0
    else if (page < 0) 0
    else if (page > pageCount - 1) pageCount - 1
    else page
    LaunchedEffect(safePage) {
        if (page != safePage) onPage(safePage)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "共 " + total + " 条",
            fontSize = SaltDesign.fontSizeSub,
            color = LocalSaltPalette.current.subText
        )
        if (onPageSize != null) {
            Spacer(Modifier.width(10.dp))
            Box(Modifier.height(26.dp)) {
                Surface(
                    onClick = { sizeOpen = !sizeOpen },
                    shape = SaltDesign.shapeSmall,
                    color = LocalSaltPalette.current.subBackground
                ) {
                    Row(
                        Modifier.height(26.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            pageSize.toString() + " 条/页",
                            fontSize = SaltDesign.fontSizeSub,
                            color = LocalSaltPalette.current.text
                        )
                        Spacer(Modifier.width(5.dp))
                        ChevronGlyph(left = false, color = LocalSaltPalette.current.subText, rotateDown = true)
                    }
                }
                DropdownMenu(
                    expanded = sizeOpen,
                    onDismissRequest = { sizeOpen = false },
                    modifier = Modifier.width(120.dp),
                    containerColor = LocalSaltPalette.current.dialogSurface
                ) {
                    var oi = 0
                    while (oi < pageSizeOptions.size) {
                        val size = pageSizeOptions[oi]
                        DropdownMenuItem(
                            text = {
                                Text(
                                    size.toString() + " 条/页",
                                    fontSize = SaltDesign.fontSizeSub,
                                    color = if (size == pageSize) LocalSaltPalette.current.highlight
                                    else LocalSaltPalette.current.text
                                )
                            },
                            onClick = {
                                sizeOpen = false
                                onPageSize(size)
                            }
                        )
                        oi++
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        SmallButton("上一页", safePage > 0) { onPage(safePage - 1) }
        Spacer(Modifier.width(8.dp))
        Text(
            (safePage + 1).toString() + " / " + pageCount,
            fontSize = SaltDesign.fontSizeSub,
            color = LocalSaltPalette.current.subText
        )
        Spacer(Modifier.width(8.dp))
        SmallButton("下一页", safePage < pageCount - 1) { onPage(safePage + 1) }
    }
}


internal val pageSizeOptions = intArrayOf(10, 15, 20, 30, 50)



/** 下划线式 Tab（第一层：歌曲/专辑/艺术家） */
@Composable
internal fun UnderlineTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 42.dp,
    onClick: () -> Unit
) {
    val p = LocalSaltPalette.current
    Surface(onClick = onClick, color = Color.Transparent, modifier = modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
                Text(
                    label,
                    fontSize = SaltDesign.fontSizeMain,
                    color = if (selected) p.highlight else p.subText
                )
            }
            Surface(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = if (selected) p.highlight else p.subText.copy(alpha = 0.15f)
            ) {}
        }
    }
}


/** 实心小 chip（第二层：排序方式） */
@Composable
internal fun SortChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalSaltPalette.current
    Surface(
        onClick = onClick,
        shape = SaltDesign.shapeSmall,
        color = if (selected) p.highlight else p.subBackground,
        modifier = modifier
    ) {
        Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                fontSize = SaltDesign.fontSizeSub,
                color = if (selected) p.onHighlight else p.subText
            )
        }
    }
}


@Composable
internal fun SegmentButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = SaltDesign.shapeInner,
        color = if (selected) LocalSaltPalette.current.highlight else LocalSaltPalette.current.subBackground
    ) {
        Box(
            Modifier.height(SaltDesign.segmentHeight).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                fontSize = SaltDesign.fontSizeSub,
                color = if (selected) LocalSaltPalette.current.onHighlight else LocalSaltPalette.current.text
            )
        }
    }
}


/** 小号文字按钮（分页、关闭等） */
@Composable
internal fun SmallButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = { if (enabled) onClick() },
        shape = SaltDesign.shapeSmall,
        color = if (enabled) LocalSaltPalette.current.subBackground else Color.Transparent
    ) {
        Box(
            Modifier.height(26.dp).padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                fontSize = SaltDesign.fontSizeSub,
                color = if (enabled) LocalSaltPalette.current.text else LocalSaltPalette.current.subText.copy(alpha = 0.35f)
            )
        }
    }
}



@Composable
internal fun EmptyHint(text: String) {
    Text(text, fontSize = SaltDesign.fontSizeSub, color = LocalSaltPalette.current.subText)
    Spacer(Modifier.height(4.dp))
}



internal fun weekdayText(date: String): String = try {
    val d = LocalDate.parse(date)
    when (d.dayOfWeek.value) {
        1 -> "周一"
        2 -> "周二"
        3 -> "周三"
        4 -> "周四"
        5 -> "周五"
        6 -> "周六"
        else -> "周日"
    }
} catch (t: Throwable) {
    ""
}


internal fun formatLastPlayed(timestamp: Long): String {
    if (timestamp <= 0L) return "-"
    val fmt = SimpleDateFormat("yy-MM-dd HH:mm", Locale.ROOT)
    return fmt.format(Date(timestamp))
}


/** 概览/榜单用：四舍五入到分钟（29 秒 → 0 分，30 秒 → 1 分） */
internal fun formatMs(ms: Long): String {
    if (ms <= 0L) return "0 分"
    val totalMinutes = (ms + 30_000L) / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    if (hours > 0L && minutes > 0L) return hours.toString() + " 小时 " + minutes + " 分"
    if (hours > 0L) return hours.toString() + " 小时"
    return minutes.toString() + " 分钟"
}

/**
 * 数据读取失败时的错误条
 *
 * 读取失败时内存里保留的是上次成功的数据；只显示"还没有数据"会让用户以为数据丢了。
 */
@Composable
internal fun LoadErrorBanner() {
    val error = com.spwmods.waerwak.listenstats.stats.StatsStore.loadError()
    if (error == null) return
    SaltGroup {
        GroupHeader("数据读取异常")
        Text(
            error,
            fontSize = SaltDesign.fontSizeMain,
            color = LocalSaltPalette.current.subText,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        Text(
            "当前列表显示的是上一次成功加载的数据；修好数据文件后会自动恢复。",
            fontSize = SaltDesign.fontSizeMain,
            color = LocalSaltPalette.current.subText,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
    Spacer(Modifier.height(12.dp))
}

/** 榜单时长列：h:mm:ss（不足 1 小时显示 mm:ss），数字定宽便于对齐 */
internal fun formatHms(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = (ms + 500L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    val mm = if (minutes < 10) "0" + minutes else minutes.toString()
    val ss = if (seconds < 10) "0" + seconds else seconds.toString()
    if (hours > 0L) return hours.toString() + ":" + mm + ":" + ss
    return minutes.toString() + ":" + ss
}

/** 明细/曲目详情用：精确到秒（不足 1 分钟只显示秒） */
internal fun formatMsPrecise(ms: Long): String {
    if (ms <= 0L) return "0 秒"
    val totalSeconds = (ms + 500L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    if (hours > 0L) return hours.toString() + " 小时 " + minutes + " 分 " + seconds + " 秒"
    if (minutes > 0L) return minutes.toString() + " 分 " + seconds + " 秒"
    return seconds.toString() + " 秒"
}


/** 左右/向下箭头（自绘 V 形） */
@Composable
internal fun ChevronGlyph(left: Boolean, color: Color, rotateDown: Boolean = false) {
    Box(
        Modifier.size(14.dp).drawBehind {
            val s = size.minDimension
            val w = s * 0.12f
            if (rotateDown) {
                drawLine(color, Offset(s * 0.18f, s * 0.38f), Offset(s * 0.5f, s * 0.66f), strokeWidth = w)
                drawLine(color, Offset(s * 0.5f, s * 0.66f), Offset(s * 0.82f, s * 0.38f), strokeWidth = w)
            } else if (left) {
                drawLine(color, Offset(s * 0.62f, s * 0.15f), Offset(s * 0.30f, s * 0.5f), strokeWidth = w)
                drawLine(color, Offset(s * 0.30f, s * 0.5f), Offset(s * 0.62f, s * 0.85f), strokeWidth = w)
            } else {
                drawLine(color, Offset(s * 0.38f, s * 0.15f), Offset(s * 0.70f, s * 0.5f), strokeWidth = w)
                drawLine(color, Offset(s * 0.70f, s * 0.5f), Offset(s * 0.38f, s * 0.85f), strokeWidth = w)
            }
        }
    )
}

