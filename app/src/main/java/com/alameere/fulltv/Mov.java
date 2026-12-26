package com.alameere.fulltv;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Movies/series source, same method as الأميري موفيز: API list + servers + internal player. */
public final class Mov {
    public static List<JSONObject> posts(String category, String search, int page) throws Exception {
        String url = Api.MOV + "?action=posts&page=" + page + "&per_page=30";
        if (search != null && !search.isEmpty()) url += "&search=" + Api.enc(search);
        else if (category != null && !category.isEmpty()) url += "&category=" + Api.enc(category);
        JSONObject d = Api.obj(Api.get(url, false));
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = d.optJSONArray("posts");
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.optJSONObject(i);
            if (p != null) out.add(p);
        }
        return out;
    }

    static class Page { String body; String cookies = ""; }

    static Page http(String url, String cookies, String referer, String postJson, String csrf) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", Api.BROWSER_UA);
        if (cookies != null && !cookies.isEmpty()) c.setRequestProperty("Cookie", cookies);
        if (referer != null && !referer.isEmpty()) c.setRequestProperty("Referer", referer);
        if (postJson != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
            if (csrf != null && !csrf.isEmpty()) c.setRequestProperty("X-CSRF-TOKEN", csrf);
            try (OutputStream o = c.getOutputStream()) { o.write(postJson.getBytes(StandardCharsets.UTF_8)); }
        }
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 400 ? c.getInputStream() : c.getErrorStream();
        Page p = new Page();
        p.body = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
        StringBuilder ck = new StringBuilder(cookies == null ? "" : cookies);
        for (int i = 1; ; i++) {
            String k = c.getHeaderFieldKey(i);
            if (k == null) break;
            if (k.equalsIgnoreCase("Set-Cookie")) {
                String v = c.getHeaderField(i).split(";")[0];
                if (ck.length() > 0) ck.append("; ");
                ck.append(v);
            }
        }
        p.cookies = ck.toString();
        if (code < 200 || code >= 400) throw new java.io.IOException("HTTP " + code);
        return p;
    }

    static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    static String group(String text, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.DOTALL).matcher(text);
        return m.find() ? m.group(1).replace("\\/", "/") : "";
    }

    /** All servers: الأميري stream first, then MyCima watch servers. */
    public static JSONArray servers(String realId, String slug) {
        JSONArray out = new JSONArray();
        try {
            JSONObject j = Api.obj(Api.fetch(Api.MOV + "?action=stream&realid=" + Api.enc(realId), null));
            String url = j.optString("url");
            if (!url.isEmpty()) out.put(new JSONObject().put("name", "الأميري")
                    .put("url", url).put("ua", j.optString("user_agent")));
        } catch (Exception ignored) {}
        if (slug != null && !slug.isEmpty()) {
            for (String base : new String[]{"https://mycima2.net", "https://mycima-wecima.net"}) {
                try {
                    String watch = base + "/watch/" + Uri.encode(slug);
                    Page wp = http(watch, "", base + "/", null, null);
                    String serversJson = group(wp.body, "const servers\\s*=\\s*(\\[.*?\\]);");
                    String key = group(wp.body, "const watchResolveKey\\s*=\\s*\"([^\"]+)\"");
                    String csrf = group(wp.body, "const csrfToken\\s*=\\s*\"([^\"]+)\"");
                    String resolve = group(wp.body, "const resolveUrl\\s*=\\s*\"([^\"]+)\"");
                    if (resolve.isEmpty()) resolve = base + "/watch/resolve";
                    if (serversJson.isEmpty()) continue;
                    JSONArray list = new JSONArray(serversJson);
                    int added = 0;
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject s = list.optJSONObject(i);
                        if (s == null) continue;
                        try {
                            String token = s.optString("resolve_token", s.optString("token"));
                            String body = new JSONObject().put("key", key).put("token", token)
                                    .put("human_signal", JSONObject.NULL).toString();
                            Page rp = http(resolve, wp.cookies, watch, body, csrf);
                            String mUrl = new JSONObject(rp.body).optString("url");
                            if (mUrl.isEmpty()) continue;
                            if (mUrl.startsWith("/")) mUrl = base + mUrl;
                            Page mp = http(mUrl, rp.cookies, watch, null, null);
                            Matcher im = Pattern.compile("<iframe[^>]+src=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(mp.body);
                            String embed = "";
                            while (im.find()) { if (!im.group(1).contains("mycima")) { embed = im.group(1); break; } }
                            out.put(new JSONObject().put("name", s.optString("name", "سيرفر " + (i + 1)))
                                    .put("url", embed.isEmpty() ? mUrl : embed).put("referer", watch));
                            added++;
                        } catch (Exception ignored) {}
                    }
                    if (added > 0) break;
                } catch (Exception ignored) {}
            }
        }
        return out;
    }
}
