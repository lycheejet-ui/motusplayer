# Motus Player 架构说明

对应版本 3.2.0（versionCode 320）。本文描述模块边界、依赖方向、内核契约与几个关键实现的取舍。

---

## 1. 模块划分与依赖方向

### 1.1 分层

```
┌──────────────────────────────────────────────────────────────┐
│  app                  Application / Koin 装配 / Manifest      │
├──────────────────────────────────────────────────────────────┤
│  feature-ui           Compose 界面、手势层、播放页、设置页      │
├──────────────────────────────────────────────────────────────┤
│  core-player          内核工厂 / 会话编排 / MediaSessionService │
│  library              媒体库扫描 / Room / 字幕门面              │
│  settings             DataStore 偏好                          │
├──────────────────────────────────────────────────────────────┤
│  engine-media3        ExoPlayer 内核                          │
│  engine-mpv           libmpv 内核                             │
│  source               VFS / SAF / 字幕加载                     │
├──────────────────────────────────────────────────────────────┤
│  core-model           契约 / 值对象 / 纯函数规则（纯 Kotlin）    │
└──────────────────────────────────────────────────────────────┘
```

### 1.2 实际依赖矩阵

从各模块 `build.gradle.kts` 提取（`api` 与 `implementation` 合并）：

| 模块 | 依赖的工程模块 | 主要外部依赖 |
|---|---|---|
| `core-model` | — | coroutines（仅 core） |
| `engine-media3` | core-model | Media3 1.6.1 |
| `engine-mpv` | core-model | mpv-android-lib 0.1.12 |
| `source` | core-model | documentfile |
| `library` | core-model, source | Room 2.7.1、WorkManager、documentfile |
| `settings` | core-model | DataStore Preferences 1.1.4 |
| `core-player` | core-model, **engine-media3, engine-mpv**, source | Media3 session/exoplayer/common、lifecycle-service |
| `feature-ui` | core-model, core-player, library, settings | Compose BOM 2024.12.01、Koin |
| `app` | 全部 | navigation-compose、coil、koin-android |

**无环**。`core-model` 处于依赖图最底层，不依赖任何其他工程模块。

### 1.3 硬约束：UI 不得感知内核

`feature-ui` **禁止** import 任何 `engine-*` 包。`EngineManager`（位于 `core-player`）是全工程唯一允许 import `engine-media3` / `engine-mpv` 的位置。

UI 想操作渲染目标时，通过 `core-player` 的 `SurfaceViewHandle` 把 Compose 里的 `SurfaceView` 包装成 `VideoSurface`：

```kotlin
class SurfaceViewHandle(private val view: SurfaceView) : VideoSurface {
    override val nativeSurfaceView: Any get() = view
}
```

这个类放在 `core-player` 而非 `engine-*`，正是为了让 UI 不必引用具体内核。

**验证方式**：`grep -rn "engine\.media3\|engine\.mpv" feature-ui/src/` 返回空。

---

## 2. 内核契约

### 2.1 平台无关抽象

`core-model` 是纯 Kotlin 模块（不依赖 Android SDK），但规格要求的内核接口签名直接使用了 `android.view.Surface` 与 `android.graphics.Bitmap`。为此做了两处替换：

| 规格签名 | 实际实现 | 理由 |
|---|---|---|
| `Surface` | `VideoSurface { val nativeSurfaceView: Any? }` | 保持 core-model 纯净；内核实现自行向下转型为 `SurfaceView` |
| `Bitmap` | `ImageData(bytes, width, height, mime)` | 截图像素数据，避免 UI 依赖 Android 图形类 |

`PlayerEngine` 还额外暴露了 `subtitleText: StateFlow<String?>`——规格的 `PlaybackState` 未包含字幕文本，但 UI 需要在不引用内核的前提下渲染字幕。

### 2.2 契约约束

`PlayerEngine` 的实现必须满足：

- 所有回调切回主线程后再更新 `state` / `tracks`；
- `release()` 之后不得再发出任何事件；
- `attachSurface()` 与 detach（传 `null`）必须成对，切换内核时复用同一个 `VideoSurface`。

### 2.3 轨道标识跨内核稳定

`TrackKey` 禁止使用内核私有 ID 做持久化或跨内核恢复。字段为 `(type, language, label, codec, indexInType, isExternal)`，其中 `indexInType` 是同类型内的序号，作为兜底匹配。这样 MPV 的 track id 与 Media3 的 `TrackGroup` 索引不会互相污染偏好存储。

---

## 3. 三内核回退链

### 3.1 内核工厂

`EngineManager.create(kind, decoder, mpvGpuNext, mpvDeband, mpvInterpolation)` 是唯一创建内核的入口：

