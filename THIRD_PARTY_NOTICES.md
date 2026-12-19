# 第三方组件声明 — Motus Player

本文件列出 Motus Player 分发包（APK）中包含的第三方组件、其许可证与上游来源。
Motus Player 自身以 **GNU General Public License v3.0**（见 `LICENSE`）发布。

本声明针对 **v3.2.0**（versionCode 320）的发布产物。原生库与依赖清单与 v3.1.1 完全相同——两版 APK 内 13 个 `.so` 的大小与 CRC 逐项比对一致（合计 38,359,816 B），3.2.0 仅改动 Kotlin 侧界面代码。

---

## 一、为什么本项目采用 GPLv3

这不是偏好选择，而是**许可约束的必然结果**。证据如下。

发布 APK 的 `lib/arm64-v8a/` 中包含 FFmpeg 系列共享库。读取其内嵌的运行时许可横幅：

```bash
unzip -o MotusPlayer-v3.2.0-release.apk 'lib/*' -d .
strings lib/arm64-v8a/libavcodec.so | grep "license:"
# → libavcodec license: GPL version 3 or later
```

全部 7 个 FFmpeg 库（`libavcodec` / `libavformat` / `libavutil` / `libavfilter` /
`libswscale` / `libswresample` / `libavdevice`）均报告同一横幅；在其中检索
`Lesser General Public` 命中数为 **0**，即**不是** LGPL 构建。

上游构建脚本对此有明确配置（`mpv-android/buildscripts/scripts/ffmpeg.sh` @ tag `v0.1.12`）：

```bash
--disable-static --enable-shared --enable-{gpl,version3}
```

同时 `libmpv.so` 的运行时特性列表包含 `gpl`：

```
List of enabled features: aaudio android android-media-ndk audiotrack build-date
cplugins dvbin egl-android ffmpeg gl glibc-thread-name gpl libass libavdevice
libdl libplacebo linux-fstatfs lua memrchr opensles posix ppoll
pthread-condattr-setclock vector vt.h zlib
```

**结论**：`--enable-gpl` 使 FFmpeg 与 libmpv 落入 GPL 适用范围。将二者与 Motus Player
静态/动态结合并分发二进制，整体即构成 GPL 意义上的组合作品，因此必须以 GPLv3 兼容
条款分发，并向接收者提供完整对应源码。

若需非 GPL 授权分发（例如闭源商业版本），唯一合规路径是改用**不启用 GPL** 的
FFmpeg 与 libmpv 构建（`--disable-gpl`，去除 `x264`/`x265` 等 GPL 编码器），
但这会损失部分解码/滤镜能力。本项目当前不提供此类构建。

---

## 二、原生组件（`lib/arm64-v8a/`）

APK 内共 13 个 `.so`，均为 `arm64-v8a`，合计 38,359,816 B（36.58 MiB），以**未压缩**方式存放。
其中 11 个来自上游预编译产物 `io.github.abdallahmehiz:mpv-android-lib:0.1.12`
（<https://github.com/abdallahmehiz/mpv-android>，tag `v0.1.12`），另 2 个来自 AndroidX。

### 2.1 独立共享库

| 文件 | 大小（字节） | 组件 | 版本 | 许可证 | 上游 |
|---|---:|---|---|---|---|
| `libavcodec.so` | 12,145,968 | FFmpeg 编解码 | n8.0 | GPL-3.0-or-later | <https://ffmpeg.org> |
| `libc++_shared.so` | 9,290,184 | LLVM libc++ | NDK r29 | Apache-2.0 WITH LLVM-exception | <https://libcxx.llvm.org> |
| `libmpv.so` | 5,805,512 | mpv / libmpv | v0.1.12 构建快照 | GPL-2.0-or-later（启用 `gpl`） | <https://github.com/mpv-player/mpv> |
| `libavfilter.so` | 4,270,696 | FFmpeg 滤镜 | n8.0 | GPL-3.0-or-later | <https://ffmpeg.org> |
| `libavformat.so` | 3,460,200 | FFmpeg 容器 | n8.0 | GPL-3.0-or-later | <https://ffmpeg.org> |
| `libxml2.so` | 1,375,024 | XML 解析 | 2.13.5 | MIT | <https://gitlab.gnome.org/GNOME/libxml2> |
| `libswscale.so` | 1,122,296 | 图像缩放 | n8.0 | GPL-3.0-or-later | <https://ffmpeg.org> |
| `libavutil.so` | 732,240 | FFmpeg 工具库 | n8.0 | GPL-3.0-or-later | <https://ffmpeg.org> |
| `libswresample.so` | 96,696 | 音频重采样 | n8.0 | GPL-3.0-or-later | <https://ffmpeg.org> |
| `libplayer.so` | 34,576 | mpv-android JNI 封装 | 0.1.12 | MIT | <https://github.com/abdallahmehiz/mpv-android> |
| `libandroidx.graphics.path.so` | 10,096 | AndroidX Path 解析 | — | Apache-2.0 | <https://developer.android.com/jetpack/androidx> |
| `libavdevice.so` | 9,216 | FFmpeg 设备 | n8.0 | GPL-3.0-or-later | <https://ffmpeg.org> |
| `libdatastore_shared_counter.so` | 7,112 | DataStore 多进程计数 | — | Apache-2.0 | <https://developer.android.com/jetpack/androidx/releases/datastore> |

