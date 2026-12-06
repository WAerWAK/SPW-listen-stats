package com.spwmods.waerwak.listenstats.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.spwmods.waerwak.listenstats.HostProbe
import com.spwmods.waerwak.listenstats.stats.LogFiles
import com.xuncorp.voxzen.util.AppConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 宿主强调色（SPW 1.20「跟随系统强调色」）
 *
 * 宿主链路（字节码 + 实测确认）：
 *   AppConfig.followSystemAccentColor → WindowsAccentObserver（WinRT UISettings）→
 *   AccentColors(light = AccentDark1, dark = AccentLight2) →
 *   SaltDynamicColors.copy(light.highlight = …, dark.highlight = …) → SaltTheme
 * 也就是**只有 highlight 一个槽位**会被系统强调色替换，其余仍是 SaltUI 默认板。
 *
 * 为什么不直接读宿主 `SaltTheme.colors.highlight`：
 *   `SaltThemeKt.access$getLocalSaltDynamicColors$p()` 能拿到 CompositionLocal，
 *   但取值入口 `CompositionLocal.getCurrent(Composer, int)` 需要一个 CompositionLocal 的
 *   Composer；宿主里 `androidx.compose.runtime.currentComposer`（组合期取 Composer 的内部 API）
 *   已被 R8 移除，插件侧没有别的途径在组合期拿到 Composer 实例。
 *   所以这里按系统强调色**精确复刻**（注册表值与 WinRT UISettings 逐字节一致）：
 *   HKCU\…\Explorer\Accent\AccentPalette = 8 × RGBX（32 字节），
 *   索引 1 = AccentLight2（深色板用）、索引 4 = AccentDark1（浅色板用）。
 *
 * ⚠️ 容易搞反：WinRT `UIColorType` 枚举值**不是**字典顺序：
 *   Background=0 / Foreground=1 / AccentDark3=2 / AccentDark2=3 / AccentDark1=4 /
 *   Accent=5 / AccentLight1=6 / AccentLight2=7 / AccentLight3=8 / Complement=9。
 * 宿主 `WindowsAccentObserver$UiSettings.readColors()` 用的是 `color(4)` 与 `color(7)`，即
 * AccentDark1 / AccentLight2（浅色板实测 #266C88，而不是接近黑的 AccentDark3）。
 *
 * 读取代价：reg.exe 约 25 ms，只在「跟随系统强调色」开启时才读，间隔 10 秒；
 * 且只在 IO 线程执行，值变了才更新 Compose 状态。
 */
object HostAccent {

    /** 未跟随系统时宿主自带的强调色（SPW 1.20 实测：深 #4CC2FF / 浅 SaltUI 默认 #0470E6） */
    private val BuiltinDark = Color(0xFF4CC2FF)
    private val BuiltinLight = Color(0xFF0470E6)

    private const val REG_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\Accent"
    private const val REG_VALUE = "AccentPalette"

    /** AccentPalette 索引：1 = AccentLight2（深色板）、4 = AccentDark1（浅色板） */
    private const val INDEX_DARK = 1
    private const val INDEX_LIGHT = 4

    /** 系统强调色（AccentLight2 / AccentDark1），null = 未读到 */
    @Volatile
    private var systemDark: Color? = null

    @Volatile
    private var systemLight: Color? = null

    /** 宿主是否开启了「跟随系统强调色」 */
    @Volatile
    var followSystem: Boolean = false
        private set

    /** 诊断文案：当前强调色来源 */
    @Volatile
    var sourceText: String = "内置（跟随系统强调色：已关闭）"
        private set

    private var loggedOnce = false

    /**
     * 读「跟随系统强调色」开关
     *
     * 普通 getter，无磁盘 I/O；面板侧在组合线程读，让开关切换即时生效（不再等轮询）。
     */
    fun readFollow(): Boolean = try {
        AppConfig.followSystemAccentColor
    } catch (t: Throwable) {
        false
    }

    /**
     * 读一次开关与系统强调色，值变化时写一行诊断日志
     *
     * [followOverride] 不为 null 时用它代替再读一次开关（组合线程已读过）。
     * 返回 true 表示与上次相比有变化（调用方据此更新 Compose 状态）。
     */
    fun refresh(followOverride: Boolean? = null): Boolean {
        val follow = followOverride ?: readFollow()
        var darkColor: Color? = null
        var lightColor: Color? = null
        if (follow) {
            val bytes = readAccentPalette()
            if (bytes != null && bytes.size >= 28) {
                darkColor = systemAccentFromPalette(bytes, true)
                lightColor = systemAccentFromPalette(bytes, false)
            }
        }
        val changed = follow != followSystem || darkColor != systemDark || lightColor != systemLight
        followSystem = follow
        systemDark = darkColor
        systemLight = lightColor
        sourceText = when {
            !follow -> "内置（跟随系统强调色：已关闭）"
            darkColor == null || lightColor == null -> "内置（系统强调色读取失败）"
            else -> "跟随系统 · 深 " + hex(darkColor) + " / 浅 " + hex(lightColor)
        }
        if (changed || !loggedOnce) {
            loggedOnce = true
            log("follow=" + follow +
                " dark=" + (darkColor?.let { hex(it) } ?: "-") +
                " light=" + (lightColor?.let { hex(it) } ?: "-") +
                " effective=" + hex(accentFor(true)) + "/" + hex(accentFor(false)))
        }
        return changed
    }

    /** 当前应使用的强调色（未跟随系统或系统值不可用时退回内置色） */
    fun accentFor(dark: Boolean): Color {
        if (followSystem) {
            val sys = if (dark) systemDark else systemLight
            if (sys != null) return sys
        }
        return if (dark) BuiltinDark else BuiltinLight
    }

