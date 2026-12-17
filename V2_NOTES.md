# Motus Player — 工程说明与决策记录

> 依据：`PLAYER_SPEC.md`（2026-10-30 v1）
> 工程：`MotusPlayerV2/`（多模块）；v1 工程保留在 `../MotusPlayer/` 以便对照
> 版本：`versionCode=320` / `versionName=3.2.0` / `applicationId=com.motusplayer`
> 工具链：JDK 17 · Gradle 8.13 · AGP 8.9.2 · Kotlin 2.0.21 · compileSdk 36 · minSdk 26

本文件记录**为什么这样实现**：规格冲突如何裁决、走过的弯路、哪些结论已被推翻。
面向贡献者的上手与架构说明见 [`README.md`](README.md) 与 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)；
本文件不重复这两者已覆盖的内容。

> **版本提示**：本文件最初写于 v2.0（`versionCode=200`）。v3 系列（libmpv 接入、
> 网络能力移除、后台播放、车机模式）的变更已并入正文；标注"已推翻"的小节保留原始
> 结论与推翻原因，避免后人重走同样的判断路径。

---

## 一、模块结构（§5.1 / §5.2）

```
MotusPlayerV2/
├── core-model/      纯 Kotlin：契约 + 全部可测纯函数（无 Android 依赖）
├── engine-media3/   PlayerEngine 的 Media3/ExoPlayer 实现
├── engine-mpv/      PlayerEngine 的 libmpv 实现（经 mpv-android-lib 引入预编译 .so）
├── source/          VFS 抽象、本地 SAF、字幕装载
├── library/         Room（源/媒体/文件偏好/文件夹偏好）、扫描、续播、字幕门面
├── settings/        DataStore 全局设置 + 配置导入导出
├── core-player/     引擎工厂、回退状态机、播放会话、MediaSession 服务
├── feature-ui/      Compose：首页、文件夹、播放页、手势、底部面板、设置
└── app/             Application、Koin 装配、MainActivity、Manifest
```

依赖方向已按 §5.2 落地：`app → feature-ui → {core-player, library, settings} → core-model`，
`core-player → {engine-media3, engine-mpv, source} → core-model`，`library → source`。
**`feature-ui` 未依赖任何 `engine-*`**：UI 通过 `core-player` 的 `SurfaceViewHandle`
与 `PlaybackSession` 使用内核，不 import 具体实现。

> v3.0.1 移除了 `source` 中的 WebDAV / 回环 HTTP / 凭据加密三块代码（见 §五），
> 原始代码归档在 `../_archive/removed-network-20261206-2142.zip`。

---

## 二、规格内部冲突与处理决策

规格要求"有歧义先列出问题、不要自行扩大范围"（§0.2）。以下为落地时必须裁决的冲突，
均按"硬约束优先 + 可验证性优先"处理，请复核：

| # | 冲突 | 处理 | 理由 |
|---|------|------|------|
| 1 | §6.1 `PlayerEngine` 使用 `android.view.Surface` / `android.graphics.Bitmap`，但 §5.2 规定 `core-model` 不依赖 Android SDK | `core-model` 保持纯 Kotlin：`attachSurface(VideoSurface?)`、`screenshot(): ImageData?`；`VideoSurface` 暴露 `nativeSurfaceView: Any?` 供内核向下转型 | §5.2 标注为"硬约束"，且 JVM 单测必须能在无 Android 环境运行 |
| 2 | §6.1 的 `PlaybackState` 不含字幕文本，但 UI 需要与内核无关地渲染字幕 | `PlayerEngine` 增加 `subtitleText: StateFlow<String?>` | 若走 `SubtitleView`，UI 就必须依赖 media3 类型，违反 §5.2 |
| 3 | D-09 "Hilt（或 Koin，二选一并全项目统一）" | 选 **Koin 4.0** | 无注解处理器、多模块装配成本低、构建确定性更好；语义等价 |
| 4 | §4 回环服务"Ktor(CIO) 或 NanoHTTPD，二选一，选体积小且支持 Range 的" | 手写最小 HTTP 服务（~200 行） | 两者都不保证单区间 Range 语义正确；手写可完全控制并用 JUnit 覆盖边界（见 `HttpRangeTest`），且零依赖。**v3.0.1 起该实现随网络能力一并移除** |
| 5 | D-10 "如 Tink AEAD" | 直接用 Android Keystore AES-256-GCM | 同等安全语义（密钥不可导出 + AEAD），少一个依赖与 ABI 风险。**v3.0.1 起随网络能力移除** |
| 6 | §8.4 建议 juniversalchardet / ICU 做编码检测 | 纯 Kotlin 结构化检测（BOM → 严格 UTF-8 → GBK/Big5 打分 + 首字节结构判别） | 单测可稳定复现；ICU 在 JVM 单测环境不可用。**极短文本置信度低，可手动覆盖（SUB-02）** |
| 7 | §7.3 SUB-04 要求字幕延迟，但 Media3 无该能力 | 统一在装载期改写时间轴（`SubtitleTimeline`），两个内核行为一致 | 避免为单一内核引入不可移植的旁路 |
| 8 | §4 "版本以开工时最新稳定版为准" | 锁定一组**相互兼容且本机验证通过**的稳定版（非绝对最新） | 绝对最新组合需整体迁移，风险与"可运行"目标不匹配；升级路径见 §七 |

