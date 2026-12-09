<p align="center">
  <img src="docs/screenshots/workshop-cover.png" width="420" alt="听歌统计封面">
</p>

<h1 align="center">听歌统计 · Salt Player for Windows 插件</h1>

<p align="center">
  <img src="https://img.shields.io/badge/%E6%9C%80%E6%96%B0%E7%89%88%E6%9C%AC-v1.5.5-8B5CF6?labelColor=1F2937" alt="最新版本">
  <img src="https://img.shields.io/badge/SPW-1.20.0-3B82F6?labelColor=1F2937" alt="SPW 版本">
  <img src="https://img.shields.io/badge/%E5%B9%B3%E5%8F%B0-Windows-0EA5E9?labelColor=1F2937" alt="平台">
  <img src="https://img.shields.io/badge/license-Apache--2.0-22C55E?labelColor=1F2937" alt="许可证">
</p>

<p align="center">
  <a href="https://steamcommunity.com/sharedfiles/filedetails/?id=3822834646">Steam 创意工坊</a> ·
  <a href="https://github.com/WAerWAK/SPW-listen-stats">GitHub</a> ·
  <a href="CHANGELOG.md">更新日志</a>
</p>

<p align="center"><i>本插件 100% 由 AI 生成。</i></p>

记录你听了多少次、听了多久、什么时候听、最爱听什么。全部数据保存在本地，无网络请求。

---

## 界面

### 概览

累计收听时长、总播放次数、曲目数、连续收听与最长连续；「最近播放」与「最常听 Top 10」（含封面）；底部「听歌小结」显示听得最多的一天、每日平均收听、最常听歌时段。点击累计收听数值可在三种格式间循环（`12时05分` / `1天12时05分` / `1.50天`）。

<img src="docs/screenshots/overview.png" width="100%" alt="概览页">

### 排行

总榜 / 月榜 / 周榜 × 歌曲 / 专辑 / 艺术家 × 次数 / 时长 / 最近；列表显示封面与上次播放时间，时长可在「信息 → 显示 → 排行页时长显示格式」里切换成 `1 小时 23 分` 或 `1:23:45`；**双击歌曲直接播放**（单击看详情）；**支持按歌曲 / 歌手 / 专辑搜索（含中文输入）**；

<img src="docs/screenshots/ranking.png" width="100%" alt="排行页">

### 活跃度

GitHub 风格年度热力图（可切换近一年 / 具体年份，悬浮显示当天详情；色阶按近 12 个月的收听分布分档，切年份颜色不跳变；单击某天让下方图表切到那天，再点同一格看当天明细），以及时长分布图（柱状 / 折线 / 曲线，今天 / 近 7 天 / 近 30 天 / 本月 / 本年 / 自定义，自动推断粒度，带纵轴刻度与平均线；**点任意柱子或折线上的点可看该时段的歌曲明细**）。

<img src="docs/screenshots/activity.png" width="100%" alt="活跃度页">

### 信息

插件与宿主版本、权限状态、采集与数据管理（计数门槛 / 缺失曲目检测 / 明细保留 / 数据目录）；可调整字体大小（0–60%）、内容宽度上限、时长显示格式，开关缺失曲目的显示；「高级信息」默认折叠，内含运行状态、注入状态、计时诊断（可选逐帧诊断并导出）等排查信息；还包含作者、开源许可与 GitHub / 创意工坊入口。

<img src="docs/screenshots/info.png" width="100%" alt="信息页">

### 模组管理页

导出 CSV、备份数据、**恢复数据-覆盖当前**、**恢复数据-合并当前**（重复导入不会重复计数）、清空统计；配置页按「入口 / 数据 / 高级诊断」分组，还有一个「写入诊断报告」按钮。

<img src="docs/screenshots/config.png" width="100%" alt="模组管理页">

> 弹层与悬停小卡片在播放器使用云母 / 亚克力窗口样式时，使用与播放器右键菜单相同的液态玻璃材质（多层弹窗时每层都会模糊它下面那几层）。

---

## 功能说明

### 采集规则

- 一遍播放的边界：换曲、停止/结束、已计数后又回到开头
- 有效时长按**真实经过的时间**累积，并用播放器位置确认「确实在推进」：暂停、缓冲、拖进度条都不会虚增，也不会因为播放器回调频率变化而少记
- **计数门槛可自定义**：最少秒数 与「曲目时长 × 百分比」之间取较大 / 较小（默认 30 秒 / 50% / 取较小）
- 未达门槛的一遍记作「跳过」

### 缺失曲目

库里记过的曲目、文件被删除或移走后，宿主音乐库中就没有它了，统计里仍保留记录。这类曲目会在榜单、概览、分组详情里标上「缺失」。

