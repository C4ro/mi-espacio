package cl.familia.miespacio;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Lee el uso de apps desde el registro de Android (necesita el permiso "Acceso a uso"). */
final class Usage {
    private Usage() {}

    static boolean hasPermission(Context c) {
        AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    static long startOfToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Milisegundos en pantalla hoy, por app. */
    static Map<String, Long> todayByPackage(Context c) {
        return byPackage(c, startOfToday(), System.currentTimeMillis());
    }

    /** Milisegundos en pantalla entre dos momentos, por app. */
    static Map<String, Long> byPackage(Context c, long from, long now) {
        Map<String, Long> out = new HashMap<>();
        if (!hasPermission(c)) return out;
        UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        UsageEvents events = usm.queryEvents(from, now);
        UsageEvents.Event e = new UsageEvents.Event();
        String cur = null;
        long curStart = 0;
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            int type = e.getEventType();
            if (type == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                if (cur != null) add(out, cur, e.getTimeStamp() - curStart);
                cur = e.getPackageName();
                curStart = e.getTimeStamp();
            } else if (type == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                if (cur != null && cur.equals(e.getPackageName())) {
                    add(out, cur, e.getTimeStamp() - curStart);
                    cur = null;
                }
            }
        }
        if (cur != null) add(out, cur, now - curStart);
        return out;
    }

    private static void add(Map<String, Long> m, String k, long v) {
        Long old = m.get(k);
        m.put(k, (old == null ? 0 : old) + Math.max(0, v));
    }

    static long sum(Map<String, Long> byPkg, Set<String> pkgs) {
        long t = 0;
        for (String p : pkgs) { Long v = byPkg.get(p); if (v != null) t += v; }
        return t;
    }

    /** App que está en primer plano ahora (o null si no se sabe). */
    static String foregroundPackage(Context c) {
        UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        long now = System.currentTimeMillis();
        UsageEvents events = usm.queryEvents(now - 6 * 60 * 60 * 1000L, now);
        UsageEvents.Event e = new UsageEvents.Event();
        String fg = null;
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) fg = e.getPackageName();
        }
        return fg;
    }

    /** Minutos generales que quedan hoy; Integer.MAX_VALUE si no hay límite. */
    static int remainingMin(Context c, Prefs p, Map<String, Long> byPkg) {
        int limit = p.dailyLimitMin();
        if (limit <= 0) return Integer.MAX_VALUE;
        long used = sum(byPkg, p.allowed());
        return minutesLeft((limit + p.bonusTodayMin()) * 60000L - used);
    }

    static int remainingMin(Context c, Prefs p) {
        return remainingMin(c, p, todayByPackage(c));
    }

    /** Minutos que le quedan a una app con límite propio; Integer.MAX_VALUE si no tiene. */
    static int appRemainingMin(Prefs p, String pkg, Map<String, Long> byPkg) {
        int limit = p.appLimit(pkg);
        if (limit <= 0) return Integer.MAX_VALUE;
        Long used = byPkg.get(pkg);
        return minutesLeft((limit + p.appBonusTodayMin(pkg)) * 60000L - (used == null ? 0 : used));
    }

    private static int minutesLeft(long ms) {
        return (int) Math.max(0, (ms + 59999) / 60000);
    }
}
