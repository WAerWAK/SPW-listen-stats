package com.spwmods.waerwak.listenstats.ui

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier

/**
 * 宿主「液态玻璃」（SaltUI Glass）的可用性预检
 *
 * 为什么不直接调用后再兜底：宿主对发行版做了 R8 裁剪，玻璃相关的类一旦在升级后消失，
 * 引用它们的类会在**类加载/校验阶段**就失败（VerifyError / NoClassDefFoundError），
 * 那时还没有执行到任何 try/catch。
 *
 * 所以把两件事拆开：
 *  - 本类只做 `Class.forName` + 签名检查，**不引用任何宿主玻璃类型**；
 *  - [GlassPanel] 才引用玻璃类型，并且只有在 [apiAvailable] 为 true 时才会被首次调用
 *    → 才会被 JVM 加载。宿主换版本导致 API 变化时，这里先失败，玻璃静默降级回不透明底。
 *
 * 签名来源：SPW 1.20.0 实测（`docs/host-api-availability.md` §5）。
 */
object GlassMaterial {

    private const val GLASS_KT = "com.moriafly.salt.ui.material.GlassKt"
    private const val GLASS_SOURCE = "com.moriafly.salt.ui.material.GlassSource"
    private const val GLASS_EFFECT = "com.moriafly.salt.ui.material.GlassEffect"
    private const val GLASS_BLUR = "com.moriafly.salt.ui.material.GlassEffect\$Blur"
    private const val GLASS_INTERACTION = "com.moriafly.salt.ui.material.GlassInteractionState"
    private const val GLASS_INTERACTION_KT = "com.moriafly.salt.ui.material.GlassInteractionKt"
    private const val ROUNDED_SHAPE = "androidx.compose.foundation.shape.RoundedCornerShape"
    private const val ROUNDED_SHAPE_KT = "androidx.compose.foundation.shape.RoundedCornerShapeKt"

    /** 玻璃 API 齐全（类与签名都没变） */
    val apiAvailable: Boolean

    /** 预检失败原因（进诊断报告；正常时 null） */
    var unavailableReason: String? = null
        private set

    init {
        val reason = preflight()
        unavailableReason = reason
        apiAvailable = reason == null
        glassLog("api=" + (reason ?: "ok"))
    }

    /** 诊断报告用的一行 */
    fun describe(): String {
        if (!apiAvailable) return "不可用（" + (unavailableReason ?: "原因未知") + "）"
        return if (HostAppearance.isMaterialStyle()) "可用（材质窗口样式，已启用）" else "可用（经典窗口样式，未启用）"
    }

    /** 写一行玻璃诊断日志（不影响主流程，失败静默） */
    internal fun glassLog(message: String) {
        try {
            val dir = com.spwmods.waerwak.listenstats.stats.StatsStore.dataDirOrNull() ?: return
            val stamp = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.ROOT)
                .format(java.util.Date())
            com.spwmods.waerwak.listenstats.stats.LogFiles.append(
                java.io.File(dir, "listen-stats.log"),
                stamp + "  [glass] " + message + "\n"
            )
        } catch (t: Throwable) {
            // 诊断日志不能影响主流程
        }
    }

    /**
     * 检查玻璃链路要用到的方法是否都在
     *
     * 与 [GlassPanel] 里的实际调用一一对应：`rememberGlassSource` / `glassSource` /
     * `glass`（全参重载，末两位是 Compose 的 `$changed` / `$default`）/ `GlassEffect.Blur`
     * / `RoundedCornerShape(Dp)` / `rememberGlassInteractionState`（`glass` 的默认参数会用到）。
     */
    private fun preflight(): String? {
        val loader = GlassMaterial::class.java.classLoader ?: return "取不到 classloader"
        return try {
            val int = Int::class.javaPrimitiveType!!
            val bool = Boolean::class.javaPrimitiveType!!
            val glassKt = Class.forName(GLASS_KT, false, loader)
            val sourceType = Class.forName(GLASS_SOURCE, false, loader)
            val shapeType = Class.forName(ROUNDED_SHAPE, false, loader)
            val effectType = Class.forName(GLASS_EFFECT, false, loader)
            val interactionType = Class.forName(GLASS_INTERACTION, false, loader)
            glassKt.getDeclaredMethod("rememberGlassSource", Composer::class.java, int)
            glassKt.getDeclaredMethod("glassSource", Modifier::class.java, sourceType, Any::class.java)
            glassKt.getDeclaredMethod(
                "glassSource\$default",
                Modifier::class.java,
                sourceType,
                Any::class.java,
                int,
                Any::class.java
            )
            glassKt.getDeclaredMethod(
                "glass",
                Modifier::class.java,
                sourceType,
                shapeType,
                effectType,
                interactionType,
                java.util.Set::class.java,
                bool,
                Composer::class.java,
                int,
                int
            )
            // `GlassEffect.Blur`（16dp 背景模糊 + 淡色调，宿主菜单的“模糊”档）
            Class.forName(GLASS_BLUR, false, loader)
            // 圆角形状工厂：JVM 名里的后缀是 Compose 对 Dp 内联类的修饰，宿主换 Compose 版本可能变
            Class.forName(ROUNDED_SHAPE_KT, false, loader)
                .getDeclaredMethod("RoundedCornerShape-0680j_4", Float::class.javaPrimitiveType)
            Class.forName(GLASS_INTERACTION_KT, false, loader)
                .getDeclaredMethod("rememberGlassInteractionState", Composer::class.java, int)
            null
        } catch (t: Throwable) {
            t.javaClass.simpleName + "：" + (t.message ?: "无详情")
        }
    }
}

/**
 * 面板采样源的交接槽
 *
 * 面板内容与弹层是同一组合里的两个子树，但**不能**用 CompositionLocal 传源：
 * provider 调用写在承载它的类里，宿主玻璃类缺失时那个类连字节码校验都过不了。
 * 用最简单的单槽交接：面板内容先写，弹层后读，面板卸载时由写入方清掉。
 *
 * 全程 `Any?`，不引用宿主玻璃类型（真正的类型只在 [GlassPanel] 里强转）。
 */
internal object GlassSourceSlot {

    @Volatile
    private var current: Any? = null

    fun handoff(handle: Any) {
        current = handle
    }

    fun take(): Any? = current

    fun release(handle: Any) {
        if (current === handle) current = null
    }
}
