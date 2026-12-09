# 宿主 API 可用性清单

> **这份文档解决的问题**：宿主（Salt Player for Windows）对 jar 做了 R8 裁剪，插件能用哪些 Compose API
> 只能靠试。本清单把已实测的结论固定下来，避免重复踩坑。
>
> 尤其注意 **§4 静默无效**：那几项的编译是通过的，但行为不对或不生效——只靠"能编译"判断可用性会出错。

## 0. 验证环境

| 项 | 值 |
|---|---|
| 宿主 | SPW **1.20.0**（Steam 版；1.19.0 / 1.19.1 / 1.19.3 的结论一并保留） |
| 编译桩 | 宿主 fat jar（`app/ffmpeg-x64.dll`）作 `compileOnly`，API 面与运行时一致 |
| 工具链 | Kotlin 2.4.21 + Compose Multiplatform 插件（1.20 宿主自带 Compose 1.13.0） |
| 最后更新 | 2026-12-06（插件 1.5.3） |

## 1. 验证方式

**编译期**：写探针文件把可疑 API 全部写一遍，跑 `gradle compileKotlin`。
`Unresolved reference` / `Cannot access` = 被裁；编译通过 = 至少 API 存在。

**运行期**：编译通过 ≠ 生效。必须在面板里实际渲染确认（§4 的坑都是这么发现的）。

探针模板：

```kotlin
// 每次只留一个 API，编译错误会精确指向行号
@Composable
fun probeSomething() {
    Box(Modifier.blur(10.dp)) { }
}
```

## 2. 已验证可用（项目实际在用）

### 2.1 布局与容器

| API | 备注 |
|---|---|
| `Box` / `Column` / `Row` / `Spacer` | 正常 |
| `Modifier.fillMaxSize / fillMaxWidth / fillMaxHeight` | 正常 |
| `Modifier.width / height / size / padding / offset / weight` | 正常 |
| `Alignment` / `Arrangement` | 正常 |
| 自定义 `Layout { }` | 可用，`ScrollArea` 与 `place(0,0)` 修裁切都靠它 |
| `Modifier.onGloballyPositioned` | 可用（读取容器像素尺寸） |

### 2.2 背景 / 形状 / 边框

| 想要 | 状态 | 正确做法 |
|---|---|---|
| 纯色背景 | `Modifier.background` ❌ 被裁 | `Surface(color = ...) { }` |
| 圆角 / 圆形 | `CircleShape`、`RoundedCornerShape(...)`、`CornerSize(Dp)` ❌ 全被裁 | 自定义 `Shape`：`SaltDesign.ExactRoundedShape(radiusDp)`；圆形传 `-1f` |
| 边框 | `Modifier.border` ❌ 被裁 | `Surface(shape = ..., border = BorderStroke(1.dp, SolidColor(color)))` |
| 裁剪 | `Modifier.clip(shape)` ✅ 可用 | 但只能用自定义 `Shape`（内建 shape 全部被裁） |
| 阴影 | `Modifier.shadow(...)` ✅ 编译可用 | 运行效果未验证 |

> `RoundedCornerShape` 的所有便捷重载（`(Dp)`、`(Int)` 百分比）以及工厂 `CornerSize(Dp)` 都被裁，
> 只剩需要 4 个 `CornerSize` 参数的全参重载——而 `CornerSize` 是 interface 无法实例化，所以整体不可用。

### 2.3 绘制与图片

| API | 状态 |
|---|---|
| `Modifier.drawBehind { }` | ✅ 主要绘制手段 |
| `DrawScope.drawImage / drawRect / drawCircle / drawLine / drawPath` | ✅ |
| `ImageBitmap` | ✅ |
| `androidx.compose.foundation.Image` | ❌ 被裁 → 用 `drawBehind { drawImage(bitmap, dstSize = ...) }` |
| `org.jetbrains.skia.Image / Surface / toComposeImageBitmap` | ✅（封面 128px 降采样） |
| `BufferedImage.toComposeImageBitmap()` | ✅（Compose Desktop 扩展，磨砂背景用） |

