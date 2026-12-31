package cl.familia.miespacio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Map;

/** Aparece encima de cualquier app cuando se acaba el tiempo o es hora de dormir. */
public class TimeUpActivity extends Activity {

    private static final String EXTRA_PKG = "pkg";

    static void show(Context c, String pkg) {
        Intent i = new Intent(c, TimeUpActivity.class);
        i.putExtra(EXTRA_PKG, pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        c.startActivity(i);
    }

    private enum Reason { PAUSED, BEDTIME, BREAK, GENERAL, APP, NONE }

    private TextView title, body;
    private Button parents;
    private String pkg;
    private Reason reason = Reason.NONE;
    private boolean mediaStopped;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackground(Ui.background());
        int pad = Ui.dp(this, 32);
        root.setPadding(pad, pad, pad, pad);

        title = Ui.text(this, "", 30, Ui.INK, true);
        title.setGravity(Gravity.CENTER);
        body = Ui.text(this, "", 20, Ui.INK, false);
        body.setGravity(Gravity.CENTER);
        body.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 32));
        root.addView(title);
        root.addView(body);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 260), LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);

        Button ok = Ui.button(this, "Volver al inicio", Ui.TEAL);
        ok.setOnClickListener(v -> goHome());
        root.addView(ok, lp);

        parents = Ui.button(this, "Papás: dar más tiempo", Ui.ORANGE);
        parents.setOnClickListener(v -> Ui.askPin(this, this::extraTimeDialog));
        root.addView(parents, lp);

        setContentView(root);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        mediaStopped = false; // otro bloqueo: volver a detener lo que suene
        setIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        update();
    }

    private void update() {
        Prefs p = new Prefs(this);
        pkg = getIntent().getStringExtra(EXTRA_PKG);
        Map<String, Long> usage = Usage.todayByPackage(this);
        handler.removeCallbacks(refresh);
        handler.postDelayed(refresh, 20_000); // por si los papás cambian algo desde el celular
        if (p.remotePaused()) {
            reason = Reason.PAUSED;
            title.setText("⏸ La tablet está en pausa");
            body.setText("Un adulto la pausó desde su celular.\nVuelve cuando la liberen.");
            parents.setText("Papás: quitar la pausa");
        } else if (p.isBedtimeNow()) {
            parents.setText("Papás: dar más tiempo");
            reason = Reason.BEDTIME;
            title.setText("🌙 Hora de descansar");
            body.setText("Las apps vuelven a las " + Prefs.hhmm(p.bedEnd()) + ".");
        } else if (p.breakRemainingMin() > 0) {
            parents.setText("Papás: dar más tiempo");
            reason = Reason.BREAK;
            int left = p.breakRemainingMin();
            title.setText("🧘 ¡Hora de un descanso!");
            body.setText("Llevas " + Ui.formatMin(p.continuousMin()) + " seguidos.\nLas apps vuelven en "
                    + Ui.formatMin(left) + ".\nEstira el cuerpo, toma agua o mira algo lejos 👀");
        } else if (Usage.remainingMin(this, p, usage) <= 0) {
            parents.setText("Papás: dar más tiempo");
            reason = Reason.GENERAL;
            title.setText("⏰ ¡Se acabó el tiempo de hoy!");
            body.setText("Lo pasaste bien. Mañana hay más.");
        } else if (pkg != null && Usage.appRemainingMin(p, pkg, usage) <= 0) {
            reason = Reason.APP;
            title.setText("⏰ Se acabó el tiempo de " + label(pkg) + " por hoy");
            body.setText("Puedes elegir otra app en el inicio.");
        } else {
            reason = Reason.NONE;
            goHome();
        }
        if (reason != Reason.NONE && !mediaStopped) {
            mediaStopped = true;
            Ui.stopMedia(this, pkg);
        }
    }

    private final android.os.Handler handler = new android.os.Handler();
    private final Runnable refresh = this::update;

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresh);
    }

    private String label(String p) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return "esta app";
        }
    }

    /**
     * Da m minutos reales de uso: termina la hora de dormir o el descanso si están activos
     * y suma lo necesario al límite del día (y al de la app, si se indica). También lo usa el celular.
     */
    static void grantExtra(Context c, int m, String pkg) {
        Prefs p = new Prefs(c);
        long now = System.currentTimeMillis();
        Map<String, Long> usage = Usage.todayByPackage(c);
        if (p.isBedtimeNow()) p.setBedtimeOverrideUntil(now + m * 60000L);
        if (p.breakRemainingMin() > 0 || p.continuousMin() > 0) {
            // Termina el descanso (si hay) y deja al menos m minutos antes del próximo.
            p.setBreakUntil(0);
            long start = p.sessionStart();
            long wanted = now - Math.max(0, p.continuousMin() - m) * 60_000L;
            if (start == 0 || start < wanted) p.setSession(wanted, now);
        }
        if (p.dailyLimitMin() > 0) {
            int limit = p.dailyLimitMin() + p.bonusTodayMin();
            int used = (int) (Usage.sum(usage, p.allowed()) / 60000);
            p.addBonusToday(Math.max(0, used - limit) + m);
        }
        if (pkg != null && Usage.appRemainingMin(p, pkg, usage) <= 0) {
            int limit = p.appLimit(pkg) + p.appBonusTodayMin(pkg);
            Long usedMs = usage.get(pkg);
            int used = (int) ((usedMs == null ? 0 : usedMs) / 60000);
            p.addAppBonusToday(pkg, Math.max(0, used - limit) + m);
        }
    }

    private void extraTimeDialog() {
        final Prefs p = new Prefs(this);
        if (reason == Reason.PAUSED) {
            p.setRemotePaused(false);
            p.lockParent();
            Toast.makeText(this, "Pausa quitada", Toast.LENGTH_SHORT).show();
            goHome();
            return;
        }
        String[] opts = {"15 minutos", "30 minutos", "1 hora"};
        final int[] mins = {15, 30, 60};
        new AlertDialog.Builder(this)
                .setTitle("¿Cuánto tiempo extra?")
                .setItems(opts, (d, which) -> {
                    grantExtra(this, mins[which], pkg);
                    p.lockParent();
                    Toast.makeText(this, "Listo: " + opts[which] + " más", Toast.LENGTH_SHORT).show();
                    goHome();
                })
                .show();
    }

    private void goHome() {
        Ui.goHome(this);
        finish();
    }

    @Override
    public void onBackPressed() { goHome(); }
}