- **不会自动检测**：宿主库可能有上万首，检测只在信息页「数据」组点「检测」时执行
- 检测结果会保存下来（missing.txt），重启后仍然记得
- 「显示缺失曲目」开关（默认开）：关掉后榜单 / 概览 / 详情里不再列出它们，顶部汇总数字仍按原口径统计
- 判定缺失的曲目不再向宿主请求封面，省掉每次 4 秒的超时等待
- 清空统计时缺失记录一起清掉

### 数据存储（三层，体积可控）

| 层 | 位置 | 保留 |
|---|---|---|
| 曲目字典 | `tracks.jsonl` | 永久（每首歌一条元信息） |
| 按月聚合 | `daily/YYYY-MM.jsonl` | 永久（每次播放约 85 字节） |
| 原始明细 | `events/YYYY-MM-DD.jsonl` | 默认 90 天，可自定义；超期移到 `expired/` |

数据目录：`%APPDATA%\Salt Player for Windows\workshop\data\com.spwmods.waerwak.listenstats`

### 其他

- 三个入口：**右下角悬浮圆钮**（可拖动、贴边隐藏）、**标题栏按钮**（Quick 左侧）、**左侧栏「音乐库」下方的「统计」**。三者在配置页用开关控制（保存后立即生效）；侧栏入口与标题栏按钮互斥，面板里可从「提示」直达配置页或键盘快捷键设置
- **字体与宿主同步**：自动使用 SPW 当前字体（内置 MiSans 或你自定义的字体）；字号可在信息页调节
- **背景跟随窗口材质**：隐藏宿主内容区，面板背景直接透出 Windows 亚克力 / 云母材质，无截图残影；经典主题下用纯色
- 点击左侧菜单切页、或点顶部标题栏按钮都不会误关面板；按 `Esc` 逐层退出（先关弹层，再关面板）
- 面板下沿留空，避开迷你播放条
- 跟随宿主深色/浅色主题；宿主开启「跟随系统强调色」时，面板主色与活跃度页热力图色阶也会跟随系统强调色（改色后 10 秒内生效）；支持 SPW 壁纸背景
- 播放中数据自动刷新（活跃度页除外，需手动刷新以省性能）

---

## 安装

