package com.example.anime.manga.network;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import okhttp3.HttpUrl;

/**
 * MangaFire public frontend request format (not an account credential).
 * Protocol constants and stage transform adapted from keiyoushi/extensions-source VrfSigner.kt.
 * https://github.com/keiyoushi/extensions-source/tree/main/src/all/mangafire
 * Apache-2.0; full license and attribution are bundled in assets/manga/licenses/.
 * This Java adaptation neither solves challenges nor grants access to protected accounts.
 */
final class MangaFireRequestSigner {
    private static final byte[] TABLE1 = Base64.getDecoder().decode("yINlmUNho8VYJT+ibTIP+9ESiULpVEtMOoD6U6lRE0R/xwXo/Xp9NrUgC4cw/Lmo33vUyjUE40kUoEWIr/fxfNNcq2s79ShQ5NhNrFnJ4hXPwOu/SuXzIbuTQKGFvfm08E9jvCfqAtoDqvQq3dVWPQFmJjgvkISBeXY3BgANR+yVnjGbcxZ47d6kLNfZPIayTq3/YGySb1KuVZodWp/WGNAO5pfMcpaK53Hhs0allBszaMaxuouOwdxbwgxIw6YunSsXjI05Yi0j9j4eHKfSXR8Ifo/Od+8iamRfCXTyvm7NGRGYdcQ0ywcK/u6RXhrbcCm4t2eCtrDgQVecJGkQ+A==");
    private static final byte[] KEY1 = Base64.getDecoder().decode("0Ec58JOY3uBzJK9m3zqIOpdlF7UFiax9DmA=");
    private static final byte[] TABLE2 = Base64.getDecoder().decode("IUFltCxD3Oc2cwCgkJffthaOg9cgPUb0LgW6H/VtfcF0kc5F25t+aWj6JH9VOhOaY0rAFdUxlDnl5BLNvwEJvQtP5qcw7vdb/K+chnbwnspSHT8mz5lqwz41TezG0hkO06FTjJZhsyNuFLDpD2ZZxQj/QIRcF90zpmQ7Byu483WsQqUE0C342HL+JXngRB6fRzxRyVTaKu83h7UYTJ0QMt6ixFh6S3F8gqkKwrGTL3jHNBsD45UnifK8+RGtishQV2K3rujLKEkiZxpr2dYcudFW4oFsDKhad3CLBvuyTqsCo4B7mL5IKQ1vXo/MOOvq1I1d8ar9X6Ttu5KF4fZgiA==");
    private static final byte[] KEY2 = Base64.getDecoder().decode("AAdjb1iPY8CiDmq9H34tKTBF8a3oDQ==");
    private static final byte[] TABLE3 = Base64.getDecoder().decode("NQHlu1/wVO5EmkwQymF810qqY2xG1k2obcas4Z9mCsPEIFl9pRIjFxbJ7ybMHbBckT5Ton85E0FOeHezbh/mjlEYpmpnlXOS8dgrqeq2KfxImTh1YK9y0PeMNhzA1OQzSY9brYOJq/l2QnE/hwOeZIhPixVSKIUlDb5vLcH6RWKxkIEMuP0bDwIqQ71AJJaEaMJL7A6YtyIwoRT+L5v4aZzodN/0+3nOGsfblFjgxSfPzVDjNFeNl5P26+kEC/8AHgdrpAbt3hHz3HrRN1Y6e+JHgF7ncFWnoF0y3THL1S71WgWGCa6KtSzTCCG58n68nTyj2T3Sshk7utqCtMi/ZQ==");
    private static final byte[] KEY3 = Base64.getDecoder().decode("DELOJgPsVaCcblDtTGMdHzM=");
    private static final byte[][] TABLES = {TABLE1, TABLE2, TABLE3};
    private static final byte[][] KEYS = {KEY1, KEY2, KEY3};
    private static final int[] INITIAL = {0x5A, 0x35, 0xBA};
    private MangaFireRequestSigner() {}
    static HttpUrl signed(HttpUrl url) {
        List<String[]> parameters = new ArrayList<>();
        for (int i = 0; i < url.querySize(); i++) {
            if (!"vrf".equals(url.queryParameterName(i))) parameters.add(new String[]{url.queryParameterName(i), url.queryParameterValue(i)});
        }
        parameters.sort(Comparator.comparing(pair -> pair[0]));
        StringBuilder canonical = new StringBuilder(url.encodedPath().substring("/api".length()));
        HttpUrl.Builder request = url.newBuilder().query(null);
        String previous = ""; int index = 0;
        for (String[] pair : parameters) {
            canonical.append(canonical.indexOf("?") < 0 ? '?' : '&');
            String key = pair[0];
            if (key.endsWith("[]")) {
                if (!key.equals(previous)) index = 0;
                previous = key; key = key.substring(0, key.length() - 2) + "[" + index++ + "]";
            }
            canonical.append(key).append('=').append(pair[1] == null ? "" : pair[1]);
            request.addQueryParameter(pair[0], pair[1]);
        }
        return request.addQueryParameter("vrf", sign(canonical.toString())).build();
    }
    static String sign(String canonicalPath) {
        byte[] value = canonicalPath.getBytes(StandardCharsets.UTF_8);
        for (int stage = 0; stage < TABLES.length; stage++) {
            byte[] output = new byte[value.length]; int previous = INITIAL[stage];
            for (int i = 0; i < value.length; i++) {
                previous = TABLES[stage][(value[i] ^ KEYS[stage][i % KEYS[stage].length] ^ previous) & 255] & 255;
                output[i] = (byte) previous;
            }
            value = output;
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }
}
