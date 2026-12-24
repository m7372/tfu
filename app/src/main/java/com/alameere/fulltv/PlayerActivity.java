package com.alameere.fulltv;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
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

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        PlayerView view = new PlayerView(this);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        status = new TextView(this);
        status.setTextColor(Color.WHITE); status.setTextSize(15); status.setGravity(Gravity.CENTER);
        status.setPadding(32, 32, 32, 32);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        root.addView(status, lp);
        setContentView(root);

        String name = getIntent().getStringExtra("name");
        String url = getIntent().getStringExtra("url");
        String ua = getIntent().getStringExtra("ua");
        String referer = getIntent().getStringExtra("referer");
        status.setText("جاري تشغيل " + name + "...");

        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15000).setReadTimeoutMs(20000);
        if (ua != null && !ua.isEmpty()) http.setUserAgent(ua);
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
            public void onPlayerError(PlaybackException e) {
                status.setVisibility(View.VISIBLE);
                status.setText("تعذر تشغيل هذه القناة الآن، جرّب قناة أخرى");
            }
        });
        player.prepare();
        player.play();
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