**方式一（推荐）**：在 [Steam 创意工坊订阅「听歌统计」](https://steamcommunity.com/sharedfiles/filedetails/?id=3822834646)。

**方式二**：下载 Release 里的 `.spmod`，放入
`%APPDATA%\Salt Player for Windows\workshop\plugins`，并在该目录的 `enabled.txt` 中加入插件 ID：

```
com.spwmods.waerwak.listenstats
```

首次启用需要在 SPW 的插件权限里允许 **读取音乐库 / 快捷键 / 界面注入**。

---

## 使用

1. 启动 SPW 后，右侧边缘会出现圆形浮钮（可拖动）
2. 也可以到 **设置 → 快捷键** 里给「打开听歌统计面板」绑定一个键位
3. 插件配置页（模组管理 → 听歌统计）提供：

| 按钮 | 作用 |
|---|---|
| 打开听歌统计 | 直接打开统计面板（任何入口不可用时都能用） |
| 导出 CSV | 弹出保存对话框，导出曲目汇总表（UTF-8 BOM，Excel 可直接打开） |
| 备份数据 | 打包为 zip（字典 + 聚合 + 明细 + 配置 + 面板状态） |
| 恢复数据-覆盖当前 | 先显示备份摘要，确认后用备份替换（现有数据改名 `.bak` 保留；备份带校验和，损坏会被拒绝） |
| 恢复数据-合并当前 | 保留现有统计，把备份里的播放明细并进来（按会话去重，可重复导入） |
| 清空统计 | 内存清零，数据文件改名 `.bak`（可恢复） |
| 写入诊断报告 | 把版本、权限、界面接入状态与最近日志写到数据目录（不含歌名与音频路径） |

配置页还有三个开关：**显示悬浮圆钮**、**显示标题栏按钮**、**在左侧栏显示统计入口**（默认关；开启时标题栏按钮自动让位）。

计数门槛、明细保留天数、字体大小、内容宽度上限在面板的「信息」页调整。

---

## 权限说明

| 权限 | 用途 |
|---|---|
| `library-read` | 读取曲目信息与封面图 |
| `class-transform` | 注入全屏统计面板 |
| `key-bindings` | 注册「打开面板」的全局快捷键（默认不绑定） |

**隐私**：所有统计与配置只写入上述本地目录，插件不发起任何网络请求。

---

## 已知限制

- 无云端同步，跨设备请用「备份数据 / 恢复数据-合并当前」
- 时长口径：暂停与缓冲不计入、倍速按实际经过的时间记录（与宿主自带统计一致）；播放中途才启用插件也不会漏记（1.5.0 起）

---

## 构建

需要 JDK 21+ 与 Gradle 8.x。

1. 复制配置模板并按本机环境填写：
   ```bash
   cp gradle.properties.example gradle.properties
   ```
   把 `spwHostJar` 指向本机 SPW 安装目录下的 fat jar（Steam 版是 `app/ffmpeg-x64.dll`）。
2. 部署前可先跑 `gradle probeHookTargets` 离线校验界面注入点（不启动 SPW）
3. 生成编译桩（SPW 1.19.1 起宿主把 `META-INF/runtime.kotlin_module` 清成空壳，缺少它源码无法编译）：
   ```bash
   python tools/gen-runtime-module-patch.py
   ```
   产出 `libs/runtime-module-patch.jar`，只参与编译（`compileOnly`），不打包进插件。宿主以后修好该文件即可删掉此步。
4. 构建：
   ```bash
   gradle build
   ```
5. 产物：`build/libs/plugin-com.spwmods.waerwak.listenstats-<version>.spmod`

一键部署（开发用，会重启 SPW）：

```powershell
pwsh -File tools/deploy.ps1 -SpmodPath build/libs/plugin-com.spwmods.waerwak.listenstats-1.5.0.spmod
```

---

## 目录结构

```
src/main/kotlin/com/spwmods/waerwak/listenstats/
├── ListenStatsPlugin.kt        插件入口（启动/停止、快捷键、注入装配）
├── ListenStatsExtension.kt     播放扩展点（转发信号给采集层）
├── HostProbe.kt                宿主环境探测、数据目录定位、启动日志
├── OverlayInjection.kt         Hook 注入、安装/卸载入口、配置页动作
├── DiagReport.kt               一键诊断报告（脱敏）
├── OverlayShell.kt             面板外壳（顶栏 / Tab 栏 / 浮钮 / 弹层栈 / Esc 层级）
├── Common.kt                   通用组件（分组卡片 / 列表行 / 分页 / 滚轮区 / 格式化）
├── Dialogs.kt                  弹窗（门槛 / 保留天数 / 字体 / 曲目·分组·单日详情）
├── OverviewTab.kt              概览页（KPI / 最近播放 / Top 10 / 听歌小结）
├── RankingTab.kt               排行页（搜索 / 排序 / 范围）
├── CalendarTab.kt              活跃度页（年份选择 / 热力图 / 时长分布）
├── Heatmap.kt                  热力图渲染与色阶
├── DurationChart.kt            时长分布图（柱 / 折线 / 曲线，单 Canvas 绘制）
├── RangeDetailPanel.kt         图表时段明细弹窗
├── ui/BackgroundDialogs.kt     文件对话框 + 后台磁盘 I/O
├── ui/discovery/               宿主界面注入点的结构化发现（ASM）
├── InfoTab.kt                  信息页（环境 / 权限 / 诊断 / 门槛设置）
├── stats/
│   ├── SessionTracker.kt       一遍播放状态机（次数/时长/跳过）
│   ├── StatsStore.kt           存储（按月聚合 + 明细 + 字典）与查询
│   ├── StatsModels.kt          数据模型
│   ├── CountRule.kt            计数门槛配置
│   ├── StorageRule.kt          明细保留天数配置
│   ├── LiveSessionStore.kt     崩溃恢复（10 秒落盘 + 幂等空标记）
│   ├── TrackDict.kt            曲目字典（hex key → 元信息）
│   ├── HeatmapScale.kt         热力图色阶
│   ├── RangeBuckets.kt         时长分布的时间范围与分桶
│   ├── GroupKeys.kt            艺术家拆分 / 专辑双键
│   └── JsonLite.kt             极简 JSON 读写
└── ui/
    ├── SaltDesign.kt           SaltUI 风格设计 token 与调色板
    ├── HostAppearance.kt       宿主深浅色同步、窗口材质判定
    ├── HostAccent.kt           系统强调色（跟随系统设置时替换面板主色）
    ├── HostMaterialLayer.kt    材质桥接层（隐藏宿主内容）
    ├── HostFont.kt             宿主字体同步
    ├── HostWindow.kt           宿主主窗口定位
    ├── NavigationHook.kt       导航 / 返回键 hook
    ├── HostUiTargets.kt        宿主混淆类名映射（按 SPW 版本）
    ├── TitlebarButton.kt       标题栏入口按钮
    ├── HostSidebar.kt          左侧栏结构发现（入口行 / 样式 Provider）
    ├── SidebarEntry.kt         左侧栏入口渲染与选中态抑制
    ├── CoverCache.kt           封面缩略图缓存（LRU + 128px 降采样）
    └── UiStateStore.kt         面板 UI 状态持久化
```

## 致谢

本项目的部分实现思路来自同类插件 [Jethuit/SPW-Listen-Stats](https://github.com/Jethuit/SPW-Listen-Stats)。

---

## License

Apache License 2.0 — see [LICENSE](LICENSE).