---

## 三、需求实现状态

### 已实现并验证（编译 + 单测；标注 ✅ 的已模拟器实测）

| FR | 说明 | 证据 |
|----|------|------|
| PLY-01 | 硬解播放本地视频 | ✅ 模拟器播放 H.264 样片（`c2.goldfish.h264.decoder`） |
| PLY-02 | 倍速 0.25–4x | ✅ 面板切换，`clampSpeed` 收敛 |
| PLY-03 | 续播 | `ResumeRules` 9 项单测 + 落库链路 |
| PLY-04 | 多内核（MPV / Media3 / SYSTEM） | `EngineManager` 单点装配；三个 `PlayerEngine` 实现 |
| PLY-05 | 自动回退 | `FallbackPolicy` 6 项单测；`EngineErrorKind.isEngineFatal` 过滤源错误 |
| PLY-06 | HW/SW/AUTO 解码模式 | `MediaCodecSelector` 过滤软件解码器 + 重建恢复（`CodecSelectionTest`） |
| PLY-07 | 拖动 KEYFRAME / 松手 EXACT | 手势层拖动仅预览，抬手才 `seekTo(EXACT)` |
| PLY-08 | 结束行为：停止/下一集/循环 | 设置项 + `onEnded()` |
| GES-01 | 左 40% 亮度 / 右 40% 音量（中间 20% 不响应） | ✅ 手势实测 |
| GES-02 | 水平滑动 seek，显示目标时间，取消不 seek | 手势层 + 1s 阈值取消 |
| GES-03 | 双击左/中/右 | ✅ |
| GES-04 | 单击显隐控制条 + 3 秒自动隐藏 | ✅ |
| GES-05 | 长按临时 2x | 长按开始/结束事件 |
| GES-06 | 双指缩放 1–5x + 平移 | `pinchZoom`（Initial pass，仅 ≥2 触点消费） |
| GES-07 | 六种画面比例 | `AspectMode` + `videoScalingMode` |
| GES-08 | 触摸锁（长按锁图标 1s 解锁） | ✅ |
| GES-10 | 底部抽屉（倍速/音轨/字幕/比例/解码/延迟） | ✅ |
| SUB-01 | 同目录同名/语言后缀字幕发现 | `SubtitleDiscovery` 10 项单测 |
| SUB-02 | 编码自动检测 + 手动覆盖 | `SubtitleEncoding` 10 项单测（GBK/Big5/UTF-8/BOM） |
| SUB-03 | 内嵌轨道选择 + 语言偏好 | `TrackMatching` 10 项单测 |
| SUB-04 | 延迟/字号/位置/描边 | `SubtitleTimeline` 13 项单测 + 设置项 |
| SUB-07 | ASS 特效字幕 | MPV 内核经 libass 渲染；Media3 内核降级为纯文本 |
| VID-01 | HDR 直通（SurfaceView） | D-07 已按 SurfaceView 实现；**HDR 样片需真机验证** |
| VID-02 | 自动帧率匹配开关 | 设置项已落地；策略应用待真机确认 |
| VID-05 | 截图保存相册 | `PixelCopy` + MediaStore 原子写入 |
| AUD-01 | 音轨选择 | ✅ 面板列出并切换 |
| AUD-03 | 音量增益 >100% | `LoudnessEnhancer` + 手势到顶续滑 |
| AUD-05 | 后台音频播放 | MediaSessionService + `EngineSessionPlayer` 适配器 |
| SRC-01 | MediaStore 快速索引 | ✅ 扫描并列出（`MediaStoreScannerTest` 5 项） |
| LIB-01 | 继续观看 | ✅ 首页横向卡片 + 进度条 |
| LIB-02 | 文件夹视图 / 缩略图 | ✅ 文件夹列表 + Coil 视频帧 |
| LIB-03 | 剧集识别 + 连播 | `EpisodeResolver` 15 项单测 |
| LIB-04 | 单文件/文件夹偏好覆盖 | `PreferenceResolver` 6 项单测 + Room 持久化 |
| SYS-01 | 作为"打开方式"接收 video/audio | Manifest intent-filter |
| SYS-02 | 画中画（按视频比例） | `PictureInPictureParams` + 控制条按钮 |
| SYS-03 | 媒体通知 / 锁屏 / 蓝牙线控 | 同 AUD-05，`MotusPlaybackService` |
| CFG-01 | 全局设置页 | ✅ 全部设置项（含 Car Mode 分区） |
| CFG-02 | 配置导入/导出 JSON | 剪贴板导出 + 粘贴导入（缺字段保留原值） |

