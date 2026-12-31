package cl.familia.miespacio;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import io.nayuki.qrcodegen.QrCode;

/** Muestra el código QR para vincular el celular de los papás y espera a que se complete. */
public class PairActivity extends Activity {

    private static final long VALID_MS = 10 * 60_000L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView title, sub, codeText, timer;
    private ImageView qr;
    private LinearLayout steps;
    private Button action;
    private long expiresAt;
    private int parentsBefore;
    private boolean done, destroyed;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(this, 28);
        root.setPadding(pad, pad, pad, pad);

        title = Ui.text(this, "Vincula tu celular", 28, Ui.INK, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        sub = Ui.text(this, "Preparando el código…", 16, Ui.MUTED, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, Ui.dp(this, 6), 0, 0);
        root.addView(sub);

        qr = new ImageView(this);
        qr.setBackground(Ui.rounded(this, Color.WHITE, 20));
        int qp = Ui.dp(this, 16);
        qr.setPadding(qp, qp, qp, qp);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(Ui.dp(this, 280), Ui.dp(this, 280));
        qlp.topMargin = Ui.dp(this, 22);
        qlp.bottomMargin = Ui.dp(this, 14);
        root.addView(qr, qlp);

        TextView or = Ui.text(this, "o escribe el código en la página", 14, Ui.MUTED, false);
        root.addView(or);
        codeText = Ui.text(this, "", 30, Ui.INK, true);
        codeText.setLetterSpacing(0.12f);
        root.addView(codeText);
        timer = Ui.text(this, "", 15, Ui.MUTED, false);
        root.addView(timer);

        steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.VERTICAL);
        steps.setPadding(0, Ui.dp(this, 20), 0, 0);
        step("1", "Abre la Cámara del iPhone y apunta al código");
        step("2", "Toca el aviso que aparece arriba");
        step("3", "En la página, toca Vincular");
        root.addView(steps, Ui.matchWrap(this, 0));

        action = Ui.outlineButton(this, "Cancelar");
        action.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams alp = Ui.matchWrap(this, 0);
        alp.topMargin = Ui.dp(this, 12);
        root.addView(action, alp);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackground(Ui.background());
        sv.addView(root);
        setContentView(sv);

        parentsBefore = Remote.parents(this).length();
        requestCode();
    }

    private void step(String n, String s) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(this, Color.WHITE, 14));
        int p = Ui.dp(this, 12);
        row.setPadding(p, p, p, p);
        TextView num = Ui.text(this, n, 15, Ui.TEAL, true);
        num.setGravity(Gravity.CENTER);
        num.setBackground(Ui.rounded(this, Color.parseColor("#E0F4F1"), 16));
        row.addView(num, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
        TextView t = Ui.text(this, s, 16, Ui.INK, false);
        t.setPadding(Ui.dp(this, 14), 0, 0, 0);
        row.addView(t);
        steps.addView(row, Ui.matchWrap(this, 10));
    }

    private void requestCode() {
        sub.setText("Preparando el código…");
        new Thread(() -> {
            try {
                // Sincroniza primero para saber cuántos celulares hay ya vinculados.
                if (Remote.registered(this)) Remote.syncNow(this, true);
                parentsBefore = Remote.parents(this).length();
                JSONObject r = Remote.pairCode(this);
                final String code = r.getString("code");
                main.post(() -> showCode(code));
            } catch (Exception e) {
                main.post(this::showError);
            }
        }).start();
    }

    private void showCode(String code) {
        if (destroyed) return;
        expiresAt = System.currentTimeMillis() + VALID_MS;
        sub.setText("Escanea este código con la cámara del iPhone.");
        codeText.setText(code.substring(0, 3) + " · " + code.substring(3, 6) + " · " + code.substring(6));
        qr.setImageBitmap(qrBitmap(Remote.WEB + "#c=" + code));
        qr.setAlpha(1f);
        steps.setVisibility(android.view.View.VISIBLE);
        action.setText("Cancelar");
        action.setOnClickListener(v -> finish());
        main.removeCallbacksAndMessages(null);
        main.post(tick);
        main.postDelayed(poll, 4000);
    }

    private void showError() {
        if (destroyed) return;
        sub.setText("No se pudo conectar. Revisa que la tablet tenga internet.");
        action.setText("Reintentar");
        action.setOnClickListener(v -> requestCode());
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (done || destroyed) return;
            long left = expiresAt - System.currentTimeMillis();
            if (left <= 0) {
                timer.setText("El código venció");
                qr.setAlpha(0.15f);
                action.setText("Generar otro código");
                action.setOnClickListener(v -> requestCode());
                return;
            }
            long s = left / 1000;
            timer.setText(String.format(java.util.Locale.ROOT, "Vence en %d:%02d · sirve una sola vez", s / 60, s % 60));
            main.postDelayed(this, 1000);
        }
    };

    /** Revisa cada 4 segundos si el celular ya se vinculó. */
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (done || destroyed || System.currentTimeMillis() > expiresAt) return;
            new Thread(() -> {
                try {
                    Remote.syncNow(PairActivity.this, false);
                    final JSONArray ps = Remote.parents(PairActivity.this);
                    if (ps.length() > parentsBefore) {
                        final String name = ps.getJSONObject(ps.length() - 1).optString("name", "Celular");
                        main.post(() -> success(name));
                        return;
                    }
                } catch (Exception ignored) { }
                main.postDelayed(poll, 4000);
            }).start();
        }
    };

    private void success(String name) {
        if (destroyed) return;
        done = true;
        main.removeCallbacksAndMessages(null);
        title.setText("✅ ¡Listo!");
        sub.setText(name + " quedó vinculado. Ya puedes ver y cambiar la configuración desde ese celular.");
        qr.setVisibility(android.view.View.GONE);
        codeText.setText("");
        timer.setText("");
        steps.setVisibility(android.view.View.GONE);
        action.setText("Terminar");
        action.setOnClickListener(v -> finish());
    }

    static Bitmap qrBitmap(String text) {
        QrCode q = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int border = 2, scale = 10, n = q.size + border * 2;
        Bitmap bmp = Bitmap.createBitmap(n * scale, n * scale, Bitmap.Config.RGB_565);
        bmp.eraseColor(Color.WHITE);
        int dark = Color.parseColor("#264653");
        for (int y = 0; y < q.size; y++) {
            for (int x = 0; x < q.size; x++) {
                if (!q.getModule(x, y)) continue;
                for (int dy = 0; dy < scale; dy++)
                    for (int dx = 0; dx < scale; dx++)
                        bmp.setPixel((x + border) * scale + dx, (y + border) * scale + dy, dark);
            }
        }
        return bmp;
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
