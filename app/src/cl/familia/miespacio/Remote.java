package cl.familia.miespacio;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Control remoto desde el celular de los papás.
 *
 * La tablet se conecta a un servidor (Supabase) solo con funciones me_* que validan
 * un secreto propio de esta tablet. Cada 30 segundos (pantalla encendida) o 5 minutos
 * (apagada) envía su estado, recibe los cambios que hicieron los papás y los aplica.
 * Si no hay internet, sigue funcionando con la configuración guardada.
 */
final class Remote {
    private Remote() {}

    static final String API = "https://wupqzeemnhoafwjvoetv.supabase.co/rest/v1/rpc/";
    /** Clave pública del proyecto: por diseño puede estar en la app. Solo permite llamar a las funciones me_*. */
    static final String KEY = "sb_publishable_drXQxU3tnvC-UuAxn0VdMQ_DkDADu9z";
    /** Página para papás (GitHub Pages). */
    static final String WEB = "https://c4ro.github.io/mi-espacio/";

    private static final long SYNC_ON_MS = 30_000;
    private static final long SYNC_OFF_MS = 5 * 60_000;
    private static final long FULL_EVERY_MS = 30 * 60_000;
    private static final long HISTORY_EVERY_MS = 60 * 60_000;

    private static final ExecutorService BG = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    /** Locks separados: la red nunca bloquea al hilo principal que anota eventos. */
    private static final Object SYNC = new Object();
    private static final Object EVT = new Object();

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("remote", Context.MODE_PRIVATE);
    }

    static boolean registered(Context c) { return sp(c).contains("device"); }

    // ================================================================
    // Llamadas al servidor (siempre fuera del hilo principal)
    // ================================================================

    private static String call(String fn, JSONObject args) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(API + fn).openConnection();
        con.setConnectTimeout(15_000);
        con.setReadTimeout(20_000);
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setRequestProperty("apikey", KEY);
        con.setRequestProperty("Content-Type", "application/json");
        con.setRequestProperty("Accept", "application/json");
        con.setRequestProperty("User-Agent", "MiEspacio");
        try (OutputStream os = con.getOutputStream()) {
            os.write(args.toString().getBytes("UTF-8"));
        }
        int code = con.getResponseCode();
        InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
        String body = "";
        if (in != null) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            body = bo.toString("UTF-8");
        }
        con.disconnect();
        if (code >= 400) {
            if (body.contains("no autorizado")) throw new SecurityException("no autorizado");
            throw new Exception("Servidor respondió " + code);
        }
        return body;
    }

    /** Registra la tablet en el servidor la primera vez. */
    static void ensureRegistered(Context c) throws Exception {
        synchronized (SYNC) { if (!registered(c)) register(c); }
    }

    private static void register(Context c) throws Exception {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        StringBuilder secret = new StringBuilder();
        for (byte x : b) secret.append(String.format(Locale.ROOT, "%02x", x));
        JSONObject a = new JSONObject();
        a.put("p_secret", secret.toString());
        a.put("p_name", "Tablet");
        String id = call("me_tablet_register", a).trim().replace("\"", "");
        sp(c).edit().putString("device", id).putString("secret", secret.toString()).apply();
    }

    private static JSONObject auth(Context c) throws Exception {
        JSONObject a = new JSONObject();
        a.put("p_device", sp(c).getString("device", ""));
        a.put("p_secret", sp(c).getString("secret", ""));
        return a;
    }

    /** Pide un código de vinculación nuevo: {"code": "...", "expires_at": "..."}. */
    static JSONObject pairCode(Context c) throws Exception {
        ensureRegistered(c);
        return new JSONObject(call("me_tablet_pair_code", auth(c)));
    }

    static void removeParent(Context c, String parentId) throws Exception {
        JSONObject a = auth(c);
        a.put("p_parent", parentId);
        call("me_tablet_remove_parent", a);
        syncNow(c, true);
    }

    /** Celulares vinculados según la última sincronización. */
    static JSONArray parents(Context c) {
        try { return new JSONArray(sp(c).getString("parents", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    static long lastSync(Context c) { return sp(c).getLong("lastOk", 0); }

    // ================================================================
    // Eventos para el registro que ven los papás
    // ================================================================

    static void event(Context c, String kind, String detail) {
        if (!registered(c)) return;
        synchronized (EVT) { try {
            JSONArray q = new JSONArray(sp(c).getString("events", "[]"));
            JSONObject e = new JSONObject();
            e.put("at", System.currentTimeMillis());
            e.put("kind", kind);
            e.put("detail", detail == null ? "" : detail);
            q.put(e);
            while (q.length() > 60) q.remove(0);
            sp(c).edit().putString("events", q.toString()).apply();
        } catch (Exception ignored) { } }
    }

    /** Evento que se anota una sola vez por día (por ejemplo, "se acabó el tiempo"). */
    static void eventOncePerDay(Context c, String kind, String detail) {
        String key = "once_" + kind + "_" + detail;
        if (Prefs.today().equals(sp(c).getString(key, ""))) return;
        // Limpia las marcas de días anteriores.
        SharedPreferences.Editor ed = sp(c).edit();
        for (String k : sp(c).getAll().keySet()) {
            if (k.startsWith("once_") && !Prefs.today().equals(sp(c).getString(k, ""))) ed.remove(k);
        }
        ed.putString(key, Prefs.today()).apply();
        event(c, kind, detail);
    }

    // ================================================================
    // Sincronización
    // ================================================================

    /** Llamada desde la vigilancia cada 2 segundos: sincroniza si toca. */
    static void maybeSync(final Context c) {
        if (!registered(c)) return;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        long every = pm != null && pm.isInteractive() ? SYNC_ON_MS : SYNC_OFF_MS;
        if (System.currentTimeMillis() - sp(c).getLong("lastTry", 0) < every) return;
        syncAsync(c);
    }

    static void syncAsync(final Context c) {
        final Context app = c.getApplicationContext();
        if (!RUNNING.compareAndSet(false, true)) return;
        BG.execute(() -> {
            try { syncNow(app, false); } catch (Exception ignored) { }
            finally { RUNNING.set(false); }
        });
    }

    /** Sincroniza ahora (en el hilo que llama, que no debe ser el principal). Devuelve true si aplicó cambios. */
    static boolean syncNow(Context c, boolean full) throws Exception {
        synchronized (SYNC) { return doSync(c, full); }
    }

    private static boolean doSync(Context c, boolean full) throws Exception {
        if (!registered(c)) return false;
        SharedPreferences s = sp(c);
        long now = System.currentTimeMillis();
        s.edit().putLong("lastTry", now).apply();

        JSONObject a = auth(c);
        a.put("p_status", buildStatus(c, full));
        String events = s.getString("events", "[]");
        a.put("p_events", new JSONArray(events));
        JSONArray applied = new JSONArray(s.getString("applied", "[]"));
        a.put("p_applied", applied);

        JSONObject res;
        try {
            res = new JSONObject(call("me_tablet_sync", a));
        } catch (SecurityException e) {
            // La tablet fue borrada del servidor: olvida el registro (se puede volver a vincular).
            s.edit().remove("device").remove("secret").remove("parents").remove("sent_config")
                    .remove("sent_apps").remove("sent_history").apply();
            throw e;
        }

        SharedPreferences.Editor ed = s.edit();
        ed.putLong("lastOk", now);
        ed.putString("parents", res.optJSONArray("parents") == null ? "[]" : res.optJSONArray("parents").toString());
        // Los eventos y confirmaciones enviados ya llegaron.
        synchronized (EVT) {
            JSONArray q = new JSONArray(s.getString("events", "[]"));
            int sent = new JSONArray(events).length();
            JSONArray rest = new JSONArray();
            for (int i = sent; i < q.length(); i++) rest.put(q.get(i));
            ed.putString("events", rest.toString());
        }
        ed.putString("applied", "[]");
        ed.apply();

        // Aplica los cambios pendientes de los papás.
        JSONArray cmds = res.optJSONArray("commands");
        JSONArray done = new JSONArray();
        long last = s.getLong("lastCmd", 0);
        if (cmds != null) {
            for (int i = 0; i < cmds.length(); i++) {
                JSONObject cmd = cmds.getJSONObject(i);
                long id = cmd.getLong("id");
                if (id > last) {
                    try { apply(c, cmd.getString("kind"), cmd.optJSONObject("payload")); }
                    catch (Exception ignored) { }
                    last = id;
                }
                done.put(id);
            }
        }
        if (done.length() > 0) {
            s.edit().putLong("lastCmd", last).putString("applied", done.toString()).apply();
            // Confirma enseguida con el estado ya actualizado.
            doSync(c, false);
            return true;
        }
        return false;
    }

    // ================================================================
    // Aplicar cambios
    // ================================================================

    private static void apply(Context c, String kind, JSONObject p) throws Exception {
        Prefs prefs = new Prefs(c);
        if (p == null) p = new JSONObject();
        switch (kind) {
            case "extra":
                TimeUpActivity.grantExtra(c, Math.max(1, Math.min(240, p.optInt("min", 15))), null);
                break;
            case "pause":
                prefs.setRemotePaused(true);
                break;
            case "volume":
                int pct = Math.max(0, Math.min(100, p.optInt("pct", 50)));
                Ui.setVolumePct(c, Math.min(pct, prefs.maxVolumePct()));
                break;
            case "resume":
                prefs.setRemotePaused(false);
                break;
            case "config":
                applyConfig(prefs, p);
                sp(c).edit().remove("sent_config").remove("sent_apps").apply(); // reenviar lo nuevo
                break;
        }
    }

    private static void applyConfig(Prefs p, JSONObject j) throws Exception {
        if (j.has("limitWeekday")) p.setLimitWeekday(clamp(j.getInt("limitWeekday"), 0, 24 * 60));
        if (j.has("limitWeekend")) p.setLimitWeekend(clamp(j.getInt("limitWeekend"), 0, 24 * 60));
        if (j.has("continuousMin")) p.setContinuousMin(clamp(j.getInt("continuousMin"), 0, 24 * 60));
        if (j.has("breakMin")) p.setBreakMin(clamp(j.getInt("breakMin"), 1, 120));
        if (j.has("bedOn")) p.setBedtimeOn(j.getBoolean("bedOn"));
        if (j.has("bedStart")) p.setBedStart(clamp(j.getInt("bedStart"), 0, 24 * 60 - 1));
        if (j.has("bedEnd")) p.setBedEnd(clamp(j.getInt("bedEnd"), 0, 24 * 60 - 1));
        if (j.has("bedDays")) p.setBedDays(j.getInt("bedDays") & 0xFE);
        if (j.has("wordAction")) p.setWordAction(j.getInt("wordAction") == 1 ? 1 : 0);
        if (j.has("maxVolume")) p.setMaxVolumePct(j.getInt("maxVolume"));
        if (j.has("words")) {
            Set<String> w = new LinkedHashSet<>();
            JSONArray a = j.getJSONArray("words");
            for (int i = 0; i < a.length() && i < 200; i++) {
                String s = a.getString(i).trim().toLowerCase(Locale.ROOT);
                if (s.length() > 0 && s.length() <= 40) w.add(s);
            }
            p.setWords(w);
        }
        if (j.has("allowed")) {
            Set<String> s = new HashSet<>();
            JSONArray a = j.getJSONArray("allowed");
            for (int i = 0; i < a.length(); i++) s.add(a.getString(i));
            p.setAllowed(s);
        }
        if (j.has("appLimits")) {
            JSONObject m = j.getJSONObject("appLimits");
            Map<String, Integer> current = p.appLimits();
            for (String pkg : current.keySet()) if (!m.has(pkg)) p.setAppLimit(pkg, 0);
            Iterator<String> it = m.keys();
            while (it.hasNext()) {
                String pkg = it.next();
                p.setAppLimit(pkg, clamp(m.getInt(pkg), 0, 24 * 60));
            }
        }
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    // ================================================================
    // Estado que ven los papás
    // ================================================================

    private static JSONObject buildStatus(Context c, boolean full) throws Exception {
        Prefs p = new Prefs(c);
        SharedPreferences s = sp(c);
        long now = System.currentTimeMillis();
        Map<String, Long> usage = Usage.todayByPackage(c);
        Set<String> allowed = p.allowed();

        JSONObject st = new JSONObject();
        st.put("updated", now);
        st.put("version", Updater.installedName(c));
        st.put("day", Prefs.today());
        int limit = p.dailyLimitMin();
        st.put("limit_min", limit <= 0 ? 0 : limit + p.bonusTodayMin());
        st.put("bonus_min", p.bonusTodayMin());
        st.put("used_min", Usage.sum(usage, allowed) / 60000);
        String fg = Usage.hasPermission(c) ? Usage.foregroundPackage(c) : null;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        boolean screenOn = pm != null && pm.isInteractive();
        st.put("screen_on", screenOn);
        st.put("fg", fg != null && screenOn && !fg.equals(c.getPackageName()) ? fg : JSONObject.NULL);
        st.put("fg_label", fg != null && screenOn && !fg.equals(c.getPackageName()) ? label(c, fg) : JSONObject.NULL);
        long start = p.sessionStart(), lastActive = p.sessionLastActive();
        boolean session = start > 0 && now - lastActive < p.breakMin() * 60_000L;
        st.put("cont_used_min", session ? (now - start) / 60000 : 0);
        st.put("break_left_min", p.breakRemainingMin());
        st.put("paused", p.remotePaused());
        st.put("bedtime_now", p.isBedtimeNow());
        st.put("usage_permission", Usage.hasPermission(c));
        st.put("word_filter", WordFilterService.isEnabled(c));
        st.put("parent_mode", p.parentUnlocked());
        st.put("volume_pct", Ui.volumePct(c));

        // Configuración: solo si cambió o cada 30 minutos.
        JSONObject cfg = new JSONObject();
        cfg.put("limitWeekday", p.limitWeekday());
        cfg.put("limitWeekend", p.limitWeekend());
        cfg.put("continuousMin", p.continuousMin());
        cfg.put("breakMin", p.breakMin());
        cfg.put("bedOn", p.bedtimeOn());
        cfg.put("bedStart", p.bedStart());
        cfg.put("bedEnd", p.bedEnd());
        cfg.put("bedDays", p.bedDays());
        cfg.put("wordAction", p.wordAction());
        cfg.put("maxVolume", p.maxVolumePct());
        cfg.put("words", new JSONArray(p.words()));
        boolean periodic = full || now - s.getLong("fullAt", 0) > FULL_EVERY_MS;
        SharedPreferences.Editor ed = s.edit();
        String cfgStr = cfg.toString();
        if (periodic || !cfgStr.equals(s.getString("sent_config", ""))) {
            st.put("config", cfg);
            ed.putString("sent_config", cfgStr);
        }

        // Apps instaladas con su estado y uso de hoy.
        JSONArray apps = new JSONArray();
        Map<String, Integer> limits = p.appLimits();
        for (String[] a : launchableApps(c)) {
            JSONObject o = new JSONObject();
            o.put("pkg", a[0]);
            o.put("label", a[1]);
            o.put("allowed", allowed.contains(a[0]));
            Integer l = limits.get(a[0]);
            o.put("limit", l == null ? 0 : l);
            Long u = usage.get(a[0]);
            o.put("used", u == null ? 0 : u / 60000);
            apps.put(o);
        }
        String appsStr = apps.toString();
        if (periodic || !appsStr.equals(s.getString("sent_apps", ""))) {
            st.put("apps", apps);
            ed.putString("sent_apps", appsStr);
        }

        // Uso de los 7 días anteriores: una vez por hora.
        if (full || now - s.getLong("historyAt", 0) > HISTORY_EVERY_MS
                || !Prefs.today().equals(s.getString("historyDay", ""))) {
            st.put("history", history(c));
            ed.putLong("historyAt", now).putString("historyDay", Prefs.today());
        }
        if (periodic) ed.putLong("fullAt", now);
        ed.apply();
        return st;
    }

    private static JSONArray history(Context c) throws Exception {
        JSONArray out = new JSONArray();
        long today = Usage.startOfToday();
        for (int d = 1; d <= 7; d++) {
            Calendar from = Calendar.getInstance();
            from.setTimeInMillis(today);
            from.add(Calendar.DAY_OF_MONTH, -d);
            Calendar to = (Calendar) from.clone();
            to.add(Calendar.DAY_OF_MONTH, 1);
            Map<String, Long> m = Usage.byPackage(c, from.getTimeInMillis(), to.getTimeInMillis());
            JSONObject day = new JSONObject();
            day.put("d", String.format(Locale.ROOT, "%tF", from));
            JSONObject apps = new JSONObject();
            for (Map.Entry<String, Long> e : m.entrySet()) {
                long min = e.getValue() / 60000;
                if (min > 0 && !e.getKey().equals(c.getPackageName())) apps.put(e.getKey(), min);
            }
            day.put("apps", apps);
            out.put(day);
        }
        return out;
    }

    static List<String[]> launchableApps(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String, String> m = new HashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || m.containsKey(pkg)) continue;
            m.put(pkg, ri.loadLabel(pm).toString());
        }
        List<String[]> out = new ArrayList<>();
        for (Map.Entry<String, String> e : m.entrySet()) out.add(new String[]{e.getKey(), e.getValue()});
        Collections.sort(out, (x, y) -> x[1].compareToIgnoreCase(y[1]));
        return out;
    }

    static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }
}
