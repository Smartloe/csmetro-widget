# 运营时间外提示 + 应用自动更新 + GitHub Actions 自动发版 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 小组件在非运营时段显示「当前不在运营时间段」而非「更新失败」；应用可从 GitHub Release 自动检查并安装新版；推送到 GitHub 后 Actions 自动测试、签名打包并发布 Release。

**Architecture:** 错误分类下沉到 `MetroApi.ApiException.outOfService` → `ConfigStore` 持久化 errorKind → `WidgetText` 产出 outOfService 视图模型 → `WidgetRenderer` 调整可见性/字号。自动更新由纯 Java 的 `Updater`（解析 GitHub Release JSON + 下载 + PackageInstaller）与 `MainActivity` 列表模式的更新行组成。CI 用 Gradle Wrapper + GitHub Actions，复用现有 debug keystore 签名。

**Tech Stack:** Java 17、Android SDK 37.2、AGP 9.4.0、Gradle 9.8.0、JUnit 4、Gson、BouncyCastle、GitHub Actions、gh CLI。

**Spec:** `docs/superpowers/specs/2026-12-28-widget-oos-autoupdate-design.md`

## Global Constraints

- 不新增第三方依赖（不用 AndroidX）。
- 不切换签名密钥：继续用 `~/.android/debug.keystore`（alias `androiddebugkey`，storepass/keypass `android`）。
- RemoteViews 只能使用允许的 View 类型与方法；布局里不能出现 `android.view.View`。
- 仓库根 = 当前 `android/` 目录内容；GitHub 仓库 `Smartloe/csmetro-widget`（public）。
- Release 约定：tag `v1.0.<run>`，body 第一行 `versionCode=<1000+run>`，资产 `csmetro-widget-<tag>.apk`。
- 测试机：红米 K30 `192.168.31.16:5555`（root），不要动小米 15 上已加的小组件。
- 构建命令：`JAVA_HOME=/opt/homebrew/opt/openjdk`，`GRADLE=$(ls ~/.gradle/wrapper/dists/gradle-9.8.0-bin/*/gradle-9.8.0/bin/gradle)`。

## Review Focus

- 服务端在运营时间外返回**空 data**（`firstArrivalTime` 为空但 `code=0000`）而不是报错文案 → `WidgetText` 应仍显示 `—`，不能崩。
- `outOfService` 之后的下一次成功刷新必须清除 errorKind，恢复到站时间布局（标签/字号复位）。
- Release JSON 缺 `assets`、`versionCode=` 行、非 `v1.0.x` tag、或 API 限流返回 403 → `parseLatest` 返回 null，检查更新静默失败，不影响刷新。
- 下载中断/0 字节 APK → 不调用 PackageInstaller，提示失败，可重试。
- 「安装未知应用」未授权 → 跳设置页；返回后不丢已下载的 APK，可继续安装。

---

### Task 1: 运营时间外错误分类（MetroApi + ConfigStore + Provider）

**Files:**
- Modify: `app/src/main/java/com/chenxiray/csmetrowidget/MetroApi.java`
- Modify: `app/src/main/java/com/chenxiray/csmetrowidget/ConfigStore.java`
- Modify: `app/src/main/java/com/chenxiray/csmetrowidget/StoredResult.java`
- Modify: `app/src/main/java/com/chenxiray/csmetrowidget/MetroWidgetProvider.java`
- Test: `app/src/test/java/com/chenxiray/csmetrowidget/MetroApiTest.java`

**Interfaces:**
- Produces:
  - `MetroApi.ApiException(String message, boolean outOfService)`，字段 `public final boolean outOfService`；旧构造 `ApiException(String)` 置 false。
  - `static boolean MetroApi.isOutOfServiceMessage(String message)`：message 非空且包含 `运营已结束` / `不在运营时间` / `非运营时间` 任一 → true。
  - `ConfigStore.saveError(Context ctx, int widgetId, String message, String updatedLabel, long updatedAtMs, boolean outOfService)`（改签名，无旧重载）；存 `res_<id>_errorKind` = `outOfService` 或 `error`；`saveSuccess` 与 `saveConfig` 清掉它。
  - `StoredResult.outOfService`（boolean，`getResult` 从 errorKind 读取）。