### 2.4 图形效果

| API | 状态 |
|---|---|
| `Modifier.graphicsLayer { }` | ✅ 可用 `scaleX/scaleY/translationX/translationY/alpha/renderEffect` |
| `BlurEffect(rx, ry, TileMode)` 配 `graphicsLayer { renderEffect = ... }` | ✅ 编译可用 |
| `Modifier.blur(48.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)` | ✅ **已验证运行生效**（磨砂背景；`Unbounded` 避免边缘透明） |
| `Modifier.blur` 的默认 `BlurredEdgeTreatment.Rectangle` | ⚠️ 会把模糊后的边界裁掉，全屏背景需改用 `Unbounded` |

### 2.5 文本与字体

| API | 状态 |
|---|---|
| `Text` / `TextStyle` / `LocalTextStyle` | ✅ |
| `LocalTextStyle provides TextStyle(fontFamily = ...)` | ✅ 全局字体注入方式 |
| `FontFamily(Font(identity = "...", data = ByteArray))` | ✅ **唯一正确**的自定义字体构造方式 |
| `FontFamily(path)` / `FontFamily(File)` | ⚠️ 编译通过但静默无效，见 §4.1 |
| `java.awt.Font.createFont(TRUETYPE_FONT, InputStream)` | ✅ 字体字节预校验 |

宿主内置字体资源的读法：

```kotlin
val stream = com.xuncorp.voxzen.util.AppConfig::class.java.classLoader
    ?.getResourceAsStream("composeResources/voxzen.composeapp.generated.resources/font/misans.ttf")
```

### 2.6 输入与键盘

| API | 状态 |
|---|---|
| `OutlinedTextField` + `TextFieldState` + `TextFieldLineLimits` | ✅ 唯一可用的文本输入，**中文 IME 正常** |
| `Modifier.focusTarget` / `FocusRequester` | ✅ |
| `Modifier.onPreviewKeyEvent` | ✅ |
| `BasicTextField` | ❌ 被裁 |
| `Modifier.focusable()` | ❌ 被裁 |

### 2.7 指针交互

| API | 状态 |
|---|---|
| `Modifier.onPointerEvent(PointerEventType.Press / Release / Move / Enter / Exit / Scroll)` | ✅ 唯一的点击/悬停/滚轮手段 |

### 2.8 滚动

| API | 状态 |
|---|---|
| `LazyColumn` / `LazyRow` / `rememberLazyListState` | ❌ 全部被裁 |
| `Modifier.verticalScroll` / `horizontalScroll` / `rememberScrollState` | ❌ 全部被裁 |

替代：本项目手写的 `ScrollArea`（`onPointerEvent(Scroll)` 改偏移 + `graphicsLayer { translationY }`）。

> 1.5.3.1 修正：滚动判定只看「内容高度是否超过视口」，**不要加溢出量死区**（曾用「差值 < 60px 视为不可滚」→ 窗口只裁掉底部半截时滚不动，最后一块内容永远看不全）。内容/视口尺寸变化时要把偏移收敛到新的上限，否则拉高窗口后底部留白。

### 2.9 Material3

| API | 状态 |
|---|---|
| `MaterialTheme` / `darkColorScheme` | ✅ |
| `Surface(color =, shape =, border =)` | ✅ |
| `Card`（含 `onClick`） | ✅ 需 `@OptIn(ExperimentalMaterial3Api::class)` |
| `DropdownMenu` / `DropdownMenuItem` | ✅ 编译可用（尚未在项目中用于生产） |

### 2.10 状态与副作用

`remember` / `mutableStateOf` / `derivedStateOf` / `LaunchedEffect` / `DisposableEffect` /
`staticCompositionLocalOf` / `CompositionLocalProvider` —— 全部正常。

### 2.11 JDK / AWT