    /**
     * 次级标签色（KPI 标签等）由强调色派生
     *
     * 与内置板的比值一致：色相 -10°、饱和度 ×0.65、亮度深色不变 / 浅色 ×0.88
     * （用内置 #79B5FF→#8FC7E8、#2777D8→#3A7EA6 反推得到）。
     */
    fun deriveLabelAccent(highlight: Color, dark: Boolean): Color {
        val r = highlight.red
        val g = highlight.green
        val b = highlight.blue
        val max = if (r > g) (if (r > b) r else b) else (if (g > b) g else b)
        val min = if (r < g) (if (r < b) r else b) else (if (g < b) g else b)
        val l = (max + min) / 2f
        val delta = max - min
        var s = 0f
        var h = 0f
        if (delta > 0.0001f) {
            s = if (l > 0.5f) delta / (2f - max - min) else delta / (max + min)
            h = when {
                max == r -> ((g - b) / delta + if (g < b) 6f else 0f)
                max == g -> ((b - r) / delta + 2f)
                else -> ((r - g) / delta + 4f)
            } * 60f
        }
        val hue = (h - 10f + 360f) % 360f
        val sat = s * 0.65f
        val lig = if (dark) l else l * 0.88f
        return fromHsl(hue, sat, lig)
    }

    // ------------------------------------------------------------ 注册表 / 颜色工具

    /**
     * 从 AccentPalette 的 32 字节取系统强调色
     *
     * 抽成独立函数是为了让回归测试能直接拿真实注册表字节验证索引映射。
     */
    internal fun systemAccentFromPalette(bytes: ByteArray, dark: Boolean): Color? =
        colorAtIndex(bytes, if (dark) INDEX_DARK else INDEX_LIGHT)

    private fun colorAtIndex(bytes: ByteArray, index: Int): Color? {
        val offset = index * 4
        if (offset + 2 >= bytes.size) return null
        val r = bytes[offset].toInt() and 0xFF
        val g = bytes[offset + 1].toInt() and 0xFF
        val b = bytes[offset + 2].toInt() and 0xFF
        return Color((0xFF shl 24) or (r shl 16) or (g shl 8) or b)
    }

    /** 读 HKCU 的 AccentPalette（8 × RGBX）；失败返回 null */
    private fun readAccentPalette(): ByteArray? {
        return try {
            val process = Runtime.getRuntime().exec(
                arrayOf("reg", "query", "HKCU\\" + REG_KEY, "/v", REG_VALUE)
            )
            val text = String(process.inputStream.readBytes(), Charsets.UTF_8)
            process.waitFor()
            val mark = text.indexOf("REG_BINARY")
            if (mark < 0) return null
            // 值之间可能是一个或多个空格 / Tab，后面跟 CRLF：只取开头的连续十六进制字符
            val rest = text.substring(mark + 10).trim()
            var end = 0
            while (end < rest.length && hexDigit(rest[end]) >= 0) end++
            if (end < 32) return null
            val size = end / 2
            val out = ByteArray(size)
            var i = 0
            while (i < size) {
                val hi = hexDigit(rest[2 * i])
                val lo = hexDigit(rest[2 * i + 1])
                if (hi < 0 || lo < 0) return null
                out[i] = ((hi shl 4) or lo).toByte()
                i++
            }
            out
        } catch (t: Throwable) {
            null
        }
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private fun hex(c: Color): String {
        val r = (c.red * 255f + 0.5f).toInt()
        val g = (c.green * 255f + 0.5f).toInt()
        val b = (c.blue * 255f + 0.5f).toInt()
        return "#" + pad2(r) + pad2(g) + pad2(b)
    }

    private fun pad2(v: Int): String {
        val text = Integer.toHexString(v).uppercase(Locale.ROOT)
        return if (text.length >= 2) text else "0" + text
    }

    private fun fromHsl(h: Float, s: Float, l: Float): Color {
        if (s <= 0.0001f) return Color(l, l, l)
        val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
        val p = 2f * l - q
        val hk = h / 360f
        return Color(hueToRgb(p, q, hk + 1f / 3f), hueToRgb(p, q, hk), hueToRgb(p, q, hk - 1f / 3f))
    }

    private fun hueToRgb(p: Float, q: Float, t0: Float): Float {
        var t = t0
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        if (t < 1f / 6f) return p + (q - p) * 6f * t
        if (t < 1f / 2f) return q
        if (t < 2f / 3f) return p + (q - p) * (2f / 3f - t) * 6f
        return p
    }

    private fun log(message: String) {
        try {
            val dir = HostProbe.dataDir() ?: return
            val line = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date()) +
                "  [accent] " + message + "\n"
            LogFiles.append(File(dir, "listen-stats.log"), line)
        } catch (t: Throwable) {
            // 诊断日志失败不影响界面
        }
    }
}

/**
 * 面板用的强调色（每 10 秒核对一次开关与系统色，值变了才触发重组）
 *
 * 初值取缓存，不在组合线程上起 reg.exe；开关切换会立即重组并重读系统色。
 */
@Composable
internal fun rememberHostAccent(dark: Boolean): Color {
    // 开关在组合线程读（与主题/窗口样式同一路径）：宿主改开关时直接触发重组（不依赖轮询）
    val follow = HostAccent.readFollow()
    val state = remember { mutableStateOf(HostAccent.accentFor(dark)) }
    LaunchedEffect(dark, follow) {
        while (true) {
            val latest = withContext(Dispatchers.IO) {
                try {
                    HostAccent.refresh(follow)
                } catch (t: Throwable) {
                    // 读失败保持上一次的值，下一轮再试
                }
                HostAccent.accentFor(dark)
            }
            if (latest != state.value) state.value = latest
            delay(10_000L)
        }
    }
    return state.value
}
