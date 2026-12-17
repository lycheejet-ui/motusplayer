# Motus Player 3.2.0 — 构建与验证记录

版本：`3.2.0` / `versionCode=320` / `applicationId=com.motusplayer` / minSdk 26 / targetSdk 36 / compileSdk 36。

## 产物与校验

| 文件 | 大小 | SHA256 |
|---|---|---|
| `MotusPlayer-v3.2.0-release.apk` | 46,126,086 B | `c8f4db2dfeea1c05388b5cd8dc268e37e716ed8e00191285b2237f37e3dbd530` |
| `MotusPlayer-v3.2.0-debug.apk` | 66,501,665 B | `e22cd5b2a0d298fb1de620f196c2766e8f5c3e08608c0bebdd2d0dceadb4b334` |

## 清单

- `versionCode=320`、`versionName=3.2.0`、`minSdkVersion=26`、`targetSdkVersion=36`、`compileSdkVersion=36`（见 `release-manifest.txt` / `debug-manifest.txt`，两包一致）。
- 权限共 **11 条**，全部为本地媒体访问与播放服务相关（见 `release-permissions.txt`）：
  `READ_MEDIA_VIDEO`、`READ_MEDIA_AUDIO`、`READ_MEDIA_VISUAL_USER_SELECTED`、`READ_EXTERNAL_STORAGE`(≤32)、`WRITE_EXTERNAL_STORAGE`(≤28)、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_MEDIA_PLAYBACK`、`POST_NOTIFICATIONS`、`WAKE_LOCK`、`RECEIVE_BOOT_COMPLETED`、`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`。
  **INTERNET / ACCESS_NETWORK_STATE / ACCESS_WIFI_STATE 命中数为 0**，零网络声明成立。

## 签名

- Release 证书 DN：`CN=Motus Player, OU=Release, O=Motus, L=Shenzhen, ST=Guangdong, C=CN`
- 证书 SHA-256：`b0c7fa041eb7e5b0833327d6fe160254cd6d3714621a178473820878e84a947f`
- **与 3.1.1 / 3.1.0 / 3.0.x 一致**，可直接覆盖安装升级。
- Debug 包使用 Android 默认调试证书，与 Release 签名不同，不能互相覆盖。

## 对齐

`zipalign -c -v 4` 两个包均返回 `Verification successful`（见 `release-alignment.txt` / `debug-alignment.txt`）。

## 构建

```
./gradlew :app:assembleRelease
```

`R8 minify + shrinkResources` 开启，`lintVitalRelease` 通过，无中断。

产物落在 `app/build/outputs/apk/{release,debug}/`，交付副本位于仓库上级的
`dist_v2/MotusPlayer-v3.2.0-{release,debug}.apk`（随 GitHub Release 附件分发，不入库）。

## 单元测试

`--rerun-tasks` 强制重跑全部六个模块的 Debug 测试变体，结果从 `build/test-results/**/*.xml` 汇总：

| 模块 | 测试数 | 失败 | 错误 |
|---|---|---|---|
| `core-model` | 104 | 0 | 0 |
| `source` | 13 | 0 | 0 |
| `library` | 7 | 0 | 0 |
| `engine-mpv` | 5 | 0 | 0 |
| `engine-media3` | 2 | 0 | 0 |
| `settings` | 2 | 0 | 0 |
| **合计** | **133** | **0** | **0** |

## 设备验证（模拟器 `emulator-5554`，横屏 2400×1080）

本轮改动集中在 `feature-ui` 的布局与状态管理，验证重点是信息架构而非播放管线。

**设置页一级入口**（7 项与摘要全部一屏可见，无需滚动）：

| 入口 | 摘要示例 |
|---|---|
| 外观 | 深色 · 标准配色 |
| 播放 | MPV 内核（推荐） · 自动 |
| 手势 | 3/3 个手势开启 · 开启 |
| 字幕 | 自动 · 18sp |
| 车机模式 | 未开启 · 100% |
| 媒体库 | 已隐藏 0 个文件夹 |
| 备份与关于 | 配置导入导出 · 版本信息 |

**快捷设置根层**（3 个分组入口全部一屏可见，底部余约 230px）：

```
'播放倍速'       [1455,255][1579,300]      ← 标题与 chips 同一行
'画面比例'       [1455,407][1579,452]
'内核与解码'     [1487,542]  + 'MPV · 自动'          [1693,548]
'画面与增强'     [1487,668]  + '已调整 0/4 项'        [1693,674]
'睡眠定时与音频' [1487,794]  + '关闭 · 后台音频开启'   [1765,800]
```

英文界面同等验证：`Engine & Decoding` [1487,544]、`Picture & Enhancement` [1487,665]、`Sleep Timer & Audio` [1487,786] 均在首屏。

**交互层级**：

- `PanelBackRow` 点击 → 回根层，面板保持打开 ✓
- 二级页按系统返回键 → 回根层（面板不关）✓
- 根层再按返回 → 关闭面板，文本节点仅剩 10 个 ✓
- 切到「字幕」标签再切回 → 分组状态已清空，显示根层 ✓
- 二级页内切 Media3 → 解码器变 `c2.goldfish.h264.decoder`，PICTURE 页仅剩一行英文说明 ✓（已还原 MPV）

**性能观察**：一级页与二级页切换为 `AnimatedContent` + `tween(260)` 横滑，实测无掉帧；摘要文本随设置变化实时刷新，无重组风暴（摘要从同一份 `GlobalSettings` 派生，未引入额外的 Flow）。

## 未覆盖

- Release 包的设备端完整播放回归未做：本机模拟器为 x86_64 架构，Release 仅打包 `arm64-v8a`，无法安装。Release 侧仅验证了构建、签名、对齐、清单与 Lint。
- 车机模式 1.6× 缩放下的两级菜单未单独截图验证，但缩放机制（`ScaledControlLayer` 覆写 `LocalDensity`）与 3.1.0 相比零改动，且二级页复用了同一套 `SettingsComponents` 原语。
