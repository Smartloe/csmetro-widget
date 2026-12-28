package com.chenxiray.csmetrowidget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 组件配置向导（选线路 → 选站点 → 选方向）与已添加组件列表。
 * 添加组件时由桌面以 ACTION_APPWIDGET_CONFIGURE 启动；从桌面图标打开时显示组件列表。
 */
public class MainActivity extends Activity {
    private static final int STEP_LINE = 0;
    private static final int STEP_STATION = 1;
    private static final int STEP_DIRECTION = 2;
    private static final String CHECK_UPDATE = "check_update";
    private static final long UPDATE_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000;

    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private boolean fromConfigure;
    private boolean editing;
    private int step = STEP_LINE;

    private List<MetroApi.Line> lines = new ArrayList<>();
    private String selectedLineCode;
    private String selectedStationCode;

    private TextView titleView;
    private TextView hintView;
    private ListView listView;
    private final List<Row> rows = new ArrayList<>();
    private RowAdapter adapter;
    private Updater.ReleaseInfo updateInfo;
    private File pendingInstallApk;
    private boolean downloading;

    private static final class Row {
        String text;
        final Object data;
        final boolean enabled;

        Row(String text, Object data, boolean enabled) {
            this.text = text;
            this.data = data;
            this.enabled = enabled;
        }
    }

    private final class RowAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView tv;
            if (convertView instanceof TextView) {
                tv = (TextView) convertView;
            } else {
                tv = new TextView(MainActivity.this);
                tv.setTextSize(17);
                int ph = dp(16);
                int pv = dp(14);
                tv.setPadding(ph, pv, ph, pv);
                tv.setGravity(Gravity.CENTER_VERTICAL);
            }
            Row row = rows.get(position);
            tv.setText(row.text);
            tv.setTextColor(row.enabled ? 0xFF1B1D21 : 0xFFBDBDBD);
            return tv;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        fromConfigure = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE.equals(intent.getAction());
        if (fromConfigure) {
            setResult(RESULT_CANCELED);
        }
        buildUi();
        lines = StationRepository.loadCached(this);
        if (fromConfigure) {
            editing = true;
            step = STEP_LINE;
            prefillFromExistingConfig();
            renderCurrentStep();
        } else {
            renderListMode();
            autoCheckIfDue();
        }
        refreshStationsAsync();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(0xFFF7F8FA);

