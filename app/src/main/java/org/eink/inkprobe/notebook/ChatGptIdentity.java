package org.eink.inkprobe.notebook;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import org.json.*;

/** OpenAI's published OIDC profile uses RS256. Access tokens remain opaque. */
final class ChatGptIdentity {
    private ChatGptIdentity() { }

    static JSONObject verify(String token, JSONObject keys, String client, String nonce, String subject) throws IOException {
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3 || token.length() > 65536 || client.isEmpty()) throw invalid();
            JSONObject header = object(parts[0]);
            String kid = header.getString("kid");
            if (kid.isEmpty() || !"RS256".equals(header.getString("alg")) || header.has("crit")) throw invalid();
            JSONArray list = keys.getJSONArray("keys");
            JSONObject key = null;
            for (int i=0; i<list.length(); i++) {
                JSONObject item = list.getJSONObject(i);
                if (kid.equals(item.optString("kid")) && "RSA".equals(item.optString("kty"))
                        && "sig".equals(item.optString("use","sig")) && "RS256".equals(item.optString("alg","RS256"))) {
                    if (key != null) throw invalid();
                    key = item;
                }
            }
            if (key == null) throw invalid();
            BigInteger modulus = new BigInteger(1, decode(key.getString("n")));
            BigInteger exponent = new BigInteger(1, decode(key.getString("e")));
            if (modulus.bitLength() < 2048 || modulus.bitLength() > 8192) throw invalid();
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(modulus,exponent)));
            verifier.update((parts[0]+"."+parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!verifier.verify(decode(parts[2]))) throw invalid();

            JSONObject claims = object(parts[1]);
            long now = System.currentTimeMillis()/1000;
            JSONArray audiences = claims.optJSONArray("aud");
            boolean intended = client.equals(claims.opt("aud"));
            if (audiences != null) for (int i=0; i<audiences.length(); i++) intended |= client.equals(audiences.opt(i));
            if (!intended || !ChatGptHttp.AUTH.equals(claims.get("iss"))
                    || ((claims.has("azp") || audiences != null && audiences.length() > 1) && !client.equals(claims.opt("azp")))
                    || claims.getLong("exp") <= now || claims.getLong("iat") > now+60 || claims.optLong("nbf",0) > now+60
                    || nonce != null && !nonce.equals(claims.opt("nonce"))
                    || !(claims.opt("sub") instanceof String) || claims.getString("sub").isEmpty()
                    || !subject.isEmpty() && !subject.equals(claims.get("sub"))) throw invalid();
            return claims;
        } catch (GeneralSecurityException | JSONException | IllegalArgumentException e) { throw invalid(); }
    }

    private static JSONObject object(String encoded) throws JSONException {
        return new JSONObject(new String(decode(encoded), StandardCharsets.UTF_8));
    }
    private static byte[] decode(String encoded) { return Base64.getUrlDecoder().decode(encoded); }
    private static IOException invalid() {
        return new IOException("Could not verify the ChatGPT account. Check the selected account and device clock.");
    }
}