### 2.2 静态链接进 `libmpv.so` 的库

下列库**不单独存在** `.so`，已静态链入 `libmpv.so`。可通过符号表验证，例如 libass：

```bash
nm -D lib/arm64-v8a/libmpv.so | grep -c " ass_"   # → 216
```

| 组件 | 版本（v0.1.12） | 许可证 | 上游 |
|---|---|---|---|
| libass（字幕渲染） | 构建快照 | ISC | <https://github.com/libass/libass> |
| libplacebo（gpu-next 渲染管线） | 构建快照（Vulkan 关闭） | LGPL-2.1-or-later | <https://github.com/haasn/libplacebo> |
| FreeType | 2.14.1 | FTL 或 GPL-2.0-or-later | <https://freetype.org> |
| HarfBuzz | 12.2.0 | MIT | <https://github.com/harfbuzz/harfbuzz> |
| FriBidi | 1.0.16 | LGPL-2.1-or-later | <https://github.com/fribidi/fribidi> |
| libunibreak | 6.1 | zlib | <https://github.com/adah1972/libunibreak> |
| Lua | 5.2.4 | MIT | <https://www.lua.org> |
| mbedTLS | 3.6.5 | Apache-2.0 | <https://github.com/Mbed-TLS/mbedtls> |
| dav1d（AV1 解码） | 构建快照 | BSD-2-Clause | <https://code.videolan.org/videolan/dav1d> |
| shaderc（GLSL→SPIR-V） | 构建快照 | Apache-2.0 | <https://github.com/google/shaderc> |
| zlib | 构建快照 | zlib | <https://zlib.net> |

> 版本号取自 `mpv-android` tag `v0.1.12` 的 `buildscripts/include/depinfo.sh`。
> 标注「构建快照」者为该 tag 未固定版本号、由脚本拉取上游默认分支的组件。

---

## 三、Gradle 运行时依赖

以下为编译进 APK 的 Java/Kotlin 依赖，均为宽松许可，与 GPLv3 兼容。

| 组件 | 版本 | 许可证 |
|---|---|---|
| Kotlin Standard Library | 2.0.21 | Apache-2.0 |
| AndroidX Core KTX | 1.15.0 | Apache-2.0 |
| AndroidX Activity Compose | 1.9.3 | Apache-2.0 |
| AndroidX Lifecycle（runtime / viewmodel-compose） | 2.8.7 | Apache-2.0 |
| AndroidX Media3（exoplayer / ui / session） | 1.6.1 | Apache-2.0 |
| AndroidX Room（runtime / ktx / compiler） | 2.7.1 | Apache-2.0 |
| AndroidX DataStore Preferences | 1.1.4 | Apache-2.0 |
| AndroidX WorkManager | 2.10.0 | Apache-2.0 |
| AndroidX DocumentFile | 1.0.1 | Apache-2.0 |
| Jetpack Compose（BOM 2024.12.01） | — | Apache-2.0 |
| Koin（core / android / compose） | 4.0.0 | Apache-2.0 |
| Kotlin Coroutines | 1.9.0 | Apache-2.0 |
| Coil（compose / video） | 2.7.0 | Apache-2.0 |
| kotlinx-serialization-json | 1.7.3 | Apache-2.0 |
| Accompanist Permissions | 0.36.0 | Apache-2.0 |
| mpv-android-lib（AAR） | 0.1.12 | MIT（封装层） |