### 已明确移除（非技术债，是产品决策）

| FR | 移除原因 |
|----|----------|
| SRC-02 | HTTP(S) 直链。零网络权限是硬约束，v3.0.1 移除 |
| SRC-03 / SRC-05 | SMB / SFTP，从未实现，随之取消 |
| SRC-04 | WebDAV。同上，代码归档 |
| SRC-06 | 回环 HTTP 喂内核。同上，代码归档 |

> 决策依据：产品定位为**纯本地播放器**，零网络权限对隐私与合规更有利。
> Manifest 中用 `tools:node="remove"` 显式移除 `INTERNET` 与 `ACCESS_NETWORK_STATE`，
> 防止依赖库合并进来。

### 未交付（明确列为技术债，见 §六）

| FR | 原因 |
|----|------|
| SUB-05 / SUB-06 | 字幕手势（跳句/位置/字号）依赖 mpv 的 `sub-seek` 或自建时间轴索引，未做 |
| SUB-08 | PGS/VobSub 图形字幕需额外解码路径，未做 |
| AUD-02 | 音频延迟需自建 `AudioProcessor`，Media3 无原生支持 |
| AUD-04 | AC3/DTS 强制软解策略未实现（设置项已预留） |
| VID-03 / VID-04 | 色调映射与着色器依赖 mpv 特定参数，未接 |
| SYS-04 / SYS-05 / AUD-06 / AUD-07 | 睡眠定时、投屏、均衡器、夜间模式（P2） |
| CFG-03 | mpv.conf 高级模式未做 |

---

## 四、测试

```
18 个测试类 / 133 个唯一用例 / 0 失败
```

| 模块 | 测试类 | 用例 |
|------|--------|------|
| `core-model` | 11 | 104 |
| `engine-media3` | 1 | 2 |
| `engine-mpv` | 1 | 5 |
| `library` | 2 | 7 |
| `settings` | 1 | 2 |
| `source` | 2 | 13 |
| **合计** | **18** | **133** |

覆盖重点：三层偏好解析（6）、引擎选择与 ASS 特效判定（11）、回退状态机（6）、
剧集识别与连播（15）、续播规则（9）、TrackKey 匹配（10）、字幕编码（10）、
字幕发现（10）、字幕时间轴（13）、状态分流幂等（7）、车机模式规则（7）、
mpv 参数构造（5）、MediaStore 扫描与清理（7）、字幕装载（11）、SAF（2）。

运行（JVM 单测，无需模拟器）：

```bash
export JAVA_HOME=<JDK17>
export ANDROID_HOME=$HOME/Library/Android/sdk
cd MotusPlayerV2
./gradlew :core-model:test :source:testDebugUnitTest
```

> 加 `--rerun-tasks` 可绕过 Gradle up-to-date 缓存取得真实执行结果。

### 单测覆盖不到的契约（靠实测暴露）

外挂字幕必须在 `prepare` **之前**入队。`addExternalSubtitle` 在 `currentSpec`
为空时静默丢弃，属调用顺序契约，单测无法覆盖——见 §九缺陷 #4。

---

## 五、构建与安装

```bash
cd MotusPlayerV2

./gradlew :app:assembleDebug      # → app/build/outputs/apk/debug/app-debug.apk   (63.4 MiB)
./gradlew :app:assembleRelease    # → app/build/outputs/apk/release/app-release.apk (44.0 MiB)
./gradlew :core-model:test :source:testDebugUnitTest
./gradlew :app:lintDebug

adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -n com.motusplayer/com.motusplayer.v2.MainActivity
```

APK 体积从 v2 的 2.90 MiB（3.04 MB / 3,039,458 B）增至 43.96 MiB（46.09 MB / 46,091,806 B），
增量全部来自 libmpv 预编译原生库
（libmpv + FFmpeg 各组件，仅 `arm64-v8a`；libass 与 freetype/harfbuzz/fribidi
以**静态链接**方式并入 `libmpv.so`，APK 内无独立 `libass.so`）。

签名沿用 v1 的 `keystore/motus-release.jks`（`keystore.properties` 注入）。

