package com.alameere.fulltv;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

public class PlayerActivity extends Activity {
    static final String TAG = "FullTV";
    static final String UA_DEFAULT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    static final Pattern URL_RE = Pattern.compile("https?://[^\\s\"'<>\\\\]+", Pattern.CASE_INSENSITIVE);

    FrameLayout root;
    ExoPlayer player;
    PlayerView playerView;
    WebView webView;
    TextView status;
    LinearLayout topBar;
    TextView titleBar, qualityBtn, floatQualityBtn;

    String name = "";
    String rawUrl = "";
    String ua = "";
    String referer = "";
    String resolvedUrl;
    String masterUrl = "";
    String actualQuality = "";
    final Map<String, String> headers = new LinkedHashMap<>();
    final List<String> mimeAttempts = new ArrayList<>();
    int nextMime = 0;
    JSONArray alts = new JSONArray();
    int altIdx = 0;
    boolean retriedPlain = false;
    boolean webMode = false;
    boolean webFailed = false;
    boolean resumeOnStart = false;
    long resumePos = 0;
    volatile List<Extractor.Variant> variants = Collections.emptyList();
    volatile boolean destroyed = false;

    static String safe(String s) {
        if (s == null) return "";
        s = s.trim();
        return s.equalsIgnoreCase("null") ? "" : s;
    }

