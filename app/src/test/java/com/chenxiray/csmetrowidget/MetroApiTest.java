package com.chenxiray.csmetrowidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithID;
import org.bouncycastle.crypto.signers.SM2Signer;
import org.bouncycastle.math.ec.ECPoint;
import org.junit.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Calendar;
import java.util.LinkedHashMap;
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
}
