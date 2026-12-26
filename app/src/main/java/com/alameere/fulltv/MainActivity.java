package com.alameere.fulltv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

public class MainActivity extends Activity {
    static final int BG = 0xFF0B0B12, CARD = 0xFF1A1A26, GOLD = 0xFFD4AF37, CRIMSON = 0xFFC8102E;
    final List<JSONObject> all = new ArrayList<>();
    final List<JSONObject> shown = new ArrayList<>();
    final Map<String, Integer> groups = new LinkedHashMap<>();
    final List<Map.Entry<String, Integer>> groupList = new ArrayList<>();
    String group = "الكل";
    String query = "";
    String normQuery = "";
    boolean favOnly = false;
    SharedPreferences prefs;
    RecyclerView grid;
    Adapter adapter;
    TextView countTv;
    LinearLayout chips;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    static String txt(JSONObject o, String key) {
        return o == null || o.isNull(key) ? "" : o.optString(key, "");
    }

    static String groupOf(JSONObject o) {
        String g = txt(o, "g");
        return g.isEmpty() ? "عام" : g;
    }

    static String norm(String s) {
        if (s == null) return "";
        String x = s.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(x.length());
        for (int i = 0; i < x.length(); i++) {
            char c = x.charAt(i);
            if (c >= 0x064B && c <= 0x065F) continue;
            if (c == 0x0640) continue;
            if (c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ') c = 'ا';
            else if (c == 'ى' || c == 'ئ') c = 'ي';
            else if (c == 'ة') c = 'ه';
            else if (c == 'ؤ') c = 'و';
            sb.append(c);
        }
        return sb.toString();
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("fulltv", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                v.setPadding(0, bars.top, 0, bars.bottom);
                return insets;
            });
        }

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
            public void onTextChanged(CharSequence s, int a, int c, int d) {
                query = s.toString().trim();
                normQuery = norm(query);
                apply();
            }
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
        int cols = Math.max(3, getResources().getConfiguration().screenWidthDp / 110);
        grid.setLayoutManager(new GridLayoutManager(this, cols));
        grid.setPadding(dp(8), 0, dp(8), dp(16));
        adapter = new Adapter();
        grid.setAdapter(adapter);
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        new Thread(() -> {
            try {
                loadChannels();
                groupList.clear();
                groupList.addAll(groups.entrySet());
                groupList.sort((x, y) -> y.getValue() - x.getValue());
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
            try {
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            } finally {
                in.close();
            }
        }
        byte[] gz = Base64.decode(bos.toString("UTF-8"), Base64.DEFAULT);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPInputStream gin = new GZIPInputStream(new java.io.ByteArrayInputStream(gz))) {
            while ((n = gin.read(buf)) > 0) out.write(buf, 0, n);
        }
        JSONArray a = new JSONArray(out.toString("UTF-8"));
        for (int i = 0; i < a.length(); i++) {
            JSONObject c = a.getJSONObject(i);
            all.add(c);
            String g = groupOf(c);
            groups.put(g, groups.containsKey(g) ? groups.get(g) + 1 : 1);
        }
    }

