package com.alameere.fulltv;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Remaining movie/series sources from the user's files. */
public final class Sources {
    public static final String[] NAMES = {"WeCima", "أكوام", "ماي سيد", "شوف فري", "سيما وبس",
            "ألوي TV", "أنمي سلاير", "أنمي توم", "شوف لايف", "DAX"};

    static String strip(String h) {
        return h.replaceAll("<[^>]+>", " ").replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#039;", "'").replaceAll("\\s+", " ").trim();
    }

    static List<JSONObject> cards(String html, String base, String mustContain, String src) throws Exception {
        List<JSONObject> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Matcher m = Pattern.compile("<a\\b[^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
        while (m.find() && out.size() < 60) {
            String href = m.group(1).replace("&amp;", "&");
            if (href.startsWith("/")) href = base + href;
            if (!href.startsWith(base)) continue;
            if (mustContain != null && !href.contains(mustContain)) continue;
            if (href.contains("/category") || href.contains("/actor") || href.contains("wp-")
                    || href.equals(base + "/") || href.equals(base)) continue;
            if (!seen.add(href)) continue;
            String inner = m.group(2);
            String title = "";
            Matcher t = Pattern.compile("title=[\"']([^\"']+)[\"']").matcher(m.group(0));
            if (t.find()) title = strip(t.group(1));
            if (title.isEmpty()) {
                Matcher alt = Pattern.compile("alt=[\"']([^\"']+)[\"']").matcher(inner);
                if (alt.find()) title = strip(alt.group(1));
            }
            if (title.isEmpty()) title = strip(inner);
            if (title.equalsIgnoreCase("RELEASING") || title.equalsIgnoreCase("FINISHED")
                    || title.matches("^[A-Z ]+$")) {
                String slug = href.replaceAll(".*/", "").replace("-", " ").trim();
                if (slug.length() >= 3) title = slug;
            }
            if (title.length() < 3 || title.length() > 120) continue;
            String img = "";
            int from = Math.max(0, m.start() - 900);
            String around = html.substring(from, Math.min(html.length(), m.end() + 200));
            Matcher im = Pattern.compile("(?:data-src|data-lazy-src|src)=[\"']([^\"']+\\.(?:jpg|jpeg|png|webp)[^\"']*)[\"']",
                    Pattern.CASE_INSENSITIVE).matcher(around);
            String last = "";
            while (im.find()) { if (im.start() + from <= m.end()) last = im.group(1); }
            img = last;
            if (img.isEmpty()) {
                Matcher bg = Pattern.compile("background(?:-image)?\\s*:[^;]*url\\(['\"]?([^)'\"]+)",
                        Pattern.CASE_INSENSITIVE).matcher(around);
                if (bg.find()) img = bg.group(1);
            }
            if (img.startsWith("/")) img = base + img;
            if (img.startsWith("//")) img = "https:" + img;
            out.add(new JSONObject().put("title", title).put("thumbnail", img)
                    .put("url", href).put("src", src));
        }
        return out;
    }

    public static List<JSONObject> list(String source, String query, int page) throws Exception {
        switch (source) {
            case "أكوام": {
                String base = "https://akwams.org";
                String url = query.isEmpty() ? base + (page > 1 ? "/page/" + page + "/" : "/")
                        : base + "/?s=" + Api.enc(query);
                try { return cards(Api.fetch(url, null), base, null, source); }
                catch (Exception e) {
                    String alt = "https://akwam.net";
                    return cards(Api.fetch(alt + "/", null), alt, null, source);
                }
            }
            case "ماي سيد": {
                String base = "https://m.myseed.tv";
                String url = query.isEmpty() ? base + (page > 1 ? "/page/" + page + "/" : "/")
                        : base + "/?s=" + Api.enc(query);
                List<JSONObject> out = cards(Api.fetch(url, null), base, null, source);
                if (out.isEmpty()) {
                    String alt = "https://myseed.tv";
                    out = cards(Api.fetch(alt + "/", null), alt, null, source);
                }
                return out;
            }
            case "شوف فري": {
                String base = "https://shoffree.cc";
                String url = query.isEmpty() ? base + "/movies" + (page > 1 ? "?page=" + page : "")
                        : base + "/search?q=" + Api.enc(query);
                List<JSONObject> out = cards(Api.fetch(url, null), base, "/watch/", source);
                if (out.isEmpty()) out = cards(Api.fetch(base + "/", null), base, "/watch/", source);
                return out;
            }
            case "سيما وبس": {
                String base = "https://cimawbas.sbs";
                String url = base + "/category.php?cat=online-movies3&page=" + page;
                return cards(Api.fetch(url, null), base, "watch.php", source);
            }
            case "ألوي TV": {
                String url = "https://aloytv.co/wp-json/wp/v2/posts?per_page=30&page=" + page
                        + "&_embed=wp:featuredmedia" + (query.isEmpty() ? "" : "&search=" + Api.enc(query));
                JSONArray a = new JSONArray(Api.fetch(url, null));
                List<JSONObject> out = new ArrayList<>();
                for (int i = 0; i < a.length(); i++) {
                    JSONObject p = a.optJSONObject(i);
                    if (p == null) continue;
                    String img = "";
                    try {
                        img = p.getJSONObject("_embedded").getJSONArray("wp:featuredmedia")
                                .getJSONObject(0).optString("source_url");
                    } catch (Exception ignored) {}
                    out.add(new JSONObject().put("title", strip(p.optJSONObject("title").optString("rendered")))
                            .put("thumbnail", img).put("url", p.optString("link"))
                            .put("slug", p.optString("slug")).put("src", source));
                }
                return out;
            }
            case "أنمي سلاير": {
                String base = "https://animeslayer.to";
                return cards(Api.fetch(base + "/", null), base, "/title/", source);
            }
            case "أنمي توم": {
                String url = query.isEmpty()
                        ? "https://api.animetom.live/api/anime/latest-episodes?limit=30&page=" + page
                        : "https://api.animetom.live/api/anime/search?q=" + Api.enc(query);
                Object parsed = Api.json(Api.fetch(url, null));
                JSONArray a = parsed instanceof JSONArray ? (JSONArray) parsed
                        : ((JSONObject) parsed).optJSONArray("data");
                List<JSONObject> out = new ArrayList<>();
                if (a != null) for (int i = 0; i < a.length(); i++) {
                    JSONObject p = a.optJSONObject(i);
                    if (p == null) continue;
                    String title = p.optString("title", p.optString("name",
                            p.optString("animeTitle", p.optString("anime_title"))));
                    String ep = p.optString("episodeNumber", p.optString("number", ""));
                    if (!ep.isEmpty() && !title.contains(ep)) title += " - الحلقة " + ep;
                    String img = p.optString("image", p.optString("poster", p.optString("thumbnail")));
                    String id = p.optString("id", p.optString("_id"));
                    out.add(new JSONObject().put("title", title).put("thumbnail", img)
                            .put("url", id).put("src", source));
                }
                return out;
            }
            case "شوف لايف": {
                String url = "https://shooflive.watch/wp-json/wp/v2/posts?per_page=30&page=" + page
                        + "&_embed=wp:featuredmedia" + (query.isEmpty() ? "" : "&search=" + Api.enc(query));
                JSONArray a = new JSONArray(Api.fetch(url, null));
                List<JSONObject> out = new ArrayList<>();
                for (int i = 0; i < a.length(); i++) {
                    JSONObject p = a.optJSONObject(i);
                    if (p == null) continue;
                    String img = "";
                    try {
                        img = p.getJSONObject("_embedded").getJSONArray("wp:featuredmedia")
                                .getJSONObject(0).optString("source_url");
                    } catch (Exception ignored) {}
                    out.add(new JSONObject().put("title", strip(p.optJSONObject("title").optString("rendered")))
                            .put("thumbnail", img).put("url", p.optString("link")).put("src", source));
                }
                return out;
            }
            case "DAX":
                return Dax.channels(query);
            default:
                return new ArrayList<>();
        }
    }

    /** Embed/direct server URLs from an item page. */
    public static JSONArray servers(JSONObject item) {
        JSONArray out = new JSONArray();
        String src = item.optString("src");
        String url = item.optString("url");
        try {
            if ("أنمي توم".equals(src)) {
                out.put(new JSONObject().put("name", "أنمي توم HLS")
                        .put("url", "https://api.animetom.live/api/hls/" + Api.enc(url) + "?file=master.m3u8"));
                try {
                    JSONObject pb = Api.obj(Api.fetch(
                            "https://api.animetom.live/api/storage/episodes/" + Api.enc(url) + "/playback-url", null));
                    String u = pb.optString("url", pb.optString("playbackUrl"));
                    if (!u.isEmpty()) out.put(new JSONObject().put("name", "أنمي توم تخزين").put("url", u));
                } catch (Exception ignored) {}
                return out;
            }
            if ("DAX".equals(src)) return Dax.servers(item);
            String pageUrl = url;
            if ("ألوي TV".equals(src) && !item.optString("slug").isEmpty())
                pageUrl = "https://aloytv.co/watch/" + item.optString("slug") + "/servers/";
            String html = Api.fetch(pageUrl, null);
            Set<String> seen = new HashSet<>();
            Matcher im = Pattern.compile("(?:iframe[^>]+(?:data-src|src)|data-(?:src|url|embed|video))=[\"']([^\"']+)[\"']",
                    Pattern.CASE_INSENSITIVE).matcher(html);
            while (im.find()) {
                String u = im.group(1).replace("&amp;", "&");
                if (u.startsWith("//")) u = "https:" + u;
                if (!u.startsWith("http")) continue;
                if (u.contains("youtube") || u.contains("facebook") || u.contains("google")
                        || u.contains("wp-statistics") || u.contains("cloudflareinsights")) continue;
                if (!seen.add(u)) continue;
                String host = u.replaceFirst("https?://(www\\.)?", "").split("/")[0];
                out.put(new JSONObject().put("name", host).put("url", u).put("referer", pageUrl));
            }
            Matcher dm = Pattern.compile("https?://[^\\s\"'<>\\\\]+\\.(?:m3u8|mp4)[^\\s\"'<>\\\\]*").matcher(html);
            while (dm.find()) {
                String u = dm.group(0).replace("\\/", "/");
                if (seen.add(u)) out.put(new JSONObject().put("name", "بث مباشر").put("url", u).put("referer", pageUrl));
            }
        } catch (Exception ignored) {}
        return out;
    }
}
