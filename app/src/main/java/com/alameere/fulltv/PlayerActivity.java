package com.alameere.fulltv;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.util.HashMap;
import java.util.Map;

public class PlayerActivity extends Activity {
    ExoPlayer player;
    TextView status;
    org.json.JSONArray alts;
    int altIdx = 0;
    boolean retriedPlain = false;
    String curName, curUrl, curUa, curRef;
    PlayerView view;
    TextView titleBar, qualityBtn;
    java.util.List<Extractor.Variant> variants = new java.util.ArrayList<>();
    String masterUrl, actualQuality = "";
    long resumePos = 0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new PlayerView(this);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        status = new TextView(this);
        status.setTextColor(Color.WHITE); status.setTextSize(15); status.setGravity(Gravity.CENTER);
        status.setPadding(32, 32, 32, 32);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        root.addView(status, lp);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0x88000000);
        bar.setPadding(24, 12, 24, 12);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        titleBar = new TextView(this);
        titleBar.setTextColor(Color.WHITE); titleBar.setTextSize(15);
        titleBar.setMaxLines(1); titleBar.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bar.addView(titleBar, new LinearLayout.LayoutParams(0, -2, 1));
        qualityBtn = new TextView(this);
        qualityBtn.setText("⚙ الجودة");
        qualityBtn.setTextColor(Color.BLACK); qualityBtn.setTextSize(16);
        qualityBtn.setBackgroundColor(0xFFF5C542);
        qualityBtn.setPadding(36, 14, 36, 14);
        qualityBtn.setFocusable(true);
        qualityBtn.setOnClickListener(v -> showQualities());
        bar.addView(qualityBtn);
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        TextView floatBtn = new TextView(this);
        floatBtn.setText("⚙ الجودة");
        floatBtn.setTextColor(Color.BLACK); floatBtn.setTextSize(16);
        floatBtn.setBackgroundColor(0xFFF5C542);
        floatBtn.setPadding(40, 18, 40, 18);
        floatBtn.setFocusable(true);
        floatBtn.setOnClickListener(v -> showQualities());
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        flp.setMargins(0, 0, 28, 110);
        root.addView(floatBtn, flp);
        setContentView(root);

        curName = getIntent().getStringExtra("name");
        curUrl = getIntent().getStringExtra("url");
        curUa = getIntent().getStringExtra("ua");
        curRef = getIntent().getStringExtra("referer");
        try { alts = new org.json.JSONArray(getIntent().getStringExtra("alts")); } catch (Exception e) { alts = new org.json.JSONArray(); }
        play(curName, curUrl, curUa, curRef);
    }

    void updateTitle() {
        titleBar.setText(curName + (actualQuality.isEmpty() ? "" : "  •  " + actualQuality));
    }

    void probeVariants(String url, String ua, String referer) {
        variants = new java.util.ArrayList<>();
        new Thread(() -> {
            try {
                Extractor.Resolved r = new Extractor.Resolved(url, ua, referer);
                java.util.List<Extractor.Variant> vs = Extractor.variants(r);
                runOnUiThread(() -> {
                    variants = vs;
                    qualityBtn.setText(vs.size() > 1 ? "الجودة (" + vs.size() + ")" : "الجودة");
                });
            } catch (Exception ignored) {}
        }).start();
    }

    void showQualities() {
        if (variants == null || variants.isEmpty()) {
            android.widget.Toast.makeText(this,
                actualQuality.isEmpty() ? "هذا المصدر يوفر جودة واحدة" :
                "هذا المصدر يوفر جودة واحدة فقط: " + actualQuality,
                android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        java.util.List<Extractor.Variant> sorted = new java.util.ArrayList<>(variants);
        java.util.Collections.sort(sorted, (a, b2) -> Integer.compare(b2.h, a.h));
        String[] labels = new String[sorted.size() + 1];
        labels[0] = "تلقائي (الأفضل حسب النت)";
        for (int i = 0; i < sorted.size(); i++) {
            Extractor.Variant v = sorted.get(i);
            labels[i + 1] = (v.h > 0 ? v.h + "p" : "جودة") +
                (v.bw > 0 ? "  •  " + Math.round(v.bw / 1000.0) + " kbps" : "");
        }
        new android.app.AlertDialog.Builder(this).setTitle("الجودة الحقيقية المتوفرة")
            .setItems(labels, (d, which) -> {
                resumePos = player != null ? player.getCurrentPosition() : 0;
                if (which == 0) play(curName, masterUrl, curUa, curRef);
                else {
                    Extractor.Variant v = sorted.get(which - 1);
                    if (v.url != null && !v.url.isEmpty()) play(curName, v.url, curUa, curRef);
                }
            }).show();
    }

    void play(String name, String url, String ua, String referer) {
        curName = name; curUrl = url; curUa = ua; curRef = referer;
        if (masterUrl == null || !url.contains("index") && variants.isEmpty()) masterUrl = url;
        updateTitle();
        probeVariants(url, ua, referer);
        status.setVisibility(View.VISIBLE);
        status.setText("جاري تشغيل " + name + "...");
        if (player != null) player.release();
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12000).setReadTimeoutMs(15000);
        http.setUserAgent(ua != null && !ua.isEmpty() ? ua :
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
        Map<String, String> headers = new HashMap<>();
        if (referer != null && !referer.isEmpty()) headers.put("Referer", referer);
        if (!headers.isEmpty()) http.setDefaultRequestProperties(headers);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
                .build();
        view.setPlayer(player);
        MediaItem.Builder item = new MediaItem.Builder().setUri(Uri.parse(url));
        String low = url.toLowerCase();
        if (low.contains(".m3u8")) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (low.contains(".mpd")) item.setMimeType(MimeTypes.APPLICATION_MPD);
        player.setMediaItem(item.build());
        player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.addListener(new Player.Listener() {
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) status.setVisibility(View.GONE);
                if (state == Player.STATE_BUFFERING) { status.setVisibility(View.VISIBLE); status.setText("جاري التحميل..."); }
            }
            public void onPlayerError(PlaybackException e) { onFail(); }
            public void onVideoSizeChanged(androidx.media3.common.VideoSize size) {
                if (size.height > 0) {
                    actualQuality = size.height + "p";
                    updateTitle();
                }
            }
        });
        player.prepare();
        if (resumePos > 0) { player.seekTo(resumePos); resumePos = 0; }
        player.play();
    }

    void onFail() {
        if (!retriedPlain && ((curUa != null && !curUa.isEmpty()) || (curRef != null && !curRef.isEmpty()))) {
            retriedPlain = true;
            status.setText("أعيد المحاولة بطريقة ثانية...");
            play(curName, curUrl, "", "");
            return;
        }
        if (altIdx < alts.length()) {
            org.json.JSONObject o = alts.optJSONObject(altIdx++);
            retriedPlain = false;
            status.setText("أجرّب مصدرًا آخر لنفس القناة (" + altIdx + ")...");
            play(o.optString("n"), o.optString("u"), o.optString("a"), o.optString("r"));
            return;
        }
        status.setVisibility(View.VISIBLE);
        status.setText("تعذر تشغيل هذه القناة الآن، جرّب قناة أخرى");
    }

    @Override protected void onStop() {
        super.onStop();
        if (player != null) player.pause();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (player != null) player.release();
    }
}