> **v3 起不再回退 debug 签名**：缺失 `keystore.properties` 时 release 构建在
> `doFirst` 直接 `error("keystore.properties missing — refusing to sign release with debug key")`。
> v2 的"缺失时自动回退 debug 签名"已推翻——那会让发布包悄悄带上调试密钥。

Release APK 权限（实测，`aapt2 dump permissions`）：

```
READ_MEDIA_VIDEO, READ_MEDIA_AUDIO                 ← API 33+
READ_MEDIA_VISUAL_USER_SELECTED                    ← API 34+ 部分授权
READ_EXTERNAL_STORAGE (maxSdk=32)                  ← API ≤32
WRITE_EXTERNAL_STORAGE (maxSdk=28)                 ← 截图写入相册（旧系统）
WAKE_LOCK, RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE,
FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS ← 后台播放与媒体通知
```

**无 `INTERNET` / `ACCESS_NETWORK_STATE`**：Manifest 用 `tools:node="remove"` 显式移除。

> **已推翻**：v2 时期曾写"v1 的零网络权限约束在 v2 被规格主动取消，因此 v2 不再是
> 纯离线应用"。v3.0.1 起恢复零网络，网络源相关实现已归档移除。
> `app/src/main/res/xml/network_security_config.xml` 仍是遗留文件，当前**无任何引用**，
> 属技术债（§六）。

---

## 六、libmpv 接入评估（原 T-040）

### 原始结论（v2，已推翻）

> **结论：本轮不接入真实 libmpv。**

1. 本机 Android SDK **未安装 NDK**，自行编译 libmpv（FFmpeg + libass + freetype +
   harfbuzz + fribidi）不具备条件；
2. 即便编译成功，§10.1 明确要求 HDR / 卡拉 OK 特效字幕以**真机手动验证**为主；
3. 社区预编译 AAR 的坐标、ABI、libass/FFmpeg 版本与许可证（D-12）需人工确认。

### 推翻原因与现行方案（v3.0.0）

上述第 3 点的顾虑通过实际验证解决：`io.github.abdallahmehiz:mpv-android-lib:0.1.12`
提供可直接依赖的预编译产物，**无需本地 NDK**，第 1 点自然失效。
版本与许可证已于 v3.1.1 通过二进制取证逐项落实（见 §六与 `THIRD_PARTY_NOTICES.md`）。

| 项 | 现状 |
|----|------|
| 依赖坐标 | `io.github.abdallahmehiz:mpv-android-lib:0.1.12` |
| 打包内容 | `libmpv.so`（含**静态链接**的 libass + freetype/harfbuzz/fribidi）+ `libavcodec/avformat/avfilter/swscale/swresample/avutil/avdevice` + `libc++_shared` + `libplayer` + `libxml2`，共 13 个 `.so`，均不压缩存放 |
| ASS 能力验证 | `libmpv.so` 导出 **216 个 `ass_*` 符号**（`ass_render_frame`、`ass_add_font` 等），确认 libass 已编入而非外部依赖 |
| ABI | 仅 `arm64-v8a`（`ndk { abiFilters += "arm64-v8a" }`） |
| APK 影响 | 2.90 MiB → 43.96 MiB（3,039,458 B → 46,091,806 B） |
| 可用性探测 | `MpvAvailability`：`Class.forName("is.xyz.mpv.MPV")` + `lazy` |
| 不可用时行为 | `EngineManager` 抛 `IllegalStateException(unavailableReason)`，回退链继续下降 |

回退链：**MPV → Media3 ExoPlayer → SYSTEM**（`SystemMediaPlayerEngine` 兜底）。
`FallbackPolicy.decide()` 返回 `SWITCH_ENGINE` / `RETRY_SOFTWARE` / `SHOW_ERROR`，
`ErrorKind.isEngineFatal` 决定是否值得换内核（源 IO 错误换内核无意义，直接报错）。

**许可证（D-12）已结案 —— 结论为 GPLv3。**

原判断「libmpv 为 GPL/LGPL 双许可，FFmpeg 含 LGPL 组件」只说对了许可清单，
漏掉了**实际编译选项**这一决定性事实。对发布 APK 做二进制取证后确认：

- 7 个 FFmpeg 库（`libavcodec` 等）的运行时许可横幅均为 `GPL version 3 or later`，
  且其中检索 `Lesser General Public` 命中数为 **0**，即**不是** LGPL 构建。
- `libmpv.so` 的启用特性列表中直接含 `gpl`。
- 上游 `mpv-android` 的 `buildscripts/scripts/ffmpeg.sh`（tag `v0.1.12`）写明
  `--enable-shared --enable-{gpl,version3}`。

因此本项目已采用 **GPL-3.0**（`LICENSE`），并补充了 `THIRD_PARTY_NOTICES.md`，
逐项列出 13 个原生库的版本、许可证、上游地址与源码获取方式。

