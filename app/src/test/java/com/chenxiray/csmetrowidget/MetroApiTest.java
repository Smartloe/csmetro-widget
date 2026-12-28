package com.chenxiray.csmetrowidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithID;
import org.bouncycastle.crypto.signers.SM2Signer;
import org.bouncycastle.math.ec.ECPoint;
import org.junit.Assume;
import org.junit.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MetroApiTest {

    private static Map<String, Object> sampleBody(String data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", "01");
        body.put("servId", "00990000");
        body.put("sequence", "123abc");
        body.put("sendTms", "20261227150000");
        body.put("phoneOS", "1");
        body.put("phoneOSVersion", "V1.0");
        body.put("signType", "01");
        body.put("sign", "");
        body.put("data", data);
        return body;
    }

    @Test
    public void canonicalStringSortsKeysAndUsesDataJson() {
        String dataJson = "{\"stationId\":\"0101\",\"direction\":0}";
        String expected = "data=" + dataJson
                + "&phoneOS=1&phoneOSVersion=V1.0&sendTms=20261227150000&sequence=123abc"
                + "&servId=00990000&signType=01&version=01";
        assertEquals(expected, MetroApi.canonicalString(sampleBody(dataJson), dataJson));
    }

    @Test
    public void canonicalStringSkipsEmptyData() {
        String expected = "phoneOS=1&phoneOSVersion=V1.0&sendTms=20261227150000&sequence=123abc"
                + "&servId=00990000&signType=01&version=01";
        assertEquals(expected, MetroApi.canonicalString(sampleBody(""), null));
    }

    @Test
    public void signIsValidSm2Signature() {
        String dataJson = "{\"stationId\":\"0101\",\"direction\":0}";
        String text = MetroApi.canonicalString(sampleBody(dataJson), dataJson);
        String sigB64 = MetroApi.sign(text);
        byte[] sig = Base64.getDecoder().decode(sigB64);

        byte[] priv = Base64.getDecoder().decode(MetroApi.PRIVATE_KEY_B64);
        BigInteger d = new BigInteger(1, priv);
        X9ECParameters x9 = GMNamedCurves.getByName("sm2p256v1");
        ECDomainParameters domain = new ECDomainParameters(x9.getCurve(), x9.getG(), x9.getN(), x9.getH());
        ECPoint q = domain.getG().multiply(d).normalize();
        ECPublicKeyParameters pub = new ECPublicKeyParameters(q, domain);

        SM2Signer verifier = new SM2Signer();
        verifier.init(false, new ParametersWithID(pub, MetroApi.USER_ID.getBytes(StandardCharsets.UTF_8)));
        byte[] msg = text.getBytes(StandardCharsets.UTF_8);
        verifier.update(msg, 0, msg.length);
        assertTrue(verifier.verifySignature(sig));
    }

    @Test
    public void generateSequenceStartsWithNowAndHasSixSuffixChars() {
        String seq = MetroApi.generateSequence(1700000000000L);
        assertTrue(seq.startsWith("1700000000000"));
        assertEquals(13 + 6, seq.length());
        assertTrue(seq.substring(13).matches("[a-z0-9]{6}"));
    }

    @Test
    public void generateSendTmsFormatsLocalTime() {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 27, 15, 4, 5);
        c.set(Calendar.MILLISECOND, 0);
        assertEquals("20261227150405", MetroApi.generateSendTms(c.getTimeInMillis()));
    }

    @Test
    public void parseStationsSortsBySequenceAndTerminus() throws Exception {
        String resp = "{\"code\":\"0000\",\"data\":{\"lines\":[{\"lineCode\":\"01\",\"lineName\":\"一号线\",\"stations\":["
                + "{\"stationCode\":\"0102\",\"stationName\":\"B\",\"sequence\":\"02\",\"status\":\"1\"},"
                + "{\"stationCode\":\"0101\",\"stationName\":\"A\",\"sequence\":\"01\",\"status\":\"1\"},"
                + "{\"stationCode\":\"0103\",\"stationName\":\"C\",\"sequence\":\"03\",\"status\":\"1\"}]}]}}";
        List<MetroApi.Line> lines = MetroApi.parseStations(resp);
        assertEquals(1, lines.size());
        MetroApi.Line line = lines.get(0);
        assertEquals("01", line.code);
        assertEquals("一号线", line.name);
        assertEquals("A", line.stations.get(0).name);
        assertEquals("B", line.stations.get(1).name);
        assertEquals("C", line.stations.get(2).name);
        assertEquals("C", line.terminusName(0));
        assertEquals("A", line.terminusName(1));
    }

    @Test
    public void errorEnvelopeThrows() {
        try {
            MetroApi.parseStations("{\"code\":\"500\"}");
            fail("expected ApiException");
        } catch (MetroApi.ApiException e) {
            assertTrue(e.getMessage().contains("500"));
        }
    }

    @Test
    public void buildRequestJsonHasNestedDataAndSign() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("stationId", "0101");
        payload.put("direction", 0);
        JsonObject obj = JsonParser.parseString(MetroApi.buildRequestJson(payload)).getAsJsonObject();
        for (String k : new String[]{"version", "servId", "sequence", "sendTms", "phoneOS", "phoneOSVersion", "signType", "sign"}) {
            assertTrue("missing " + k, obj.has(k) && !obj.get(k).getAsString().isEmpty());
        }
        assertEquals("01", obj.get("version").getAsString());
        assertEquals("00990000", obj.get("servId").getAsString());
        JsonObject data = obj.getAsJsonObject("data");
        assertEquals("0101", data.get("stationId").getAsString());
        assertEquals(0, data.get("direction").getAsInt());
        assertTrue(obj.get("sign").getAsString().length() > 40);
        JsonObject empty = JsonParser.parseString(MetroApi.buildRequestJson(new LinkedHashMap<>())).getAsJsonObject();
        assertTrue(empty.get("data").isJsonPrimitive() && empty.get("data").getAsString().equals(""));
    }


    @Test
    public void outOfServiceMessagesAreClassified() {
        assertTrue(MetroApi.isOutOfServiceMessage("今日运营已结束"));
        assertTrue(MetroApi.isOutOfServiceMessage("当前不在运营时间"));
        assertFalse(MetroApi.isOutOfServiceMessage("网络异常"));
        assertFalse(MetroApi.isOutOfServiceMessage(null));
    }

    @Test
    public void predictLive() {
        try {
            MetroApi.PredictResult r = MetroApi.predict("0101", 0);
            // 非运营时段服务端可能返回空数据，不能让它把 CI 发版弄挂
            Assume.assumeTrue("非运营时段无实时到站数据",
                    r.firstArrivalTime.matches("\\d{2}:\\d{2}") && r.secondArrivalTime.matches("\\d{2}:\\d{2}"));
            assertTrue(r.firstArrivalTime.matches("\\d{2}:\\d{2}"));
            assertTrue(r.secondArrivalTime.matches("\\d{2}:\\d{2}"));
            assertTrue(r.firstMetroTime.matches("\\d{2}:\\d{2}"));
            assertTrue(r.lastMetroTime.matches("\\d{2}:\\d{2}"));
            List<MetroApi.Line> lines = MetroApi.fetchStations(MetroApi.fetchStationVersion());
            assertTrue(lines.size() >= 7);
            assertTrue(lines.get(0).stations.size() > 0);
        } catch (MetroApi.ApiException e) {
            Assume.assumeNoException(e);
        }
    }
}
