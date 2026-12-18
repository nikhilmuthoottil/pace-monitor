package coach.pace;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.provider.Settings;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Updates the app from its GitHub releases page, so no computer or debugging is needed.
 * Only a small version file and the new app are downloaded. Nothing is ever uploaded.
 */
public class Updater {
    public static final String REPO = "https://github.com/nikhilmuthoottil/pace-monitor";
    public static final String INFO_URL = REPO + "/releases/latest/download/update.json";

    /** What a check found. */
    public static final class Info {
        public final int versionCode; public final String apkUrl, notes;
        Info(int v, String a, String n) { versionCode = v; apkUrl = a; notes = n; }
    }

    /** Reads the version file. Returns null if there is no newer version or the check fails. */
    public static Info check(int currentVersion) {
        try {
            String json = new String(get(INFO_URL, 64 * 1024), "UTF-8");
            Info i = parse(json);
            return i != null && i.versionCode > currentVersion ? i : null;
        } catch (Exception e) { return null; }
    }

    static Info parse(String json) {
        Matcher v = Pattern.compile("\"versionCode\"\\s*:\\s*(\\d+)").matcher(json);
        Matcher a = Pattern.compile("\"apk\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        Matcher n = Pattern.compile("\"notes\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        if (!v.find() || !a.find()) return null;
        String url = a.group(1);
        if (!url.startsWith(REPO + "/releases/download/")) return null;   // only ever install from this app's own GitHub page
        return new Info(Integer.parseInt(v.group(1)), url, n.find() ? n.group(1) : "");
    }

    static byte[] get(String url, int max) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "pace-monitor-updater");
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[16384]; int r;
            while ((r = in.read(b)) > 0) { out.write(b, 0, r); if (out.size() > max) throw new Exception("too big"); }
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            return out.toByteArray();
        } finally { c.disconnect(); }
    }

    /** True if Android lets this app install updates. If not, opens the switch for it. */
    public static boolean allowedOrAsk(Activity a) {
        if (a.getPackageManager().canRequestPackageInstalls()) return true;
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
        } catch (Exception ignored) {}
        return false;
    }

    /** Downloads the new app and hands it to Android, which asks you to confirm. Runs off the main thread. */
    public static void install(Context ctx, Info info) throws Exception {
        File f = new File(ctx.getCacheDir(), "update.apk");
        try (OutputStream o = new FileOutputStream(f)) { o.write(get(info.apkUrl, 50 * 1024 * 1024)); }
        installFile(ctx, f);
    }

    public static void installFile(Context ctx, File f) throws Exception {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(ctx.getPackageName());
        // After the first update, Android may let the app update itself without asking again.
        if (android.os.Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("app.apk", 0, f.length())) {
                byte[] b = new byte[65536]; int r;
                while ((r = in.read(b)) > 0) out.write(b, 0, r);
                s.fsync(out);
            }
            Intent cb = new Intent(ctx, Result.class);
            PendingIntent pend = PendingIntent.getBroadcast(ctx, id, cb, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            s.commit(pend.getIntentSender());
        }
    }

    /** Android reports back here; when it needs your OK, show its confirm screen. */
    public static class Result extends BroadcastReceiver {
        @Override public void onReceive(Context ctx, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(confirm); }
            } else {
                CoachService.prefs(ctx).edit().putString("updateMsg", status == PackageInstaller.STATUS_SUCCESS
                        ? "Updated." : "Update did not install: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)).apply();
            }
        }
    }
}