| API | 状态 |
|---|---|
| `java.awt.Robot().createScreenCapture(Rectangle)` | ✅（磨砂背景截图） |
| `java.awt.Window.getWindows()` | ✅（定位宿主窗口） |
| `java.awt.image.BufferedImage` + `Graphics2D` 缩放 | ✅ |

## 3. 被裁清单（编译期直接失败）

```
androidx.compose.foundation.Image
androidx.compose.foundation.background          (Modifier.background)
androidx.compose.foundation.border              (Modifier.border)
androidx.compose.foundation.clickable           (Modifier.clickable)
androidx.compose.foundation.horizontalScroll
androidx.compose.foundation.verticalScroll
androidx.compose.foundation.rememberScrollState
androidx.compose.foundation.lazy.*              (LazyColumn / LazyRow / rememberLazyListState)
androidx.compose.foundation.shape.CircleShape
androidx.compose.foundation.shape.RoundedCornerShape   (所有便捷重载；CornerSize 工厂也缺)
androidx.compose.foundation.text.BasicTextField
androidx.compose.ui.focus.focusable
```

## 4. 静默无效 / 陷阱（⚠️ 编译通过但行为不对）

### 4.1 `FontFamily(path)` 静默回退系统字体

```kotlin
// ❌ 不报错，但渲染的是系统字体
FontFamily(Font(File("C:/xxx.ttf")))

// ✅ 正确：字节数组重载
FontFamily(Font(identity = "my-font", data = bytes))
```

**这个坑曾导致错误结论**：看到"自定义字体与系统字体渲染完全一致"，判定为"宿主裁掉了字体解析链路"，
实际是重载用错。教训：**行为与预期不符时，先怀疑调用方式，再怀疑环境能力**。

### 4.2 `Modifier.wrapContentHeight()` 的垂直居中

编译可用，但会让内容在父容器里垂直居中，而不是顶部对齐——表现为内容顶部被裁掉。
修复：用自定义 `Layout` 显式 `place(0, 0)`。

### 4.3 `onPointerEvent` 回调在首次组合时冻结

```kotlin
// ❌ 回调里用的是组合时的旧值
Box(Modifier.onPointerEvent(PointerEventType.Scroll) {
    offset -= delta          // offset 是首次组合时的快照
})

// ✅ 回调内实时读 State
Box(Modifier.onPointerEvent(PointerEventType.Scroll) {
    offsetState.value -= delta
})
```

同理适用于 `remember { }` 内捕获的 lambda。滚动跳动、悬停失灵两个 bug 都是这个原因。

### 4.4 `Modifier.shadow` / `Surface(shadowElevation)` 会渗进形状内部

`Modifier.shadow(...)` 与 `Surface(shadowElevation = …)` 编译、运行都正常，但 **Compose Desktop
会把阴影画进形状内部**。背景不透明时看不出来；一旦让 Surface 透明（弹层做玻璃），这层阴影
就是一块均匀的“实色”，看起来像“框里又一层”。

> 本项目结论：需要玻璃 / 透明背景时，**把 `shadowElevation` 置 0**，否则任何材质调参都会被它盖住。
> 宿主菜单的浮起感来自自绘的 `menuShadow`，不是 Material 阴影。

### 4.5 Kotlin 块注释支持嵌套

注释里写 `daily/*.jsonl` 会开启第二层块注释，导致编译时"注释未闭合"。

### 4.6 inline 集合扩展 + `@Composable` 可能触发编译器崩溃

Kotlin 2.4.21 + Compose 插件 in-process 编译时，`firstOrNull { }` / `map { }` / `filter { }`
等 inline 函数与 `@Composable` 混用曾导致 codegen 崩溃。本项目约定：循环一律手写 `for`，
排序一律显式 `Comparator`。

## 5. 宿主玻璃材质（1.20 实测）