        titleView = new TextView(this);
        titleView.setTextSize(20);
        titleView.setTextColor(0xFFCC0000);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);

        hintView = new TextView(this);
        hintView.setTextSize(13);
        hintView.setTextColor(0xFF666666);
        hintView.setPadding(0, dp(6), 0, dp(10));

        listView = new ListView(this);
        listView.setBackgroundColor(Color.TRANSPARENT);
        listView.setDivider(null);
        listView.setDividerHeight(0);

        adapter = new RowAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> onRowClick(position));

        root.addView(titleView);
        root.addView(hintView);
        root.addView(listView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void refreshStationsAsync() {
        new Thread(() -> {
            try {
                final List<MetroApi.Line> fresh = StationRepository.fetchAndCache(MainActivity.this);
                runOnUiThread(() -> {
                    if (isFinishing() || fresh == null || fresh.isEmpty()) {
                        return;
                    }
                    lines = fresh;
                    if (editing) {
                        renderCurrentStep();
                    }
                });
            } catch (Exception ignored) {
                // 离线：继续使用缓存 / 离线兜底站点表
            }
        }, "stations-refresh").start();
    }

    private void prefillFromExistingConfig() {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return;
        }
        WidgetConfig cfg = ConfigStore.getConfig(this, widgetId);
        if (cfg != null) {
            selectedLineCode = cfg.lineCode;
            selectedStationCode = cfg.stationCode;
        }
    }

    private MetroApi.Line currentLine() {
        if (selectedLineCode == null) {
            return null;
        }
        for (MetroApi.Line line : lines) {
            if (selectedLineCode.equals(line.code)) {
                return line;
            }
        }
        return null;
    }

    private MetroApi.Station currentStation(MetroApi.Line line) {
        if (line == null || line.stations == null || selectedStationCode == null) {
            return null;
        }
        for (MetroApi.Station st : line.stations) {
            if (selectedStationCode.equals(st.code)) {
                return st;
            }
        }
        return null;
    }

    private void renderListMode() {
        editing = false;
        titleView.setText("长沙地铁到站");
        hintView.setText("在桌面长按空白处 → 添加小部件 → 长沙地铁到站。\n点击下方已添加的组件可重新选择线路、站点和方向。");
        rows.clear();
        int[] live = AppWidgetManager.getInstance(this)
                .getAppWidgetIds(new ComponentName(this, MetroWidgetProvider.class));
        int[] ids = ConfigStore.configuredWidgetIds(this);
        for (int id : ids) {
            if (!isLive(live, id)) {
                continue;
            }
            WidgetConfig cfg = ConfigStore.getConfig(this, id);
            if (cfg == null) {
                continue;
            }
            String text = cfg.lineName + " · " + cfg.stationName + " · 往 " + cfg.terminusName;
            rows.add(new Row(text, id, true));
        }
        if (rows.isEmpty()) {
            rows.add(new Row("还没有添加小组件", null, false));
        }
        if (updateInfo != null) {
            rows.add(0, new Row("发现新版本 v" + updateInfo.versionName + "，点按下载安装", updateInfo, true));
        }
        rows.add(new Row("检查更新（当前 v" + Updater.installedVersionName(this) + "）", CHECK_UPDATE, true));
        adapter.notifyDataSetChanged();
    }

    private void autoCheckIfDue() {
        long last = ConfigStore.getUpdaterLastCheckMs(this);
        if (System.currentTimeMillis() - last > UPDATE_CHECK_INTERVAL_MS) {
            checkForUpdate(false);
        }
    }

    private void checkForUpdate(boolean manual) {
        if (manual && hintView != null) {
            hintView.setText("正在检查更新…");
        }
        ConfigStore.setUpdaterLastCheckMs(this, System.currentTimeMillis());
        Updater.checkAsync(this, info -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            updateInfo = info;
            if (editing || fromConfigure) {
                return;
            }
            renderListMode();
            if (info != null) {
                hintView.setText("发现新版本 v" + info.versionName);
            } else if (manual) {
                hintView.setText("当前已是最新版本");
            }
        });
    }

    private void setUpdateRowText(String text) {
        for (Row r : rows) {
            if (r.data instanceof Updater.ReleaseInfo) {
                r.text = text;
                adapter.notifyDataSetChanged();
                return;
            }
        }
    }

    private void startDownload(Updater.ReleaseInfo info) {
        if (downloading) {
            return;
        }
        downloading = true;
        setUpdateRowText("正在下载更新…");
        final File dest = new File(getCacheDir(), "update.apk");
        new Thread(() -> {
            final boolean ok = Updater.download(info.apkUrl, dest);
            runOnUiThread(() -> {
                downloading = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (!ok) {
                    setUpdateRowText("下载失败，点按重试");
                    return;
                }
                installDownloaded(dest);
            });
        }, "metro-update-download").start();
    }

    private void installDownloaded(File apk) {
        android.util.Log.i("Updater", "installDownloaded canInstall="
                + getPackageManager().canRequestPackageInstalls() + " exists=" + apk.exists());
        if (!getPackageManager().canRequestPackageInstalls()) {
            pendingInstallApk = apk;
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                pendingInstallApk = null;
                Updater.install(this, apk);
            }
            return;
        }
        pendingInstallApk = null;
        Updater.install(this, apk);
    }

    private void renderCurrentStep() {
        if (step == STEP_STATION) {
            MetroApi.Line line = currentLine();
            if (line == null) {
                step = STEP_LINE;
            } else {
                renderStationStep(line);
                return;
            }
        }
        if (step == STEP_DIRECTION) {
            MetroApi.Line line = currentLine();
            MetroApi.Station station = currentStation(line);
            if (line == null || station == null) {
                step = STEP_STATION;
                renderCurrentStep();
                return;
            }
            renderDirectionStep(line, station);
            return;
        }
        renderLineStep();
    }

    private void renderLineStep() {
        editing = true;
        step = STEP_LINE;
        titleView.setText("选择线路");
        hintView.setText("选择要显示的线路（当前已选线路带 ✓）");
        rows.clear();
        for (MetroApi.Line line : lines) {
            String text = line.name + (line.code.equals(selectedLineCode) ? "  ✓" : "");
            rows.add(new Row(text, line, true));
        }
        adapter.notifyDataSetChanged();
    }

    private void renderStationStep(MetroApi.Line line) {
        editing = true;
        step = STEP_STATION;
        titleView.setText("选择站点 · " + line.name);
        hintView.setText("选择要查看的站点（停用站点不可选）");
        rows.clear();
        for (MetroApi.Station st : line.stations) {
            boolean enabled = "1".equals(st.status);
            String text = st.name + (enabled && st.code.equals(selectedStationCode) ? "  ✓" : "");
            rows.add(new Row(text, st, enabled));
        }
        adapter.notifyDataSetChanged();
    }

    private void renderDirectionStep(MetroApi.Line line, MetroApi.Station station) {
        editing = true;
        step = STEP_DIRECTION;
        titleView.setText("选择方向 · " + station.name);
        hintView.setText("选择列车开往的终点站方向");
        rows.clear();
        rows.add(new Row("往 " + line.terminusName(0), 0, true));
        rows.add(new Row("往 " + line.terminusName(1), 1, true));
        adapter.notifyDataSetChanged();
    }

    private void onRowClick(int position) {
        if (position < 0 || position >= rows.size()) {
            return;
        }
        Row row = rows.get(position);
        if (!row.enabled) {
            return;
        }
        if (!editing) {
            if (row.data instanceof Updater.ReleaseInfo) {
                startDownload((Updater.ReleaseInfo) row.data);
                return;
            }
            if (CHECK_UPDATE.equals(row.data)) {
                checkForUpdate(true);
                return;
            }
            widgetId = (Integer) row.data;
            editing = true;
            step = STEP_LINE;
            selectedLineCode = null;
            selectedStationCode = null;
            prefillFromExistingConfig();
            renderCurrentStep();
            return;
        }
        if (step == STEP_LINE) {
            MetroApi.Line line = (MetroApi.Line) row.data;
            selectedLineCode = line.code;
            selectedStationCode = null;
            renderStationStep(line);
        } else if (step == STEP_STATION) {
            MetroApi.Station st = (MetroApi.Station) row.data;
            selectedStationCode = st.code;
            step = STEP_DIRECTION;
            renderCurrentStep();
        } else {
            saveAndFinish((Integer) row.data);
        }
    }

    private void saveAndFinish(int direction) {
        MetroApi.Line line = currentLine();
        MetroApi.Station station = currentStation(line);
        if (line == null || station == null) {
            return;
        }
        int[] live = AppWidgetManager.getInstance(this)
                .getAppWidgetIds(new ComponentName(this, MetroWidgetProvider.class));
        if (!isLive(live, widgetId)) {
            // 组件已被删除或 id 无效：不写入幽灵配置
            finish();
            return;
        }
        WidgetConfig cfg = new WidgetConfig();
        cfg.lineCode = line.code;
        cfg.lineName = line.name;
        cfg.stationCode = station.code;
        cfg.stationName = station.name;
        cfg.direction = direction;
        cfg.terminusName = line.terminusName(direction);
        ConfigStore.saveConfig(this, widgetId, cfg);
        MetroWidgetProvider.requestRefresh(this, widgetId);
        if (fromConfigure) {
            Intent result = new Intent();
            result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            setResult(RESULT_OK, result);
        }
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!editing && !fromConfigure) {
            renderListMode();
        }
        if (pendingInstallApk != null && pendingInstallApk.exists()
                && getPackageManager().canRequestPackageInstalls()) {
            File apk = pendingInstallApk;
            pendingInstallApk = null;
            Updater.install(this, apk);
        }
    }

    private static boolean isLive(int[] live, int id) {
        if (live == null) {
            return false;
        }
        for (int x : live) {
            if (x == id) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onBackPressed() {
        if (editing) {
            if (step == STEP_DIRECTION) {
                step = STEP_STATION;
                renderCurrentStep();
                return;
            }
            if (step == STEP_STATION) {
                step = STEP_LINE;
                renderCurrentStep();
                return;
            }
            if (!fromConfigure) {
                renderListMode();
                return;
            }
        }
        super.onBackPressed();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