- `MEDIA3` → `Media3Engine`
- `SYSTEM` → `SystemMediaPlayerEngine`
- `MPV` → `MpvEngine`，但 `MpvAvailability.isAvailable == false` 时抛 `IllegalStateException`

MPV 可用性通过 `Class.forName("is.xyz.mpv.MPV")` 探测并 `lazy` 缓存。native 库缺失时不会崩溃，而是走回退。

### 3.2 回退决策

`FallbackPolicy.decide()` 是纯函数，便于单测：

```
decide(current, error, alreadyTriedOther, otherEngineAvailable)
    │
    ├─ error 非引擎级致命（如 SOURCE_IO） → SHOW_ERROR
    ├─ 已试过另一个内核 或 另一个不可用
    │     ├─ current == MEDIA3 → RETRY_SOFTWARE（同内核软解）
    │     └─ 其他             → SHOW_ERROR
    └─ 其他情况               → SWITCH_ENGINE
```

`EngineErrorKind.isEngineFatal` 判定哪些错误值得换内核：`DECODER_INIT_FAILED`、`UNSUPPORTED_FORMAT`、`RENDERER_ERROR` 为真；`SOURCE_IO`、`UNKNOWN` 为假——源读取失败换内核没有意义。

真正的「记录位置 → release → 重建 → 恢复轨道」由 `PlaybackSession` 执行，`FallbackPolicy` 只做决策。

### 3.3 任何内核都能挂 MediaSession

`EngineSessionPlayer` 把平台无关的 `PlayerEngine` 适配成 Media3 的 `Player`（基于 `SimpleBasePlayer`）。

**存在意义**：`MediaSession` 只认识 Media3 的 `Player`。若直接把 `ExoPlayer` 塞给 MediaSession，使用 MPV 内核时后台播放（通知栏、锁屏、蓝牙耳机、线控）会整体失效。该适配器让三个内核共用同一套系统媒体控制。

---

## 4. 状态分流

`PlaybackState` 里 `positionMs` / `bufferedMs` 每个 tick 都在变（MPV 约 1 Hz、Media3 约 4 Hz）。若把它直接放进 UI 的聚合状态，`data class` 的相等性判断永远为假，整页会被每秒数次重组。

`PlaybackState.withoutProgress()` 把这两个字段归零：

```kotlin
fun PlaybackState.withoutProgress(): PlaybackState =
    if (positionMs == 0L && bufferedMs == 0L) this
    else copy(positionMs = 0L, bufferedMs = 0L)
```

设计为幂等（`f(f(x)) == f(x)`），且入参本就无进度时原样返回，避免无意义的新对象。

**约定**：UI 聚合状态只吃 `withoutProgress()` 的结果；需要真实进度时读 `PlaybackSession.position` 这条独立的高频 Flow。

---

## 5. 车机模式

### 5.1 状态变更用纯函数

`CarModeRules.toggle(settings, enabled)` 处理缩放与手势的备份/恢复：

**开启**时：
- `previousScaleFactor = clampUiScale(uiScaleFactor)`（备份当前值）
- `uiScaleFactor = CAR_MODE_SCALE`（1.6f）
- 备份三个手势开关，然后全部置 `false`

**关闭**时：
- `uiScaleFactor = clampUiScale(previousScaleFactor)`
- 从备份恢复三个手势开关

关键点：关闭时恢复的是**用户此前设置的值**，不是硬编码的 `1.0f`。早期 v1 实现直接设 `true` 与 `1.0f`，会覆盖用户偏好。

常量：`MIN_UI_SCALE = 0.8f`、`MAX_UI_SCALE = 2.0f`、`CAR_MODE_SCALE = 1.6f`。

### 5.2 缩放通过覆写 LocalDensity

不是逐个控件乘系数，而是把整个控制层包进 `ScaledControlLayer`：

```kotlin
@Composable
private fun ScaledControlLayer(scale: Float, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(base.density * scale, base.fontScale),
        content = content
    )
}
```

子树内所有 dp / sp 自动等比放大。视频画面不在这一层内，因此不受影响。

### 5.3 两个必须同时满足的约束

```kotlin
val requestedScale = if (carMode) CAR_MODE_SCALE else settings.uiScaleFactor
val fitScale = (maxWidth.value / MIN_CONTROL_WIDTH_DP).coerceAtLeast(1f)
val overlayScale = requestedScale.coerceAtMost(fitScale)
val compact = (maxWidth / overlayScale) < 600.dp
```

- **缩放上限受可用宽度约束**：`MIN_CONTROL_WIDTH_DP = 360`。屏幕太窄时缩放被压低，避免控件被裁切。
- **`compact` 判定必须按缩放后的等效宽度算**（`maxWidth / overlayScale`）。若用原始宽度判定，1.6× 下车机横屏会误判为「不紧凑」而溢出——这是实测踩过的坑。

