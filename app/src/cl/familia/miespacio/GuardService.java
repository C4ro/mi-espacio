package cl.familia.miespacio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Vigila qué app está abierta. Si no está permitida, vuelve al inicio.
 * Si se acabó el tiempo (general o de esa app) o es hora de dormir, muestra el aviso.
 */
public class GuardService extends Service {

    private static final long TICK_MS = 2000;
    private static final long USAGE_REFRESH_MS = 20_000;

    /** Apps del sistema que siempre se dejan pasar (teclado, permisos, cuentas de Google). */
    private static final Set<String> SYSTEM_OK = new HashSet<>(Arrays.asList(
            "android",
            "com.android.systemui",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.android.phone",
            "com.android.server.telecom"
    ));

    static void start(Context c) {
        Intent i = new Intent(c, GuardService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    private final Handler handler = new Handler();
    private Prefs prefs;
    private long lastUsageCheck, lastAction;
    private Map<String, Long> usage = new HashMap<>();

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try {
                check();
            } catch (Exception ignored) {
                // Nunca dejar que un error detenga la vigilancia.
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        startForeground(1, notification());
        handler.post(tick);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private long lastUpdateLook;

    /** Una vez por hora mira si toca buscar actualizaciones (máximo una consulta al día). */
    private void updates() {
        long now = System.currentTimeMillis();
        if (now - lastUpdateLook < 60 * 60 * 1000L) return;
        lastUpdateLook = now;
        Updater.checkIfDue(this);
        String name = Updater.availableName(this);
        android.content.SharedPreferences sp = getSharedPreferences("updates", MODE_PRIVATE);
        if (name != null && !name.equals(sp.getString("notified", ""))) {
            sp.edit().putString("notified", name).apply();
            notifyUpdate(name);
        }
    }

    private void notifyUpdate(String name) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("updates", "Actualizaciones",
                    NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(this, "updates");
        } else {
            b = new Notification.Builder(this);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class), 0);
        nm.notify(2, b.setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Hay una actualización de Mi Espacio")
                .setContentText("Versión " + name + ". Instálala desde el modo papás (candado + PIN).")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build());
    }

    private void check() {
        try { updates(); } catch (Exception ignored) { }
        try { Remote.maybeSync(this); } catch (Exception ignored) { }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (!pm.isInteractive()) return;                         // pantalla apagada
        if (!prefs.setupDone() || prefs.parentUnlocked()) return; // configurando o adulto usando la tablet
        Ui.enforceMaxVolume(this, prefs.maxVolumePct());
        if (!Usage.hasPermission(this)) return;                  // falta el permiso de uso

        long now = System.currentTimeMillis();
        if (now - lastAction < 1500) return;                     // esperar a que la acción anterior surta efecto

        String fg = Usage.foregroundPackage(this);
        if (fg == null || fg.equals(getPackageName()) || isSystemOk(fg)) return;

        if (prefs.remotePaused()) {          // pausada desde el celular de los papás
            lastAction = now;
            TimeUpActivity.show(this, fg);
            return;
        }

        if (isOtherHomeApp(fg)) {
            // Otra pantalla de inicio (la de Android o la de SoyMomo).
            // Si Mi Espacio es la pantalla principal, la otra solo puede aparecer como
            // "apps recientes" (botón ■): se deja pasar. Si no, se vuelve a Mi Espacio
            // sin mostrar "no permitida", porque no es una app que ella haya abierto.
            if (!isDefaultHome()) {
                lastAction = now;
                Ui.goHome(this);
            }
            return;
        }

        if (!prefs.allowed().contains(fg)) {
            lastAction = now;
            Ui.goHome(this);
            Ui.stopMedia(this, fg);
            Toast.makeText(this, "Esa app no está permitida", Toast.LENGTH_SHORT).show();
            if (!fg.equals(lastBlockedApp)) {
                lastBlockedApp = fg;
                Remote.event(this, "blocked_app", Remote.label(this, fg));
            }
            return;
        }

        if (continuousCheck(now, fg)) return;

        if (now - lastUsageCheck > USAGE_REFRESH_MS) {
            usage = Usage.todayByPackage(this);
            lastUsageCheck = now;
        }
        boolean generalOver = Usage.remainingMin(this, prefs, usage) <= 0;
        boolean appOver = Usage.appRemainingMin(prefs, fg, usage) <= 0;
        if (generalOver) Remote.eventOncePerDay(this, "timeup", "");
        else if (appOver) Remote.eventOncePerDay(this, "app_timeup", Remote.label(this, fg));
        if (prefs.isBedtimeNow() || generalOver || appOver) {
            lastAction = now;
            lastUsageCheck = 0; // recalcular pronto por si un adulto dio más tiempo
            TimeUpActivity.show(this, fg);
        }
    }

    private boolean warned;
    private String lastBlockedApp;

    /**
     * Límite de uso seguido. Una sesión dura mientras use apps sin una pausa
     * (pantalla apagada o en el inicio) tan larga como el descanso configurado.
     * Al pasar el máximo, las apps se bloquean durante el descanso.
     * Devuelve true si mostró el aviso.
     */
    private boolean continuousCheck(long now, String fg) {
        int max = prefs.continuousMin();
        if (max <= 0) return false;
        long breakMs = prefs.breakMin() * 60_000L;

        if (prefs.breakUntil() > now) {
            lastAction = now;
            TimeUpActivity.show(this, fg);
            return true;
        }

        long start = prefs.sessionStart();
        long last = prefs.sessionLastActive();
        if (start == 0 || now - last >= breakMs) {
            start = now;   // descansó lo suficiente: empieza una sesión nueva
            warned = false;
        }
        prefs.setSession(start, now);

        long used = now - start;
        if (used >= max * 60_000L) {
            prefs.setBreakUntil(now + breakMs);
            Remote.event(this, "break", prefs.breakMin() + " min");
            prefs.setSession(0, 0);
            lastAction = now;
            TimeUpActivity.show(this, fg);
            return true;
        }
        if (!warned && max >= 10 && used >= (max - 5) * 60_000L) {
            warned = true;
            Toast.makeText(this, "En 5 minutos toca un descanso 🧘", Toast.LENGTH_LONG).show();
        }
        return false;
    }

    private Set<String> homeApps;
    private long homeAppsAt;

    /** ¿Es otra app de pantalla de inicio instalada (no Mi Espacio)? */
    private boolean isOtherHomeApp(String pkg) {
        long now = System.currentTimeMillis();
        if (homeApps == null || now - homeAppsAt > 60_000) {
            Set<String> s = new HashSet<>();
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (ResolveInfo ri : getPackageManager().queryIntentActivities(home, 0)) {
                s.add(ri.activityInfo.packageName);
            }
            s.remove(getPackageName());
            homeApps = s;
            homeAppsAt = now;
        }
        return homeApps.contains(pkg);
    }

    private boolean isDefaultHome() {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
    }

    private boolean isSystemOk(String pkg) {
        if (SYSTEM_OK.contains(pkg)) return true;
        String ime = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return ime != null && ime.startsWith(pkg + "/");
    }

    private Notification notification() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("guard", "Mi Espacio activo", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
            b = new Notification.Builder(this, "guard");
        } else {
            b = new Notification.Builder(this).setPriority(Notification.PRIORITY_MIN);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0);
        return b.setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Mi Espacio está cuidando el tiempo de pantalla")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }
}
