# 长沙地铁到站 · Android 桌面小组件

一个单 module 的 Android 应用（Java），在桌面放置 4×2 小组件，显示指定线路 / 站点 / 方向的实时到站预测（首末班 + 接下来两班车）。

数据来自《长沙地铁》App 内「实时列车」H5 使用的接口（签名复现见 `../scripts/changsha_metro_api.js`，背景见 `../RESEARCH.md` 与 `../docs/2026-12-27-metro-widget-design.md`）。

## 功能

- 桌面小组件（4×2，车票样式：线路色渐变顶栏 + 白底到站时间 + 提示语 + 底部更新时间）。
- 添加时配置向导：选线路（1–6 号线 + 磁浮快线）→ 选站点（按线路顺序）→ 选方向（往终点站）。
- 点击组件立即刷新；另注册约 60 秒一次的非精确重复闹钟自动刷新（Doze 下会被系统推迟）。
- 失败降级：请求失败时保留上次数据，底部显示 `更新失败 HH:mm`；无缓存显示 `—` / `尚未更新`。
- 从桌面图标打开应用可看到已添加的组件列表，点进去可重新选线路 / 站点 / 方向。
- 站点表优先 `param/get` + `stations/get` 并缓存到 SharedPreferences；离线时用打包的兜底站点表 `res/raw/stations_fallback.json`。
- 非运营时段（服务端返回「今日运营已结束」等）主区域显示「当前不在运营时间段」，底栏显示「更新于 HH:mm」而不是「更新失败」。
- 应用内自动更新：打开应用自动检查 GitHub 最新 Release（24 小时节流），列表底部也有「检查更新」；发现新版后点击下载并调起系统安装器（`REQUEST_INSTALL_PACKAGES` + 自建只读 `ContentProvider`，以 `ACTION_VIEW` 调起安装器，兼容 MIUI 12 与 HyperOS）。
- 推送到 `main` 后 GitHub Actions 自动跑单测、用 debug keystore 签名打包，并发布 Release（APK 资产），供应用内自动更新拉取。

## 构建

本机没有全局 gradle / JDK 在 PATH，按下面方式构建（AGP 9.4.0 + Gradle 9.8.0）：

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk
GRADLE=$(ls ~/.gradle/wrapper/dists/gradle-9.8.0-bin/*/gradle-9.8.0/bin/gradle)
cd "/Volumes/有庭树/PROJECTS/长沙地铁/android"
$GRADLE --no-daemon testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## 安装

MIUI 会拦截普通 `adb install`（弹 `AdbInstallActivity`，随后静默失败）。用 root 直接安装：

```bash
adb connect 192.168.31.16:5555
adb -s 192.168.31.16:5555 push app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/csmetro.apk
adb -s 192.168.31.16:5555 shell "su -c 'pm install -r /data/local/tmp/csmetro.apk'"
```

添加组件：桌面长按空白 → 添加小部件 → 「全部应用」/「安卓小部件」经典列表 → 找到「长沙地铁到站」→ 点击 4×2 卡片 → 在配置页选线路 → 站点 → 方向。

> 注意：页面空间不足时 MIUI 会提示“当前页面空间不足，拖动可添加到其他页面”，请在有空位的桌面页添加。

## 接口与签名（摘要）

- `POST https://ets.hncsmtr.com/app/trainSchedule/predict`，`data = {stationId, direction}`（direction 0 = 往 sequence 最大站，1 = 往最小站）。
- 公共字段 `version/servId/sequence/sendTms/phoneOS/phoneOSVersion/signType` + `sign`；`sign` = SM2（私钥硬编码在 H5 中，userId `1234567812345678`，hash）对“去 sign、key 小写排序、`k=v&...`（data 取 JSON.stringify）”的串签名，输出 DER → base64。
- 实现：`MetroApi.canonicalString()` / `MetroApi.sign()`（BouncyCastle `SM2Signer`），`buildRequestJson()` 负责组装。

## 代码结构

| 文件 | 作用 |
|---|---|
| `MetroApi.java` | 签名、请求构建、predict / param / stations 接口与解析（模型 `Station`/`Line`/`PredictResult`/`ApiException`） |
| `ConfigStore.java` | SharedPreferences：按 widgetId 存配置、缓存结果（`res_*`）、站点表缓存；`removeConfig` 清理 |
| `StationRepository.java` | 站点表：缓存 → 兜底 raw → 联网刷新并缓存 |
| `MetroWidgetProvider.java` | AppWidgetProvider：onUpdate/onDeleted/onDisabled、点按/刷新广播、goAsync + 线程池式刷新（每组件一个线程，9s 兜底 finish） |
| `RefreshScheduler.java` | AlarmManager 非精确重复闹钟（60s） |
| `WidgetRenderer.java` | RemoteViews 渲染（占位态 + 正常态） |
| `WidgetText.java` | 纯 Java 视图模型（文案 / 空值 / 失败 footer / 提示语），可单测 |
| `LineStyle.java` | 线路颜色 drawable、徽章文案、浅色线路深色字 |
| `MainActivity.java` | 配置向导（线路→站点→方向）+ 组件列表 + 重新配置 |

## 单测

`app/src/test/java/.../MetroApiTest.java`（canonical 串、SM2 验签、解析、联网 live 用例）、`LineStyleTest`、`WidgetTextTest`。
其中 `MetroApiTest.predictLive` 依赖联网；若服务端在 TLS 握手阶段拒绝 JVM 客户端（本机 JDK 25 出现过），会由 `Assume` 自动跳过，属预期。

## 已知限制

- 接口与 SM2 私钥来自 H5 硬编码；服务端改版（换 key / 改字段）后需要更新 `MetroApi` 常量或签名规则。
- 非官方接口，自动刷新 60s 一次；`setInexactRepeating` 的震动窗口在 45s 左右，Doze 下可能进一步推迟，点按刷新始终可用。
- 只做了 4×2 版式（声明可缩放但缩到 2×2 会被裁切/拥挤）。
- 没有开机广播；重启后首次显示缓存的旧数据，直到下一次刷新触发。
