# Motus Player

纯本地 Android 视频播放器，**零网络权限**。面向手机与车机双场景，以 libmpv 为主内核，提供 Media3 与系统内核的自动回退。

当前版本 **3.2.0**（versionCode 320）· `applicationId com.motusplayer` · minSdk 26 / targetSdk 36 / compileSdk 36 · 仅打包 `arm64-v8a`

[![Release](https://img.shields.io/github/v/release/lycheejet-ui/motusplayer?label=release)](https://github.com/lycheejet-ui/motusplayer/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/license-GPLv3-blue)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%208.0%2B%20arm64--v8a-3ddc84)](https://github.com/lycheejet-ui/motusplayer/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7f52ff)](https://kotlinlang.org)

<p align="center">
  <img src="docs/screenshots/01-home.png"     width="200" alt="媒体库首页">
  <img src="docs/screenshots/04-settings-car.png" width="200" alt="车机模式设置">
  <img src="docs/screenshots/05-notification.png" width="200" alt="通知栏控制">
</p>
<p align="center">
  <img src="docs/screenshots/02-player.png"   width="440" alt="播放页（横屏）">
  <img src="docs/screenshots/03-car-mode.png" width="440" alt="车机模式播放页">
</p>
<p align="center">
  <sub>媒体库 · 车机模式设置 · 通知栏控制 · 横屏播放 · 车机模式播放</sub>
</p>

---

## 特性

**播放内核**

- 三内核并存：**MPV**（libmpv + FFmpeg，主力）→ **Media3 ExoPlayer** → **系统 MediaPlayer 兼容层**。
- 内核级错误自动回退：解码器初始化失败、容器/格式不支持、渲染器异常会触发换内核；另一个内核也失败时降级到同内核软解，仍失败才向用户报错。
- 解码方式可指定 AUTO / 硬件 / 软件。
- MPV 专属：gpu-next（libplacebo 渲染管线）、去色带（deband）、流畅补帧（interpolation），均可在设置中开关。

**字幕**

- 内嵌轨道与外挂字幕并存；外挂支持 SAF 目录批量发现。
- SRT / ASS 解析，编码自动探测（UTF-8 / UTF-16 / GBK 等）。
- 字幕延迟、字号、底部边距、描边强度可调；跨内核统一的字幕样式契约。

**手势与画面**

- 左 40% / 中 20% / 右 40% 三区手势；垂直滑动调亮度与音量，水平滑动 seek。
- 双指缩放与平移（1×–5×）。
- 单击、双击快进/快退、长按临时倍速；带方向锁避免斜滑误触。
- 画面比例 FIT / FILL / STRETCH / ORIGINAL / 16:9 / 4:3，画质均衡器（亮度/对比度/饱和度/伽马）。

**车机模式**

- 一键把控制层放大到 160%，同时锁定控制栏常显、禁用触屏手势、在左右边缘常驻音量与亮度按钮。
- 缩放通过覆写 `LocalDensity` 实现，子树 dp/sp 等比放大，视频画面本身不受影响。
- 关闭车机模式恢复**此前用户设置的缩放比例**与手势开关，而非硬编码回默认值。

**媒体库与系统集成**

- MediaStore 扫描，Room 持久化，WorkManager 后台增量刷新。
- 支持作为系统「打开方式」接收 `video/*`、`audio/*`。
- 画中画、后台音频播放（MediaSessionService + 媒体通知）。
- 播放位置记忆、自动连播下一集、单集循环、睡眠定时。
- 截图（可选是否叠加字幕）。

**隐私**

- `INTERNET`、`ACCESS_NETWORK_STATE` 在 Manifest 中用 `tools:node="remove"` 显式移除。
- 无 WebDAV / SMB / SFTP / 回环 HTTP 等任何网络源（3.0.1 起已整体移除）。
- 所有媒体访问走 `content://` URI，不使用文件路径。

---

## 构建

### 环境要求

| 项 | 版本 |
|---|---|
| JDK | 17 |
| Gradle | 8.13（Wrapper 自带） |
| Android SDK | compileSdk 36、build-tools 36.0.0 |
| NDK | 不需要（libmpv 以预编译 AAR 形式引入） |

### 首次配置

1. 创建 `local.properties`，指向本机 SDK：

   ```properties
   sdk.dir=/path/to/Android/sdk
   ```

2. 准备 release 签名。仓库**不包含**任何密钥，`keystore.properties` 与 `keystore/` 均被 `.gitignore` 排除。缺签名配置时 release 构建会直接失败，不会静默回退到 debug 签名：

   ```bash
   keytool -genkeypair -v -keystore keystore/motus-release.jks \
     -alias motusplayer -keyalg RSA -keysize 2048 -validity 10950 \
     -dname "CN=Motus Player, OU=Release, O=Motus, L=Shenzhen, ST=Guangdong, C=CN"
   ```

   ```properties
   # keystore.properties
   storeFile=keystore/motus-release.jks
   storePassword=<your-password>
   keyAlias=motusplayer
   keyPassword=<your-password>
   ```

### 常用命令

```bash
# Debug 构建
./gradlew :app:assembleDebug

# Release 构建（R8 混淆 + 资源压缩 + Lint 阻断）
./gradlew :app:assembleRelease

# 全部单元测试
./gradlew test

# 强制重跑，不采用 up-to-date 缓存
./gradlew test --rerun-tasks
```

产物路径：`app/build/outputs/apk/release/app-release.apk`、`app/build/outputs/apk/debug/app-debug.apk`。

> **关于 Lint**：`app` 模块设置了 `abortOnError = true` 与 `checkReleaseBuilds = true`，Lint 报错会直接中断构建。当前基线为 Debug 0 error / 91 warning、Release 0 error / 52 warning。

---

## 工程结构

9 个 Gradle 模块，依赖方向单向，无环：

```
                        app
                         │
                    feature-ui
                    ╱    │    ╲
            core-player  library  settings
            ╱    │    ╲      │
   engine-media3 │  engine-mpv  source
            ╲    │    ╱      │
             ╲   │   ╱       │
              core-model  ◄──┘   (纯 Kotlin，不依赖 Android)
```

| 模块 | 职责 | 规模 |
|---|---|---|
| `core-model` | 内核契约、值对象、纯函数规则（回退策略、剧集解析、字幕时间轴、偏好解析、车机模式）。**纯 Kotlin，不依赖 Android SDK** | 11 文件 / 1388 行 |
| `engine-media3` | Media3 ExoPlayer 内核实现 | 2 / 738 |
| `engine-mpv` | libmpv 内核实现 + 可用性探测 | 2 / 1037 |
| `source` | VFS 抽象、SAF 目录访问、字幕加载与编码探测 | 3 / 347 |
| `core-player` | 内核工厂、会话编排、MediaSessionService、系统 MediaPlayer 兜底内核 | 9 / 1672 |
| `library` | MediaStore 扫描、Room 数据库、媒体库仓库、字幕门面 | 10 / 996 |
| `settings` | DataStore 偏好持久化 | 1 / 326 |
| `feature-ui` | Compose 界面：首页、文件夹、播放页、设置页、手势层、车机边缘控件 | 15 / 6949 |
| `app` | Application、Koin 装配、导航宿主、Manifest | 2 / 368 |

**架构硬约束**：`feature-ui` **禁止** import 任何 `engine-*` 包。UI 只面向 `core-model.PlayerEngine` 契约编程，具体内核通过 `core-player.SurfaceViewHandle` 间接使用。`EngineManager` 是唯一允许 import `engine-*` 的位置。

详见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 测试

共 **133 个唯一用例**，Debug 与 Release 变体各执行一次，合计 162 次执行，全部通过。

| 模块 | 用例数 |
|---|---|
| `core-model`（纯 JVM） | 104 |
| `source` | 26 |
| `library` | 14 |
| `engine-mpv` | 10 |
| `engine-media3` | 4 |
| `settings` | 4 |

`core-model` 的纯函数设计使大部分业务规则可以在 JVM 上直接测试，无需模拟器。

性能相关的 `SubtitleTimelineBenchmark` 是 **JVM 微基准**，用于回归检测解析器的时间复杂度变化，**不代表设备端帧率或实际播放性能**。

---

## 发布产物

当前版本 3.2.0 两个产物及其 SHA256（完整记录见 [docs/release-3.2.0/](docs/release-3.2.0/)）：

| 文件 | 大小 | SHA256 |
|---|---|---|
| `MotusPlayer-v3.2.0-release.apk` | 46,126,086 B | `c8f4db2dfeea1c05388b5cd8dc268e37e716ed8e00191285b2237f37e3dbd530` |
| `MotusPlayer-v3.2.0-debug.apk` | 66,501,665 B | `e22cd5b2a0d298fb1de620f196c2766e8f5c3e08608c0bebdd2d0dceadb4b334` |

上一版 v3.1.1 的三个产物（保留可下载，完整记录见 [docs/release-3.1.1/](docs/release-3.1.1/)）：

| 文件 | 大小 | SHA256 |
|---|---|---|
| `MotusPlayer-v3.1.1-release.apk` | 46,091,806 B | `1a83609229be43fb27ceff520e924d60c9758b8cbe6f769f848e83911da5f8dc` |
| `MotusPlayer-v3.1.1-debug.apk` | 66,434,617 B | `8ec093d5f49dc1b221b311db48a4ba8c485f412aa0d25c8ee50ba17684975bca` |
| `MotusPlayer-v3.1.1-release.apk.zip` | 22,538,814 B | `57110e5d63607b364005bdc73e786e336ea1511350c29e126700d9e2c2baff5a` |

Release 签名证书 SHA-256：`b0c7fa041eb7e5b0833327d6fe160254cd6d3714621a178473820878e84a947f`（RSA 2048，APK Signature Scheme v2）。

APK 体积主要来自 13 个 native 库，合计 38,359,816 B（36.58 MiB），全部来自 `mpv-android-lib` AAR 依赖，且在 APK 内**不压缩存放**（`extractNativeLibs` 路径，直接 mmap 加载）：

| 库 | 体积 (B) | 说明 |
|---|---|---|
| `libavcodec.so` | 12,145,968 | FFmpeg 编解码器 |
| `libc++_shared.so` | 9,290,184 | libmpv / FFmpeg 共用 C++ 运行时 |
| `libmpv.so` | 5,805,512 | 播放内核，**静态链接** libass + freetype + harfbuzz + fribidi |
| `libavfilter.so` | 4,270,696 | FFmpeg 滤镜 |
| `libavformat.so` | 3,460,200 | FFmpeg 容器解析 |
| `libxml2.so` | 1,375,024 | mpv 配置解析 |
| `libswscale.so` | 1,122,296 | 像素格式转换 |
| `libavutil.so` | 732,240 | FFmpeg 公共库 |
| `libswresample.so` | 96,696 | 音频重采样 |
| `libplayer.so` | 34,576 | mpv-android 播放封装 |
| `libandroidx.graphics.path.so` | 10,096 | AndroidX 图形 |
| `libavdevice.so` | 9,216 | FFmpeg 设备层 |
| `libdatastore_shared_counter.so` | 7,112 | DataStore 共享计数器 |

> ASS 特效字幕由 libass 提供，它**不是**独立 `.so`，而是编入 `libmpv.so`——可用
> `nm -D libmpv.so | grep -c " ass_"` 验证（当前为 216 个符号）。

---

## 已知限制

如实记录，避免误判：

- **Release 包未做过设备安装验证**。此前模拟器上安装的是 debug 包（签名不同），无法覆盖安装；release 只做了签名、ZIP 对齐与清单的静态校验。
- **仅支持 `arm64-v8a`**。x86 模拟器需改用 debug 包或自行补充 ABI。
- **性能数据为 JVM 微基准**。`docs/engineering-20261214/` 中记录的字幕解析耗时改善（SRT/1000 4.482→2.462 ms 等）是纯 JVM 测量结果，不是设备端帧率结论。
- **`network_security_config.xml` 为孤立文件**。3.0.1 移除回环 HTTP 服务后，该配置文件已无任何引用，属遗留技术债。
- **`feature-ui` 的默认语言资源是英文**，`values-zh/` 为中文。两套条目现已对齐（各 230 条）。
- 界面异常处理中存在两处 `!!` 强制解包（`PlayerScreen.kt:701`、`Media3Engine.kt:225`），均处于显式非空判断的保护范围内，属安全用法。

---

## 文档索引

| 文档 | 内容 |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 模块边界、依赖矩阵、内核契约、状态分流、车机模式实现、两级信息架构契约 |
| [V2_NOTES.md](V2_NOTES.md) | 规格冲突裁决、FR 实现状态、技术债、踩坑记录 |
| [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) | 13 个原生库与全部依赖的版本、许可证、上游地址、源码获取方式 |
| [docs/release-3.2.0/](docs/release-3.2.0/) | 3.2.0 构建与验证记录（签名、对齐、清单、权限、测试汇总） |
| [docs/release-3.1.1/](docs/release-3.1.1/) | 3.1.1 构建与验证记录（签名、对齐、清单、Lint、测试报告） |
| [docs/engineering-20261214/](docs/engineering-20261214/) | 工程审查：8 项修复、微基准对比、回归日志 |

---

## 许可

本项目以 **GNU General Public License v3.0** 发布，全文见 [LICENSE](LICENSE)。

这并非可选偏好，而是许可约束的结果：发布包内含以 `--enable-gpl --enable-version3`
编译的 FFmpeg（`libavcodec.so` 的运行时许可横幅为 `GPL version 3 or later`）
与启用 `gpl` 特性的 libmpv。二者与本体结合分发时整体落入 GPL 适用范围。

- **你可以**：自由使用、修改、再分发，包括商业用途。
- **你必须**：分发时同样以 GPLv3 授权，并提供完整对应源码。
- **你必须**：保留版权声明与许可证文本。

第三方组件的版本、许可证与上游地址逐项列于 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)，
其中包含从发布 APK 二进制中提取的许可证据与源码获取方式。

如需非 GPL 授权分发（例如闭源商业版本），需改用未启用 GPL 的 FFmpeg/libmpv 构建，
这会损失部分解码与滤镜能力；本项目当前不提供此类构建。

## 致谢

本项目的播放能力建立在这些工程之上：

- [mpv](https://github.com/mpv-player/mpv) 与 [mpv-android](https://github.com/abdallahmehiz/mpv-android)（`mpv-android-lib` 预编译产物）
- [FFmpeg](https://ffmpeg.org)、[libass](https://github.com/libass/libass)、[libplacebo](https://github.com/haasn/libplacebo)
- [AndroidX Media3](https://developer.android.com/jetpack/androidx/releases/media3)、[Jetpack Compose](https://developer.android.com/jetpack/compose)
- [Coil](https://coil-kt.github.io/coil/)、[Koin](https://insert-koin.io/)