> 精确版本以 `gradle/libs.versions.toml` 为准。上表为发布构建实际解析结果。

---

## 四、如何获取对应源码

GPLv3 要求向二进制接收者提供**完整对应源码**（Complete Corresponding Source）。

### 4.1 本项目源码

- 仓库：<https://github.com/lycheejet-ui/motusplayer>
- 已发布标签：`v3.1.1`
- 下载：<https://github.com/lycheejet-ui/motusplayer/archive/refs/tags/v3.1.1.tar.gz>

> **v3.2.0 的对应源码已推送至 `main`（发布提交 `8abbca7`），但尚未打标签**。该版本仅改动 `feature-ui` 的界面层（设置页与快捷设置改为两级结构、播放器主控制层重构），原生库与全部第三方依赖与 `v3.1.1` 逐字节相同（见文首说明）。`8abbca7` 之后的提交为 3.2.0 之后的修复，不属于 3.2.0 产物；3.2.0 打标签后本节将更新为指向新标签。

构建方法见 `README.md` 的「构建」小节。

### 4.2 原生组件源码

本项目**不修改**任何原生组件源码，使用上游预编译产物。获取方式：

```bash
# mpv-android 构建工程（含全部构建脚本与补丁）
git clone --branch v0.1.12 https://github.com/abdallahmehiz/mpv-android.git

# 各上游组件按上表「上游」列获取
```

`mpv-android` 仓库的 `buildscripts/` 目录包含完整的下载与构建脚本，可复现
`libmpv.so` 及其依赖的构建过程。

### 4.3 若上游源失效

如上述任一上游地址不可访问，请通过本项目 Issue 联系仓库所有者，
我们承诺按 GPLv3 §6 的要求，以适当方式提供对应的源码副本。

---

## 五、许可证全文

本仓库 `LICENSES/` 目录收录了全部涉及许可证的完整文本，随分发一并提供：

| 许可证 | 文件 |
|---|---|
| GPL-3.0 | [`LICENSES/GPL-3.0.txt`](LICENSES/GPL-3.0.txt)（亦见根目录 `LICENSE`） |
| GPL-2.0 | [`LICENSES/GPL-2.0.txt`](LICENSES/GPL-2.0.txt) |
| LGPL-2.1 | [`LICENSES/LGPL-2.1.txt`](LICENSES/LGPL-2.1.txt) |
| Apache-2.0 | [`LICENSES/Apache-2.0.txt`](LICENSES/Apache-2.0.txt) |
| MIT | [`LICENSES/MIT.txt`](LICENSES/MIT.txt) |
| ISC | [`LICENSES/ISC.txt`](LICENSES/ISC.txt) |
| BSD-2-Clause | [`LICENSES/BSD-2-Clause.txt`](LICENSES/BSD-2-Clause.txt) |
| zlib | [`LICENSES/Zlib.txt`](LICENSES/Zlib.txt) |
| FTL（FreeType） | [`LICENSES/FTL.txt`](LICENSES/FTL.txt) |
| LLVM-exception | [`LICENSES/LLVM-exception.txt`](LICENSES/LLVM-exception.txt) |

---

## 六、合规说明与已知缺口

本声明基于对发布 APK 的**二进制静态分析**（`strings` / `nm -D` / `readelf`）
与上游构建脚本的交叉核对，证据链见第一节。

**已识别但尚未处理的事项**：

1. **`libmpv` 精确 commit 未固定**。上游以源码快照构建，未打版本标签。
   上表标注为「v0.1.12 构建快照」。若需严格溯源，应自行从源码重建并记录 commit。
2. **`libc++_shared.so` 版本**取自 NDK r29 默认值，未从二进制直接验证。
3. **未做设备安装验证**。v3.2.0 Release 仅完成签名、ZIP 对齐、清单与权限静态校验；本机模拟器为 x86_64，无法安装仅含 `arm64-v8a` 的正式包。

**已完成**：许可证全文已收录至 `LICENSES/`（第 1 版声明中的缺口 3 已关闭）。

---

*本文件最后更新：2026-12-19，对应 Motus Player v3.2.0*
