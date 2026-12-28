package com.chenxiray.csmetrowidget;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.CryptoException;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithID;
import org.bouncycastle.crypto.signers.SM2Signer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 长沙地铁「实时列车」接口客户端。
 * 签名规则复刻自 H5 包 index-B21DPmqj.js 的 Mo()/d0()：去 sign、key 小写排序、k=v&...、SM2 签名后 base64(DER)。
 */
public final class MetroApi {
    public static final String BASE_URL = "https://ets.hncsmtr.com";
    public static final String PRIVATE_KEY_B64 = "WeTNVJMrho4QVqL/zWHoxhjwjOU5ZAp29fzBicUHBpk=";
    public static final String PUBLIC_KEY_B64 = "BAPpkXzPuyIAaVGGBuEpDGoGoBcv/F5EGyswlTwR/RfpgXlA49ceNDvCRzsaCxcxfE+ITTcyGiNNpGTB5S45V54=";
    public static final String USER_ID = "1234567812345678";

    private static final String PATH_PREDICT = "/app/trainSchedule/predict";
    private static final String PATH_PARAM = "/accHandler/third-metroqr/param/get";
    private static final String PATH_STATIONS = "/accHandler/third-metroqr/stations/get";
    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int READ_TIMEOUT_MS = 4000;

    private static final char[] SEQ_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Gson GSON = new Gson();

    private MetroApi() {
    }

    /** 与 H5 Mo() 一致：排除 sign，key 按小写排序，k=v 用 & 连接；data 用 dataJson（null/空则跳过），空值跳过。 */
    public static String canonicalString(Map<String, Object> body, String dataJson) {
        List<String> keys = new ArrayList<>();
        for (String k : body.keySet()) {
            if (!"sign".equals(k)) {
                keys.add(k);
            }
        }
        keys.sort((a, b) -> a.toLowerCase(Locale.ROOT).compareTo(b.toLowerCase(Locale.ROOT)));
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            String val;
            if ("data".equals(k)) {
                val = dataJson;
            } else {
                Object v = body.get(k);
                val = v == null ? null : String.valueOf(v);
            }
            if (val == null || val.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(k).append('=').append(val);
        }
        return sb.toString();
    }

    /** SM2 签名（SM3withSM2，默认 userId），返回 base64(ASN.1 DER)。 */
    public static String sign(String text) {
        X9ECParameters x9 = GMNamedCurves.getByName("sm2p256v1");
        ECDomainParameters domain = new ECDomainParameters(x9.getCurve(), x9.getG(), x9.getN(), x9.getH());
        BigInteger d = new BigInteger(1, Base64.getDecoder().decode(PRIVATE_KEY_B64));
        ECPrivateKeyParameters priv = new ECPrivateKeyParameters(d, domain);
        SM2Signer signer = new SM2Signer();
        signer.init(true, new ParametersWithID(priv, USER_ID.getBytes(StandardCharsets.UTF_8)));
        byte[] msg = text.getBytes(StandardCharsets.UTF_8);
        signer.update(msg, 0, msg.length);
        try {
            return Base64.getEncoder().encodeToString(signer.generateSignature());
        } catch (CryptoException e) {
            throw new IllegalStateException("SM2 签名失败", e);
        }
    }

    /** 与 H5 f0() 一致：时间戳 + 6 位随机 [a-z0-9]。 */
    static String generateSequence(long nowMs) {
        StringBuilder sb = new StringBuilder().append(nowMs);
        for (int i = 0; i < 6; i++) {
            sb.append(SEQ_CHARS[RANDOM.nextInt(SEQ_CHARS.length)]);
        }
        return sb.toString();
    }

