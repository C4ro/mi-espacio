package cl.familia.miespacio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Piezas de interfaz compartidas: colores, tarjetas, chips, botones y el diálogo del PIN. */
final class Ui {
    private Ui() {}

    static final int BG_TOP = Color.parseColor("#E0F4F1");
    static final int BG_BOTTOM = Color.parseColor("#FFF3E0");
    static final int TEAL = Color.parseColor("#2A9D8F");
    static final int TEAL_DARK = Color.parseColor("#1F7A6F");
    static final int ORANGE = Color.parseColor("#F4A261");
    static final int INK = Color.parseColor("#264653");
    static final int MUTED = Color.parseColor("#5F6B70");
    static final int LINE = Color.parseColor("#E3E8EA");
    static final int PAGE = Color.parseColor("#FBFCFC");
    static final int SOFT = Color.parseColor("#EEF1F2");
    static final int WARN_BG = Color.parseColor("#FFF1E6");
    static final int WARN_LINE = Color.parseColor("#F7C9A6");
    static final int WARN_TEXT = Color.parseColor("#6B4423");
    static final int RED_LINE = Color.parseColor("#F2B8A6");
    static final int RED_TEXT = Color.parseColor("#9B3D24");

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static GradientDrawable background() {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG_BOTTOM});
    }

    static GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable outlined(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = rounded(c, fill, radiusDp);
        g.setStroke(dp(c, 1.5f), stroke);
        return g;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static Button button(Context c, String s, int color) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setBackground(rounded(c, color, 14));
        b.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        b.setGravity(Gravity.CENTER);
        b.setStateListAnimator(null);
        return b;
    }

    static Button outlineButton(Context c, String s) {
        Button b = button(c, s, Color.WHITE);
        b.setTextColor(INK);
        b.setBackground(outlined(c, Color.WHITE, Color.parseColor("#CFD8DB"), 14));
        return b;
    }

    /** Tarjeta blanca redondeada. */
    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rounded(c, Color.WHITE, 16));
        l.setElevation(dp(c, 1.5f));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    /** Chip seleccionable (por ejemplo "1 h", "L", "Todas"). */
    static TextView chip(Context c, String s, boolean on) {
        TextView t = text(c, s, 14, on ? Color.WHITE : MUTED, on);
        t.setBackground(on ? rounded(c, INK, 18) : outlined(c, Color.WHITE, LINE, 18));
        t.setPadding(dp(c, 13), dp(c, 7), dp(c, 13), dp(c, 7));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    static TextView sectionLabel(Context c, String s) {
        TextView t = text(c, s.toUpperCase(java.util.Locale.ROOT), 13, MUTED, true);
        t.setLetterSpacing(0.05f);
        t.setPadding(dp(c, 2), dp(c, 16), 0, dp(c, 8));
        return t;
    }

    /** Aviso naranjo con un botón a la derecha (para permisos que faltan). */
    static View banner(Context c, String bold, String rest, String action, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(outlined(c, WARN_BG, WARN_LINE, 14));
        int p = dp(c, 12);
        row.setPadding(dp(c, 14), p, p, p);
        TextView t = text(c, "", 14, WARN_TEXT, false);
        t.setText(android.text.Html.fromHtml("<b>" + bold + "</b> " + rest));
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView a = text(c, action, 14, Color.WHITE, true);
        a.setBackground(rounded(c, ORANGE, 10));
        a.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        a.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 10);
        row.addView(a, lp);
        return row;
    }

    static LinearLayout.LayoutParams matchWrap(Context c, int bottomMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, bottomMarginDp);
        return lp;
    }

    static String formatMin(int m) {
        if (m <= 0) return "Sin límite";
        if (m < 60) return m + " min";
        int h = m / 60, r = m % 60;
        return r == 0 ? h + " h" : h + " h " + r + " min";
    }

    interface OnOk { void run(); }

    /** Pide el PIN para entrar al modo papás. */
    static void askPin(final Activity a, final OnOk ok) {
        final Prefs p = new Prefs(a);
        if (!p.hasPin()) {      // no debería pasar: el asistente crea el PIN
            p.unlockParent();
            ok.run();
            return;
        }
        final EditText in = new EditText(a);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        in.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});
        in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        in.setGravity(Gravity.CENTER);
        FrameLayout f = new FrameLayout(a);
        f.setPadding(dp(a, 24), dp(a, 8), dp(a, 24), 0);
        f.addView(in);
        new AlertDialog.Builder(a)
                .setTitle("PIN de papás")
                .setView(f)
                .setPositiveButton("Entrar", (d, w) -> {
                    if (p.checkPin(in.getText().toString())) {
                        p.unlockParent();
                        ok.run();
                    } else {
                        Toast.makeText(a, "PIN incorrecto", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private static final android.media.AudioManager.OnAudioFocusChangeListener NO_OP = f -> { };

    /**
     * Detiene el video o la música que siga sonando detrás de un bloqueo.
     * 1) Pide el foco de audio de forma permanente: YouTube y casi todas las apps se pausan.
     * 2) Envía la tecla "pausa" a la app que esté reproduciendo.
     * 3) Unos segundos después cierra la app bloqueada si quedó en segundo plano.
     */
    static void stopMedia(final Context c, final String pkg) {
        final Context app = c.getApplicationContext();
        android.media.AudioManager am = (android.media.AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            am.requestAudioFocus(NO_OP, android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.AUDIOFOCUS_GAIN);
            long t = android.os.SystemClock.uptimeMillis();
            int code = android.view.KeyEvent.KEYCODE_MEDIA_PAUSE;
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, code, 0));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, code, 0));
        }
        if (pkg != null && !pkg.equals(app.getPackageName())) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                android.app.ActivityManager m = (android.app.ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
                if (m != null) m.killBackgroundProcesses(pkg);
            }, 3000);
        }
    }

    /** Volumen de música/videos en porcentaje (0-100). */
    static int volumePct(Context c) {
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return 0;
        int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
        return max <= 0 ? 0 : Math.round(am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100f / max);
    }

    /** Fija el volumen de música/videos en porcentaje (0-100). */
    static void setVolumePct(Context c, int pct) {
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
        int idx = Math.round(Math.max(0, Math.min(100, pct)) * max / 100f);
        try { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, idx, 0); }
        catch (SecurityException ignored) { } // "No molestar" puede impedirlo
    }

    /** Si el volumen supera el máximo permitido, lo baja al máximo. */
    static void enforceMaxVolume(Context c, int maxPct) {
        if (maxPct >= 100) return;
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
        int cap = (int) Math.floor(maxPct * max / 100f);
        if (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) > cap) {
            try { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, cap, 0); }
            catch (SecurityException ignored) { }
        }
    }

    static void goHome(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        c.startActivity(i);
    }
}
