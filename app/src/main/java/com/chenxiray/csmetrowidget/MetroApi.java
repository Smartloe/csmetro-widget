package com.chenxiray.csmetrowidget;

import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.CryptoException;
import org.bouncycastle.crypto.params.ParametersWithID;
import org.bouncycastle.crypto.signers.SM2Signer;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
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

    private static final char[] SEQ_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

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
}
