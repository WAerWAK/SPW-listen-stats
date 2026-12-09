@file:OptIn(com.moriafly.salt.ui.UnstableSaltUiApi::class)

package com.spwmods.waerwak.listenstats.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moriafly.salt.ui.material.GlassEffect
import com.moriafly.salt.ui.material.GlassSource
import com.moriafly.salt.ui.material.glass
import com.moriafly.salt.ui.material.glassSource
import com.moriafly.salt.ui.material.rememberGlassSource

/**
 * 图表浮窗的玻璃句柄
 *
 * 刻意**不含任何宿主玻璃类型**（字段都是 Compose 的 [Modifier]），
 * 这样图表页在「玻璃不可用」时也能安全引用它（拿 [ChartGlassHolder.EMPTY]）。
 */
class ChartGlassHolder internal constructor(
    /** 挂在图表绘制层上的「采样源」 */
    val source: Modifier,
    /** 挂在浮窗上的玻璃面；null = 用不了玻璃，保留不透明底 */
    val glass: Modifier?
) {
    companion object {
        val EMPTY = ChartGlassHolder(Modifier, null)
    }
}

/**
 * 液态玻璃外壳（宿主 SaltUI `Glass*`，与宿主菜单同一套材质）
 *
 * ## 分层采样
 * 面板内容与每层弹窗内容都标成**同一个 [GlassSource] 的源**，但用不同的 key（= 层级）区分：
 *  - 面板内容：层级 0
 *  - 弹层：1 起，越靠上层编号越大（区间明细 2 / 当天明细 3 / 分组 4 / 曲目详情 5 / 日历 6）
 *  - 悬停小卡片：层级 1
 *
 * 玻璃只采样 **比自己层级小的源**（`sourceKeys`）。这样：
 *  - 上层弹窗会模糊下层弹窗与面板内容 → 每层都有模糊；
 *  - 玻璃**不会**采样自己这层的内容 → 不会把自己糊掉，也不会递归。
 *
 * （踩过的坑：把弹层自身内容也塞进采样集合时，`glass` 的"跳过祖先"逻辑挡不住后代，
 * 结果整层文字被自己的玻璃糊成一片。）
 *
 * ## 阴影
 * 玻璃生效时**不能**再用 `Surface(shadowElevation = …)`：Compose Desktop 会把阴影画进形状内部，
 * 在玻璃面上表现为「框里又一层实色」。宿主菜单用的是自绘 `menuShadow`，不是 Material 阴影。
 *
 * 本类引用了宿主玻璃类型，所以**只有在 [GlassMaterial.apiAvailable] 为 true 时才会被调用**
 * （调用点都在 `if (GlassMaterial.apiAvailable)` 判断之后）。宿主升级删掉玻璃类时本类不会被加载，
 * 插件退化成不透明弹层而不是崩溃。
 */
object GlassPanel {

    /** 面板内容的采样层级 */
    const val PANEL_LEVEL = 0

    @Volatile
    private var markerSource: Any? = null

    @Volatile
    private var markerCache: HashMap<Int, Modifier> = HashMap()

    /**
     * 面板内容层要挂的「采样源」modifier
     *
     * 同时把源记到 [GlassSourceSlot]：弹层在内容之后组合，从槽里取源。
     * 之所以不用 CompositionLocal：那需要把整棵面板内容包进 provider lambda，
     * 而 provider 调用本身（在宿主玻璃类缺失时）会触发本类的加载/字节码校验。
     */
    @Composable
    fun panelSourceMarker(): Modifier {
        if (!enabled()) return Modifier
        val source = rememberGlassSource()
        DisposableEffect(source) {
            GlassSourceSlot.handoff(source)
            onDispose { GlassSourceSlot.release(source) }
        }
        return remember(source) { Modifier.glassSource(source, PANEL_LEVEL) }
    }

    /**
     * 把一段内容标成某个层级的采样源（供更高层的玻璃采样）
     *
     * 返回 null 表示当前用不了玻璃。
     */
    fun contentSourceMarker(level: Int): Modifier? {
        val source = GlassSourceSlot.take() as? GlassSource ?: return null
        if (markerSource !== source) {
            markerSource = source
            markerCache = HashMap()
        }
        val cached = markerCache[level]
        if (cached != null) return cached
        val marker = Modifier.glassSource(source, level)
        markerCache[level] = marker
        return marker
    }

    /**
     * 弹层 / 浮窗的外壳：液态玻璃
     *
     * @param level 本层编号，玻璃只采样比它小的层级；返回 null 表示用不了玻璃
     */
    @Composable
    fun glassSurface(radiusDp: Float, level: Int): Modifier? {
        if (!enabled()) return null
        val source = GlassSourceSlot.take() as? GlassSource ?: return null
        val shape = remember(radiusDp) { RoundedCornerShape(radiusDp.dp) }
        val effect = remember { GlassEffect.Blur }
        val keys = remember(source, level) { levelsBelow(level) }
        return Modifier.glass(
            source = source,
            shape = shape,
            effect = effect,
            sourceKeys = keys
        )
    }

    /** 比自己层级小的所有 key（0..level-1） */
    private fun levelsBelow(level: Int): Set<Any> {
        val keys = HashSet<Any>(level + 1)
        var i = 0
        while (i < level) {
            keys.add(i)
            i++
        }
        return keys
    }

    /**
     * 悬停小卡片：独立 source
     *
     * 卡片在面板源的子树内，用面板源会被 SaltUI 的「跳过祖先 layer」整个排除 → 玻璃变成透明。
     * 所以单独建一个 source，源标在卡片的图表绘制层上（兄弟节点）。
     */
    @Composable
    fun chartGlass(radiusDp: Float): ChartGlassHolder {
        if (!enabled()) return ChartGlassHolder.EMPTY
        val source = rememberGlassSource()
        val shape = remember(radiusDp) { RoundedCornerShape(radiusDp.dp) }
        val effect = remember { GlassEffect.Blur }
        val glass = Modifier.glass(source, shape, effect)
        return remember(source, glass) {
            ChartGlassHolder(Modifier.glassSource(source), glass)
        }
    }

    /**
     * 当前是否该用玻璃
     *
     * 条件：宿主玻璃 API 可用 + 窗口是材质样式（云母 / 亚克力）。
     * 经典窗口样式的窗口没有材质底，玻璃会变成「半透明灰盖住纯色」而让文字发糊，
     * 所以与宿主「无背景时菜单保持实色」一致，直接回退不透明底。
     */
    @Composable
    private fun enabled(): Boolean {
        val on = remember(GlassMaterial.apiAvailable) {
            GlassMaterial.apiAvailable && HostAppearance.isMaterialStyle()
        }
        return on
    }
}