| 能力 | 结论 |
|---|---|
| `GlassEffect.Regular()` / `.Blur` / `.Solid` / `.Transparent` | 编译期可直调（`@OptIn(UnstableSaltUiApi::class)`），`Modifier.glass(...)` 也一样 |
| `Modifier.glassSource(source)` / `rememberGlassSource()` | 编译期可直调 |
| `GlassSource()` 构造 | Kotlin 侧 internal → 只能用 `rememberGlassSource()` |
| `GlassStyles`（含 `glassRimHighlight`） | Kotlin 侧 internal；`glassRimHighlight` 是普通函数，可反射调用（JVM 层 public） |
| `GlassEffect` 的 `optics` / `tint` / `whitePoint` | **不开放**，无法通过 `GlassEffect` 调整 |

关键陷阱（已踩）：

1. **`sourceKeys` 与多层**：`Modifier.glass(..., sourceKeys = …)` 会跳过“包含该玻璃自身”的祖先 layer。
   所以不能把弹层自身内容也塞进采样集合（否则文字会被自己的玻璃糊成一片）；正确做法是**分层**：
   面板 = 0、弹层从 1 起递增，玻璃只采样比自己小的层级。
2. **子层里的浮窗不能用外层 source**：卡片在面板源的子树内，会被“跳过祖先”整层排除（玻璃变全透明）。
   子层里的浮窗要自己 `rememberGlassSource()` 并把源标在它的兄弟层（图表绘制层）上。
3. **透明弹层必须关阴影**，见 §4.4。
4. 玻璃面本质是“把背后内容模糊/折射后重画一遍”，源大部分透明时就是一层均匀色 —— 想跟宿主菜单一样，
   源里必须有内容（宿主菜单采样的是整窗界面 + 壁纸）。

## 6. 误判记录（供后来者避坑）

| 事项 | 曾经的结论 | 实际情况 | 根因 |
|---|---|---|---|
| 字体同步 | "宿主裁掉了字体解析链路，不可行" | `Font(identity, data = ByteArray)` 一直可用 | 用了路径版 `FontFamily(path)`，静默失败被误读为环境限制 |
| 面板内搜索 | "输入法不可用，做不了搜索" | `OutlinedTextField` + `TextFieldState` 完全可用（中文正常） | 只验证了 `BasicTextField` / `focusable` 被裁，就推广到"所有输入不可行" |
| `Modifier.blur` | "被 R8 裁掉" | `Modifier.blur` 编译并生效（48dp 高斯，磨砂背景） | 未复测，直接采信早期结论 |
| 竞品字体实现 | 未发现 | 竞品 `ui/HostFont.kt` 40 行就写清了 | 读了竞品的 DB 和页面代码，漏读了这个文件 |
| 宿主强调色 | “读 `SaltTheme.colors` 拿不到 → 只能内置色” | 拿不到是事实，但系统强调色可**精确复刻**（`ui/HostAccent.kt`，与 WinRT 逐字节一致） | 把“读不到宿主对象”等同于“做不到跟随”，漏了注册表这条路 |

**通用教训**：
1. 一条调用路径失败 ≠ 能力不存在。至少验证 2–3 条路径再下结论。
2. 编译失败（被裁）和静默失败（行为不对）是两种完全不同的问题，处置方式也不同。
3. 有竞品 / 参考实现时，**整个仓库的文件列表都要过一遍**，不能只读"看起来相关"的几个。

## 7. 宿主运行时行为约束（1.19.3 实测，1.20.0 沿用；计时相关）
> 这些不是 API 可用性，而是宿主**行为**上的硬约束，依赖"回调"的插件最容易踩。

