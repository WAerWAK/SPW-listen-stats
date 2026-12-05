@file:OptIn(
    com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi::class,
    androidx.compose.runtime.InternalComposeApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.spwmods.waerwak.listenstats.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.spwmods.waerwak.listenstats.OverlayInjection
import com.spwmods.waerwak.listenstats.ui.discovery.HostLayerSite
import com.spwmods.waerwak.listenstats.ui.discovery.HostMethod
import com.xuncorp.spw.workshop.api.WorkshopApi
import com.xuncorp.spw.workshop.api.hook.ComposableHook
import com.xuncorp.spw.workshop.api.hook.UiHookCall
import java.lang.reflect.Method
import java.io.File
import java.lang.reflect.Modifier as JvmModifier

/** 侧栏行内部要恢复成宿主原始样式时用（不参与选中态抑制） */
internal val LocalUnmaskedSidebarStyle = staticCompositionLocalOf<Any?> { null }

/**
 * 左侧栏统计入口
 *
 * 结构与样式全部来自宿主（不自己画行、不自己配色）：追加在原生"音乐库"行的同一个
 * lazy-item 调用点之后，只对 `ScreenRoute$MusicLibrary` 绘制。参考 Jethuit v0.5.0。
 *
 * 统计页打开时，侧栏的真实路由仍处于"音乐库"状态，会与"统计"行同时高亮。
 * 这里的做法是在宿主唯一的 `CompositionLocalProvider` 调用点上提供一份"未选中副本"
 * 的 SidebarItemStyle，只在统计行内部恢复原样式 —— 不卸载侧栏、不改导航状态。
 */
object SidebarEntry {

    private const val MUSIC_LIBRARY = "com.xuncorp.voxzen.ui.navigation.ScreenRoute\$MusicLibrary"

    @Volatile
    private var targets: HostSidebarTargets? = null

    @Volatile
    private var installation: AutoCloseable? = null

    @Volatile
    private var lastError: String? = null

    @Volatile
    private var rowMethod: Method? = null

    @Volatile
    private var routeGetter: Method? = null

    @Volatile
    private var selection: SidebarSelection? = null

    @Volatile
    private var renderErrorReported = false

    @Volatile
    private var traceReported = false

    private val tracedRoutes = ArrayList<String>(8)

    @Volatile
    private var drawnReported = false
    val installed: Boolean get() = installation != null

    fun statusText(): String {
        if (installed) return "已安装（音乐库下方「统计」）"
        val error = lastError
        return if (error == null) "未安装" else "未安装：" + error
    }

    /**
     * 安装侧栏入口（可选组）
     *
     * @return 句柄；宿主结构不支持时返回 null（只写 lastError，不影响面板）
     */
    @Synchronized
    fun register(t: HostSidebarTargets): AutoCloseable? {
        val existing = installation
        if (existing != null) return existing
        targets = t
        val row = try {
            resolveRow(t.row)
        } catch (e: Throwable) {
            lastError = "原生侧栏行不可用：" + (e.message ?: e.javaClass.simpleName)
            return null
        }
        rowMethod = row
        routeGetter = try {
            resolveMethod(t.routeGetter)
        } catch (e: Throwable) {
            null
        }
        selection = SidebarSelection.create(row)
        if (selection == null) {
            // 没有样式抑制也能用入口，只是统计页打开时可能双高亮
            System.err.println("[listen-stats] 侧栏样式抑制不可用（保留入口）")
            OverlayInjection.writeDiag("sidebar", "style selection unavailable（只保留入口）")
        }
        val handles = HookHandles()
        try {
            val entry = t.entry
            val businessParams = ArrayList<String>(1)
            var i = 0
            val params = entry.target.jvmParameterNames()
            while (i < params.size - 2) {
                businessParams.add(params[i])
                i++
            }
            handles += WorkshopApi.hookRegistrar.afterComposable(
                className = entry.target.dottedOwner(),
                methodName = entry.target.name,
                inClass = entry.caller.replace('/', '.'),
                parameterTypes = businessParams,
                priority = 25
            ) { call -> SidebarSlot(call) }
            val style = t.style
            val styleSelection = selection
            if (style != null && styleSelection != null) {
                try {
                    // 业务参数跟着发现的描述符走：1.19 = (ProvidedValue, Function2)，
                    // 1.20 = (ProvidedValue[], Function2)；数组必须用 JVM 描述符写法（[L…;），
                    // Java 源码写法（…ProvidedValue[]）会被宿主的方法解析器拒绝。
                    val styleParams = ArrayList<String>(2)
                    val discoveredParams = style.target.jvmParameterNames()
                    var s = 0
                    while (s < discoveredParams.size - 2) {
                        styleParams.add(discoveredParams[s])
                        s++
                    }
                    handles += WorkshopApi.hookRegistrar.replaceComposable(
                        className = style.target.dottedOwner(),
                        methodName = style.target.name,
                        inClass = style.caller.replace('/', '.'),
                        parameterTypes = styleParams,
                        priority = 50
                    ) { call -> styleSelection.onProviderCall(call) }
                    OverlayInjection.writeDiag("sidebar", "style register ok params=" + styleParams)
                } catch (e: Throwable) {
                    // 样式抑制失败不影响入口本身
                    System.err.println("[listen-stats] 侧栏样式抑制注册失败: " + e.message)
                    OverlayInjection.writeDiag(
                        "sidebar",
                        "style register failed params=" + style.target.jvmParameterNames().dropLast(2) +
                            " " + e.javaClass.simpleName + ": " + e.message
                    )
                }
            }
        } catch (e: Throwable) {
            val failure = handles.registrationFailed(e)
            lastError = e.javaClass.simpleName + "：" + (e.message ?: "")
            if (!failure.rollbackComplete) throw failure
            rowMethod = null
            return null
        }
        lastError = null
        var box: AutoCloseable? = null
        val session = AutoCloseable {
            if (installation === box) installation = null
            rowMethod = null
            routeGetter = null
            selection = null
            EntrySwitches.markSidebarReady(false)
            EntrySwitches.markSidebarShown(false)
        }
        box = session
        installation = session
        EntrySwitches.markSidebarReady(true)
        return session
    }

    fun uninstall() {
        val current = installation
        installation = null
        if (current != null) current.close()
    }

    /** 宿主侧栏行（11 参） */
    private fun resolveRow(key: HostMethod): Method {
        val method = resolveMethod(key)
        if (!JvmModifier.isStatic(method.modifiers)) error("侧栏行不是静态方法")
        return method
    }

    /** 反射取方法（不限定静态：route getter 是实例方法） */
    private fun resolveMethod(key: HostMethod): Method {
        val loader = SidebarEntry::class.java.classLoader
        val owner = Class.forName(key.dottedOwner(), false, loader)
        val names = key.parameterTypes()
        val types = arrayOfNulls<Class<*>>(names.size)
        var i = 0
        while (i < names.size) {
            types[i] = primitiveOrClass(names[i], loader)
            i++
        }
        @Suppress("UNCHECKED_CAST")
        val method = owner.getDeclaredMethod(key.name, *types)
        method.isAccessible = true
        return method
    }

    private fun primitiveOrClass(name: String, loader: ClassLoader): Class<*> = when (name) {
        "boolean" -> Boolean::class.javaPrimitiveType!!
        "int" -> Int::class.javaPrimitiveType!!
        "long" -> Long::class.javaPrimitiveType!!
        "float" -> Float::class.javaPrimitiveType!!
        "double" -> Double::class.javaPrimitiveType!!
        "void" -> Void.TYPE
        else -> Class.forName(name, false, loader)
    }

    private fun isMusicLibrary(route: Any?): Boolean {
        if (route == null) return false
        val getter = routeGetter
        if (getter != null) {
            try {
                return getter.invoke(route)?.javaClass?.name == MUSIC_LIBRARY
            } catch (e: Throwable) {
                // 回退到直接判断 route 类型
            }
        }
        return route.javaClass.name == MUSIC_LIBRARY
    }

    /** 追加在原生行之后的插槽：只对音乐库行绘制 */
    @Composable
    private fun SidebarSlot(call: UiHookCall) {
        val route = if (call.arguments.isEmpty()) null else call.arguments[0]
        val musicLibrary = isMusicLibrary(route)
        trace(route, musicLibrary)
        val shouldShow = EntrySwitches.showSidebar && musicLibrary
        // 组合期间同步“是否真的画出来”：互斥靠这个值，避免开关开了但结构不支持时
        // 两个入口一起消失（markSidebarShown 内部做相等判断，不会造成重组环）
        EntrySwitches.markSidebarShown(shouldShow)
        if (!shouldShow) return
        SidebarStatsRow()
    }

    /** 逐行诊断：按 getter 结果去重记录（route 包装类相同，必须看它返回的具体路由） */
    @Synchronized
    private fun trace(route: Any?, musicLibrary: Boolean) {
        if (route == null) return
        var getterResult = "-"
        val getter = routeGetter
        if (getter != null) {
            try {
                val value = getter.invoke(route)
                getterResult = value?.javaClass?.name ?: "null"
            } catch (e: Throwable) {
                getterResult = "err:" + e.javaClass.simpleName
            }
        }
        val key = getterResult
        if (tracedRoutes.size >= 12) return
        if (tracedRoutes.contains(key)) return
        tracedRoutes.add(key)
        try {
            val dir = com.spwmods.waerwak.listenstats.stats.StatsStore.dataDirOrNull() ?: return
            com.spwmods.waerwak.listenstats.stats.LogFiles.append(
                File(dir, "hook-diag.txt"),
                "sidebar  row route=" + route.javaClass.name + " getter=" + getterResult +
                    " match=" + musicLibrary + "\n"
            )
        } catch (t: Throwable) {
            // 诊断失败不影响入口
        }
    }

    /** 用宿主自己的侧栏行渲染"统计"，样式/尺寸/悬停全部与原生一致 */
    @Composable
    private fun SidebarStatsRow() {
        val row = rowMethod ?: return
        // 侧栏样式被我们换成了"未选中副本"：统计行要恢复成宿主原始样式，否则不会高亮
        val sel = selection
        val original = LocalUnmaskedSidebarStyle.current
        if (sel != null && original != null) {
            CompositionLocalProvider(sel.local provides original) {
                SidebarRowBody(row)
            }
        } else {
            SidebarRowBody(row)
        }
    }

    @Composable
    private fun SidebarRowBody(row: Method) {
        val composer = currentComposer
        val active = OverlayInjection.panelOpen.value
        val onClick: () -> Unit = { OverlayInjection.togglePanel() }
        var modifier = Modifier.semantics { contentDescription = "统计" }
        // 悬停背景 / 按下动画都靠宿主的 clickable（反射拿，不依赖编译期可见性）
        val clickable = SidebarClickable.modifier(onClick)
        if (clickable != null) {
            modifier = modifier.then(clickable)
        } else {
            modifier = modifier.onPointerEvent(PointerEventType.Press) { onClick() }
        }
        val icon: @Composable BoxScope.() -> Unit = { SidebarGlyph() }
        val args = arrayOf<Any?>(
            "统计",
            active,
            null,
            false,
            modifier,
            null,
            null,
            icon,
            composer,
            0,
            108
        )
        try {
            row.invoke(null, *args)
            if (!drawnReported) {
                drawnReported = true
                try {
                    val dir = com.spwmods.waerwak.listenstats.stats.StatsStore.dataDirOrNull()
                    if (dir != null) {
                        com.spwmods.waerwak.listenstats.stats.LogFiles.append(
                            File(dir, "hook-diag.txt"),
                            "sidebar  drawn active=" + active + " clickable=" + (clickable != null) + "\n"
                        )
                    }
                } catch (t: Throwable) {
                    // 诊断失败不影响入口
                }
            }
        } catch (e: Throwable) {
            // 每帧都会重试：只记一次，避免刷爆 hook-diag
            if (!renderErrorReported) {
                renderErrorReported = true
                System.err.println("[listen-stats] 侧栏统计行渲染失败: " + e.message)
                try {
                    val dir = com.spwmods.waerwak.listenstats.stats.StatsStore.dataDirOrNull()
                    if (dir != null) {
                        com.spwmods.waerwak.listenstats.stats.LogFiles.append(
                            File(dir, "hook-diag.txt"),
                            "sidebar  render-failed " + e.javaClass.simpleName + ": " + e.message + "\n"
                        )
                    }
                } catch (t: Throwable) {
                    // 诊断失败不影响入口
                }
            }
        }
    }

    /** 20dp 频谱图标（与标题栏入口同一套视觉） */
    @Composable
    private fun BoxScope.SidebarGlyph() {
        val dark = HostAppearance.isDarkTheme()
        val accent = if (dark) Color(0xFF4CC2FF) else Color(0xFF2A7FB8)
        val style = LocalUnmaskedSidebarStyle.current
        // 在原生样式作用域内绘制，颜色由宿主行统一控制
        Box(
            Modifier.align(Alignment.Center).size(20.dp).drawBehind {
                val side = if (size.width < size.height) size.width else size.height
                val ox = (size.width - side) / 2f
                val oy = (size.height - side) / 2f
                val barW = side * 0.16f
                val gapW = side * 0.09f
                val totalW = barW * 4f + gapW * 3f
                val left = ox + (side - totalW) / 2f
                val base = oy + side * 0.88f
                val radius = barW * 0.5f
                val heights = floatArrayOf(0.22f, 0.46f, 0.74f, 0.32f)
                var b = 0
                while (b < 4) {
                    val h = side * heights[b]
                    val x = left + b * (barW + gapW)
                    val c = if (b == 2) accent else accent.copy(alpha = 0.55f)
                    drawRoundRect(
                        color = c,
                        topLeft = Offset(x, base - h),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(radius, radius)
                    )
                    b++
                }
            }
        )
    }
}

/**
 * 宿主的 clickable（反射）
 *
 * 我们编译期看不到 `Modifier.clickable`（宿主 R8 把 Kotlin 元数据裁了），但运行时方法还在：
 * 反射拿到 `ClickableKt.clickable-XHw0xAI`（Role 为 value class，方法名带后缀）即可获得
 * 原生的悬停背景、按下动画与涟漪，无需自己画。
 */
private object SidebarClickable {

    private val method: Method? by lazy {
        try {
            val loader = SidebarEntry::class.java.classLoader
            val owner = Class.forName("androidx.compose.foundation.ClickableKt", false, loader)
            val roleType = Class.forName("androidx.compose.ui.semantics.Role", false, loader)
            owner.getDeclaredMethod(
                "clickable-XHw0xAI",
                Modifier::class.java,
                java.lang.Boolean.TYPE,
                String::class.java,
                roleType,
                kotlin.jvm.functions.Function0::class.java
            ).also { it.isAccessible = true }
        } catch (t: Throwable) {
            System.err.println("[listen-stats] 原生 clickable 不可用，退化为按下即触发: " + t.message)
            null
        }
    }

    fun modifier(onClick: () -> Unit): Modifier? {
        val m = method ?: return null
        return try {
            m.invoke(null, Modifier, true, null, null, onClick) as? Modifier
        } catch (t: Throwable) {
            System.err.println("[listen-stats] 原生 clickable 调用失败: " + t.message)
            null
        }
    }
}

/**
 * 侧栏样式的"未选中副本"
 *
 * 反射宿主 `SidebarItemStyle`：10 参构造器 + 若干 getter。任何一步不成立就返回 null，
 * 上层退化成"不做抑制"（入口仍可用）。
 */
internal class SidebarSelection private constructor(
    private val styleType: Class<*>,
    private val constructor: java.lang.reflect.Constructor<*>,
    private val modeGetter: Method,
    private val dimensionsGetter: Method,
    private val shapeGetter: Method,
    private val indicatorGetter: Method,
    private val colorGetter: Method,
    private val textGetter: Method,
    private val backgroundGetter: Method,
    val local: ProvidableCompositionLocal<Any?>,
    private val invokeContent: Method
) {

    /** 诊断：只在 active 状态变化时写一行（首次组合 + 首次打开面板） */
    @Volatile
    private var reportedActive: Boolean? = null

    fun unselected(original: Any): Any? {
        return try {
            if (!styleType.isInstance(original)) return null
            val normalColor = colorGetter.invoke(original, false)
            val normalText = textGetter.invoke(original, false)
            val normalBackground = backgroundGetter.invoke(original, false, false)
            val hoverBackground = backgroundGetter.invoke(original, false, true)
            constructor.newInstance(
                modeGetter.invoke(original),
                dimensionsGetter.invoke(original),
                normalColor,
                normalColor,
                normalBackground,
                hoverBackground,
                normalText,
                normalText,
                shapeGetter.invoke(original),
                false
            )
        } catch (e: Throwable) {
            System.err.println("[listen-stats] 侧栏未选中样式构造失败: " + e.message)
            null
        }
    }

    @Composable
    fun onProviderCall(call: UiHookCall) {
        if (call.arguments.size < 2) return
        val raw = call.arguments[0] ?: return
        val content = call.arguments[1] ?: return
        @Suppress("UNCHECKED_CAST")
        val single = raw as? ProvidedValue<*>
        if (single != null) {
            // 1.19 单值形态也统一成数组：下面统一用数组重载转发
            ProviderArray(arrayOf(single), content)
            return
        }
        // 1.20（Compose 1.13）：宿主改成 vararg 形态，第一个参数是 ProvidedValue[]
        if (raw.javaClass.isArray) ProviderArray(raw, content)
    }

    /** 诊断：Provider 首次组合/首次打开面板时写一行，1.20 结构变化时不用猜 */
    private fun reportCall(message: String, active: Boolean) {
        if (reportedActive == active) return
        reportedActive = active
        try {
            OverlayInjection.writeDiag("sidebar", "style call " + message)
        } catch (t: Throwable) {
            // 诊断写不进去不影响功能
        }
    }

    /**
     * 统一按数组形态转发（与参考实现一致）
     *
     * 关键：**无论是否抑制、是否命中样式项，都固定提供 N+1 个值**。
     * 如果面板打开/关闭时 Provider 的个数变化（N ↔ N+1），宿主侧栏子组合的结构会变，
     * remember/点击回调会错位（表现为点其它栏目却回到之前的页面）。
     */
    @Composable
    private fun ProviderArray(values: Any, content: Any) {
        val length = java.lang.reflect.Array.getLength(values)
        var index = -1
        var original: Any? = null
        var i = 0
        while (i < length) {
            var item = java.lang.reflect.Array.get(values, i)
            if (item is ProvidedValue<*>) {
                if (item.compositionLocal === local) {
                    index = i
                    original = item.value
                    break
                }
            }
            i++
        }
        val active = EntrySwitches.showSidebar && OverlayInjection.panelOpen.value
        val neutral = remember(original) {
            if (original != null) unselected(original) else null
        }
        reportCall(
            "array len=" + length + " style=" + index + " active=" + active +
                " original=" + (original != null) + " neutral=" + (neutral != null),
            active
        )
        val componentType = values.javaClass.componentType
        val copy = java.lang.reflect.Array.newInstance(componentType, length + 1)
        var k = 0
        while (k < length) {
            var item = java.lang.reflect.Array.get(values, k)
            if (k == index && active && neutral != null) item = local provides neutral
            java.lang.reflect.Array.set(copy, k, item)
            k++
        }
        java.lang.reflect.Array.set(copy, length, LocalUnmaskedSidebarStyle provides original)
        ForwardArray(copy, content)
    }

    /** 按数组形态组合宿主内容（调用结构固定，不随面板开关变化） */
    @Composable
    private fun ForwardArray(values: Any, content: Any) {
        @Suppress("UNCHECKED_CAST")
        val array = values as Array<ProvidedValue<*>>
        CompositionLocalProvider(*array) {
            invokeContent.invoke(content, currentComposer, 0)
        }
    }

    companion object {

        fun create(row: Method): SidebarSelection? {
            return try {
                val owner = row.declaringClass
                val loader = owner.classLoader
                // 样式类型：同类里"单 Composer 参数、返回非基本类型"的静态方法
                var styleType: Class<*>? = null
                val methods = owner.declaredMethods
                var i = 0
                while (i < methods.size) {
                    val m = methods[i]
                    i++
                    if (!JvmModifier.isStatic(m.modifiers)) continue
                    val p = m.parameterTypes
                    if (p.size != 1) continue
                    if (p[0] != androidx.compose.runtime.Composer::class.java) continue
                    if (m.returnType.isPrimitive) continue
                    if (styleType != null) return null
                    styleType = m.returnType
                }
                val type = styleType ?: return null

                var localMethod: Method? = null
                i = 0
                while (i < methods.size) {
                    val m = methods[i]
                    i++
                    if (!JvmModifier.isStatic(m.modifiers)) continue
                    if (m.parameterCount != 0) continue
                    if (m.returnType != ProvidableCompositionLocal::class.java) continue
                    if (localMethod != null) return null
                    localMethod = m
                }
                val localValue = localMethod?.invoke(null) ?: return null
                @Suppress("UNCHECKED_CAST")
                val local = localValue as? ProvidableCompositionLocal<Any?> ?: return null

                // 10 参构造器：enum / dimensions / Long×4 / TextStyle×2 / Shape / Boolean
                var constructor: java.lang.reflect.Constructor<*>? = null
                val constructors = type.declaredConstructors
                i = 0
                while (i < constructors.size) {
                    val c = constructors[i]
                    i++
                    val p = c.parameterTypes
                    if (p.size != 10) continue
                    if (!p[0].isEnum) continue
                    if (p[2] != java.lang.Long::class.javaPrimitiveType) continue
                    if (p[6] != androidx.compose.ui.text.TextStyle::class.java) continue
                    if (p[7] != androidx.compose.ui.text.TextStyle::class.java) continue
                    if (p[8] != androidx.compose.ui.graphics.Shape::class.java) continue
                    if (p[9] != java.lang.Boolean::class.javaPrimitiveType) continue
                    if (constructor != null) return null
                    constructor = c
                }
                val ctor = constructor ?: return null
                ctor.isAccessible = true

                fun getter(typeWanted: Class<*>): Method {
                    var found: Method? = null
                    val all = type.declaredMethods
                    var k = 0
                    while (k < all.size) {
                        val m = all[k]
                        k++
                        if (JvmModifier.isStatic(m.modifiers)) continue
                        if (m.parameterCount != 0) continue
                        if (m.returnType != typeWanted) continue
                        if (found != null) error("样式 getter 不唯一：" + typeWanted.name)
                        found = m
                    }
                    return found ?: error("缺少样式 getter：" + typeWanted.name)
                }

                val modeGetter = getter(ctor.parameterTypes[0])
                val dimensionsGetter = getter(ctor.parameterTypes[1])
                val shapeGetter = getter(ctor.parameterTypes[8])
                val indicatorGetter = getter(java.lang.Boolean::class.javaPrimitiveType!!)

                var colorGetter: Method? = null
                var textGetter: Method? = null
                var backgroundGetter: Method? = null
                val all = type.declaredMethods
                i = 0
                while (i < all.size) {
                    val m = all[i]
                    i++
                    val p = m.parameterTypes
                    if (p.size == 1 && p[0] == java.lang.Boolean::class.javaPrimitiveType) {
                        if (m.returnType == java.lang.Long::class.javaPrimitiveType) colorGetter = m
                        if (m.returnType == androidx.compose.ui.text.TextStyle::class.java) textGetter = m
                    }
                    if (p.size == 2 && p[0] == java.lang.Boolean::class.javaPrimitiveType &&
                        p[1] == java.lang.Boolean::class.javaPrimitiveType &&
                        m.returnType == java.lang.Long::class.javaPrimitiveType
                    ) {
                        backgroundGetter = m
                    }
                }
                val cg = colorGetter ?: return null
                val tg = textGetter ?: return null
                val bg = backgroundGetter ?: return null
                cg.isAccessible = true
                tg.isAccessible = true
                bg.isAccessible = true
                modeGetter.isAccessible = true
                dimensionsGetter.isAccessible = true
                shapeGetter.isAccessible = true
                indicatorGetter.isAccessible = true

                val invokeContent = Class.forName("kotlin.jvm.functions.Function2", false, loader)
                    .getMethod("invoke", Any::class.java, Any::class.java)
                SidebarSelection(
                    type,
                    ctor,
                    modeGetter,
                    dimensionsGetter,
                    shapeGetter,
                    indicatorGetter,
                    cg,
                    tg,
                    bg,
                    local,
                    invokeContent
                )
            } catch (e: Throwable) {
                System.err.println("[listen-stats] 侧栏样式不可用: " + e.message)
                null
            }
        }
    }
}