- [ ] **Step 1: 写失败测试**（`MetroApiTest` 追加）

```java
@Test public void outOfServiceMessagesAreClassified() {
    assertTrue(MetroApi.isOutOfServiceMessage("今日运营已结束"));
    assertTrue(MetroApi.isOutOfServiceMessage("当前不在运营时间"));
    assertFalse(MetroApi.isOutOfServiceMessage("网络异常"));
    assertFalse(MetroApi.isOutOfServiceMessage(null));
}
```

- [ ] **Step 2: 跑测试确认失败**：`$GRADLE --no-daemon testDebugUnitTest --tests '*MetroApiTest.outOfServiceMessagesAreClassified'` → 编译失败（方法不存在）。
- [ ] **Step 3: 实现**：`ApiException` 加字段与构造；`envelopeData` 非 `0000` 分支用 `isOutOfServiceMessage(message)` 传参；`ConfigStore` 增加 `"errorKind"` 到 `RES_SUFFIXES`，`saveError` 写 kind，`saveSuccess` 移除 `errorKind`；`StoredResult` 加字段并在 `getResult` 读取 `"outOfService".equals(p.getString(resKey(widgetId, "errorKind"), null))`；`MetroWidgetProvider.refreshOne` catch 中计算 `boolean oos = e instanceof MetroApi.ApiException && ((MetroApi.ApiException) e).outOfService;` 传给 `saveError`。
- [ ] **Step 4: 跑全部单测**：`$GRADLE --no-daemon testDebugUnitTest` → 全部 PASS。
- [ ] **Step 5: Commit**：`git add -A && git commit -m "feat: classify out-of-service API errors"`

### Task 2: 小组件非运营时段提示（WidgetText + Renderer + layout）

**Files:**
- Modify: `app/src/main/java/com/chenxiray/csmetrowidget/WidgetText.java`
- Modify: `app/src/main/java/com/chenxiray/csmetrowidget/WidgetRenderer.java`
- Modify: `app/src/main/res/layout/widget_metro.xml`
- Test: `app/src/test/java/com/chenxiray/csmetrowidget/WidgetTextTest.java`

**Interfaces:**
- Consumes: `StoredResult.outOfService`（Task 1）。
- Produces: `WidgetText.Vm` 新增 `public boolean outOfService;`、`public boolean showArrivalLabels;`（默认 true）。`outOfService=true` 时：`t1="当前不在运营时间段"`、`t2=""`、`showArrivalLabels=false`、`first/last` 用缓存值、`updated` = 有 label 时 `"更新于 HH:mm"` 否则 `"尚未更新"`。

- [ ] **Step 1: 写失败测试**（`WidgetTextTest` 追加）：

```java
@Test public void outOfServiceShowsPromptAndUpdateTime() {
    StoredResult r = ok();
    r.error = "今日运营已结束";
    r.outOfService = true;
    r.updatedLabel = "23:28";
    WidgetText.Vm vm = WidgetText.build(cfg("05", "五号线", "板塘冲", "水渡河", 0), r);
    assertTrue(vm.outOfService);
    assertFalse(vm.showArrivalLabels);
    assertEquals("当前不在运营时间段", vm.t1);
    assertEquals("", vm.t2);
    assertEquals("更新于 23:28", vm.updated);
    assertEquals("首班 06:29", vm.first);
    assertEquals("末班 22:59", vm.last);
}

@Test public void outOfServiceWithoutLabelFooter() {
    StoredResult r = new StoredResult();
    r.error = "今日运营已结束";
    r.outOfService = true;
    WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘", 0), r);
    assertEquals("尚未更新", vm.updated);
}
```

另在 `errorKeepsCachedArrivals` 断言 `assertTrue(vm.showArrivalLabels)`、`assertFalse(vm.outOfService)`。

