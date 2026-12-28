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

    private enum Reason { BEDTIME, BREAK, GENERAL, APP, NONE }

    private TextView title, body;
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

        Button parents = Ui.button(this, "Papás: dar más tiempo", Ui.ORANGE);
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
        if (p.isBedtimeNow()) {
            reason = Reason.BEDTIME;
            title.setText("🌙 Hora de descansar");
            body.setText("Las apps vuelven a las " + Prefs.hhmm(p.bedEnd()) + ".");
        } else if (p.breakRemainingMin() > 0) {
            reason = Reason.BREAK;
            int left = p.breakRemainingMin();
            title.setText("🧘 ¡Hora de un descanso!");
            body.setText("Llevas " + Ui.formatMin(p.continuousMin()) + " seguidos.\nLas apps vuelven en "
                    + Ui.formatMin(left) + ".\nEstira el cuerpo, toma agua o mira algo lejos 👀");
            handler.removeCallbacks(refresh);
            handler.postDelayed(refresh, 30_000);
        } else if (Usage.remainingMin(this, p, usage) <= 0) {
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

    private void extraTimeDialog() {
        final Prefs p = new Prefs(this);
        String[] opts = {"15 minutos", "30 minutos", "1 hora"};
        final int[] mins = {15, 30, 60};
        new AlertDialog.Builder(this)
                .setTitle("¿Cuánto tiempo extra?")
                .setItems(opts, (d, which) -> {
                    int m = mins[which];
                    Map<String, Long> usage = Usage.todayByPackage(this);
                    if (reason == Reason.BEDTIME) {
                        p.setBedtimeOverrideUntil(System.currentTimeMillis() + m * 60000L);
                    }
                    if (reason == Reason.BREAK) {
                        // Termina el descanso y deja m minutos más antes del próximo.
                        long now = System.currentTimeMillis();
                        p.setBreakUntil(0);
                        long start = now - Math.max(0, p.continuousMin() - m) * 60_000L;
                        p.setSession(start, now);
                    }
                    if (Usage.remainingMin(this, p, usage) <= 0) {
                        // Suma lo usado de más, para que queden m minutos reales.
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
