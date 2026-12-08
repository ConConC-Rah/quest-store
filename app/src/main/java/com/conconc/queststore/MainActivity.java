package com.conconc.queststore;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    // The store reads this file. Add apps to it on GitHub and they show up here.
    static final String CATALOG_URL =
        "https://raw.githubusercontent.com/ConConC-Rah/quest-store/main/catalog.json";

    final ExecutorService bg = Executors.newSingleThreadExecutor();
    final Handler ui = new Handler(Looper.getMainLooper());
    LinearLayout list;
    TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);
        root.setBackgroundColor(Color.rgb(18, 20, 28));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Quest Store");
        title.setTextSize(30);
        title.setTextColor(Color.WHITE);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button refresh = new Button(this);
        refresh.setText("Refresh");
        refresh.setOnClickListener(v -> load());
        header.addView(refresh);
        root.addView(header);

        status = new TextView(this);
        status.setTextColor(Color.LTGRAY);
        status.setPadding(0, 12, 0, 12);
        root.addView(status);

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    @Override protected void onResume() { super.onResume(); load(); }

    void load() {
        status.setText("Checking GitHub catalog...");
        bg.execute(() -> {
            try {
                String json = readUrl(CATALOG_URL + "?t=" + System.currentTimeMillis());
                JSONArray apps = new JSONObject(json).getJSONArray("apps");
                ui.post(() -> show(apps));
            } catch (Exception e) {
                ui.post(() -> status.setText("Could not load catalog: " + e.getMessage()));
            }
        });
    }

    void show(JSONArray apps) {
        list.removeAllViews();
        int updates = 0;
        for (int i = 0; i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i);
            if (a == null) continue;
            String name = a.optString("name"), pkg = a.optString("package"),
                   desc = a.optString("description"), url = a.optString("apk_url"),
                   vName = a.optString("version_name");
            int vCode = a.optInt("version_code", 0);
            int installed = installedVersion(pkg);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(24, 20, 24, 20);
            card.setBackgroundColor(Color.rgb(34, 38, 52));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, 16);

            LinearLayout text = new LinearLayout(this);
            text.setOrientation(LinearLayout.VERTICAL);
            TextView n = new TextView(this);
            n.setText(name + (vName.isEmpty() ? "" : "  v" + vName));
            n.setTextSize(20); n.setTextColor(Color.WHITE);
            TextView d = new TextView(this);
            d.setText(desc); d.setTextColor(Color.LTGRAY);
            text.addView(n); text.addView(d);
            card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));

            Button btn = new Button(this);
            if (installed < 0) btn.setText("Install");
            else if (installed < vCode) { btn.setText("Update"); updates++; }
            else { btn.setText("Open"); }
            final boolean open = installed >= vCode && installed >= 0;
            btn.setOnClickListener(v -> {
                if (open) {
                    Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (li != null) startActivity(li);
                } else install(name, url, btn);
            });
            card.addView(btn);
            list.addView(card, lp);
        }
        status.setText(apps.length() + " apps in catalog" + (updates > 0 ? " - " + updates + " update(s) available" : ""));
    }

    int installedVersion(String pkg) {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(pkg, 0);
            return (int) pi.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) { return -1; }
    }

    void install(String name, String url, Button btn) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow Quest Store to install apps, then come back", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName())));
            return;
        }
        btn.setEnabled(false);
        bg.execute(() -> {
            try {
                PackageInstaller pi = getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                int id = pi.createSession(p);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    HttpURLConnection c = open(url);
                    long total = c.getContentLengthLong(), done = 0;
                    try (InputStream in = c.getInputStream();
                         OutputStream out = s.openWrite("app.apk", 0, total > 0 ? total : -1)) {
                        byte[] buf = new byte[65536]; int r; int lastPct = -1;
                        while ((r = in.read(buf)) > 0) {
                            out.write(buf, 0, r); done += r;
                            if (total > 0) {
                                int pct = (int) (done * 100 / total);
                                if (pct != lastPct) { lastPct = pct; final int fp = pct;
                                    ui.post(() -> btn.setText(fp + "%")); }
                            }
                        }
                        s.fsync(out);
                    }
                    Intent cb = new Intent(this, InstallReceiver.class);
                    PendingIntent pend = PendingIntent.getBroadcast(this, id, cb,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                    ui.post(() -> btn.setText("Installing..."));
                    s.commit(pend.getIntentSender());
                }
            } catch (Exception e) {
                ui.post(() -> {
                    btn.setEnabled(true); btn.setText("Retry");
                    Toast.makeText(this, "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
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