推论：若将来需要闭源商业分发，必须换用 `--disable-gpl` 的 FFmpeg/libmpv 构建，
这不是「补个声明」能解决的问题。

---

## 七、版本锁定说明（§4 偏差）

当前锁定：AGP 8.9.2 / Gradle 8.13 / Kotlin 2.0.21 / Compose BOM 2024.12.01 /
Media3 1.6.1 / Room 2.7.1 / Koin 4.0.0 / Coil 2.7.0。

这些版本**相互兼容且已在本机完成完整构建 + 单测 + Release 打包**。
若要与时俱进，建议整体迁移而非逐个升级：

1. Kotlin 2.2+/2.4 + 对应 KSP（当前 KSP 2.0.21-1.0.28 与 Kotlin 严格绑定）；
2. Compose BOM 2026.x / Media3 1.11 / Room 2.8.x；
3. AGP 8.13.x → compileSdk 37（Android 17 平台已安装）；
4. 迁移后重跑全量单测（`core-model` 纯逻辑不受影响，可作回归基线）。

> Gradle 8.13 已在 v3 升级（v2 为 8.11.1），AGP 因与 Kotlin/KSP 的组合兼容性保持 8.9.2。

---

## 八、已知限制与后续建议

1. **仅 arm64-v8a**：32 位设备与 x86 模拟器无法安装。x86 模拟器需额外打包 ABI，会显著增大体积。
2. **许可证已定案为 GPLv3**（见 §六）。剩余缺口是「未随附各许可证全文」与
   「libmpv 精确 commit 未固定」，见 `THIRD_PARTY_NOTICES.md` §六。
3. **SUB-08 缺图形字幕**：PGS/VobSub 需额外解码路径。
4. **SAF 目录未做深度遍历**：本地媒体依赖 MediaStore 索引；若视频位于 MediaStore
   未索引的位置（如部分厂商私有目录），需后续补 SAF 递归扫描。
5. **编码检测边界**：极短字幕（< 8 字节）或纯 ASCII 时置信度低，需手动覆盖。
6. **HDR / 帧率匹配**：代码路径已按 SurfaceView 落地，但**未经真机 HDR 屏验证**。
7. **无仪器化测试**：`androidTest` 仅有依赖声明，Room DAO 端到端测试未写。
8. **车机模式只缩放控制层**：首页与设置页不随 `uiScaleFactor` 缩放（规格原文针对播放控件）。
9. **孤立文件**：`network_security_config.xml` 已无引用，可删除。
10. **v1 工程仍在**：`../MotusPlayer/` 保留，便于对照回滚。

---

## 九、模拟器实测记录（Android 17 / API 37，1080×2400）

以下为 v2.0 时期的基线实测，v3 的播放路径变更（内核抽象层）未改变这些结论的适用性。

| 项 | 结果 |
|----|------|
| Release APK 安装 | ✅ Success（`com.motusplayer` / minSdk 26 / targetSdk 36） |
| 冷启动 | ✅ 852 ms，`FATAL EXCEPTION` = 0 |
| 三段式权限 | ✅ 首次启动弹出 `READ_MEDIA_VIDEO/AUDIO` 请求 |
| 首页空态 | ✅ 文案与操作入口正确 |
| MediaStore 扫描 | ✅ 文件夹 `Movies/MotusTest`（2 项）+ 列表含时长/大小 |
| 视频缩略图 | ✅ Coil 抽帧正常（修复后） |
| 硬解播放 | ✅ `c2.goldfish.h264.decoder` |
| 画面比例 | ✅ 16:9 居中上下黑边（修复后） |
| 控制条窄屏折叠 | ✅ 8 个按钮折叠后最右 1019px 未溢出（修复后） |
| 快速面板 | ✅ 倍速 0.5–4x、画面比例 6 种、解码方式 3 种、音轨区；chip 自动换行（修复后） |
| 外挂字幕 | ✅ 同目录 SRT 自动加载并渲染（修复后） |
| 设置页 | ✅ 默认内核/解码/倍速/续播/结束行为/手势步长 |
| 崩溃 | ✅ 全程 0 次 |

### 实测中发现并修复的 4 个真实缺陷