- [ ] **Step 2: 跑测试确认失败**：`--tests '*WidgetTextTest'`。
- [ ] **Step 3: 实现**：`Vm` 加字段；`build` 中 `boolean oos = r != null && r.outOfService;`，oos 分支按 Interfaces 填值；`footer(r)` 对 oos 返回 `更新于/尚未更新`。
- [ ] **Step 4: 布局与渲染**：`widget_metro.xml` 给「第 1 班」「第 2 班」两个 TextView 加 `android:id="@+id/w_label1"` / `w_label2`。`WidgetRenderer` 正常态里：若 `vm.outOfService` → `setViewVisibility(w_label1/w_label2/w_t2, GONE)`、`setTextViewTextSize(w_t1, COMPLEX_UNIT_SP, 15f)`；否则全部 VISIBLE 且 `w_t1` 28f。占位态不变。
- [ ] **Step 5: 跑单测 + 编译**：`$GRADLE --no-daemon testDebugUnitTest assembleDebug` → PASS。
- [ ] **Step 6: Commit**：`git add -A && git commit -m "feat: show out-of-service notice on widget"`

### Task 3: 自动更新（Updater + MainActivity + Manifest）

**Files:**
- Create: `app/src/main/java/com/chenxiray/csmetrowidget/Updater.java`
- Create: `app/src/main/java/com/chenxiray/csmetrowidget/InstallResultReceiver.java`
- Modify: `app/src/main/java/com/chenxiray/csmetrowidget/MainActivity.java`
- Modify: `app/src/main/java/com/chenxiray/csmetrowidget/ConfigStore.java`
- Modify: `app/src/main/AndroidManifest.xml`
- Test: `app/src/test/java/com/chenxiray/csmetrowidget/UpdaterTest.java`

**Interfaces:**
- Produces:
  - `Updater.GITHUB_REPO = "Smartloe/csmetro-widget"`；`Updater.LATEST_RELEASE_URL = "https://api.github.com/repos/Smartloe/csmetro-widget/releases/latest"`。
  - `static final class Updater.ReleaseInfo { public int versionCode; public String versionName; public String apkUrl; }`
  - `static ReleaseInfo Updater.parseLatest(String json)`：`tag_name` 形如 `v1.0.12` → versionName `1.0.12`；body 行 `versionCode=1012`；assets 里第一个 `name` 以 `.apk` 结尾的 `browser_download_url`。缺任一项返回 null；解析异常返回 null。
  - `static void Updater.checkAsync(Context ctx, java.util.function.Consumer<ReleaseInfo> cb)`：后台线程 GET `LATEST_RELEASE_URL`（`User-Agent: csmetro-widget`，连接/读 5s），仅当 `latest.versionCode > installedVersionCode(ctx)` 时在主线程回调；失败静默。
  - `static int Updater.installedVersionCode(Context ctx)`（PackageInfo.versionCode 兼容 API 28 以下用 `getLongVersionCode`）。
  - `static boolean Updater.download(String url, java.io.File dest)`：下载到 dest，大小 > 0 且与 Content-Length（若有）一致才 true。
  - `static void Updater.install(Context ctx, java.io.File apk)`：`PackageInstaller` 会话写入并 commit，PendingIntent 指向 `.InstallResultReceiver`（`FLAG_UPDATE_CURRENT | FLAG_MUTABLE`）。
  - `ConfigStore.getUpdaterLastCheckMs/setUpdaterLastCheckMs(Context)`，key `updater_last_check_ms`。
  - `InstallResultReceiver` manifest 声明 `exported="false"`，`onReceive` 用 Toast 提示安装成功/失败。
  - Manifest 增加 `<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />`。
  - `MainActivity.Row.text` 改为非 final；列表模式底部固定行 `检查更新（当前 v<versionName>）`；有新版时顶部行 `发现新版本 v<versionName>，点按下载安装`。

- [ ] **Step 1: 写失败测试**（`UpdaterTest`）：

