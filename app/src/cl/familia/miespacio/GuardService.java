package cl.familia.miespacio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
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

    private void check() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (!pm.isInteractive()) return;                         // pantalla apagada
        if (!prefs.setupDone() || prefs.parentUnlocked()) return; // configurando o adulto usando la tablet
        if (!Usage.hasPermission(this)) return;                  // falta el permiso de uso

        long now = System.currentTimeMillis();
        if (now - lastAction < 1500) return;                     // esperar a que la acción anterior surta efecto

        String fg = Usage.foregroundPackage(this);
        if (fg == null || fg.equals(getPackageName()) || isSystemOk(fg)) return;

        if (!prefs.allowed().contains(fg)) {
            lastAction = now;
            Ui.goHome(this);
            Toast.makeText(this, "Esa app no está permitida", Toast.LENGTH_SHORT).show();
            return;
        }

        if (now - lastUsageCheck > USAGE_REFRESH_MS) {
            usage = Usage.todayByPackage(this);
            lastUsageCheck = now;
        }
        boolean generalOver = Usage.remainingMin(this, prefs, usage) <= 0;
        boolean appOver = Usage.appRemainingMin(prefs, fg, usage) <= 0;
        if (prefs.isBedtimeNow() || generalOver || appOver) {
            lastAction = now;
            lastUsageCheck = 0; // recalcular pronto por si un adulto dio más tiempo
            TimeUpActivity.show(this, fg);
        }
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