| # | 现象 | 根因 | 修复 |
|---|------|------|------|
| 1 | 列表封面全黑 | v2 未注册 Coil `VideoFrameDecoder`（v1 有，重写时遗漏） | `MotusApplication : ImageLoaderFactory` 注册解码器 |
| 2 | 竖屏下画面被拉伸铺满 | 仅依赖 `MediaCodec` scaling mode；goldfish 解码器不遵守 | 布局层按"视频比例 × 比例模式"约束 SurfaceView（contain/cover/stretch） |
| 3 | 控制条右侧按钮被裁切 | 8 个 44dp 图标 + 左侧按钮组超出 1080px | 窄屏（<600dp）把比例/截图/PiP/锁定折叠进 ⋮ 菜单 |
| 4 | 外挂字幕不显示 | `addExternalSubtitle` 在 `prepare` 之前调用，此时 `currentSpec` 为空被静默丢弃 | 字幕先入队，`prepare` 时统一写进 `MediaItem`；已就绪则热挂载 |

> 第 4 项属"调用顺序契约"缺陷，单测无法覆盖，只能靠端到端实测暴露——这也是
> §10.1 要求"播放器行为以真机手动验证为主"的原因。

### 未在模拟器验证（需真机）

- HDR10 / 杜比视界直通（VID-01）、自动帧率匹配（VID-02）
- 双指缩放/长按倍速/触摸锁的实际手感（代码路径已实现）
- **车机模式的实际手感**（v3.1.0 新增，仅 API 37 模拟器验证行为）
- MPV 内核的 ASS 特效渲染与着色器画质
- 后台播放的媒体通知、锁屏控件、蓝牙线控

---

## 十、版本演进

| 版本 | 内容 |
|------|------|
| 2.0.0 | 多模块重写，单内核（Media3）。`versionCode=200` |
| 2.1.x | 稳定性修复与体验打磨 |
| 3.0.0 | libmpv 真实接入，三内核回退链成型。APK 3 MB → 46 MB |
| 3.0.1 | **删除全部网络能力**（WebDAV/回环 HTTP/凭据），恢复零网络权限；顶栏徽标修复 |
| 3.0.2 | `EngineSessionPlayer` 让 MPV 内核也能挂 MediaSession；Service `exported=false` |
| 3.1.0 | **车机模式回归**：`uiScaleFactor` / `previousScaleFactor` / `carModeEnabled` + 三手势开关 |
| 3.1.1 | 并发设置更新、字幕缓存与取消传播、时间转换与读取边界、扫描事务一致性；补齐中文文案 |
| 3.2.0 | **UI 重设计**：设置页与播放器快捷设置改为一级入口 + 二级详情两级结构；播放器主控制层重构 |

### v3.1.0 — 车机模式回归

#### 背景

v2 重写为多模块工程时，v1 的「车机模式 / UI 缩放系统」（ai_spec §UI Scale System，
集成手册 Step10 + Step12）**未被移植**，导致 v2/v3 只有 `GlobalSettings` 而没有
`uiScaleFactor` / `carModeEnabled`。本次按规格原文补齐，不是新设计。

#### 实现分层

| 层 | 变更 |
|----|------|
| `core-model` | `GlobalSettings` 增加 `uiScaleFactor` / `previousScaleFactor` / `carModeEnabled`、三个手势开关及其备份字段；新增 `MIN_UI_SCALE` / `MAX_UI_SCALE` / `CAR_MODE_SCALE`、`clampUiScale()`、`CarModeRules.toggle()` 纯函数 |
| `settings` | DataStore 增加 9 个键；`setCarMode(enabled)` 直接复用 `CarModeRules`，规则只有一份实现；配置导入导出补 `uiScaleFactor` 与三个手势开关 |
| `feature-ui`（设置） | 新增「Car Mode」分区：开关、控制缩放滑块（0.8×–2.0×，车机模式下只读）、激活态要点列表与恢复提示；「Gestures」分区顶部增加三个手势开关（车机模式下锁定） |
| `feature-ui`（播放） | 控制栏常显、手势整体禁用、左右边缘音量/亮度按钮、控制层与面板按缩放系数等比放大 |

#### 与规格对齐的细节

1. **开启**：备份当前 `uiScaleFactor` 与三个手势开关 → 缩放置 `1.6f` → 三手势置 `false`。
2. **关闭**：恢复 `previousScaleFactor`（**不是**硬编码 1.0f，Coding Rule #9），
   手势开关恢复到开启前的用户配置（而非一律 `true`）——这一点比 v1 更严格：
   v1 关闭时把三个手势无条件设为 `true`，会覆盖用户此前的偏好。
3. **缩放实现方式**：不逐个控件乘系数，而是把控制层与面板包在覆写 `LocalDensity`
   的 `ScaledControlLayer` 中，子树内所有 dp/sp 自动等比放大；视频画面不在其中，
   画面尺寸仍由比例模式与 Surface 决定。这样新增控件无需再关心缩放（Coding Rule #1）。
4. 边缘按钮 64dp 基础尺寸，大于普通控制栏按钮，适配车机低点击精度。

#### 实测踩过的坑