    void buildChips() {
        chips.removeAllViews();
        addChip("الكل");
        addChip("★ المفضلة");
        int max = Math.min(60, groupList.size());
        boolean selectedInTop = false;
        for (int i = 0; i < max; i++) {
            String gname = groupList.get(i).getKey();
            if (!favOnly && gname.equals(group)) selectedInTop = true;
            addChip(gname);
        }
        if (!favOnly && !"الكل".equals(group) && !selectedInTop) addChip(group);
        if (groupList.size() > max) {
            TextView more = new TextView(this);
            more.setText("كل التصنيفات (" + groupList.size() + ") ▾");
            more.setTextSize(13); more.setPadding(dp(14), dp(7), dp(14), dp(7));
            more.setTextColor(Color.BLACK);
            more.setBackgroundColor(GOLD);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(8));
            more.setLayoutParams(lp);
            more.setFocusable(true);
            more.setOnClickListener(v -> showGroupPicker());
            chips.addView(more);
        }
    }

    void showGroupPicker() {
        String[] labels = new String[groupList.size()];
        int checked = -1;
        for (int i = 0; i < groupList.size(); i++) {
            Map.Entry<String, Integer> e = groupList.get(i);
            labels[i] = e.getKey() + "  (" + e.getValue() + ")";
            if (!favOnly && e.getKey().equals(group)) checked = i;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("كل التصنيفات");
        b.setSingleChoiceItems(labels, checked, (d, which) -> {
            favOnly = false;
            group = groupList.get(which).getKey();
            buildChips();
            apply();
            d.dismiss();
        });
        b.setNegativeButton("إلغاء", null);
        b.show();
    }

    void addChip(String name) {
        TextView t = new TextView(this);
        t.setText(name); t.setTextSize(13); t.setPadding(dp(14), dp(7), dp(14), dp(7));
        boolean favChip = name.startsWith("★");
        boolean active = favChip ? favOnly : (!favOnly && name.equals(group));
        t.setTextColor(active ? Color.BLACK : Color.WHITE);
        t.setBackgroundColor(active ? GOLD : CARD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(dp(8));
        t.setLayoutParams(lp);
        t.setFocusable(true);
        t.setOnClickListener(v -> {
            if (favChip) { favOnly = true; group = "الكل"; }
            else { favOnly = false; group = name; }
            buildChips(); apply();
        });
        chips.addView(t);
    }

    Set<String> favs() {
        Set<String> s = prefs.getStringSet("favs", null);
        return s == null ? new HashSet<>() : new HashSet<>(s);
    }

    void apply() {
        shown.clear();
        Set<String> f = favs();
        for (JSONObject c : all) {
            if (favOnly && !f.contains(txt(c, "u"))) continue;
            if (!favOnly && !"الكل".equals(group) && !group.equals(groupOf(c))) continue;
            if (!normQuery.isEmpty() && !norm(txt(c, "n")).contains(normQuery)) continue;
            shown.add(c);
        }
        if (shown.isEmpty()) countTv.setText(favOnly ? "لا توجد قنوات مفضلة" : "لا توجد نتائج");
        else countTv.setText(shown.size() + " قناة");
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
            h.name.setText(txt(c, "n"));
            String logo = txt(c, "i");
            if (logo.startsWith("http")) {
                Glide.with(MainActivity.this).load(logo)
                        .placeholder(R.drawable.ic_launcher)
                        .error(R.drawable.ic_launcher)
                        .into(h.img);
            } else {
                h.img.setImageResource(R.drawable.ic_launcher);
            }
            boolean fav = favs().contains(txt(c, "u"));
            h.star.setText(fav ? "★" : "☆");
            h.star.setTextColor(fav ? GOLD : 0xFF666666);
            h.star.setOnClickListener(v -> {
                Set<String> f = favs();
                String u = txt(c, "u");
                if (fav) f.remove(u); else f.add(u);
                prefs.edit().putStringSet("favs", f).apply();
                if (favOnly) apply(); else notifyItemChanged(pos);
            });
            h.itemView.setOnClickListener(v -> {
                Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                i.putExtra("name", txt(c, "n"));
                i.putExtra("url", txt(c, "u"));
                i.putExtra("ua", txt(c, "a"));
                i.putExtra("referer", txt(c, "r"));
                JSONArray alts = new JSONArray();
                String base = norm(txt(c, "n")).replaceAll("[^\\p{L}\\p{N}]", "");
                for (JSONObject o : all) {
                    String on = norm(txt(o, "n")).replaceAll("[^\\p{L}\\p{N}]", "");
                    if (!base.isEmpty() && on.equals(base) && !txt(o, "u").equals(txt(c, "u"))) alts.put(o);
                    if (alts.length() >= 8) break;
                }
                i.putExtra("alts", alts.toString());
                startActivity(i);
            });
        }
        public int getItemCount() { return shown.size(); }
    }
}
