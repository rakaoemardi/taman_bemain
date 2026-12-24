package id.tamanbermain.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Pemeriksaan nonblokir; unduhan dimulai hanya atas persetujuan pengguna. */
final class UpdateChecker {
    private static final String ENDPOINT =
        "https://api.github.com/repos/rakaoemardi/taman_bemain/releases/latest";
    private static final long CHECK_INTERVAL = 30L * 60L * 1000L;
    private static final int MAX_RESPONSE = 512 * 1024;
    private final Activity activity;
    private boolean foreground, destroyed, checking;
    private long lastCheck = -1;
    private int offeredCode = -1;
    private UpdateRelease pending;
    private AlertDialog dialog;

    UpdateChecker(Activity activity) { this.activity = activity; }

    void onResume() {
        foreground = true;
        showPending();
        long now = SystemClock.elapsedRealtime();
        if (destroyed || checking || (lastCheck >= 0 && now - lastCheck < CHECK_INTERVAL)) return;
        lastCheck = now;
        checking = true;
        int installed;
        try { installed = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionCode; }
        catch (Exception e) { checking = false; return; }
        final int current = installed;
        new Thread(() -> {
            UpdateRelease offer = null;
            try { offer = fetch(current); }
            catch (Exception ignored) { /* Offline / HTTP error: permainan tetap berjalan. */ }
            final UpdateRelease result = offer;
            activity.runOnUiThread(() -> {
                checking = false;
                if (destroyed || activity.isFinishing()) return;
                if (result != null) pending = result;
                showPending();
            });
        }, "TamanUpdateCheck").start();
    }

    void onPause() { foreground = false; }

    void onDestroy() {
        destroyed = true;
        pending = null;
        if (dialog != null) { dialog.dismiss(); dialog = null; }
    }

    private void showPending() {
        if (!foreground || destroyed || activity.isFinishing() || pending == null
                || pending.code <= offeredCode || dialog != null) return;
        final UpdateRelease release = pending;
        offeredCode = release.code;
        dialog = new AlertDialog.Builder(activity)
            .setTitle("Pembaruan Taman Bermain")
            .setMessage("Versi " + release.version + " tersedia. Unduh sekarang atau lanjut bermain.")
            .setNegativeButton("Nanti", (d, w) -> {})
            .setPositiveButton("Unduh APK", (d, w) -> {
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(release.downloadUrl)));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(activity, "Browser tidak tersedia untuk mengunduh APK.", Toast.LENGTH_LONG).show();
                }
            }).create();
        dialog.setOnDismissListener(d -> dialog = null);
        dialog.show();
    }

    private static UpdateRelease fetch(int installed) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        try {
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "Taman-Bermain-Android");
            if (connection.getResponseCode() != 200) return null;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[4096]; int count;
                while ((count = in.read(buffer)) != -1) {
                    if (bytes.size() + count > MAX_RESPONSE) return null;
                    bytes.write(buffer, 0, count);
                }
            }
            JSONObject obj = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            JSONArray assets = obj.optJSONArray("assets");
            if (assets == null) return null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                UpdateRelease candidate = UpdateRelease.parse(installed, obj.optString("tag_name"),
                    obj.optBoolean("draft", true), obj.optBoolean("prerelease", true),
                    asset.optString("name"), asset.optString("browser_download_url"),
                    asset.optLong("size", 0));
                if (candidate != null) return candidate;
            }
            return null;
        } finally { connection.disconnect(); }
    }
}