    /** 与 H5 u0() 一致：本地时区 yyyyMMddHHmmss。 */
    static String generateSendTms(long nowMs) {
        return new SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT).format(new Date(nowMs));
    }

    /** 构造带签名的完整请求体 JSON；业务参数嵌套在 data 字段（空则 data=""）。 */
    public static String buildRequestJson(Map<String, Object> dataPayload) {
        long now = System.currentTimeMillis();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", "01");
        body.put("servId", "00990000");
        body.put("sequence", generateSequence(now));
        body.put("sendTms", generateSendTms(now));
        body.put("phoneOS", "1");
        body.put("phoneOSVersion", "V1.0");
        body.put("signType", "01");
        body.put("sign", "");
        String dataJson = null;
        if (dataPayload == null || dataPayload.isEmpty()) {
            body.put("data", "");
        } else {
            Map<String, Object> data = new LinkedHashMap<>(dataPayload);
            body.put("data", data);
            dataJson = GSON.toJson(data);
        }
        body.put("sign", sign(canonicalString(body, dataJson)));
        return GSON.toJson(body);
    }

    /** 到站预测：direction 0 = 往 sequence 最大站，1 = 往最小站。 */
    public static PredictResult predict(String stationCode, int direction) throws ApiException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("stationId", stationCode);
        payload.put("direction", direction);
        String resp = httpPost(PATH_PREDICT, buildRequestJson(payload));
        JsonObject data = envelopeData(resp);
        PredictResult r = new PredictResult();
        r.firstArrivalTime = optString(data, "firstArrivalTime");
        r.secondArrivalTime = optString(data, "secondArrivalTime");
        r.firstMetroTime = optString(data, "firstMetroTime");
        r.lastMetroTime = optString(data, "lastMetroTime");
        r.tips = optString(data, "tips");
        r.versionNo = optString(data, "versionNo");
        return r;
    }

    public static String fetchStationVersion() throws ApiException {
        String resp = httpPost(PATH_PARAM, buildRequestJson(new LinkedHashMap<>()));
        return optString(envelopeData(resp), "stationVersion");
    }

    public static String fetchStationsJson(String stationVersion) throws ApiException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("paramStationVersion", stationVersion);
        return httpPost(PATH_STATIONS, buildRequestJson(payload));
    }

    public static List<Line> fetchStations(String stationVersion) throws ApiException {
        return parseStations(fetchStationsJson(stationVersion));
    }

    /** 解析站点响应；每条线路的 stations 按 sequence 数值升序排序。 */
    public static List<Line> parseStations(String stationsResponseJson) throws ApiException {
        JsonObject data = envelopeData(stationsResponseJson);
        List<Line> lines = new ArrayList<>();
        JsonElement linesEl = data.get("lines");
        if (linesEl == null || !linesEl.isJsonArray()) {
            return lines;
        }
        for (JsonElement el : linesEl.getAsJsonArray()) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject lo = el.getAsJsonObject();
            Line line = new Line();
            line.code = optString(lo, "lineCode");
            line.name = optString(lo, "lineName");
            line.stations = new ArrayList<>();
            JsonElement stationsEl = lo.get("stations");
            if (stationsEl != null && stationsEl.isJsonArray()) {
                for (JsonElement se : stationsEl.getAsJsonArray()) {
                    if (!se.isJsonObject()) {
                        continue;
                    }
                    JsonObject so = se.getAsJsonObject();
                    Station st = new Station();
                    st.code = optString(so, "stationCode");
                    st.name = optString(so, "stationName");
                    st.status = optString(so, "status");
                    st.sequence = parseIntOrZero(optString(so, "sequence"));
                    line.stations.add(st);
                }
            }
            line.stations.sort((a, b) -> Integer.compare(a.sequence, b.sequence));
            lines.add(line);
        }
        return lines;
    }

    private static String httpPost(String path, String bodyJson) throws ApiException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(BASE_URL + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            byte[] out = bodyJson.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(out);
            }
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (is == null) {
                throw new ApiException("HTTP " + code);
            }
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            try (InputStream in = is) {
                while ((n = in.read(b)) > 0) {
                    buf.write(b, 0, n);
                }
            }
            return buf.toString("UTF-8");
        } catch (IOException e) {
            throw new ApiException("网络异常: " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static JsonObject envelopeData(String respJson) throws ApiException {
        JsonObject root;
        try {
            root = JsonParser.parseString(respJson).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new ApiException("响应解析失败");
        }
        String code = optString(root, "code");
        if (!"0000".equals(code)) {
            String message = optString(root, "message");
            boolean oos = isOutOfServiceMessage(message);
            throw new ApiException(message.isEmpty() ? "接口失败(" + code + ")" : message, oos);
        }
        JsonElement data = root.get("data");
        if (data == null || data.isJsonNull()) {
            return new JsonObject();
        }
        if (data.isJsonPrimitive() && data.getAsJsonPrimitive().isString()) {
            String s = data.getAsString();
            if (s.isEmpty()) {
                return new JsonObject();
            }
            try {
                data = JsonParser.parseString(s);
            } catch (RuntimeException e) {
                throw new ApiException("响应解析失败");
            }
        }
        return data.isJsonObject() ? data.getAsJsonObject() : new JsonObject();
    }

    /** 服务端在非运营时段返回的业务错误文案（如「今日运营已结束」），不是真正的失败。 */
    static boolean isOutOfServiceMessage(String message) {
        if (message == null || message.isEmpty()) {
            return false;
        }
        return message.contains("运营已结束")
                || message.contains("不在运营时间")
                || message.contains("非运营时间");
    }

    private static String optString(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static int parseIntOrZero(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    public static final class Station {
        public String code;
        public String name;
        public String status;
        public int sequence;
    }

    public static final class Line {
        public String code;
        public String name;
        public List<Station> stations;

        /** direction 0 → sequence 最大站；1 → sequence 最小站。 */
        public String terminusName(int direction) {
            if (stations == null || stations.isEmpty()) {
                return "";
            }
            return direction == 0 ? stations.get(stations.size() - 1).name : stations.get(0).name;
        }
    }

    public static final class PredictResult {
        public String firstArrivalTime;
        public String secondArrivalTime;
        public String firstMetroTime;
        public String lastMetroTime;
        public String tips;
        public String versionNo;
    }

    public static class ApiException extends Exception {
        public final boolean outOfService;

        public ApiException(String message) {
            this(message, false);
        }

        public ApiException(String message, boolean outOfService) {
            super(message);
            this.outOfService = outOfService;
        }
    }
}
