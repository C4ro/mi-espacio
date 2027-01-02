package cl.familia.miespacio;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Configuración guardada en la tablet. */
final class Prefs {
    static final String YOUTUBE_KIDS = "com.google.android.apps.youtube.kids";
    static final long PARENT_UNLOCK_MS = 15 * 60 * 1000L;

    static final Set<String> DEFAULT_WORDS = new LinkedHashSet<>(Arrays.asList(
            "roblox", "mr beast", "mrbeast", "free fire", "skibidi"));
    static final String[] SUGGESTED_WORDS = {
            "fortnite", "tiktok", "gta", "terror", "huggy wuggy", "minecraft", "five nights", "poppy playtime"};

    /** Cuando escribe una palabra bloqueada. */
    static final int WORD_CLEAR_AND_WARN = 0;
    static final int WORD_CLEAR_AND_CLOSE = 1;

    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("config", Context.MODE_PRIVATE);
    }

    // ---- Asistente inicial ----
    boolean setupDone() { return sp.getBoolean("setupDone", false); }
    void setSetupDone() { sp.edit().putBoolean("setupDone", true).apply(); }

    // ---- Apps permitidas ----
    Set<String> allowed() {
        return new HashSet<>(sp.getStringSet("allowed", new HashSet<String>()));
    }

    void setAllowed(Set<String> pkgs) {
        sp.edit().putStringSet("allowed", new HashSet<>(pkgs)).apply();
    }

    boolean allowedInitialized() { return sp.contains("allowed"); }

    // ---- Límite propio por app (minutos; 0 = usa solo el límite general) ----
    Map<String, Integer> appLimits() {
        Map<String, Integer> m = new HashMap<>();
        for (String s : sp.getStringSet("appLimits", new HashSet<String>())) {
            int i = s.lastIndexOf('=');
            if (i > 0) {
                try { m.put(s.substring(0, i), Integer.parseInt(s.substring(i + 1))); }
                catch (NumberFormatException ignored) { }
            }
        }
        return m;
    }

    int appLimit(String pkg) {
        Integer v = appLimits().get(pkg);
        return v == null ? 0 : v;
    }

    void setAppLimit(String pkg, int minutes) {
        Map<String, Integer> m = appLimits();
        if (minutes <= 0) m.remove(pkg); else m.put(pkg, minutes);
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, Integer> e : m.entrySet()) out.add(e.getKey() + "=" + e.getValue());
        sp.edit().putStringSet("appLimits", out).apply();
    }

    // ---- Límite general (minutos; 0 = sin límite) ----
    int limitWeekday() { return sp.getInt("limitWeekday", 120); }
    int limitWeekend() { return sp.getInt("limitWeekend", 180); }
    void setLimitWeekday(int m) { sp.edit().putInt("limitWeekday", m).apply(); }
    void setLimitWeekend(int m) { sp.edit().putInt("limitWeekend", m).apply(); }

    // ---- Uso seguido: máximo de minutos sin pausa y largo del descanso ----
    int continuousMin() { return sp.getInt("continuousMin", 60); }   // 0 = sin límite
    void setContinuousMin(int m) { sp.edit().putInt("continuousMin", m).apply(); }
    int breakMin() { return sp.getInt("breakMin", 15); }
    void setBreakMin(int m) { sp.edit().putInt("breakMin", m).apply(); }

    /** Inicio de la sesión de uso seguido actual (0 = no hay). */
    long sessionStart() { return sp.getLong("sessionStart", 0); }
    long sessionLastActive() { return sp.getLong("sessionLast", 0); }
    void setSession(long start, long last) {
        sp.edit().putLong("sessionStart", start).putLong("sessionLast", last).apply();
    }

    long breakUntil() { return sp.getLong("breakUntil", 0); }
    void setBreakUntil(long t) { sp.edit().putLong("breakUntil", t).apply(); }

    /** Minutos que faltan para terminar el descanso (0 si no hay descanso). */
    int breakRemainingMin() {
        long left = breakUntil() - System.currentTimeMillis();
        if (left <= 0 || continuousMin() == 0) return 0;
        return (int) ((left + 59_999) / 60_000);
    }

    // ---- Volumen máximo (porcentaje; 100 = sin límite) ----
    int maxVolumePct() { return sp.getInt("maxVolume", 100); }
    void setMaxVolumePct(int pct) { sp.edit().putInt("maxVolume", Math.max(0, Math.min(100, pct))).apply(); }

    // ---- Pausa puesta desde el celular de los papás ----
    boolean remotePaused() { return sp.getBoolean("remotePaused", false); }
    void setRemotePaused(boolean on) { sp.edit().putBoolean("remotePaused", on).apply(); }

    static boolean isWeekend() {
        int d = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        return d == Calendar.SATURDAY || d == Calendar.SUNDAY;
    }

    int dailyLimitMin() { return isWeekend() ? limitWeekend() : limitWeekday(); }

    // ---- Minutos extra solo por hoy (general y por app) ----
    int bonusTodayMin() {
        return today().equals(sp.getString("bonusDay", "")) ? sp.getInt("bonusMin", 0) : 0;
    }

    void addBonusToday(int m) {
        sp.edit().putString("bonusDay", today()).putInt("bonusMin", bonusTodayMin() + m).apply();
    }

    int appBonusTodayMin(String pkg) {
        if (!today().equals(sp.getString("appBonusDay", ""))) return 0;
        return sp.getInt("appBonus_" + pkg, 0);
    }

    void addAppBonusToday(String pkg, int m) {
        SharedPreferences.Editor e = sp.edit();
        if (!today().equals(sp.getString("appBonusDay", ""))) {
            for (String k : sp.getAll().keySet()) if (k.startsWith("appBonus_")) e.remove(k);
            e.putString("appBonusDay", today());
            e.putInt("appBonus_" + pkg, m);
        } else {
            e.putInt("appBonus_" + pkg, appBonusTodayMin(pkg) + m);
        }
        e.apply();
    }

    // ---- Hora de dormir ----
    boolean bedtimeOn() { return sp.getBoolean("bedOn", true); }
    void setBedtimeOn(boolean on) { sp.edit().putBoolean("bedOn", on).apply(); }
    int bedStart() { return sp.getInt("bedStart", 21 * 60); }   // minutos desde medianoche
    int bedEnd() { return sp.getInt("bedEnd", 7 * 60); }
    void setBedStart(int m) { sp.edit().putInt("bedStart", m).apply(); }
    void setBedEnd(int m) { sp.edit().putInt("bedEnd", m).apply(); }

    /** Noches en que aplica (bit 1<<Calendar.DAY_OF_WEEK). Por defecto domingo a jueves. */
    int bedDays() {
        int def = (1 << Calendar.SUNDAY) | (1 << Calendar.MONDAY) | (1 << Calendar.TUESDAY)
                | (1 << Calendar.WEDNESDAY) | (1 << Calendar.THURSDAY);
        return sp.getInt("bedDays", def);
    }

    void setBedDays(int mask) { sp.edit().putInt("bedDays", mask).apply(); }

    long bedtimeOverrideUntil() { return sp.getLong("bedOverride", 0); }
    void setBedtimeOverrideUntil(long t) { sp.edit().putLong("bedOverride", t).apply(); }

    boolean isBedtimeNow() {
        if (!bedtimeOn()) return false;
        if (System.currentTimeMillis() < bedtimeOverrideUntil()) return false;
        Calendar c = Calendar.getInstance();
        int now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        int s = bedStart(), e = bedEnd();
        if (s == e) return false;
        int night;
        if (s < e) {                       // horario dentro del mismo día
            if (now < s || now >= e) return false;
            night = c.get(Calendar.DAY_OF_WEEK);
        } else if (now >= s) {             // ya empezó la noche de hoy
            night = c.get(Calendar.DAY_OF_WEEK);
        } else if (now < e) {              // madrugada: cuenta la noche de ayer
            c.add(Calendar.DAY_OF_MONTH, -1);
            night = c.get(Calendar.DAY_OF_WEEK);
        } else {
            return false;
        }
        return (bedDays() & (1 << night)) != 0;
    }

    // ---- Palabras bloqueadas ----
    Set<String> words() {
        if (!sp.contains("words")) return new LinkedHashSet<>(DEFAULT_WORDS);
        return new LinkedHashSet<>(sp.getStringSet("words", new HashSet<String>()));
    }

    void setWords(Set<String> w) { sp.edit().putStringSet("words", new HashSet<>(w)).apply(); }

    int wordAction() { return sp.getInt("wordAction", WORD_CLEAR_AND_WARN); }
    void setWordAction(int a) { sp.edit().putInt("wordAction", a).apply(); }

    // ---- PIN ----
    boolean hasPin() { return sp.contains("pin"); }
    void setPin(String pin) { sp.edit().putString("pin", hash(pin)).apply(); }
    boolean checkPin(String pin) { return hash(pin).equals(sp.getString("pin", "")); }

    // ---- Modo papás desbloqueado temporalmente ----
    boolean parentUnlocked() { return System.currentTimeMillis() < sp.getLong("parentUntil", 0); }
    void unlockParent() { sp.edit().putLong("parentUntil", System.currentTimeMillis() + PARENT_UNLOCK_MS).apply(); }
    void lockParent() { sp.edit().putLong("parentUntil", 0).apply(); }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static String hhmm(int minutes) {
        return String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60);
    }

    private static String hash(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(("mi-espacio:" + s).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
