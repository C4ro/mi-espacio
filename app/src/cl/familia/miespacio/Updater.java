package cl.familia.miespacio;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Busca versiones nuevas publicadas en GitHub (Releases) y las instala.
 * Android siempre pide que un adulto confirme la instalación.
 *
 * Cada versión se publica con la etiqueta "v<versionCode>" y el archivo MiEspacio.apk.
 */
final class Updater {
    private Updater() {}

    /** Repositorio público donde GitHub Actions publica las versiones. */
    static final String REPO = "C4ro/mi-espacio";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final long CHECK_EVERY_MS = 24 * 60 * 60 * 1000L;

    interface Callback { void done(String message); }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    static int installedCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    static String installedName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** Versión nueva ya detectada (nombre), o null si no hay. */
    static String availableName(Context c) {
        SharedPreferences s = sp(c);
        return s.getInt("code", 0) > installedCode(c) ? s.getString("name", "nueva") : null;
    }

    static long lastCheck(Context c) { return sp(c).getLong("checkedAt", 0); }

    /** Revisa una vez al día como máximo (se llama desde la vigilancia). */
    static void checkIfDue(Context c) {
        if (System.currentTimeMillis() - lastCheck(c) > CHECK_EVERY_MS) check(c, null);
    }

    /** Consulta GitHub en segundo plano. */
    static void check(final Context ctx, final Callback cb) {
        final Context c = ctx.getApplicationContext();
        new Thread(() -> {
            String msg;
            try {
                JSONObject rel = new JSONObject(readText(LATEST));
                String tag = rel.getString("tag_name");                 // "v105"
                int code = Integer.parseInt(tag.replaceAll("[^0-9]", ""));
                String name = rel.optString("name", tag);
                String url = null;
                JSONArray assets = rel.getJSONArray("assets");
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url");
                }
                sp(c).edit().putLong("checkedAt", System.currentTimeMillis())
                        .putInt("code", url == null ? 0 : code)
                        .putString("name", name).putString("url", url).apply();
                msg = code > installedCode(c) && url != null
                        ? "Hay una versión nueva: " + name
                        : "Mi Espacio está al día (versión " + installedName(c) + ")";
            } catch (Exception e) {
                msg = "No se pudo revisar: sin conexión a internet o GitHub no responde.";
            }
            post(cb, msg);
        }).start();
    }

    /** ¿Ya tiene permiso para instalar actualizaciones? */
    static boolean canInstall(Context c) {
        return Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls();
    }

    /** Abre el ajuste "Instalar apps desconocidas" de Mi Espacio. */
    static Intent installPermissionIntent(Context c) {
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + c.getPackageName()));
    }

    /** Descarga la versión nueva y le pide a Android que la instale (el adulto confirma). */
    static void downloadAndInstall(final Context ctx, final Callback cb) {
        final Context c = ctx.getApplicationContext();
        final String url = sp(c).getString("url", null);
        if (url == null) { post(cb, "No hay ninguna actualización pendiente."); return; }
        new Thread(() -> {
            try {
                PackageInstaller installer = c.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params =
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(c.getPackageName());
                int id = installer.createSession(params);
                PackageInstaller.Session session = installer.openSession(id);
                HttpURLConnection conn = open(url);
                try (InputStream in = conn.getInputStream();
                     OutputStream out = session.openWrite("MiEspacio.apk", 0, -1)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    session.fsync(out);
                } finally {
                    conn.disconnect();
                }
                Intent done = new Intent(c, UpdateReceiver.class);
                PendingIntent pi = PendingIntent.getBroadcast(c, id, done, PendingIntent.FLAG_UPDATE_CURRENT);
                session.commit(pi.getIntentSender());
                session.close();
                post(cb, "Descargada. Confirma la instalación en la pantalla que aparece.");
            } catch (Exception e) {
                post(cb, "No se pudo descargar la actualización. Revisa la conexión e intenta de nuevo.");
            }
        }).start();
    }

    // ---- Red ----

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "MiEspacio-Updater");
        int code = conn.getResponseCode();
        if (code >= 300 && code < 400) {            // GitHub redirige las descargas a otro dominio
            String loc = conn.getHeaderField("Location");
            conn.disconnect();
            return open(loc);
        }
        if (code != 200) throw new Exception("HTTP " + code);
        return conn;
    }

    private static String readText(String url) throws Exception {
        HttpURLConnection conn = open(url);
        try (InputStream in = conn.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private static void post(final Callback cb, final String msg) {
        if (cb == null) return;
        new Handler(Looper.getMainLooper()).post(() -> cb.done(msg));
    }
}