| 约束 | 实测结论 | 对插件的影响 |
|---|---|---|
| 没有播放状态查询接口 | `WorkshopApi.playback` 只有 `getCurrentMediaItem / play / pause / next / previous / seekTo`，**没有 isPlaying** | 不能"主动问宿主在不在播"，只能听回调 |
| 注册扩展时不会补发当前状态 | 宿主只在事件发生时遍历**当时已注册**的扩展 | 播放中途启用/热重载插件会错过 `onIsPlayingChanged(true)`，必须允许"由位置推进推断播放态" |
| 位置回调是 1 Hz 定时器 | `PlaybackService.updateProgress` 由一个协程循环驱动（`delay(1000L)`） | 回调间隔≈1 秒；缓存/落盘不能放在回调线程上（>15 秒停顿会丢时长） |
| 位置是毫秒 long | BASS 字节位置换算，无整秒取整 | 可以按"经过的时间"计时，位置只作推进证据 |
| 暂停期间不再推送位置 | 暂停时定时任务被取消 | 暂停时长天然不会计入 |
| 宿主官方听歌口径 = 墙钟 | `ListenSession` 用 `nanoTime` 累计 | 用户拿宿主统计对照时，倍速/暂停两侧口径一致；不一致才是我们的 bug |
| 歌词回调可被其它插件短路 | 宿主 `loadLyrics` 遍历扩展时，任一插件 `updateLyrics`/`onBeforeLoadLyrics` 返回非 null 就跳出循环；排后面的扩展收不到回调（1.19.3 无"预取下一首"路径） | **不能用歌词回调当切歌/会话信号**，一律以 `getCurrentMediaItem().id` 为权威（1.5.1 已改） |


## 8. 宿主内部能力（非官方 API，已做结构校验）

> 这些不在 Workshop 官方 API 里（部分除外），但宿主实测可用。使用前必须校验结构、校验失败就放弃，
> 宿主升级后由 `verifyHostApi` / 回归测试尽早发现。

> **1.20.0 复核（1.5.3）**：现有代码在 1.20 jar 上 `build` 与 `verifyHostApi` 均通过；
> §2/§3 的 Compose 可用/被裁清单以 1.19.3 实测为准，本版**未逐项重测**（新增代码未引入新的 Compose API），
> 如遇可疑行为按 §1 的方式重新验证。

| 能力 | 入口 | 用途 | 校验方式 |
|---|---|---|---|
| 当前倍速 | `com.xuncorp.voxzen.service.PlaybackController.getPlaybackSpeed(): Float` | 计时容差/停摆判据按真实倍速换算 | 反射取 `INSTANCE` + 方法存在；失败回退 1.0/4x |
| 单曲播放 | `PiscesMediaItem(String×6)` → `PlaybackController.addToPlay/prepare/play` | 排行榜双击播放 | Metadata data2 字段顺序 = id/title/artist/album/albumArtist/path；构造器/方法签名校验；文件存在、id 一致、主线程执行 |
| 配置变更监听 | `ConfigManager.addConfigChangeListener(String, Consumer<ConfigHelper>)` | 配置页开关保存后立即生效（配合 600 ms 轮询兜底） | 注册/注销都在 try 里；不支持时只靠轮询 |
| 打开插件配置页 | `ScreenRoute$ModConfigContent(String pluginId)` + `Navigator.navigate(route)` | 面板信息页「插件配置」直达宿主管置页 | 构造后立刻校验 `getPluginId()`；要有 Navigator 实例（导航 hook 捕获） |
| 播放状态（1.20 起，官方 API） | `WorkshopApi.Playback.isPlaying()` | 需要主动查询时不再反射宿主内部字段 | 官方接口，无需结构校验 |
| 系统强调色（1.20） | `AppConfig.followSystemAccentColor` + `HKCU\…\Explorer\Accent\AccentPalette` | 面板 highlight 跟随系统强调色 | 开关是普通 getter；注册表 8×RGBX（索引 1 = AccentLight2 / 索引 6 = AccentDark3），与 WinRT 逐字节一致；宿主 `SaltTheme.colors` **不可读**（需组合期 `Composer`，`currentComposer` 已被裁） |

- 单曲播放必须按 `addToPlay → prepare → play` 三步：只 addToPlay 会更新队列但不出声。
- 曲目查询用官方 `WorkshopApi.library.getTrackById(id)`（CompletionStage，10 秒超时）。
- 任何校验失败都提示"当前播放器的播放接口不受支持"，不影响统计与面板其它功能。