---

## 6. 手势层

`GestureLayer.kt` 把指针事件翻译成 `GestureEvent`，与内核完全无关，便于不启动播放器就复用逻辑。

**单指手势**（`playerGestures`）：
- 三区划分：左 `< 0.4`、中 `0.4–0.6`、右 `> 0.6`
- 方向锁：首次位移超过阈值后锁定为水平或垂直，避免斜滑误触发
- 拖动一旦发生就置位 `dragged`，单击回调据此忽略

**双指缩放**（`pinchZoom`）与单指共存的难点：

`Modifier.transformable` 会把单指拖动也当作 pan 消费，导致同一节点上的 `playerGestures` 收不到拖动事件（横滑 seek 失效）。Compose 1.7 的 `transformable` 没有「仅双指」门控参数，因此自行实现：

- 只在触点 ≥ 2 时于 `PointerEventPass.Initial` 阶段消费事件；
- 该 Modifier 位于手势层之前（父级），Initial 阶段先于子级执行，消费后子级拖动检测即被取消；
- 单指时完全不消费，单击/双击/长按/拖动全部照常。

---

## 7. 依赖注入与生命周期

`MotusApplication` 用 Koin 装配 `appModule`：

- 单例：`SettingsRepository`、`MediaRepository`、`PrefsRepository`、`SubtitleFacade`、`PlaybackCoordinator`、`PlaybackServiceController`、`AppIoScope`
- ViewModel：`HomeViewModel`、`PlayerViewModel`、`SettingsViewModel`

同时在 `ImageLoaderFactory` 中注册 `VideoFrameDecoder.Factory()`，否则 Coil 无法为视频文件生成缩略图。

`AppIoScope` 统一承载 IO 协程，避免在 ViewModel 里散落 `CoroutineScope(Dispatchers.IO)`。

---

## 8. 信息架构：一级入口 / 二级详情

3.2.0 起，设置页与播放器快捷设置都改为两级结构。这不是视觉偏好，而是**固定高度容器下的可用性硬约束**：设置页原先是单列 `LazyColumn` 顺序堆叠 7 张分组卡片（「播放」一张就有 13 个条目），用户必须长距离滚动才能找到目标项；快捷设置抽屉的可视高度只有约 344dp，把全部开关平铺后第三个二级入口会被挤出首屏。

### 8.1 层级不引入导航路由

两处的层级状态都由 Compose 本地状态承载，`AppNavHost.kt` 零改动（导航仍只负责 Home ↔ Player 两个目的地）：

| 层级 | 状态载体 | 返回处理 |
|---|---|---|
| 设置页 | `SettingsScreen` 内 `rememberSaveable { mutableStateOf<String?>(null) }`，存 `SettingsCategory` 的**枚举名**而非枚举本身 | `BackHandler`：有选中分类则回一级页，否则退出设置 |
| 快捷设置 | `PlayerPanels` 内 `quickGroupName: String?`，存 `QuickGroup` 枚举名 | `BackHandler(enabled = visible && quickGroup != null)`：二级页→根层，根层再返回→关闭面板 |

存枚举名而非枚举的原因是 `rememberSaveable` 只能持久化 `Bundle` 可承载的类型，枚举需自带 `Saver`。用 `String?` 可省掉自定义 Saver，且未知名可安全降级为 `null`（回一级页）而非崩溃。

**不引入 Navigation 组件的理由**：设置页与快捷设置都不是独立目的地——前者是 Home 的子页面，后者是播放页上的一个浮层。接入 NavHost 会让「面板打开时切标签」「面板关闭时保留位置」这类局部状态变成全局回退栈问题，收益不足以抵消复杂度。

### 8.2 新增设置项的分流规则

这是改动设置相关代码时必须遵守的约束：

- **新增播放器设置项 → 必须归入 `SettingsCategory` 的既有 7 个分类之一**，不得直接追加到一级页列表。一级页只显示分类名与实时摘要，条目数恒定。
- **新增快捷设置项 → 必须归入 `QuickGroup` 的既有 3 个分组之一**，不得追加到根层。根层只允许保留高频直控项（当前为播放倍速与画面比例两项 chips）。
- 一级页每个分类的摘要由 `SettingsCategory.summary(settings)` 与 `quickSummary(...)` 从同一份 `GlobalSettings` 派生。**新增分类必须同时提供摘要实现**，否则用户需先进入二级页才知道当前值，两级结构反而增加一次点击。

### 8.3 状态清理时机

快捷设置抽屉与「字幕」「音轨」等标签共用同一个 `visible` 状态。用户从设置根层切到其他标签再切回，若不清空分组状态，会直接落在上一次的二级页，与「点击设置标签」的预期不符：