缩放后按 `maxWidth` 判断 `compact` 会误判：1.6× 下车机横屏图标被裁切。
必须按 `maxWidth / overlayScale` 的**等效宽度**判定，并受 `MIN_CONTROL_WIDTH_DP=360`
约束缩放上限。

#### 已知限制

- 缩放只作用于**控制层**；首页 / 设置页不随 `uiScaleFactor` 缩放。
  规格的缩放系统原文针对播放控件，若需全局缩放，应在 `MotusTheme` 层统一处理。
- 未做真机（车机 / 横屏车机）验证，仅在 API 37 模拟器上验证行为。

### v3.1.1 — 工程审查修复

8 项修复 + JVM 微基准，详见 [`docs/engineering-20261214/README.md`](docs/engineering-20261214/README.md)。
本版同时补齐 `values-zh/strings.xml` 缺失的 20 条车机模式文案（此前中文界面回落英文）。

### v3.2.0 — 信息架构重设计（一级 / 二级菜单）

#### 背景与根因

原实现把设置项堆成**单一超长 `LazyColumn`**：7 张分组卡片顺序排列，「播放」一张卡片
就有 13 个条目。播放器的「快捷设置」面板同样是 7 段顺序堆叠。用户需要长距离滚动
才能找到目标项 —— 这是本次重设计要消除的核心问题，不是样式微调。

#### 设置页：从 1 个长页面到 1 个入口页 + 7 个详情页

| 文件 | 角色 |
|------|------|
| `ui/settings/SettingsScreen.kt` | 两级外壳：一级 `SettingsOverview` / 二级 `SettingsDetailHost`（747 → 180 行） |
| `ui/settings/SettingsCategory.kt` | 7 个分类的枚举：标题资源 + 图标 + `summary(settings)` 实时摘要 |
| `ui/settings/SettingsComponents.kt` | 共享原语：卡片、分组头、导航行、开关行、chip 行、滑块行、字幕预览台 |
| `ui/settings/{Appearance,Playback,Gestures,CarMode,Subtitle,Library,About}Detail.kt` | 7 个二级详情页 |

关键取舍：**没有引入新的导航路由**。两级状态用 `rememberSaveable` 的
`selectedName: String?` 承载，`AppNavHost.kt` 零改动，返回逻辑用 `BackHandler`：

```kotlin
BackHandler(enabled = selected != null) { selectedName = null }
```

这样系统返回键的层级是「二级页 → 一级页 → 首页」，与用户预期一致；若新增路由，
需同时处理深链、PIP、进程重建后的栈恢复，收益不抵成本。

一级页用**单张卡片 + 缩进分隔线**承载 7 个入口，每行右侧显示当前值
（如 `深色 · 标准配色`、`MPV 内核（推荐） · 自动`、`未开启 · 100%`）。
用户不进入详情页即可判断「值对不对」，减少往返。

#### 播放器快捷设置：同样改为两级

`PlayerPanels.kt` 的 `SETTINGS` 标签页原先有 7 段（倍速 / 比例 / 解码 / 内核 /
画质增强 + 4 个 EQ / 睡眠 / 后台音频）。改为：

- **根层**只保留最高频的「播放倍速」与「画面比例」，两者均为单行横滑；
- 其余收进 3 个二级分组：`ENGINE`（内核与解码）、`PICTURE`（画面与增强）、`SLEEP`（睡眠定时与音频）。

`QuickGroup` 状态提升到 `AdaptivePlayerPanel` 层，与设置页同构地使用 `BackHandler`，
并额外在切换标签页时清空：

```kotlin
LaunchedEffect(activeTab) {
    if (activeTab != PlayerPanelTab.SETTINGS) quickGroupName = null
}
```

`PICTURE` 组在非 MPV 内核时**不显示不可用的控件**，改为一行说明
（`panel_picture_requires_mpv`）—— 隐藏而非置灰，避免用户反复尝试。

#### 首屏可见性：两次尝试才有结论

抽屉可视高度约 **344dp**，这个数字决定了一切。

**第一次失败**：把 `FlowRow` 换成单行 `horizontalScroll` 的 `ChipStrip`，
只省下两行 chips 的空间。实测第三个入口 `睡眠定时与音频` 仍在屏幕外：

```
'内核与解码'    [1487,774][1667,826]
'画面与增强'    [1487,961][1667,1013]   ← 摘要已贴到 1058（抽屉底约 1078）
```

**第二次（有效）**：两处结构性压缩，而不是继续调间距。

1. 把「小节标题独占一行 + chips 独占一行」合并为 `ChipStripWithLabel`：
   标题作为左侧固定标签，chips 在剩余宽度内横滑，整段从两行压到一行；
