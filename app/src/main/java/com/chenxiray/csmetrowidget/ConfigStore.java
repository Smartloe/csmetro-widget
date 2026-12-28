package com.chenxiray.csmetrowidget;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 小组件配置、缓存结果与站点表的本地存储（SharedPreferences，key 按 widgetId 隔离）。 */
public final class ConfigStore {
    private static final String PREFS = "metro_widget";
    private static final String KEY_STATIONS_JSON = "stations_json";
    private static final String KEY_UPDATER_LAST_CHECK_MS = "updater_last_check_ms";
    private static final String KEY_UPDATER_INFO = "updater_info";

    private ConfigStore() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String cfgKey(int id, String suffix) {
        return "cfg_" + id + "_" + suffix;
    }

    private static String resKey(int id, String suffix) {
        return "res_" + id + "_" + suffix;
    }

    private static final String[] RES_SUFFIXES = {
            "firstArrival", "secondArrival", "firstMetro", "lastMetro", "versionNo",
            "updatedLabel", "updatedAtMs", "error", "errorKind", "stationCode", "direction"
    };

    private static void clearResult(SharedPreferences.Editor e, int widgetId) {
        for (String suffix : RES_SUFFIXES) {
            e.remove(resKey(widgetId, suffix));
        }
    }

    public static void saveConfig(Context ctx, int widgetId, WidgetConfig cfg) {
        SharedPreferences.Editor e = prefs(ctx).edit();
        e.putString(cfgKey(widgetId, "lineCode"), cfg.lineCode);
        e.putString(cfgKey(widgetId, "lineName"), cfg.lineName);
        e.putString(cfgKey(widgetId, "stationCode"), cfg.stationCode);
        e.putString(cfgKey(widgetId, "stationName"), cfg.stationName);
        e.putInt(cfgKey(widgetId, "direction"), cfg.direction);
        e.putString(cfgKey(widgetId, "terminus"), cfg.terminusName);
        clearResult(e, widgetId);
        e.apply();
    }

    public static WidgetConfig getConfig(Context ctx, int widgetId) {
        SharedPreferences p = prefs(ctx);
        String stationCode = p.getString(cfgKey(widgetId, "stationCode"), "");
        if (stationCode == null || stationCode.isEmpty()) {
            return null;
        }
        WidgetConfig c = new WidgetConfig();
        c.lineCode = p.getString(cfgKey(widgetId, "lineCode"), "");
        c.lineName = p.getString(cfgKey(widgetId, "lineName"), "");
        c.stationCode = stationCode;
        c.stationName = p.getString(cfgKey(widgetId, "stationName"), "");
        c.direction = p.getInt(cfgKey(widgetId, "direction"), 0);
        c.terminusName = p.getString(cfgKey(widgetId, "terminus"), "");
        return c;
    }

    public static void removeConfig(Context ctx, int widgetId) {
        SharedPreferences p = prefs(ctx);
        SharedPreferences.Editor e = p.edit();
        String cfgPrefix = "cfg_" + widgetId + "_";
        String resPrefix = "res_" + widgetId + "_";
        for (String k : p.getAll().keySet()) {
            if (k.startsWith(cfgPrefix) || k.startsWith(resPrefix)) {
                e.remove(k);
            }
        }
        e.apply();
    }

    public static int[] configuredWidgetIds(Context ctx) {
        List<Integer> ids = new ArrayList<>();
        String suffix = "_stationCode";
        for (String k : prefs(ctx).getAll().keySet()) {
            if (k.startsWith("cfg_") && k.endsWith(suffix)) {
                String mid = k.substring("cfg_".length(), k.length() - suffix.length());
                try {
                    ids.add(Integer.parseInt(mid));
                } catch (NumberFormatException ignored) {
                    // not a widget id key
                }
            }
        }
        Collections.sort(ids);
        int[] out = new int[ids.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ids.get(i);
        }
        return out;
    }

