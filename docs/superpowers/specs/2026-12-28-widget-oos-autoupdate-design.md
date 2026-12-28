# 运营时间外提示 + 应用自动更新 + GitHub Actions 自动发版 设计稿

日期：2026-12-28 · 状态：已确认

## 目标

1. 非运营时段不再显示「更新失败 HH:mm」，而是明确提示「当前不在运营时间段」，运营时间内自动恢复。
2. 应用内自动更新：打开时静默检查 GitHub 最新 Release（24h 节流），发现新版本提示并一键下载安装。
3. 推送到 GitHub `main` 后自动跑单测、构建签名 APK、发布 Release（APK 作为资产），供自动更新拉取。

## 非目标

- 不做静默安装（非 root 设备需系统安装器确认）。
- 不改 60s 刷新闹钟机制。
- 不切换签名密钥（沿用现有 debug keystore，保证已有安装可直接覆盖升级）。

## 方案

### 1. 运营时间外状态

- `MetroApi.ApiException` 增加 `outOfService` 标记：服务端返回非 `0000` 且 message 含「运营已结束 / 不在运营时间 / 运营时间」时置 true。
- `ConfigStore.saveError` 额外存 `res_<id>_errorKind`（`outOfService` / `error`），成功时清除；`StoredResult` 增加 `outOfService` 布尔。
- `WidgetText.build`：`outOfService` 且无正常到站数据时：
  - 主区域显示「当前不在运营时间段」（`t1` 用较小字号，隐藏「第 1 班 / 第 2 班」标签与 `t2`）；
  - 首班/末班沿用缓存值（无缓存为 `—`）；
  - 底栏显示「更新于 HH:mm」，不是「更新失败」。
  - 其他错误保持原行为（`更新失败 HH:mm` + 保留缓存到站时间）。
- `widget_metro.xml` 给「第 1 班 / 第 2 班」标签加 id 以便隐藏；`WidgetRenderer` 根据 `vm.outOfService` 调整可见性与字号（`setTextViewTextSize`）。

### 2. 自动更新

- 常量 `GITHUB_REPO = "Smartloe/csmetro-widget"`；接口 `GET https://api.github.com/repos/Smartloe/csmetro-widget/releases/latest`。
- Release 约定：tag `v1.0.<run>`，body 第一行 `versionCode=<1000+run>`，资产 `csmetro-widget-<tag>.apk`。
- `Updater`：
  - `parseLatest(json)` 纯函数：解析 `tag_name`、`body` 里的 `versionCode`、首个 `.apk` 资产 URL；单测覆盖。
  - `checkAsync`：比较本机 `PackageManager` 的 versionCode；有新版回调。
  - `downloadAndInstall`：`HttpURLConnection` 下载到 `cacheDir/update.apk`，用 `PackageInstaller` 会话写入并提交；若未授予「安装未知应用」则跳 `ACTION_MANAGE_UNKNOWN_APP_SOURCES` 设置页，返回后再装。
- `MainActivity` 列表模式：
  - 底部追加「当前版本 vX」与「检查更新」行；
  - 首次打开自动检查（`updater_last_check_ms` 24h 节流，失败静默）；有新版时列表顶部显示「发现新版本 vX，点按下载安装」，下载中显示进度，完成后弹系统安装器。
- Manifest 增加 `REQUEST_INSTALL_PACKAGES`；`android:allowBackup` 等不变。

### 3. GitHub Actions 自动打包

- 仓库：新建公开仓库 `Smartloe/csmetro-widget`，`android/` 内容作为仓库根。
- 补 Gradle Wrapper（`./gradlew`）。
- `.github/workflows/release.yml`（push main / workflow_dispatch）：
  1. JDK 17 + Android SDK（安装 compileSdk 37 对应平台）+ 解码 secret 中的 keystore；
  2. `./gradlew testDebugUnitTest assembleRelease -PversionCode=$((1000+RUN)) -PversionName=1.0.$RUN`；
  3. `gh release create v1.0.$RUN app/build/outputs/apk/release/*.apk`（body 含 `versionCode=`）。
- `app/build.gradle` 读 `-PversionCode/-PversionName` 与 `RELEASE_KEYSTORE_*` 环境变量配置 release 签名（缺省回落 debug）。
- 仓库 secrets：`KEYSTORE_BASE64`（当前 `~/.android/debug.keystore`）、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。

### 4. 测试

- 单测：`WidgetTextTest`（outOfService 文案/底栏/隐藏逻辑对应 vm 字段）、`UpdaterTest`（Release JSON 解析）、既有测试全绿。
- 红米 K30（`192.168.31.16:5555`，root）：安装新 APK，夜间验证运营时间外提示；推送仓库跑通 Actions 发版；用旧版本验证「检查更新 → 下载 → 安装」。