```java
private static final String SAMPLE = "{\"tag_name\":\"v1.0.12\",\"body\":\"versionCode=1012\\n自动构建\","
    + "\"assets\":[{\"name\":\"checksums.txt\",\"browser_download_url\":\"https://x/c.txt\"},"
    + "{\"name\":\"csmetro-widget-v1.0.12.apk\",\"browser_download_url\":\"https://x/app.apk\"}]}";

@Test public void parsesLatestRelease() {
    Updater.ReleaseInfo info = Updater.parseLatest(SAMPLE);
    assertEquals(1012, info.versionCode);
    assertEquals("1.0.12", info.versionName);
    assertEquals("https://x/app.apk", info.apkUrl);
}
@Test public void rejectsIncompleteRelease() {
    assertNull(Updater.parseLatest("{\"message\":\"API rate limit exceeded\"}"));
    assertNull(Updater.parseLatest("{\"tag_name\":\"v1.0.3\",\"assets\":[]}"));
    assertNull(Updater.parseLatest("not json"));
}
@Test public void latestReleaseUrlUsesRepoConstant() {
    assertTrue(Updater.LATEST_RELEASE_URL.endsWith("/Smartloe/csmetro-widget/releases/latest"));
}
```

- [ ] **Step 2: 跑测试确认失败**：`--tests '*UpdaterTest'`。
- [ ] **Step 3: 实现 `Updater` 解析与方法**、`InstallResultReceiver`、Manifest、ConfigStore 两个方法。
- [ ] **Step 4: MainActivity 接入**：
  - 列表模式 `renderListMode()`：在已有组件行后追加（有新版时最前）「发现新版本 vX，点按下载安装」、底部「检查更新（当前 vX）」；`onRowClick` 对 `Updater.ReleaseInfo` 走下载安装流程（后台 `download` 到 `new File(getCacheDir(), "update.apk")`，期间行文案改「正在下载更新…」，失败改「下载失败，点按重试」；成功后若 `!getPackageManager().canRequestPackageInstalls()` 则 `startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())))` 并记 `pendingInstallApk`，`onResume` 重试；否则 `Updater.install`）；对 `"check_update"` 数据走手动检查。
  - `onCreate` 非配置模式：若 `now - ConfigStore.getUpdaterLastCheckMs(this) > 24h` 调 `checkForUpdate(false)`；检查结束（无论有无新版）写回 lastCheckMs；手动检查无新版时把 `hintView` 设为「当前已是最新版本」。
- [ ] **Step 5: 跑单测 + assembleDebug** → PASS。
- [ ] **Step 6: Commit**：`git add -A && git commit -m "feat: in-app update from GitHub releases"`

### Task 4: Gradle Wrapper + release 签名/版本参数

**Files:**
- Create: `gradlew`, `gradlew.bat`, `gradle/wrapper/*`（用本机 gradle 9.8.0 生成）
- Modify: `app/build.gradle`
- Modify: `.gitignore`（如需）

**Interfaces:**
- Produces：`./gradlew` 可执行；`-PversionCode=<int> -PversionName=<str>` 覆盖 `defaultConfig`；环境变量 `RELEASE_KEYSTORE_PATH` / `RELEASE_KEYSTORE_PASSWORD` / `RELEASE_KEY_ALIAS` / `RELEASE_KEY_PASSWORD` 存在时 release 用该 keystore 签名，否则回落 debug。

- [ ] **Step 1**：`$GRADLE wrapper --gradle-version 9.8.0` 生成 wrapper，`./gradlew --version` 验证。
- [ ] **Step 2**：`app/build.gradle` 加：
  - `def vc = (findProperty('versionCode') ?: '1').toString().toInteger()`，`versionCode vc`；
  - `def vn = (findProperty('versionName') ?: '1.0').toString()`，`versionName vn`；
  - `signingConfigs { release { if (System.getenv('RELEASE_KEYSTORE_PATH')) { storeFile file(...); storePassword ...; keyAlias ...; keyPassword ... } } }`；
  - `buildTypes { release { signingConfig signingConfigs.release } }`。