    public static void saveSuccess(Context ctx, int widgetId, MetroApi.PredictResult r,
                                   String updatedLabel, long updatedAtMs) {
        WidgetConfig cfg = getConfig(ctx, widgetId);
        if (cfg == null) {
            return;
        }
        SharedPreferences.Editor e = prefs(ctx).edit();
        e.putString(resKey(widgetId, "firstArrival"), r.firstArrivalTime);
        e.putString(resKey(widgetId, "secondArrival"), r.secondArrivalTime);
        e.putString(resKey(widgetId, "firstMetro"), r.firstMetroTime);
        e.putString(resKey(widgetId, "lastMetro"), r.lastMetroTime);
        e.putString(resKey(widgetId, "versionNo"), r.versionNo);
        e.putString(resKey(widgetId, "updatedLabel"), updatedLabel);
        e.putLong(resKey(widgetId, "updatedAtMs"), updatedAtMs);
        e.putString(resKey(widgetId, "stationCode"), cfg.stationCode);
        e.putInt(resKey(widgetId, "direction"), cfg.direction);
        e.remove(resKey(widgetId, "error"));
        e.remove(resKey(widgetId, "errorKind"));
        e.apply();
    }

    /** 失败时只更新时间与错误信息，保留上一次成功的到站时间。 */
    public static void saveError(Context ctx, int widgetId, String message,
                                 String updatedLabel, long updatedAtMs, boolean outOfService) {
        if (getConfig(ctx, widgetId) == null) {
            return;
        }
        SharedPreferences.Editor e = prefs(ctx).edit();
        e.putString(resKey(widgetId, "updatedLabel"), updatedLabel);
        e.putLong(resKey(widgetId, "updatedAtMs"), updatedAtMs);
        e.putString(resKey(widgetId, "error"), message == null ? "" : message);
        e.putString(resKey(widgetId, "errorKind"), outOfService ? "outOfService" : "error");
        e.apply();
    }

    public static StoredResult getResult(Context ctx, int widgetId) {
        SharedPreferences p = prefs(ctx);
        StoredResult r = new StoredResult();
        r.firstArrivalTime = p.getString(resKey(widgetId, "firstArrival"), null);
        r.secondArrivalTime = p.getString(resKey(widgetId, "secondArrival"), null);
        r.firstMetroTime = p.getString(resKey(widgetId, "firstMetro"), null);
        r.lastMetroTime = p.getString(resKey(widgetId, "lastMetro"), null);
        r.versionNo = p.getString(resKey(widgetId, "versionNo"), null);
        r.updatedLabel = p.getString(resKey(widgetId, "updatedLabel"), null);
        r.updatedAtMs = p.getLong(resKey(widgetId, "updatedAtMs"), 0L);
        r.error = p.getString(resKey(widgetId, "error"), null);
        r.outOfService = "outOfService".equals(p.getString(resKey(widgetId, "errorKind"), null));
        r.stationCode = p.getString(resKey(widgetId, "stationCode"), null);
        r.direction = p.getInt(resKey(widgetId, "direction"), 0);
        WidgetConfig cfg = getConfig(ctx, widgetId);
        if (cfg != null && r.stationCode != null
                && (!r.stationCode.equals(cfg.stationCode) || r.direction != cfg.direction)) {
            return null;
        }
        return r;
    }

    public static void saveStationsJson(Context ctx, String json) {
        prefs(ctx).edit().putString(KEY_STATIONS_JSON, json).apply();
    }

    public static String getStationsJson(Context ctx) {
        return prefs(ctx).getString(KEY_STATIONS_JSON, null);
    }

    public static long getUpdaterLastCheckMs(Context ctx) {
        return prefs(ctx).getLong(KEY_UPDATER_LAST_CHECK_MS, 0L);
    }

    public static void setUpdaterLastCheckMs(Context ctx, long ms) {
        prefs(ctx).edit().putLong(KEY_UPDATER_LAST_CHECK_MS, ms).apply();
    }

    public static String getUpdaterInfo(Context ctx) {
        return prefs(ctx).getString(KEY_UPDATER_INFO, null);
    }

    public static void setUpdaterInfo(Context ctx, String info) {
        prefs(ctx).edit().putString(KEY_UPDATER_INFO, info).apply();
    }
}
