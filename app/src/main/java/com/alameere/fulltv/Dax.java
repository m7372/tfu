package com.alameere.fulltv;

import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** DAX TV source: encrypted JSON + AES-GCM key extracted from its APK. Refresh = re-fetch. */
public final class Dax {
    static final String BASE = "http://go8knm.optikl.ink/gun/";
    static final String KEY = "BELIEVEINYOURSELFANDKEEPMOVINGON";

    static String decrypt(String body) throws Exception {
        byte[] raw = Base64.decode(body.trim(), Base64.DEFAULT);
        byte[] iv = Arrays.copyOfRange(raw, 0, 12);
        byte[] ct = Arrays.copyOfRange(raw, 12, raw.length);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,
                new SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8), "AES"),
                new GCMParameterSpec(128, iv));
        return new String(c.doFinal(ct), StandardCharsets.UTF_8);
    }

    static JSONObject fetchDecrypted(String file) throws Exception {
        return new JSONObject(decrypt(Api.fetch(BASE + file, null)));
    }

    public static List<JSONObject> channels(String query) throws Exception {
        JSONObject ch = fetchDecrypted("channels.json");
        JSONObject urls = fetchDecrypted("urls.json");
        Map<String, JSONArray> byId = new HashMap<>();
        JSONArray ua = urls.optJSONArray("urls");
        if (ua != null) for (int i = 0; i < ua.length(); i++) {
            JSONObject u = ua.optJSONObject(i);
            if (u != null) byId.put(u.optString("stream_id"), u.optJSONArray("servers"));
        }
        List<JSONObject> out = new ArrayList<>();
        JSONArray ca = ch.optJSONArray("channels");
        if (ca != null) for (int i = 0; i < ca.length(); i++) {
            JSONObject c = ca.optJSONObject(i);
            if (c == null) continue;
            String name = c.optString("name");
            if (!query.isEmpty() && !name.toLowerCase().contains(query.toLowerCase())) continue;
            JSONArray servers = byId.get(c.optString("stream_id"));
            out.add(new JSONObject().put("title", name)
                    .put("thumbnail", c.optString("logo"))
                    .put("url", c.optString("stream_id"))
                    .put("servers", servers == null ? new JSONArray() : servers)
                    .put("src", "DAX"));
        }
        return out;
    }

    public static JSONArray servers(JSONObject item) {
        JSONArray out = new JSONArray();
        JSONArray servers = item.optJSONArray("servers");
        if (servers != null) for (int i = 0; i < servers.length(); i++) {
            JSONObject s = servers.optJSONObject(i);
            if (s == null || s.optString("url").isEmpty()) continue;
            try {
                out.put(new JSONObject().put("name", s.optString("name", "DAX " + (i + 1)))
                        .put("url", s.optString("url"))
                        .put("ua", s.optString("user_agent"))
                        .put("referer", s.optString("referer")));
            } catch (Exception ignored) {}
        }
        return out;
    }
}
