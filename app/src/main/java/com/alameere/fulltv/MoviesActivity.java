package com.alameere.fulltv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

public class MoviesActivity extends Activity {
    static String savedSource = "WeCima";
    static final String[] CATS = {"الكل", "افلام اجنبي", "افلام عربي", "مسلسلات عربي", "مسلسلات اجنبي",
            "مسلسلات تركية", "مسلسلات اسيوية", "مسلسلات مدبلجة", "افلام هندي", "مسلسلات انمي", "افلام انمي"};
    final List<JSONObject> items = new ArrayList<>();
    String cat = "الكل", query = "", source = "WeCima";
    int page = 1;
    boolean loading = false;
    RecyclerView grid;
    Adapter adapter;
    ProgressBar spin;
    LinearLayout chips;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Api.init(this);
        source = savedSource;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(MainActivity.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                v.setPadding(0, bars.top, 0, bars.bottom);
                return insets;
            });
        }
        TextView title = new TextView(this);
        title.setText("الأفلام والمسلسلات");
        title.setTextColor(MainActivity.GOLD); title.setTextSize(22); title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(14), 0, dp(4));
        root.addView(title);
        EditText search = new EditText(this);
        search.setHint("ابحث عن فيلم أو مسلسل...");
        search.setHintTextColor(0xFF777777); search.setTextColor(Color.WHITE);
        search.setBackgroundColor(MainActivity.CARD);
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(dp(14), dp(8), dp(14), dp(8));
        root.addView(search, slp);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {
                query = s.toString().trim();
                if (query.length() >= 2 || query.isEmpty()) reload();
            }
            public void afterTextChanged(Editable s) {}
        });
        HorizontalScrollView shs = new HorizontalScrollView(this);
        shs.setHorizontalScrollBarEnabled(false);
        LinearLayout sourceChips = new LinearLayout(this);
        sourceChips.setPadding(dp(10), dp(4), dp(10), dp(2));
        shs.addView(sourceChips);
        root.addView(shs);
        for (String name : Sources.NAMES) {
            TextView t = new TextView(this);
            t.setText(name); t.setTextSize(14); t.setPadding(dp(16), dp(9), dp(16), dp(9));
            t.setTextColor(Color.WHITE);
            t.setBackgroundColor(name.equals(source) ? MainActivity.CRIMSON : MainActivity.CARD);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(8));
            t.setLayoutParams(lp);
            t.setFocusable(true);
            t.setOnClickListener(v -> { savedSource = name; recreate(); });
            sourceChips.addView(t);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        chips.setPadding(dp(10), dp(4), dp(10), dp(8));
        hs.addView(chips);
        root.addView(hs);
        buildChips();
        spin = new ProgressBar(this);
        spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(MainActivity.CRIMSON));
        root.addView(spin, new LinearLayout.LayoutParams(-1, dp(44)));
        grid = new RecyclerView(this);
        grid.setLayoutManager(new GridLayoutManager(this, 3));
        grid.setPadding(dp(8), 0, dp(8), dp(16));
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                GridLayoutManager lm = (GridLayoutManager) rv.getLayoutManager();
                if (!loading && lm.findLastVisibleItemPosition() > items.size() - 9) loadMore();
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        reload();
    }

    void buildChips() {
        chips.removeAllViews();
        for (String c : CATS) {
            TextView t = new TextView(this);
            t.setText(c); t.setTextSize(13); t.setPadding(dp(14), dp(7), dp(14), dp(7));
            boolean active = c.equals(cat);
            t.setTextColor(active ? Color.BLACK : Color.WHITE);
            t.setBackgroundColor(active ? MainActivity.GOLD : MainActivity.CARD);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(8));
            t.setLayoutParams(lp);
            t.setFocusable(true);
            t.setOnClickListener(v -> { cat = c; query = ""; buildChips(); reload(); });
            chips.addView(t);
        }
    }

    void reload() { page = 1; items.clear(); adapter.notifyDataSetChanged(); loadMore(); }

    void loadMore() {
        if (loading) return;
        loading = true;
        spin.setVisibility(View.VISIBLE);
        final int p = page;
        Api.IO.execute(() -> {
            try {
                List<JSONObject> got = "WeCima".equals(source)
                        ? Mov.posts("الكل".equals(cat) ? "" : cat, query, p)
                        : Sources.list(source, query, p);
                runOnUiThread(() -> {
                    loading = false; spin.setVisibility(View.GONE);
                    items.addAll(got); page = p + 1;
                    adapter.notifyDataSetChanged();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    loading = false; spin.setVisibility(View.GONE);
                    Toast.makeText(this, "تعذر التحميل: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void play(JSONObject post) {
        ProgressDialog d = new ProgressDialog(this);
        d.setMessage("جاري تجهيز السيرفرات...");
        d.setCancelable(true);
        d.show();
        String realId = post.optString("realid", post.optString("id"));
        String slug = post.optString("wecima_slug");
        boolean generic = post.has("src");
        String title = post.optString("title");
        Api.IO.execute(() -> {
            JSONArray servers = generic ? Sources.servers(post) : Mov.servers(realId, slug);
            JSONArray playable = new JSONArray();
            for (int i = 0; i < servers.length(); i++) {
                JSONObject s = servers.optJSONObject(i);
                if (s == null) continue;
                try {
                    Extractor.Resolved r = Extractor.resolve(s.optString("url"), s.optString("ua"));
                    if (r != null && r.url != null && !r.url.isEmpty()) {
                        playable.put(new JSONObject().put("n", s.optString("name"))
                                .put("u", r.url).put("a", r.ua == null ? "" : r.ua)
                                .put("r", r.referer == null ? s.optString("referer") : r.referer));
                    }
                } catch (Exception ignored) {}
            }
            runOnUiThread(() -> {
                if (!d.isShowing()) return;
                d.dismiss();
                if (playable.length() == 0) {
                    if (servers.length() > 0) sniff(servers, title);
                    else Toast.makeText(this, "تعذر استخراج البث، جرّب عملًا آخر", Toast.LENGTH_LONG).show();
                    return;
                }
                String[] names = new String[playable.length()];
                for (int i = 0; i < playable.length(); i++) names[i] = playable.optJSONObject(i).optString("n");
                new AlertDialog.Builder(this).setTitle("اختر السيرفر")
                        .setItems(names, (dlg, which) -> {
                            JSONObject s = playable.optJSONObject(which);
                            JSONArray alts = new JSONArray();
                            for (int i = 0; i < playable.length(); i++) if (i != which) alts.put(playable.optJSONObject(i));
                            Intent intent = new Intent(this, PlayerActivity.class);
                            intent.putExtra("name", title);
                            intent.putExtra("url", s.optString("u"));
                            intent.putExtra("ua", s.optString("a"));
                            intent.putExtra("referer", s.optString("r"));
                            intent.putExtra("alts", alts.toString());
                            startActivity(intent);
                        }).show();
            });
        });
    }

    android.webkit.WebView sniffer;
    void sniff(JSONArray servers, String title) {
        Toast.makeText(this, "جاري سحب البث...", Toast.LENGTH_SHORT).show();
        final int[] idx = {0};
        final boolean[] done = {false};
        sniffer = new android.webkit.WebView(this);
        sniffer.setAlpha(0f);
        addContentView(sniffer, new android.widget.FrameLayout.LayoutParams(-1, -1));
        android.webkit.WebSettings ws = sniffer.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setUserAgentString(Api.BROWSER_UA);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(sniffer, true);
        sniffer.setWebViewClient(new android.webkit.WebViewClient() {
            public android.webkit.WebResourceResponse shouldInterceptRequest(
                    android.webkit.WebView v, android.webkit.WebResourceRequest req) {
                String u = req.getUrl().toString();
                String low = u.toLowerCase();
                if (!done[0] && (low.contains(".m3u8") || low.contains(".mp4"))
                        && !low.contains("thumb") && !low.contains("preview")) {
                    done[0] = true;
                    runOnUiThread(() -> {
                        Intent intent = new Intent(MoviesActivity.this, PlayerActivity.class);
                        intent.putExtra("name", title);
                        intent.putExtra("url", u);
                        intent.putExtra("ua", Api.BROWSER_UA);
                        intent.putExtra("referer", servers.optJSONObject(Math.min(idx[0], servers.length() - 1)).optString("url"));
                        intent.putExtra("alts", "[]");
                        startActivity(intent);
                        stopSniffer();
                    });
                }
                return null;
            }
            public void onPageFinished(android.webkit.WebView v, String url) {
                v.evaluateJavascript("(function(){document.querySelectorAll('video').forEach(function(x){x.muted=true;x.play();});"
                        + "document.querySelectorAll('.play,.vjs-big-play-button,[class*=play]').forEach(function(x){x.click();});})()", null);
            }
        });
        Runnable next = new Runnable() {
            public void run() {
                if (done[0]) return;
                if (idx[0] >= servers.length()) {
                    Toast.makeText(MoviesActivity.this, "تعذر استخراج البث، جرّب عملًا آخر", Toast.LENGTH_LONG).show();
                    stopSniffer();
                    return;
                }
                JSONObject sv = servers.optJSONObject(idx[0]++);
                java.util.Map<String, String> h = new java.util.HashMap<>();
                if (!sv.optString("referer").isEmpty()) h.put("Referer", sv.optString("referer"));
                sniffer.loadUrl(sv.optString("url"), h);
                sniffer.postDelayed(this, 20000);
            }
        };
        next.run();
    }

    void stopSniffer() {
        if (sniffer != null) {
            try {
                sniffer.stopLoading();
                ViewGroup parent = (ViewGroup) sniffer.getParent();
                if (parent != null) parent.removeView(sniffer);
                sniffer.destroy();
            } catch (Exception ignored) {}
            sniffer = null;
        }
    }

    @Override protected void onDestroy() {
        stopSniffer();
        super.onDestroy();
    }

    class Adapter extends RecyclerView.Adapter<Adapter.H> {
        class H extends RecyclerView.ViewHolder {
            ImageView img; TextView name;
            H(View v) { super(v); img = (ImageView) ((LinearLayout) v).getChildAt(0);
                name = (TextView) ((LinearLayout) v).getChildAt(1); }
        }
        public H onCreateViewHolder(ViewGroup p, int t) {
            LinearLayout card = new LinearLayout(MoviesActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(MainActivity.CARD);
            card.setPadding(dp(6), dp(6), dp(6), dp(6));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            card.setLayoutParams(lp);
            card.setFocusable(true);
            ImageView img = new ImageView(MoviesActivity.this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(img, new LinearLayout.LayoutParams(-1, dp(150)));
            TextView name = new TextView(MoviesActivity.this);
            name.setTextColor(Color.WHITE); name.setTextSize(12); name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            card.addView(name);
            return new H(card);
        }
        public void onBindViewHolder(H h, int pos) {
            JSONObject post = items.get(pos);
            h.name.setText(post.optString("title"));
            String thumb = post.optString("thumbnail");
            if (thumb.startsWith("http")) Glide.with(MoviesActivity.this).load(thumb).into(h.img);
            else h.img.setImageDrawable(null);
            h.itemView.setOnClickListener(v -> play(post));
        }
        public int getItemCount() { return items.size(); }
    }
}