- [ ] **Step 3**：本地验证：

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk
RELEASE_KEYSTORE_PATH=$HOME/.android/debug.keystore RELEASE_KEYSTORE_PASSWORD=android \
RELEASE_KEY_ALIAS=androiddebugkey RELEASE_KEY_PASSWORD=android \
./gradlew --no-daemon testDebugUnitTest assembleRelease -PversionCode=1001 -PversionName=1.0.1
~/$JAVA_HOME/bin/apksigner 2>/dev/null || ls ~/Library/Android/sdk/build-tools/36.1.0/apksigner
~/Library/Android/sdk/build-tools/36.1.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```
  预期：单测全过，APK 存在，签名 SHA-256 为 `98:4D:4D:B2:...`（与 debug keystore 一致）。
- [ ] **Step 4: Commit**：`git add -A && git commit -m "build: add wrapper, release signing and version params"`

### Task 5: GitHub Actions 自动发版 + 建仓库

**Files:**
- Create: `.github/workflows/release.yml`
- Modify: `README.md`（补自动更新/发版说明）

**Interfaces:**
- Workflow：`on: push: branches: [main]` + `workflow_dispatch`；`permissions: contents: write`。
  - Steps：checkout → setup-java 17 temurin → `android-actions/setup-android@v3` → `sdkmanager --install "platforms;android-37.2" "build-tools;36.1.0"`（必要时 `yes | sdkmanager --licenses`）→ 用 `KEYSTORE_BASE64` 解码到 `$RUNNER_TEMP/release.keystore` → `./gradlew --no-daemon testDebugUnitTest assembleRelease -PversionCode=$((1000+RUN)) -PversionName=1.0.$RUN`（env 传 RELEASE_KEYSTORE_*）→ `cp` APK 为 `csmetro-widget-v1.0.$RUN.apk` → `gh release create "v1.0.$RUN" ... --notes "versionCode=$((1000+RUN))"`。

- [ ] **Step 1**：写 `.github/workflows/release.yml`，本地用 `actionlint`（若可用）或人工检查。
- [ ] **Step 2**：提交并建仓库/推送：
  - `git branch -M main`（已是 main 则跳过）
  - `gh repo create Smartloe/csmetro-widget --public --source . --push`
  - `base64 < ~/.android/debug.keystore | gh secret set KEYSTORE_BASE64 -R Smartloe/csmetro-widget`
  - `gh secret set KEYSTORE_PASSWORD -b android`、`gh secret set KEY_ALIAS -b androiddebugkey`、`gh secret set KEY_PASSWORD -b android`
- [ ] **Step 3**：分别用 `-b` 设密码（**不要**用管道，`echo` 会带换行；Workflow 里解码前 `tr -d '\n'`）。
- [ ] **Step 4**：`gh run watch` 等 Actions 成功；`gh release view` 确认 tag、body 含 `versionCode=`、资产存在且可下载。
- [ ] **Step 5**：再推一个空 commit 验证版本号递增、自动更新检查能识别新版本。
- [ ] **Step 6: Commit**：`git commit -am "ci: auto release apk on push to main"`

### Task 6: 红米 K30 真机验证

**Files:** 无（验证任务）

- [ ] **Step 1**：从 GitHub Release 下载最新 APK，`adb -s 192.168.31.16:5555 push` 后 `su -c 'pm install -r /data/local/tmp/csmetro.apk'`（保留原数据/小组件）。
- [ ] **Step 2**：夜间（非运营时段）触发刷新：`adb shell am broadcast -n com.chenxiray.csmetrowidget/.MetroWidgetProvider -a com.chenxiray.csmetrowidget.ACTION_TAP --ei widget_id 8`，验证小组件显示「当前不在运营时间段」+ 底栏「更新于 HH:mm」，`shared_prefs` 里 `res_8_errorKind=outOfService`。
- [ ] **Step 3**：打开应用验证列表底部「检查更新（当前 v1.0.x）」，点按提示最新版；装低版本 APK 后验证「发现新版本 v…，点按下载安装」→ 下载 → 系统安装器 → 覆盖安装后版本号提升。
- [ ] **Step 4**：若在 6:00 后测试，确认运营时间内恢复显示到站时间与「第 1 班/第 2 班」标签。