```kotlin
LaunchedEffect(activeTab) {
    if (activeTab != PlayerPanelTab.SETTINGS) quickGroupName = null
}
```

设置页无此问题——离开设置页即整个 Composable 出栈，`rememberSaveable` 随之丢弃。

### 8.4 不可用入口隐藏而非置灰

`QuickGroup.PICTURE`（去色带、流畅补帧）只有 MPV 内核支持。根层对该分组的处理是**整项不渲染**，而不是渲染成灰色不可点：

```kotlin
QuickGroup.entries
    .filter { it != QuickGroup.PICTURE || engineKind == EngineKind.MPV }
    .forEach { g -> item(key = "grp-${g.name}") { PanelNavRow(...) } }
```

一级页是索引，不是能力清单。列出永远点不进去的入口只会让用户反复尝试。二级页内部则相反——保留置灰与说明文案（如 “Picture enhancement is available with the MPV engine only.”），因为用户是从这里进来的，需要知道为什么空。

### 8.5 固定高度容器里的空间优化顺序

这是本轮两次尝试得出的结论，**顺序不可颠倒**：

1. **先减「行数」**——把「标题行 + 内容行」合并为「左侧固定标签 + 右侧单行横滑内容」（`ChipStripWithLabel`），把「标题 + 摘要」双行入口改为单行右对齐摘要（`PanelNavRow`）。本轮共释放约 300px。
2. **再考虑减「间距」**——删除分隔线、内边距 12dp→9dp 之类的微调，本轮实测仅省 33px。

原因很直接：间距调整的收益是「行数 × 每行省下的 dp」，量级在 10 数量级；行数调整一次就消掉一整行（约 56–80dp）。在 344dp 的可视高度里，前者不可能补上 300px 的缺口。

配套手段：chips 行改为 `horizontalScroll(rememberScrollState())` 单行横滑，而不是 `FlowRow` 折行——折行会让行数随选项数量增长，破坏「行数固定」这个前提。

---

## 9. 关键实现陷阱

这些是实际踩过的问题，改动相关代码时需注意：

| 问题 | 说明 |
|---|---|
| Media3 PlayerView 无 `setVideoTextureView()` | 只能通过 XML 属性 `app:surface_type="texture_view"` 指定渲染目标 |
| `PictureInPictureParams.Builder(params)` | API 33 引入；本项目 minSdk 26，不可直接使用 |
| 外挂字幕入队时机 | 必须在 `prepare()` **之前**入队，否则被丢弃 |
| 字幕回调 | 走 `Player.Listener.onCues` |
| `VideoSize` 无 `frameRate` / `colorInfo` | 帧率与 HDR 信息须从 `Format` 读取 |
| Kotlin 嵌套块注释 | 文档注释里写 `video/*` 会导致 "Unclosed comment" |
| 文件访问 | 一律用 ContentUri（`content://`），禁止 File 路径 |
| 字幕文件夹 | 必须通过 SAF + DocumentFile 访问 |

---

## 10. 构建配置要点

- **版本单一来源**：所有依赖版本只在 `gradle/libs.versions.toml` 出现一次。
- **签名强制**：`app/build.gradle.kts` 在 release 打包前检查 `keystore.properties` 是否存在，缺失则直接 `error(...)`，**不会**回退到 debug 签名。
- **Lint 阻断**：`abortOnError = true` + `checkReleaseBuilds = true`，Lint 报错中断构建。
- **ABI 限制**：`ndk { abiFilters += "arm64-v8a" }`，仅打包 arm64。
- **Release 优化**：`isMinifyEnabled = true` + `isShrinkResources = true`，proguard 规则保留 `is.xyz.mpv.**` 的 JNI 回调。

---

## 11. 已知技术债

| 项 | 状态 |
|---|---|
| `app/src/main/res/xml/network_security_config.xml` | 回环 HTTP 服务在 3.0.1 移除后遗留，Manifest 无任何引用，当前为孤立文件 |
| Release 包设备安装验证 | 未做。此前模拟器装的是 debug 包，签名不同无法覆盖安装 |
| `core-model` 之外的模块测试覆盖 | `feature-ui` 无单元测试（Compose UI 需仪器测试） |
| 仅 `arm64-v8a` | x86 模拟器无法运行 release 包 |

---

## 12. 相关文档

- [README.md](../README.md) — 项目介绍、构建说明
- [V2_NOTES.md](../V2_NOTES.md) — 规格冲突裁决、FR 实现状态、踩坑记录
- [docs/release-3.1.1/](release-3.1.1/) — 3.1.1 构建与验证记录
- [docs/engineering-20261214/](engineering-20261214/) — 工程审查与微基准
