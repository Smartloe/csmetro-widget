package com.chenxiray.csmetrowidget;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** 站点表仓库：优先本地缓存，其次打包的离线兜底表；联网时用服务端结果刷新并缓存。 */
public final class StationRepository {
    private StationRepository() {
    }

    public static List<MetroApi.Line> loadCached(Context ctx) {
        String cached = ConfigStore.getStationsJson(ctx);
        if (cached != null) {
            List<MetroApi.Line> lines = tryParse(cached);
            if (!lines.isEmpty()) {
                return lines;
            }
        }
        return tryParse(readRaw(ctx));
    }

    public static List<MetroApi.Line> fetchAndCache(Context ctx) throws MetroApi.ApiException {
        String version = MetroApi.fetchStationVersion();
        String json = MetroApi.fetchStationsJson(version);
        List<MetroApi.Line> lines = MetroApi.parseStations(json);
        if (lines.isEmpty()) {
            throw new MetroApi.ApiException("站点表为空");
        }
        ConfigStore.saveStationsJson(ctx, json);
        return lines;
    }

    private static List<MetroApi.Line> tryParse(String json) {
        if (json == null || json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return MetroApi.parseStations(json);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private static String readRaw(Context ctx) {
        try (InputStream in = ctx.getResources().openRawResource(R.raw.stations_fallback)) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) {
                buf.write(b, 0, n);
            }
            return buf.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }
}