    static String jstr(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            if (o.isNull(k)) continue;
            String v = safe(o.optString(k, ""));
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    static String canon(String k) {
        String l = k.trim().toLowerCase(Locale.ROOT);
        if (l.equals("user-agent") || l.equals("useragent") || l.equals("ua")) return "User-Agent";
        if (l.equals("referer") || l.equals("referrer")) return "Referer";
        if (l.equals("origin")) return "Origin";
        if (l.equals("cookie")) return "Cookie";
        return k.trim();
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                v.setPadding(0, bars.top, 0, bars.bottom);
                return insets;
            });
        }

        status = new TextView(this);
        status.setTextColor(Color.WHITE); status.setTextSize(15); status.setGravity(Gravity.CENTER);
        status.setPadding(dp(16), dp(16), dp(16), dp(16));
        status.setOnClickListener(v -> retry());
        root.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        buildOverlay();
        setContentView(root);

        name = safe(getIntent().getStringExtra("name"));
        rawUrl = safe(getIntent().getStringExtra("url"));
        ua = safe(getIntent().getStringExtra("ua"));
        referer = safe(getIntent().getStringExtra("referer"));
        String extraAlts = getIntent().getStringExtra("alts");
        if (extraAlts != null && !extraAlts.isEmpty()) {
            try { alts = new JSONArray(extraAlts); } catch (Exception e) { alts = new JSONArray(); }
        }
        if (rawUrl.isEmpty()) {
            showError("رابط غير صالح");
            return;
        }
        openChannel();
    }

    void buildOverlay() {
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(0x88000000);
        topBar.setPadding(dp(12), dp(6), dp(12), dp(6));
        topBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        titleBar = new TextView(this);
        titleBar.setTextColor(Color.WHITE); titleBar.setTextSize(15);
        titleBar.setMaxLines(1); titleBar.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(titleBar, new LinearLayout.LayoutParams(0, -2, 1));
        qualityBtn = new TextView(this);
        qualityBtn.setText("الجودة");
        qualityBtn.setTextColor(Color.BLACK); qualityBtn.setTextSize(14);
        qualityBtn.setBackgroundColor(0xFFF5C542);
        qualityBtn.setPadding(dp(16), dp(7), dp(16), dp(7));
        qualityBtn.setFocusable(true);
        qualityBtn.setOnClickListener(v -> showQualities());
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(-2, -2);
        qlp.setMarginStart(dp(8));
        topBar.addView(qualityBtn, qlp);
        root.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        floatQualityBtn = new TextView(this);
        floatQualityBtn.setText("الجودة");
        floatQualityBtn.setTextColor(Color.BLACK); floatQualityBtn.setTextSize(14);
        floatQualityBtn.setBackgroundColor(0xFFF5C542);
        floatQualityBtn.setPadding(dp(16), dp(9), dp(16), dp(9));
        floatQualityBtn.setFocusable(true);
        floatQualityBtn.setOnClickListener(v -> showQualities());
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        flp.setMargins(0, 0, dp(14), dp(55));
        root.addView(floatQualityBtn, flp);

        topBar.setVisibility(View.GONE);
        floatQualityBtn.setVisibility(View.GONE);
    }

    void updateTitle() {
        if (titleBar != null) {
            titleBar.setText(name + (actualQuality.isEmpty() ? "" : "  •  " + actualQuality));
        }
    }

    void updateQualityLabel() {
        int n = variants == null ? 0 : variants.size();
        String label = n > 1 ? "الجودة (" + n + ")" : "الجودة";
        if (qualityBtn != null) qualityBtn.setText(label);
        if (floatQualityBtn != null) floatQualityBtn.setText(label);
    }

    void probeVariants(String target) {
        if (target == null) return;
        if (!target.toLowerCase(Locale.ROOT).contains(".m3u8")) {
            runOnUiThread(this::updateQualityLabel);
            return;
        }
        final String probeUrl = target;
        final String probeUa = ua.isEmpty() ? UA_DEFAULT : ua;
        final String probeRef = referer.isEmpty() ? null : referer;
        new Thread(() -> {
            List<Extractor.Variant> vs;
            try {
                vs = Extractor.variants(new Extractor.Resolved(probeUrl, probeUa, probeRef));
            } catch (Exception e) {
                vs = Collections.emptyList();
            }
            final List<Extractor.Variant> found = vs == null ? Collections.emptyList() : vs;
            if (destroyed) return;
            runOnUiThread(() -> {
                if (destroyed || !probeUrl.equals(masterUrl)) return;
                variants = found;
                updateQualityLabel();
            });
        }, "quality-probe").start();
    }

    void showQualities() {
        List<Extractor.Variant> list = variants;
        if (list == null || list.isEmpty()) {
            Toast.makeText(this,
                    actualQuality.isEmpty() ? "هذا المصدر يوفر جودة واحدة"
                            : "هذا المصدر يوفر جودة واحدة فقط: " + actualQuality,
                    Toast.LENGTH_LONG).show();
            return;
        }
        final List<Extractor.Variant> sorted = new ArrayList<>(list);
        Collections.sort(sorted, (a, b) -> Integer.compare(b.h, a.h));
        String[] labels = new String[sorted.size() + 1];
        labels[0] = "تلقائي (الأفضل حسب النت)";
        for (int i = 0; i < sorted.size(); i++) {
            Extractor.Variant v = sorted.get(i);
            labels[i + 1] = (v.h > 0 ? v.h + "p" : "جودة") +
                    (v.bw > 0 ? "  •  " + Math.round(v.bw / 1000.0) + " kbps" : "");
        }
        new AlertDialog.Builder(this).setTitle("الجودة الحقيقية المتوفرة")
                .setItems(labels, (d, which) -> {
                    if (masterUrl == null || masterUrl.isEmpty()) return;
                    if (player != null) resumePos = player.getCurrentPosition();
                    if (which == 0) {
                        playVariant(masterUrl);
                    } else {
                        Extractor.Variant v = sorted.get(which - 1);
                        if (v.url != null && !v.url.isEmpty()) playVariant(v.url);
                    }
                }).show();
    }

    void playVariant(String target) {
        if (destroyed || target == null || target.isEmpty()) return;
        status.setVisibility(View.VISIBLE);
        status.setText("جاري تشغيل الجودة المختارة...");
        startExo(target, true);
    }

    void releaseCurrent() {
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
        if (playerView != null) {
            try { playerView.setPlayer(null); } catch (Exception ignored) { }
        }
        if (webView != null) {
            try {
                webView.stopLoading();
                ViewGroup parent = (ViewGroup) webView.getParent();
                if (parent != null) parent.removeView(webView);
                webView.destroy();
            } catch (Exception ignored) { }
            webView = null;
        }
    }

    void openChannel() {
        if (destroyed) return;
        releaseCurrent();
        resolvedUrl = null;
        masterUrl = "";
        variants = Collections.emptyList();
        actualQuality = "";
        headers.clear();
        mimeAttempts.clear();
        nextMime = 0;
        resumePos = 0;
        retriedPlain = false;
        webMode = false;
        webFailed = false;
        updateQualityLabel();
        updateTitle();
        if (rawUrl.isEmpty()) {
            showError("رابط غير صالح");
            return;
        }
        prepareUrlAndHeaders();
        status.setVisibility(View.VISIBLE);
        status.setText("جاري تشغيل " + (name.isEmpty() ? "القناة" : name) + "...");

        if (isWebPage(rawUrl)) {
            startWeb(rawUrl);
        } else if (isJsonEndpoint(rawUrl)) {
            status.setText("جاري تحضير الرابط...");
            new Thread(this::resolveJson).start();
        } else {
            startExo(rawUrl, false);
        }
    }

    void prepareUrlAndHeaders() {
        rawUrl = rawUrl.replaceAll("\\s+", "");
        int p = rawUrl.indexOf('|');
        if (p > 0) {
            String tail = rawUrl.substring(p + 1);
            rawUrl = rawUrl.substring(0, p);
            if (tail.contains("=")) {
                for (String kv : tail.split("&")) {
                    int eq = kv.indexOf('=');
                    if (eq > 0) headers.put(canon(kv.substring(0, eq)), kv.substring(eq + 1));
                }
            }
        }
        if (!ua.isEmpty()) headers.put("User-Agent", ua);
        if (!referer.isEmpty()) headers.put("Referer", referer);
    }

    boolean isJsonEndpoint(String u) {
        try {
            String p = Uri.parse(u).getPath();
            return p != null && p.toLowerCase(Locale.ROOT).endsWith(".json");
        } catch (Exception e) {
            return false;
        }
    }

    boolean isWebPage(String u) {
        String l = u.toLowerCase(Locale.ROOT);
        if (l.contains(".m3u8") || l.contains(".mpd")) return false;
        try {
            Uri uri = Uri.parse(u);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            if (host.contains("youtube.com") || host.contains("youtu.be")) return true;
            if (path.endsWith(".php") || path.endsWith(".html") || path.endsWith(".htm") || path.endsWith(".aspx")) return true;
            if (host.contains("luluvid.com") && path.startsWith("/e/")) return true;
        } catch (Exception ignored) { }
        return false;
    }

    void showPlayerView() {
        if (playerView == null) {
            playerView = new PlayerView(this);
            playerView.setBackgroundColor(Color.BLACK);
            playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
            root.addView(playerView, 0, new FrameLayout.LayoutParams(-1, -1));
        }
        playerView.setVisibility(View.VISIBLE);
        if (webView != null) webView.setVisibility(View.GONE);
        if (topBar != null) topBar.setVisibility(View.VISIBLE);
        if (floatQualityBtn != null) floatQualityBtn.setVisibility(View.VISIBLE);
        updateTitle();
        status.bringToFront();
    }

    void showWebView() {
        if (webView == null) {
            webView = new WebView(this);
            webView.setBackgroundColor(Color.BLACK);
            root.addView(webView, 0, new FrameLayout.LayoutParams(-1, -1));
        }
        webView.setVisibility(View.VISIBLE);
        if (playerView != null) playerView.setVisibility(View.GONE);
        if (topBar != null) topBar.setVisibility(View.GONE);
        if (floatQualityBtn != null) floatQualityBtn.setVisibility(View.GONE);
        status.bringToFront();
    }

    void startWeb(String target) {
        webMode = true;
        showWebView();
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setLoadsImagesAutomatically(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setAllowFileAccess(false);
        s.setUserAgentString(ua.isEmpty() ? UA_DEFAULT : ua);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                if (!destroyed) status.setVisibility(View.GONE);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!destroyed && request != null && request.isForMainFrame()) onWebFailed();
            }
            @Override public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                if (!destroyed && Build.VERSION.SDK_INT < 23) onWebFailed();
            }
        });
        webView.loadUrl(target, new HashMap<>(headers));
    }

    void onWebFailed() {
        if (destroyed || webFailed) return;
        webFailed = true;
        if (applyNextAlt()) {
            status.setVisibility(View.VISIBLE);
            status.setText("جاري تجربة مصدر آخر...");
            root.post(this::openChannel);
            return;
        }
        showError("تعذر فتح الصفحة");
    }

    boolean applyNextAlt() {
        if (alts == null) return false;
        while (altIdx < alts.length()) {
            JSONObject o = alts.optJSONObject(altIdx++);
            if (o == null) continue;
            String u = jstr(o, "u", "url");
            if (u.isEmpty()) continue;
            String n = jstr(o, "n", "name", "title");
            name = n.isEmpty() ? name : n;
            rawUrl = u;
            ua = jstr(o, "a", "ua", "user_agent");
            referer = jstr(o, "r", "referer");
            return true;
        }
        return false;
    }

    void ensurePlayer() {
        if (player != null) return;
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(25000);
        if (!ua.isEmpty()) http.setUserAgent(ua);
        if (!headers.isEmpty()) http.setDefaultRequestProperties(new HashMap<>(headers));
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
                .build();
        playerView.setPlayer(player);
        player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    status.setVisibility(View.GONE);
                } else if (state == Player.STATE_BUFFERING) {
                    status.setVisibility(View.VISIBLE);
                    status.setText("جاري التحميل...");
                } else if (state == Player.STATE_ENDED) {
                    status.setVisibility(View.VISIBLE);
                    status.setText("انتهى البث\nاضغط لإعادة التشغيل");
                }
            }
            @Override public void onPlayerError(PlaybackException e) {
                Log.w(TAG, "playback error: " + e.getErrorCodeName());
                if (destroyed) return;
                if (nextMime < mimeAttempts.size()) {
                    status.setVisibility(View.VISIBLE);
                    status.setText("جاري تجربة صيغة أخرى...");
                    tryNextMime();
                } else {
                    onPlaybackFailed();
                }
            }
            @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize size) {
                if (size != null && size.height > 0) {
                    actualQuality = size.height + "p";
                    updateTitle();
                }
            }
        });
    }

    void startExo(String target, boolean keepMaster) {
        if (destroyed || target == null) return;
        if (target.startsWith("//")) target = "https:" + target;
        resolvedUrl = target;
        webMode = false;
        if (!keepMaster) {
            masterUrl = target;
            actualQuality = "";
            variants = Collections.emptyList();
            updateQualityLabel();
            probeVariants(target);
        }
        mimeAttempts.clear();
        String low = target.toLowerCase(Locale.ROOT);
        if (low.contains(".m3u8")) {
            mimeAttempts.add(MimeTypes.APPLICATION_M3U8);
        } else if (low.contains(".mpd")) {
            mimeAttempts.add(MimeTypes.APPLICATION_MPD);
        } else {
            mimeAttempts.add(null);
            mimeAttempts.add(MimeTypes.APPLICATION_M3U8);
            mimeAttempts.add(MimeTypes.APPLICATION_MPD);
        }
        nextMime = 0;
        showPlayerView();
        ensurePlayer();
        tryNextMime();
    }

    void tryNextMime() {
        if (destroyed || player == null) return;
        if (nextMime >= mimeAttempts.size()) {
            onPlaybackFailed();
            return;
        }
        String mime = mimeAttempts.get(nextMime++);
        MediaItem.Builder item = new MediaItem.Builder().setUri(Uri.parse(resolvedUrl));
        if (mime != null) item.setMimeType(mime);
        status.setVisibility(View.VISIBLE);
        status.setText("جاري تشغيل " + (name.isEmpty() ? "القناة" : name) + "...");
        player.stop();
        player.setMediaItem(item.build());
        player.prepare();
        if (resumePos > 0) {
            long seek = resumePos;
            resumePos = 0;
            player.seekTo(seek);
        }
        player.play();
    }

    void onPlaybackFailed() {
        if (destroyed) return;
        if (!retriedPlain && (!ua.isEmpty() || !referer.isEmpty())) {
            retriedPlain = true;
            ua = "";
            referer = "";
            headers.remove("User-Agent");
            headers.remove("Referer");
            status.setVisibility(View.VISIBLE);
            status.setText("جاري إعادة المحاولة...");
            root.post(() -> {
                if (destroyed || resolvedUrl == null) return;
                releaseCurrent();
                startExo(resolvedUrl, true);
            });
            return;
        }
        if (applyNextAlt()) {
            status.setVisibility(View.VISIBLE);
            status.setText("جاري تجربة مصدر آخر (" + altIdx + ")...");
            root.post(this::openChannel);
            return;
        }
        showError("تعذر تشغيل القناة");
    }

    String readText(InputStream in, int max) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[8192];
            int n, total = 0;
            while (total < max && (n = in.read(buf, 0, Math.min(buf.length, max - total))) > 0) {
                bos.write(buf, 0, n);
                total += n;
            }
        } finally {
            in.close();
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    String extractStreamUrl(String body) {
        if (body == null) return null;
        String s = body.replace("\\/", "/").replace("\\u0026", "&").replace("&amp;", "&");
        Matcher m = URL_RE.matcher(s);
        String best = null;
        int bestScore = 0;
        while (m.find()) {
            String u = m.group();
            while (!u.isEmpty() && ").,;]}'".indexOf(u.charAt(u.length() - 1)) >= 0) {
                u = u.substring(0, u.length() - 1);
            }
            String low = u.toLowerCase(Locale.ROOT);
            int score = 0;
            if (low.contains(".m3u8")) score = 4;
            else if (low.contains(".mpd")) score = 3;
            else if (low.contains(".mp4")) score = 2;
            else if (low.contains(".ts")) score = 1;
            if (score > bestScore) {
                bestScore = score;
                best = u;
            }
            if (score == 4) break;
        }
        return best;
    }

    void resolveJson() {
        String target = rawUrl;
        try {
            for (int hop = 0; hop < 5; hop++) {
                HttpURLConnection c = (HttpURLConnection) new URL(target).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                c.setRequestProperty("Accept", "*/*");
                c.setRequestProperty("User-Agent", ua.isEmpty() ? UA_DEFAULT : ua);
                for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
                try {
                    int code = c.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        String loc = c.getHeaderField("Location");
                        if (loc == null) throw new IOException("redirect without location");
                        target = new URL(new URL(target), loc).toString();
                        continue;
                    }
                    InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                    String body = in == null ? "" : readText(in, 512 * 1024);
                    if (code >= 400) throw new IOException("HTTP " + code);
                    String found = extractStreamUrl(body);
                    if (found == null) throw new IOException("no stream url in response");
                    final String streamUrl = found;
                    runOnUiThread(() -> {
                        if (destroyed) return;
                        status.setVisibility(View.VISIBLE);
                        status.setText("جاري التشغيل...");
                        startExo(streamUrl, false);
                    });
                    return;
                } finally {
                    c.disconnect();
                }
            }
            throw new IOException("too many redirects");
        } catch (Exception e) {
            Log.w(TAG, "resolve failed: " + e.getMessage());
            runOnUiThread(() -> { if (!destroyed) showError("تعذر جلب رابط البث من المصدر"); });
        }
    }

    void retry() {
        if (destroyed) return;
        if (webMode) {
            if (webView != null) {
                webFailed = false;
                status.setVisibility(View.VISIBLE);
                status.setText("جاري فتح الصفحة...");
                webView.reload();
            }
            return;
        }
        if (resolvedUrl == null) {
            if (isJsonEndpoint(rawUrl)) {
                status.setVisibility(View.VISIBLE);
                status.setText("جاري تحضير الرابط...");
                new Thread(this::resolveJson).start();
            } else {
                openChannel();
            }
            return;
        }
        openChannel();
    }

    void showError(String msg) {
        status.setVisibility(View.VISIBLE);
        status.setText(msg + "\nاضغط لإعادة المحاولة");
        status.bringToFront();
    }

    @Override protected void onStart() {
        super.onStart();
        if (player != null && resumeOnStart) {
            resumeOnStart = false;
            player.play();
        }
    }

    @Override protected void onStop() {
        super.onStop();
        if (player != null) {
            resumeOnStart = player.isPlaying() || player.getPlaybackState() == Player.STATE_BUFFERING;
            player.pause();
        }
    }

    @Override protected void onPause() {
        super.onPause();
        if (webView != null) webView.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        releaseCurrent();
        super.onDestroy();
    }
}
