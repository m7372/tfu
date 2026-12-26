package com.alameere.fulltv;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

public class MainActivity extends Activity {
    static final int BG = 0xFF0B0B12, CARD = 0xFF1A1A26, GOLD = 0xFFD4AF37, CRIMSON = 0xFFC8102E;
    final List<JSONObject> all = new ArrayList<>();
    final List<JSONObject> shown = new ArrayList<>();
    final Map<String, Integer> groups = new LinkedHashMap<>();
    String group = "الكل";
    String query = "";
    boolean favOnly = false;
    SharedPreferences prefs;
    RecyclerView grid;
    Adapter adapter;
    TextView countTv;
    LinearLayout chips;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("fulltv", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView title = new TextView(this);
        title.setText("الأميري فل TV");
        title.setTextColor(GOLD); title.setTextSize(24); title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(16), 0, dp(4));
        root.addView(title);
        countTv = new TextView(this);
        countTv.setTextColor(0xFFAAAAAA); countTv.setTextSize(12); countTv.setGravity(Gravity.CENTER);
        root.addView(countTv);

        TextView moviesBtn = new TextView(this);
        moviesBtn.setText("🎬 الأفلام والمسلسلات");
        moviesBtn.setTextColor(Color.BLACK); moviesBtn.setTextSize(16);
        moviesBtn.setGravity(Gravity.CENTER);
        moviesBtn.setBackgroundColor(GOLD);
        moviesBtn.setPadding(0, dp(12), 0, dp(12));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.setMargins(dp(14), dp(10), dp(14), 0);
        moviesBtn.setLayoutParams(mlp);
        moviesBtn.setFocusable(true);
        moviesBtn.setOnClickListener(v -> startActivity(new Intent(this, MoviesActivity.class)));
        root.addView(moviesBtn);

