package com.conconc.queststore;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    // The store reads this file. Edit it on GitHub and the store updates.
    static final String CATALOG_URL =
        "https://raw.githubusercontent.com/ConConC-Rah/quest-store/main/catalog.json";

    static final int GREEN = Color.rgb(1, 135, 95);
    static final int GREEN_LIGHT = Color.rgb(225, 245, 236);
    static final int TEXT = Color.rgb(32, 33, 36);
    static final int TEXT2 = Color.rgb(95, 99, 104);
    static final int LINE = Color.rgb(218, 220, 224);

    final ExecutorService net = Executors.newFixedThreadPool(4);
    final Handler ui = new Handler(Looper.getMainLooper());
    final Map<String, Bitmap> iconCache = new HashMap<>();
    final Map<String, String> progress = new HashMap<>(); // package -> "42%" while downloading

    JSONArray apps = new JSONArray();
    String device = isQuest() ? "vr" : "phone"; // vr | phone
    String category = "game";   // game | app
    JSONObject detail = null;   // app being viewed, or null for home
    boolean selfUpdateStarted = false;

    FrameLayout root;
    LinearLayout content;
    TextView status;

    // ---------- lifecycle ----------

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.WHITE);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);
        render();
    }

    @Override protected void onResume() { super.onResume(); load(); }

    @Override public void onBackPressed() {
        if (detail != null) { detail = null; render(); } else super.onBackPressed();
    }

    void load() {
        net.execute(() -> {
            try {
                JSONObject cat = new JSONObject(readUrl(CATALOG_URL + "?t=" + System.currentTimeMillis()));
                JSONArray a = cat.optJSONArray("apps");
                JSONObject store = cat.optJSONObject("store");
                ui.post(() -> {
                    apps = a == null ? new JSONArray() : filterOutSelf(a);
                    render();
                    if (store != null) maybeSelfUpdate(store);
                });
            } catch (Exception e) {
                ui.post(() -> { if (status != null) status.setText("Can't reach the catalog. Check your Wi-Fi and press refresh."); });
            }
        });
    }

    JSONArray filterOutSelf(JSONArray a) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !getPackageName().equals(o.optString("package"))) out.put(o);
        }
        return out;
    }

    // The store updates itself: if the catalog says a newer store exists, install it.
    void maybeSelfUpdate(JSONObject store) {
        if (selfUpdateStarted) return;
        int latest = store.optInt("version_code", 0);
        int mine = installedVersion(getPackageName());
        String url = store.optString("apk_url");
        if (latest > mine && !url.isEmpty() && getPackageManager().canRequestPackageInstalls()) {
            selfUpdateStarted = true;
            Toast.makeText(this, "Updating Quest Store...", Toast.LENGTH_LONG).show();
            download(getPackageName(), url);
        }
    }

    // ---------- rendering ----------

    void render() {
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.START | Gravity.TOP);
        int pad = narrow() ? 16 : 40;
        content.setPadding(dp(pad), dp(16), dp(pad), dp(40));
        sv.addView(content, new FrameLayout.LayoutParams(-1, -2, Gravity.START | Gravity.TOP));
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1, Gravity.START | Gravity.TOP));
        if (detail == null) renderHome(); else renderDetail(detail);
    }

    void renderHome() {
        // Top bar: logo, title, category tabs, refresh
        LinearLayout top = row();
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        top.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView brand = text("Quest Store", 24, TEXT, false);
        brand.setPadding(dp(10), 0, dp(36), 0);
        top.addView(brand);
        LinearLayout tabs = row();
        tabs.addView(tab("Games", "game"));
        tabs.addView(tab("Apps", "app"));
        if (!narrow()) top.addView(tabs);
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        TextView refresh = pill(narrow() ? "↻" : "↻  Refresh", false);
        refresh.setOnClickListener(v -> { status.setText("Refreshing..."); load(); });
        top.addView(refresh);
        content.addView(top);
        if (narrow()) { tabs.setPadding(0, dp(8), 0, 0); content.addView(tabs); }

        // Device chips
        LinearLayout chips = row();
        chips.setPadding(0, dp(18), 0, dp(18));
        chips.addView(chip("🥽  VR", "vr"));
        chips.addView(chip("📱  Phone", "phone"));
        content.addView(chips);

        status = text("", 14, TEXT2, false);
        content.addView(status);

        List<JSONObject> shown = new ArrayList<>();
        for (int i = 0; i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i);
            if (a == null) continue;
            String d = a.optString("device", "vr");
            String c = a.optString("category", "game");
            boolean devOk = d.equals(device) || d.equals("both");
            if (devOk && c.equals(category)) shown.add(a);
        }
        if (shown.isEmpty()) {
            status.setText(apps.length() == 0 ? "Loading..." :
                "No " + (category.equals("game") ? "games" : "apps") + " for " + (device.equals("vr") ? "VR" : "phone") + " yet.");
            return;
        }

        // Featured banner: first app marked "featured", else the first one shown
        JSONObject feat = shown.get(0);
        for (JSONObject a : shown) if (a.optBoolean("featured")) { feat = a; break; }
        content.addView(banner(feat));

        // Recommended row
        content.addView(heading("Recommended for you"));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tiles = row();
        tiles.setGravity(Gravity.TOP);
        for (JSONObject a : shown) tiles.addView(tile(a));
        hs.addView(tiles);
        content.addView(hs);

        // Full list
        content.addView(heading("All " + (category.equals("game") ? "games" : "apps")));
        for (JSONObject a : shown) content.addView(listRow(a));
    }

    View banner(JSONObject a) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(round(Color.rgb(16, 18, 22), 24));
        clip(box, 24);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(narrow() ? 330 : 300));
        lp.setMargins(0, dp(8), 0, dp(8));
        box.setLayoutParams(lp);

        String bannerUrl = a.optString("banner_url");
        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setAlpha(0.55f);
        box.addView(art, new FrameLayout.LayoutParams(-1, -1));
        loadImage(bannerUrl.isEmpty() ? a.optString("icon_url") : bannerUrl, art);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.BOTTOM | Gravity.START);
        col.setPadding(dp(32), dp(28), dp(32), dp(28));
        TextView title = text(a.optString("tagline", a.optString("name")), narrow() ? 24 : 34, Color.WHITE, true);
        col.addView(title);
        TextView sub = text(a.optString("description"), 16, Color.rgb(220, 220, 220), false);
        sub.setMaxLines(2); sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(0, dp(6), 0, dp(18));
        col.addView(sub, new LinearLayout.LayoutParams(narrow() ? -1 : dp(620), -2));

        LinearLayout r = row();
        ImageView ic = icon(a, 64, 14);
        r.addView(ic);
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(14), 0, dp(28), 0);
        names.addView(text(a.optString("name"), 18, Color.WHITE, false));
        names.addView(text(deviceLabel(a) + (a.optString("version_name").isEmpty() ? "" : "  •  v" + a.optString("version_name")), 13, Color.rgb(200, 200, 200), false));
        r.addView(names);
        if (narrow()) { col.addView(r); View ab = actionButton(a, false); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2); bl.topMargin = dp(14); col.addView(ab, bl); }
        else { r.addView(actionButton(a, true)); col.addView(r); }
        box.addView(col, new FrameLayout.LayoutParams(-1, -1));
        box.setOnClickListener(v -> open(a));
        return box;
    }

    View tile(JSONObject a) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(0, 0, dp(22), 0);
        int ts = narrow() ? 104 : 150;
        t.addView(icon(a, ts, narrow() ? 22 : 30));
        TextView n = text(a.optString("name"), 16, TEXT, false);
        n.setPadding(0, dp(10), 0, 0);
        n.setMaxLines(1); n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n, new LinearLayout.LayoutParams(dp(ts), -2));
        t.addView(text(stateLabel(a), 13, TEXT2, false));
        t.setOnClickListener(v -> open(a));
        return t;
    }

    View listRow(JSONObject a) {
        LinearLayout r = row();
        r.setPadding(0, dp(12), 0, dp(12));
        r.addView(icon(a, 72, 16));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), 0, dp(16), 0);
        col.addView(text(a.optString("name"), 17, TEXT, false));
        TextView d = text(a.optString("description"), 14, TEXT2, false);
        d.setMaxLines(1); d.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(d);
        col.addView(text(deviceLabel(a), 12, GREEN, false));
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(actionButton(a, false));
        r.setOnClickListener(v -> open(a));
        return r;
    }

    void renderDetail(JSONObject a) {
        TextView back = text("←  Back", 16, GREEN, true);
        back.setPadding(0, dp(4), 0, dp(20));
        back.setOnClickListener(v -> onBackPressed());
        content.addView(back);

        LinearLayout head = row();
        head.setGravity(Gravity.TOP | Gravity.START);
        if (narrow()) head.setOrientation(LinearLayout.VERTICAL);
        head.addView(icon(a, narrow() ? 96 : 140, 24));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(narrow() ? 0 : dp(28), narrow() ? dp(16) : 0, 0, 0);
        col.addView(text(a.optString("name"), 34, TEXT, false));
        if (!a.optString("developer").isEmpty()) col.addView(text(a.optString("developer"), 16, GREEN, true));
        String meta = deviceLabel(a) + (a.optString("version_name").isEmpty() ? "" : "  •  Version " + a.optString("version_name"));
        TextView m = text(meta, 14, TEXT2, false);
        m.setPadding(0, dp(6), 0, dp(18));
        col.addView(m);
        View btn = actionButton(a, true);
        col.addView(btn);
        head.addView(col);
        content.addView(head);

        JSONArray shots = a.optJSONArray("screenshots");
        if (shots != null && shots.length() > 0) {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setPadding(0, dp(28), 0, 0);
            LinearLayout r = row();
            for (int i = 0; i < shots.length(); i++) {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(round(LINE, 14));
                clip(iv, 14);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(420), dp(236));
                lp.setMargins(0, 0, dp(14), 0);
                r.addView(iv, lp);
                loadImage(shots.optString(i), iv);
            }
            hs.addView(r);
            content.addView(hs);
        }

        content.addView(heading("About this " + (a.optString("category", "game").equals("app") ? "app" : "game")));
        TextView desc = text(a.optString("description"), 16, TEXT, false);
        desc.setLineSpacing(0, 1.3f);
        content.addView(desc);
    }

    // ---------- install button ----------

    String stateLabel(JSONObject a) {
        String pkg = a.optString("package");
        if (progress.containsKey(pkg)) return progress.get(pkg);
        int have = installedVersion(pkg);
        if (have < 0) return "Not installed";
        if (have < a.optInt("version_code", 0)) return "Update available";
        return "Installed";
    }

    View actionButton(JSONObject a, boolean big) {
        String pkg = a.optString("package");
        int have = installedVersion(pkg);
        int want = a.optInt("version_code", 0);
        String label;
        boolean filled = true;
        if (progress.containsKey(pkg)) label = progress.get(pkg);
        else if (have < 0) label = "Install";
        else if (have < want) label = "Update";
        else { label = "Open"; filled = false; }
        TextView b = pill(label, filled);
        if (big) { b.setTextSize(17); b.setPadding(dp(40), dp(12), dp(40), dp(12)); }
        final boolean isOpen = label.equals("Open");
        b.setOnClickListener(v -> {
            if (progress.containsKey(pkg)) return;
            if (isOpen) {
                Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) startActivity(li);
                else Toast.makeText(this, "Launch it from your Quest library (Unknown Sources)", Toast.LENGTH_LONG).show();
            } else {
                if (!getPackageManager().canRequestPackageInstalls()) { askInstallPermission(); return; }
                download(pkg, a.optString("apk_url"));
            }
        });
        return b;
    }

    void askInstallPermission() {
        Toast.makeText(this, "Allow Quest Store to install apps, then come back", Toast.LENGTH_LONG).show();
        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
    }

    void setProgress(String pkg, String p) {
        if (p == null) progress.remove(pkg); else progress.put(pkg, p);
        render();
    }

    void download(String pkg, String url) {
        setProgress(pkg, "Starting...");
        net.execute(() -> {
            try {
                PackageInstaller pi = getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(pkg);
                int id = pi.createSession(p);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    HttpURLConnection c = open(url);
                    long total = c.getContentLengthLong();
                    CountingStream in = new CountingStream(c.getInputStream(), total, pkg);
                    if (url.toLowerCase(Locale.US).endsWith(".xapk")) {
                        installXapk(s, pkg, in);
                    } else {
                        try (OutputStream out = s.openWrite("app.apk", 0, total > 0 ? total : -1)) {
                            copy(in, out);
                            s.fsync(out);
                        }
                    }
                    in.close();
                    ui.post(() -> setProgress(pkg, "Installing..."));
                    Intent cb = new Intent(this, InstallReceiver.class).putExtra("pkg", pkg);
                    PendingIntent pend = PendingIntent.getBroadcast(this, id, cb,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                    s.commit(pend.getIntentSender());
                }
                // Clear the "Installing..." label after a while; onResume refreshes the real state.
                ui.postDelayed(() -> { progress.remove(pkg); render(); }, 15000);
            } catch (Exception e) {
                ui.post(() -> {
                    setProgress(pkg, null);
                    Toast.makeText(this, "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    // ---------- XAPK ----------

    // An XAPK is a zip: one or more .apk files (base + splits) and optional OBB data under Android/obb/.
    // Stream it once: every .apk goes into the same install session, OBB files go to /sdcard/Android/obb/.
    void installXapk(PackageInstaller.Session s, String pkg, InputStream raw) throws IOException {
        int apks = 0;
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new BufferedInputStream(raw, 1 << 16))) {
            java.util.zip.ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (e.isDirectory() || name.contains("..")) continue;
                String lower = name.toLowerCase(Locale.US);
                if (lower.endsWith(".apk")) {
                    String part = "part" + (apks++) + ".apk";
                    try (OutputStream out = s.openWrite(part, 0, e.getSize() > 0 ? e.getSize() : -1)) {
                        copy(zip, out);
                        s.fsync(out);
                    }
                } else if (lower.endsWith(".obb")) {
                    // Install path is Android/obb/<package>/<file>. Installer apps may write there on Android 11+.
                    String fileName = name.substring(name.lastIndexOf('/') + 1);
                    File dir = new File(android.os.Environment.getExternalStorageDirectory(), "Android/obb/" + pkg);
                    if (!dir.exists() && !dir.mkdirs())
                        throw new IOException("Can't create " + dir + " for the game's data files");
                    File tmp = new File(dir, fileName + ".part");
                    try (OutputStream out = new FileOutputStream(tmp)) { copy(zip, out); }
                    File dest = new File(dir, fileName);
                    if (dest.exists()) dest.delete();
                    if (!tmp.renameTo(dest)) throw new IOException("Can't save " + fileName);
                }
            }
        }
        if (apks == 0) throw new IOException("No APK inside this XAPK");
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[1 << 16]; int r;
        while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
    }

    // Wraps the download stream and shows percent progress on the button.
    class CountingStream extends FilterInputStream {
        final long total; final String pkg; long done; int last = -1;
        CountingStream(InputStream in, long total, String pkg) { super(in); this.total = total; this.pkg = pkg; }
        void count(long n) {
            if (n <= 0 || total <= 0) return;
            done += n;
            int pct = (int) (done * 100 / total);
            if (pct != last) { last = pct; final String t = pct + "%"; ui.post(() -> setProgress(pkg, t)); }
        }
        @Override public int read() throws IOException { int b = super.read(); if (b >= 0) count(1); return b; }
        @Override public int read(byte[] b, int off, int len) throws IOException { int n = super.read(b, off, len); count(n); return n; }
    }

    // ---------- small view helpers ----------

    String deviceLabel(JSONObject a) {
        switch (a.optString("device", "vr")) {
            case "phone": return "Phone";
            case "both": return "VR + Phone";
            default: return "VR";
        }
    }

    View tab(String label, String key) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(16), dp(8), dp(16), 0);
        boolean on = category.equals(key);
        TextView t = text(label, 17, on ? GREEN : TEXT2, on);
        col.addView(t);
        View bar = new View(this);
        bar.setBackground(round(on ? GREEN : Color.TRANSPARENT, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(54), dp(3));
        lp.topMargin = dp(8);
        col.addView(bar, lp);
        col.setOnClickListener(v -> { category = key; render(); });
        return col;
    }

    View chip(String label, String key) {
        boolean on = device.equals(key);
        TextView c = text(label, 16, on ? GREEN : TEXT, on);
        c.setPadding(dp(22), dp(10), dp(22), dp(10));
        GradientDrawable g = round(on ? GREEN_LIGHT : Color.WHITE, 22);
        if (!on) g.setStroke(dp(1), LINE);
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(12);
        c.setLayoutParams(lp);
        c.setOnClickListener(v -> { device = key; render(); });
        return c;
    }

    TextView pill(String label, boolean filled) {
        TextView b = text(label, 15, filled ? Color.WHITE : GREEN, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(26), dp(9), dp(26), dp(9));
        GradientDrawable g = round(filled ? GREEN : Color.WHITE, 24);
        if (!filled) g.setStroke(dp(1), LINE);
        b.setBackground(g);
        return b;
    }

    TextView heading(String s) {
        TextView h = text(s, 22, TEXT, false);
        h.setPadding(0, dp(30), 0, dp(14));
        return h;
    }

    ImageView icon(JSONObject a, int sizeDp, int radiusDp) {
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(round(Color.rgb(236, 238, 240), radiusDp));
        clip(iv, radiusDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        loadImage(a.optString("icon_url"), iv);
        return iv;
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif" + (bold ? "-medium" : ""), Typeface.NORMAL));
        t.setGravity(Gravity.START);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return t;
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return r;
    }

    GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    void clip(View v, int radiusDp) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radiusDp));
            }
        });
        v.setClipToOutline(true);
    }

    void open(JSONObject a) { detail = a; render(); }

    boolean narrow() { return getResources().getConfiguration().screenWidthDp < 700; }

    static boolean isQuest() {
        String m = (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).toLowerCase();
        return m.contains("oculus") || m.contains("meta") || m.contains("quest");
    }

    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    int installedVersion(String pkg) {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(pkg, 0);
            return (int) pi.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) { return -1; }
    }

    // ---------- networking ----------

    void loadImage(String url, ImageView into) {
        if (url == null || url.isEmpty()) return;
        Bitmap cached = iconCache.get(url);
        if (cached != null) { into.setImageBitmap(cached); return; }
        net.execute(() -> {
            try (InputStream in = open(url).getInputStream()) {
                Bitmap bm = BitmapFactory.decodeStream(in);
                if (bm == null) return;
                ui.post(() -> { iconCache.put(url, bm); into.setImageBitmap(bm); });
            } catch (Exception ignored) {}
        });
    }

    static HttpURLConnection open(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "QuestStore");
        return c;
    }

    static String readUrl(String u) throws IOException {
        HttpURLConnection c = open(u);
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
            StringBuilder sb = new StringBuilder(); String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
            return sb.toString();
        }
    }
}