2. `PanelNavRow` 由双行（标题 + 摘要）改为**单行**（标题左、摘要右对齐、箭头最右），
   圆角 12dp → 10dp、内边距 `12dp/12dp` → `12dp/9dp`、箭头 20dp → 18dp。

实测结果（横屏 2400×1080，抽屉区域）：

| 元素 | 坐标 | 结论 |
|------|------|------|
| 播放倍速 + chips | y=251–304 | 单行 |
| 画面比例 + chips | y=403–456 | 单行 |
| 内核与解码 + `MPV · 自动` | y=542–594 | 可见 |
| 画面与增强 + `已调整 0/4 项` | y=668–720 | 可见 |
| **睡眠定时与音频 + `关闭 · 后台音频开启`** | **y=794–846** | **可见** |

三个入口全在首屏，底部仍余约 230px。英文界面同样全部可见。

> 教训：在固定高度的容器里，**减少「行数」有效，减小「间距」无效**。
> 两次尝试分别省下 33px 与 300px，量级差近十倍。

#### 播放器主控制层重构（5 个真实缺陷）

| 缺陷 | 修复 |
|------|------|
| 快进/快退图标写死「10 秒」，但实际执行 `doubleTapSeekMs` | `SeekStepButton` 动态取 `(settings.doubleTapSeekMs / 1000L)`，图标下叠加数字角标 |
| 中央 5 个按钮等权，主操作不突出 | 尺寸改为 40/48/**68**/48/40、间距 20dp，中央播放键 `emphasized` |
| 顶栏 4 个 `IconButton` 碎片化 | 收进 `GlassActionCluster` 图标胶囊 |
| 底部 9 个同级控件混排 | 拆为双分组：左（锁定/倍速/比例/解码）、右（睡眠/截图/画中画/旋转） |
| 「引擎 · 解码」徽标过度抢眼，与 HDR 争夺注意力 | 降为 `textSecondary.copy(alpha = 0.72f)`；HDR 金色仅保留一处 |

进度条拖动新增 `ScrubBubble` 预览气泡。宽度计算需在 `BoxWithConstraints` 内
扣除两端时间标签，并做边界收敛：

```kotlin
val bubbleX = (trackWidth * fraction + labelWidth - bubbleWidth / 2)
    .coerceIn(0.dp, maxWidth - bubbleWidth)
```

#### 实测验证清单（API 37 模拟器，横屏 2400×1080）

设置页：一级页一屏 7 个入口 + 实时摘要（中/英）· 二级页标题切换 · 三层返回
（二级 → 一级 → 首页）· 车机模式锁定态（`160%`、滑块 `enabled=false`、
三手势开关锁定 + `Locked while Car Mode is on`）· 关闭后缩放精确恢复 `100%`。

快捷设置：根层三入口首屏可见（中/英）· 二级页进入与 `PanelBackRow` 返回 ·
系统返回键两级行为 · 切标签清空分组 · 切到 Media3 内核后 `PICTURE` 组
显示降级说明（`Picture enhancement is available with the MPV engine only.`）·
二级页内切换内核真实生效（`Active: c2.goldfish.h264.decoder`）。

构建：`:app:assembleRelease` 通过（R8 + Lint vital）。六个模块的 Debug 测试变体
以 `--rerun-tasks` 强制重跑，**18 个测试类 / 133 个用例全绿，0 失败 0 错误**
（与「四、测试」一致）。Release 包的签名、ZIP 对齐、清单版本号与权限清单已静态核验：
`versionCode=320` / `versionName=3.2.0` / 11 条权限 / 网络类权限命中 0 / 证书 SHA-256
`b0c7fa04…a947f` 与 3.1.1 一致。13 个 `.so` 与 3.1.1 大小及 CRC 逐项相同。

#### 已知限制

- 播放器控制层 3.5 秒自动隐藏，`uiautomator dump` 必须在同一条 shell 命令里
  完成「唤出 + 点击 + dump」，否则控制层先消失。
- 拖动气泡无法用 `uiautomator` 断言：手指按住（`DOWN`/`MOVE` 未 `UP`）时
  uiautomator 无法截图，改为源码复核 `bubbleX` 计算。
- 设置页与快捷设置均未做真机（车机）验证。

---

## 十一、相关文档

| 文档 | 内容 |
|------|------|
| [`README.md`](README.md) | 项目门面：特性、构建、模块、产物校验和 |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | 分层、依赖矩阵、关键代码契约、实现陷阱 |
| [`docs/engineering-20261214/README.md`](docs/engineering-20261214/README.md) | 3.1.1 的 8 项修复与性能数据 |
| [`docs/release-3.1.1/`](docs/release-3.1.1/) | 构建、签名、测试、Lint 验证记录 |