        EditText search = new EditText(this);
        search.setHint("ابحث عن قناة...");
        search.setHintTextColor(0xFF777777); search.setTextColor(Color.WHITE);
        search.setBackgroundColor(CARD); search.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(dp(14), dp(10), dp(14), dp(8));
        root.addView(search, slp);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) { query = s.toString().trim(); apply(); }
            public void afterTextChanged(Editable s) {}
        });

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        chips.setPadding(dp(10), dp(4), dp(10), dp(8));
        hs.addView(chips);
        root.addView(hs);

        ProgressBar spin = new ProgressBar(this);
        spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(CRIMSON));
        root.addView(spin, new LinearLayout.LayoutParams(-1, dp(48)));

        grid = new RecyclerView(this);
        grid.setLayoutManager(new GridLayoutManager(this, 3));
        grid.setPadding(dp(8), 0, dp(8), dp(16));
        adapter = new Adapter();
        grid.setAdapter(adapter);
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        new Thread(() -> {
            try {
                loadChannels();
                runOnUiThread(() -> { spin.setVisibility(View.GONE); buildChips(); apply(); });
            } catch (Exception e) {
                runOnUiThread(() -> { spin.setVisibility(View.GONE); countTv.setText("تعذر تحميل القنوات: " + e.getMessage()); });
            }
        }).start();
    }

    void loadChannels() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        for (int i = 0; i < 6; i++) {
            InputStream in = getAssets().open("channels" + i + ".b64");
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
        }
        byte[] gz = Base64.decode(bos.toString("UTF-8"), Base64.DEFAULT);
        GZIPInputStream gin = new GZIPInputStream(new java.io.ByteArrayInputStream(gz));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while ((n = gin.read(buf)) > 0) out.write(buf, 0, n);
        JSONArray a = new JSONArray(out.toString("UTF-8"));
        for (int i = 0; i < a.length(); i++) {
            JSONObject c = a.getJSONObject(i);
            all.add(c);
            String g = c.optString("g", "عام");
            groups.put(g, groups.containsKey(g) ? groups.get(g) + 1 : 1);
        }
    }

    void buildChips() {
        chips.removeAllViews();
        addChip("الكل");
        addChip("★ المفضلة");
        List<Map.Entry<String, Integer>> list = new ArrayList<>(groups.entrySet());
        list.sort((x, y) -> y.getValue() - x.getValue());
        for (int i = 0; i < Math.min(80, list.size()); i++) addChip(list.get(i).getKey());
    }

    void addChip(String name) {
        TextView t = new TextView(this);
        t.setText(name); t.setTextSize(13); t.setPadding(dp(14), dp(7), dp(14), dp(7));
        boolean active = name.equals(group) || (favOnly && name.startsWith("★"));
        t.setTextColor(active ? Color.BLACK : Color.WHITE);
        t.setBackgroundColor(active ? GOLD : CARD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(dp(8));
        t.setLayoutParams(lp);
        t.setFocusable(true);
        t.setOnClickListener(v -> {
            if (name.startsWith("★")) { favOnly = true; group = "الكل"; }
            else { favOnly = false; group = name; }
            buildChips(); apply();
        });
        chips.addView(t);
    }

    Set<String> favs() { return new HashSet<>(prefs.getStringSet("favs", new HashSet<>())); }

    void apply() {
        shown.clear();
        Set<String> f = favs();
        String q = query.toLowerCase();
        for (JSONObject c : all) {
            if (favOnly && !f.contains(c.optString("u"))) continue;
            if (!favOnly && !"الكل".equals(group) && !group.equals(c.optString("g"))) continue;
            if (!q.isEmpty() && !c.optString("n").toLowerCase().contains(q)) continue;
            shown.add(c);
            if (shown.size() >= 900) break;
        }
        countTv.setText(shown.size() + " قناة");
        adapter.notifyDataSetChanged();
        grid.scrollToPosition(0);
    }

    class Adapter extends RecyclerView.Adapter<Adapter.H> {
        class H extends RecyclerView.ViewHolder {
            ImageView img; TextView name, star;
            H(View v) { super(v); img = (ImageView) ((LinearLayout) v).getChildAt(0);
                name = (TextView) ((LinearLayout) v).getChildAt(1);
                star = (TextView) ((LinearLayout) v).getChildAt(2); }
        }
        public H onCreateViewHolder(ViewGroup p, int t) {
            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(CARD);
            card.setPadding(dp(8), dp(8), dp(8), dp(6));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            card.setLayoutParams(lp);
            card.setFocusable(true);
            ImageView img = new ImageView(MainActivity.this);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(img, new LinearLayout.LayoutParams(-1, dp(64)));
            TextView name = new TextView(MainActivity.this);
            name.setTextColor(Color.WHITE); name.setTextSize(12); name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            card.addView(name);
            TextView star = new TextView(MainActivity.this);
            star.setGravity(Gravity.CENTER); star.setTextSize(16);
            card.addView(star);
            return new H(card);
        }
        public void onBindViewHolder(H h, int pos) {
            JSONObject c = shown.get(pos);
            h.name.setText(c.optString("n"));
            String logo = c.optString("i");
            if (logo.startsWith("http")) Glide.with(MainActivity.this).load(logo).into(h.img);
            else h.img.setImageDrawable(null);
            boolean fav = favs().contains(c.optString("u"));
            h.star.setText(fav ? "★" : "☆");
            h.star.setTextColor(fav ? GOLD : 0xFF666666);
            h.star.setOnClickListener(v -> {
                Set<String> f = favs();
                if (fav) f.remove(c.optString("u")); else f.add(c.optString("u"));
                prefs.edit().putStringSet("favs", f).apply();
                if (favOnly) apply(); else notifyItemChanged(pos);
            });
            h.itemView.setOnClickListener(v -> {
                Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                i.putExtra("name", c.optString("n"));
                i.putExtra("url", c.optString("u"));
                i.putExtra("ua", c.optString("a"));
                i.putExtra("referer", c.optString("r"));
                JSONArray alts = new JSONArray();
                String base = c.optString("n").toLowerCase().replaceAll("[^\\p{L}\\p{N}]", "");
                for (JSONObject o : all) {
                    String on = o.optString("n").toLowerCase().replaceAll("[^\\p{L}\\p{N}]", "");
                    if (on.equals(base) && !o.optString("u").equals(c.optString("u"))) alts.put(o);
                    if (alts.length() >= 8) break;
                }
                i.putExtra("alts", alts.toString());
                startActivity(i);
            });
        }
        public int getItemCount() { return shown.size(); }
    }
}
