package cl.familia.miespacio;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.Html;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Asistente de configuración (primera vez) y modo papás (después).
 * Pasos: 0 bienvenida · 1 apps · 2 tiempo · 3 palabras · 4 PIN · 5 resumen.
 */
public class SetupActivity extends Activity {

    static final String EXTRA_EDIT = "edit";

    private static final int WELCOME = 0, APPS = 1, TIME = 2, WORDS = 3, PIN = 4, SUMMARY = 5;
    private static final int[] LIMIT_STEPS = {30, 60, 90, 120, 150, 180, 210, 240, 0};
    private static final String[] LIMIT_LABELS = {"30 min", "1 h", "2 h", "3 h", "4 h", "Sin límite"};
    private static final int[] CONT_STEPS = {20, 30, 45, 60, 90, 120, 0};
    private static final String[] CONT_LABELS = {"20 min", "45 min", "1 h 30", "Sin límite"};
    private static final int[] BREAK_STEPS = {5, 10, 15, 20, 30};

    private Prefs prefs;
    private boolean editMode;          // entró desde el candado (ya configurada)
    private boolean returnToSummary;   // está editando un paso desde el resumen
    private int step;

    private LinearLayout root;

    // Estado del paso de apps
    private static final class AppEntry { String pkg, label; Drawable icon; }
    private List<AppEntry> apps;
    private int appTab;                // 0 todas, 1 permitidas, 2 bloqueadas
    private String appQuery = "";
    private LinearLayout appRows;
    private TextView[] tabViews;

    // Estado del paso del PIN
    private String pinFirst;
    private final StringBuilder pinTyped = new StringBuilder();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        editMode = getIntent().getBooleanExtra(EXTRA_EDIT, false) && prefs.setupDone();
        if (!prefs.allowedInitialized()) {
            Set<String> start = new HashSet<>();
            if (isInstalled(Prefs.YOUTUBE_KIDS)) start.add(Prefs.YOUTUBE_KIDS);
            prefs.setAllowed(start);
        }
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        setContentView(root);
        step = editMode ? SUMMARY : WELCOME;
        returnToSummary = editMode;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (editMode && !prefs.parentUnlocked()) {   // pasaron los 15 minutos del modo papás
            finish();
            return;
        }
        show(step);   // vuelve a dibujar: puede que haya dado un permiso en Ajustes
    }

    @Override
    public void onBackPressed() {
        if (returnToSummary && step != SUMMARY) show(SUMMARY);
        else if (editMode) finish();
        else if (step > WELCOME && step != SUMMARY) show(step - 1);
        else if (step == SUMMARY) show(PIN);
    }

    // =================================================================
    // Armado general de cada pantalla
    // =================================================================

    private void show(int s) {
        step = s;
        root.removeAllViews();
        switch (s) {
            case WELCOME: welcome(); break;
            case APPS: appsStep(); break;
            case TIME: timeStep(); break;
            case WORDS: wordsStep(); break;
            case PIN: pinStep(); break;
            default: summary(); break;
        }
    }

    /** Encabezado con barra de progreso, "PASO n DE 4", título y explicación. */
    private void header(int n, String title, String sub) {
        root.setBackgroundColor(Ui.PAGE);
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(dp(24), dp(20), dp(24), 0);
        if (!returnToSummary) {
            LinearLayout bars = new LinearLayout(this);
            for (int i = 1; i <= 4; i++) {
                View bar = new View(this);
                bar.setBackground(Ui.rounded(this, i <= n ? Ui.TEAL : Color.parseColor("#CFE3DF"), 3));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(6), 1);
                if (i > 1) lp.leftMargin = dp(8);
                bars.addView(bar, lp);
            }
            h.addView(bars);
            TextView st = Ui.text(this, "PASO " + n + " DE 4", 14, Ui.TEAL, true);
            st.setPadding(0, dp(8), 0, 0);
            h.addView(st);
        }
        TextView t = Ui.text(this, title, 27, Ui.INK, true);
        t.setPadding(0, dp(8), 0, 0);
        h.addView(t);
        if (sub != null) {
            TextView d = Ui.text(this, sub, 16, Ui.MUTED, false);
            d.setPadding(0, dp(6), 0, 0);
            d.setLineSpacing(0, 1.15f);
            h.addView(d);
        }
        root.addView(h);
    }

    /** Cuerpo desplazable donde va el contenido del paso. */
    private LinearLayout body() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(24), dp(16), dp(24), dp(16));
        sv.addView(c);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return c;
    }

    /** Pie con "Atrás" y "Siguiente" (o un solo "Listo" si está editando desde el resumen). */
    private void footer(Runnable next) {
        LinearLayout f = new LinearLayout(this);
        f.setPadding(dp(24), dp(12), dp(24), dp(20));
        if (returnToSummary) {
            Button ok = Ui.button(this, "Listo", Ui.TEAL);
            ok.setOnClickListener(v -> show(SUMMARY));
            f.addView(ok, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        } else {
            Button back = Ui.outlineButton(this, "Atrás");
            back.setOnClickListener(v -> onBackPressed());
            f.addView(back, new LinearLayout.LayoutParams(dp(130), ViewGroup.LayoutParams.WRAP_CONTENT));
            if (next != null) {
                Button n = Ui.button(this, "Siguiente", Ui.TEAL);
                n.setOnClickListener(v -> next.run());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                lp.leftMargin = dp(12);
                f.addView(n, lp);
            }
        }
        root.addView(f);
    }

    // =================================================================
    // 0. Bienvenida
    // =================================================================

    private void welcome() {
        root.setBackground(Ui.background());
        LinearLayout c = body();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(36), dp(40), dp(36), dp(16));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(112), dp(112));
        lp.bottomMargin = dp(24);
        c.addView(logo, lp);

        TextView t = Ui.text(this, "¡Hola! Vamos a preparar la tablet", 30, Ui.INK, true);
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        TextView s = Ui.text(this, "Primero vamos a configurar a qué aplicaciones puede entrar y por cuánto tiempo. "
                + "Toma unos 3 minutos.", 16, Ui.MUTED, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, dp(10), 0, dp(26));
        c.addView(s);

        String[][] items = {
                {"Apps permitidas", "Elige qué apps puede usar"},
                {"Tiempo de pantalla", "Horas por día y hora de dormir"},
                {"Palabras bloqueadas", "Lo que no puede buscar ni escribir"},
                {"PIN de papás", "Para que solo un adulto cambie esto"}};
        for (int i = 0; i < items.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.rounded(this, Color.WHITE, 16));
            row.setElevation(dp(1));
            row.setPadding(dp(16), dp(14), dp(16), dp(14));
            TextView num = Ui.text(this, String.valueOf(i + 1), 16, Ui.TEAL, true);
            num.setGravity(Gravity.CENTER);
            num.setBackground(Ui.rounded(this, Ui.BG_TOP, 17));
            row.addView(num, new LinearLayout.LayoutParams(dp(34), dp(34)));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(dp(16), 0, 0, 0);
            tx.addView(Ui.text(this, items[i][0], 16, Ui.INK, true));
            tx.addView(Ui.text(this, items[i][1], 14, Ui.MUTED, false));
            row.addView(tx);
            c.addView(row, Ui.matchWrap(this, 10));
        }

        LinearLayout f = new LinearLayout(this);
        f.setPadding(dp(24), dp(12), dp(24), dp(20));
        Button go = Ui.button(this, "Comenzar", Ui.TEAL);
        go.setOnClickListener(v -> show(APPS));
        f.addView(go, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(f);
    }

    // =================================================================
    // 1. Apps permitidas
    // =================================================================

    private void appsStep() {
        header(1, "¿Qué apps puede usar?",
                "Las apps apagadas quedan ocultas y bloqueadas. Toca una app permitida para darle su propio límite.");
        LinearLayout c = body();

        if (!Usage.hasPermission(this)) {
            c.addView(Ui.banner(this, "Falta un permiso.",
                    "Para bloquear apps y medir el tiempo, Mi Espacio necesita \"Acceso a datos de uso\".",
                    "Dar permiso", v -> openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS,
                            "Busca \"Mi Espacio\" y activa el permiso")),
                    Ui.matchWrap(this, 14));
        }

        EditText search = new EditText(this);
        search.setHint("🔍  Buscar app");
        search.setText(appQuery);
        search.setSingleLine();
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextSize(16);
        search.setBackground(Ui.outlined(this, Color.WHITE, Ui.LINE, 12));
        search.setPadding(dp(14), dp(11), dp(14), dp(11));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            public void onTextChanged(CharSequence s, int a, int b, int d) { }
            public void afterTextChanged(Editable e) { appQuery = e.toString(); refreshAppRows(); }
        });
        c.addView(search, Ui.matchWrap(this, 12));

        LinearLayout tabs = new LinearLayout(this);
        tabViews = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = Ui.chip(this, "", false);
            t.setOnClickListener(v -> { appTab = idx; refreshAppRows(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            tabs.addView(t, lp);
            tabViews[i] = t;
        }
        c.addView(tabs, Ui.matchWrap(this, 10));

        appRows = new LinearLayout(this);
        appRows.setOrientation(LinearLayout.VERTICAL);
        c.addView(appRows);
        refreshAppRows();

        footer(() -> show(TIME));
    }

    private void loadApps() {
        if (apps != null) return;
        apps = new ArrayList<>();
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            AppEntry e = new AppEntry();
            e.pkg = pkg;
            e.label = ri.loadLabel(pm).toString();
            e.icon = ri.loadIcon(pm);
            apps.add(e);
        }
        Collections.sort(apps, (x, y) -> x.label.compareToIgnoreCase(y.label));
    }

    private void refreshAppRows() {
        loadApps();
        Set<String> allowed = prefs.allowed();
        Map<String, Integer> limits = prefs.appLimits();
        int nAllowed = 0;
        for (AppEntry e : apps) if (allowed.contains(e.pkg)) nAllowed++;
        String[] names = {"Todas (" + apps.size() + ")", "Permitidas (" + nAllowed + ")",
                "Bloqueadas (" + (apps.size() - nAllowed) + ")"};
        for (int i = 0; i < 3; i++) {
            TextView fresh = Ui.chip(this, names[i], i == appTab);
            tabViews[i].setText(names[i]);
            tabViews[i].setTextColor(fresh.getCurrentTextColor());
            tabViews[i].setTypeface(fresh.getTypeface());
            tabViews[i].setBackground(fresh.getBackground());
        }

        appRows.removeAllViews();
        String q = appQuery.trim().toLowerCase(java.util.Locale.ROOT);
        for (final AppEntry e : apps) {
            final boolean on = allowed.contains(e.pkg);
            if (appTab == 1 && !on) continue;
            if (appTab == 2 && on) continue;
            if (!q.isEmpty() && !e.label.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.rounded(this, Color.WHITE, 14));
            row.setElevation(dp(1));
            row.setPadding(dp(14), dp(10), dp(10), dp(10));

            ImageView icon = new ImageView(this);
            icon.setImageDrawable(e.icon);
            if (!on) icon.setAlpha(0.5f);
            row.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(dp(14), 0, dp(8), 0);
            tx.addView(Ui.text(this, e.label, 16, Ui.INK, true));
            TextView chip;
            Integer lim = limits.get(e.pkg);
            if (!on) {
                chip = Ui.text(this, "Bloqueada", 13, Ui.MUTED, false);
            } else if (lim != null && lim > 0) {
                chip = Ui.text(this, "⏱ " + Ui.formatMin(lim) + " por día", 13, Ui.TEAL_DARK, true);
                chip.setBackground(Ui.rounded(this, Ui.BG_TOP, 12));
                chip.setPadding(dp(10), dp(4), dp(10), dp(4));
            } else {
                chip = Ui.text(this, "Usa el límite general", 13, Ui.MUTED, false);
                chip.setBackground(Ui.rounded(this, Ui.SOFT, 12));
                chip.setPadding(dp(10), dp(4), dp(10), dp(4));
            }
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(4);
            tx.addView(chip, clp);
            row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            Switch sw = new Switch(this);
            sw.setChecked(on);
            sw.setOnCheckedChangeListener((btn, checked) -> {
                Set<String> a = prefs.allowed();
                if (checked) a.add(e.pkg); else a.remove(e.pkg);
                prefs.setAllowed(a);
                appRows.post(this::refreshAppRows);
            });
            row.addView(sw);
            row.setOnClickListener(v -> {
                if (prefs.allowed().contains(e.pkg)) appLimitDialog(e);
                else Toast.makeText(this, "Primero permite la app con el interruptor", Toast.LENGTH_SHORT).show();
            });
            appRows.addView(row, Ui.matchWrap(this, 8));
        }
        if (appRows.getChildCount() == 0) {
            TextView none = Ui.text(this, "No hay apps en esta lista.", 15, Ui.MUTED, false);
            none.setPadding(dp(4), dp(12), 0, 0);
            appRows.addView(none);
        }
    }

    private void appLimitDialog(final AppEntry e) {
        final int[] values = {0, 15, 30, 45, 60, 90, 120};
        final String[] labels = {"Sin límite propio", "15 min", "30 min", "45 min", "1 h", "1 h 30 min", "2 h"};
        int cur = prefs.appLimit(e.pkg), sel = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == cur) sel = i;
        new AlertDialog.Builder(this)
                .setTitle(e.label + ": tiempo máximo por día")
                .setSingleChoiceItems(labels, sel, (d, w) -> {
                    prefs.setAppLimit(e.pkg, values[w]);
                    d.dismiss();
                    refreshAppRows();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // =================================================================
    // 2. Tiempo de pantalla
    // =================================================================

    private void timeStep() {
        header(2, "¿Cuánto tiempo al día?",
                "Cuando se acaba, las apps se bloquean hasta el día siguiente. Tú puedes dar tiempo extra con el PIN.");
        LinearLayout c = body();
        c.addView(limitCard("Lunes a viernes", prefs.limitWeekday(), prefs::setLimitWeekday), Ui.matchWrap(this, 14));
        c.addView(limitCard("Sábado y domingo", prefs.limitWeekend(), prefs::setLimitWeekend), Ui.matchWrap(this, 14));
        c.addView(continuousCard(), Ui.matchWrap(this, 14));
        c.addView(volumeCard(), Ui.matchWrap(this, 14));

        // Hora de dormir
        LinearLayout bed = Ui.card(this);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(this, "🌙 Hora de dormir", 17, Ui.INK, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch sw = new Switch(this);
        sw.setChecked(prefs.bedtimeOn());
        sw.setOnCheckedChangeListener((b, on) -> { prefs.setBedtimeOn(on); show(TIME); });
        top.addView(sw);
        bed.addView(top);
        bed.addView(Ui.text(this, "Todas las apps se bloquean en este horario.", 14, Ui.MUTED, false));

        if (prefs.bedtimeOn()) {
            LinearLayout times = new LinearLayout(this);
            times.setPadding(0, dp(14), 0, 0);
            times.addView(timeBox("Desde", prefs.bedStart(), true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            View gap = new View(this);
            times.addView(gap, new LinearLayout.LayoutParams(dp(12), 1));
            times.addView(timeBox("Hasta", prefs.bedEnd(), false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            bed.addView(times);

            TextView nights = Ui.text(this, "Noches en que aplica:", 14, Ui.MUTED, false);
            nights.setPadding(0, dp(14), 0, dp(6));
            bed.addView(nights);
            LinearLayout days = new LinearLayout(this);
            final int[] order = {Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
                    Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY};
            final String[] letters = {"L", "M", "M", "J", "V", "S", "D"};
            int mask = prefs.bedDays();
            for (int i = 0; i < 7; i++) {
                final int bit = 1 << order[i];
                boolean on = (mask & bit) != 0;
                TextView d = Ui.text(this, letters[i], 15, on ? Color.WHITE : Ui.MUTED, true);
                d.setGravity(Gravity.CENTER);
                d.setBackground(Ui.rounded(this, on ? Ui.INK : Ui.SOFT, 10));
                d.setPadding(0, dp(9), 0, dp(9));
                d.setOnClickListener(v -> { prefs.setBedDays(prefs.bedDays() ^ bit); show(TIME); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                if (i > 0) lp.leftMargin = dp(6);
                days.addView(d, lp);
            }
            bed.addView(days);
        }
        c.addView(bed, Ui.matchWrap(this, 14));
        footer(() -> show(WORDS));
    }

    interface IntSetter { void set(int v); }

    private View limitCard(String title, int current, final IntSetter setter) {
        return limitCard(title, current, setter, LIMIT_STEPS, LIMIT_LABELS);
    }

    private static final int[] VOLUME_STEPS = {40, 60, 80, 100};

    /** Volumen máximo de música y videos. */
    private View volumeCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(this, "🔊 Volumen máximo", 17, Ui.INK, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        int max = prefs.maxVolumePct();
        top.addView(Ui.text(this, max >= 100 ? "Sin límite" : max + "%", 24, Ui.TEAL, true));
        card.addView(top);
        TextView hint = Ui.text(this, "Si sube el volumen de videos y juegos por encima, la tablet lo baja sola.",
                14, Ui.MUTED, false);
        hint.setPadding(0, dp(2), 0, dp(12));
        card.addView(hint);
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < VOLUME_STEPS.length; i++) {
            final int v = VOLUME_STEPS[i];
            boolean on = max == v;
            TextView chip = Ui.text(this, v >= 100 ? "Sin límite" : v + "%", 14, on ? Color.WHITE : Ui.MUTED, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(Ui.rounded(this, on ? Ui.TEAL : Ui.SOFT, 10));
            chip.setPadding(0, dp(9), 0, dp(9));
            chip.setOnClickListener(x -> { prefs.setMaxVolumePct(v); show(TIME); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, v >= 100 ? 1.6f : 1);
            if (i > 0) lp.leftMargin = dp(6);
            row.addView(chip, lp);
        }
        card.addView(row);
        TextView now = Ui.text(this, "Volumen actual: " + Ui.volumePct(this) + "%. En el modo papás no se limita.",
                13, Ui.MUTED, false);
        now.setPadding(0, dp(10), 0, 0);
        card.addView(now);
        return card;
    }

    /** Uso seguido máximo + largo del descanso. */
    private View continuousCard() {
        LinearLayout card = (LinearLayout) limitCard("⏸ Uso seguido máximo", prefs.continuousMin(), m -> {
            boolean changed = (m == 0) != (prefs.continuousMin() == 0);
            prefs.setContinuousMin(m);
            if (changed) show(TIME); // mostrar u ocultar la elección del descanso
        }, CONT_STEPS, CONT_LABELS);
        TextView hint = Ui.text(this, "Dentro del tiempo del día, cuánto puede usar la tablet sin parar.",
                14, Ui.MUTED, false);
        hint.setPadding(0, dp(2), 0, 0);
        card.addView(hint, 1);

        if (prefs.continuousMin() > 0) {
            TextView t = Ui.text(this, "Después, descanso de:", 14, Ui.MUTED, false);
            t.setPadding(0, dp(16), 0, dp(6));
            card.addView(t);
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < BREAK_STEPS.length; i++) {
                final int m = BREAK_STEPS[i];
                boolean on = prefs.breakMin() == m;
                TextView chip = Ui.text(this, m + " min", 14, on ? Color.WHITE : Ui.MUTED, true);
                chip.setGravity(Gravity.CENTER);
                chip.setBackground(Ui.rounded(this, on ? Ui.TEAL : Ui.SOFT, 10));
                chip.setPadding(0, dp(9), 0, dp(9));
                chip.setOnClickListener(v -> { prefs.setBreakMin(m); show(TIME); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                if (i > 0) lp.leftMargin = dp(6);
                row.addView(chip, lp);
            }
            card.addView(row);
            TextView how = Ui.text(this, "Durante el descanso las apps se bloquean. Si apaga la pantalla o "
                    + "deja la tablet ese mismo rato, el contador vuelve a cero.", 13, Ui.MUTED, false);
            how.setPadding(0, dp(10), 0, 0);
            card.addView(how);
        }
        return card;
    }

    private View limitCard(String title, int current, final IntSetter setter,
                           final int[] steps, String[] labels) {
        LinearLayout card = Ui.card(this);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(this, title, 17, Ui.INK, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final TextView value = Ui.text(this, Ui.formatMin(current), 24, Ui.TEAL, true);
        top.addView(value);
        card.addView(top);

        SeekBar bar = new SeekBar(this);
        bar.setMax(steps.length - 1);
        int idx = steps.length - 1;
        for (int i = 0; i < steps.length; i++) if (steps[i] == current) idx = i;
        bar.setProgress(idx);
        bar.setPadding(dp(10), dp(18), dp(10), dp(8));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                setter.set(steps[p]);
                value.setText(Ui.formatMin(steps[p]));
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        card.addView(bar);

        LinearLayout scale = new LinearLayout(this);
        for (int i = 0; i < labels.length; i++) {
            TextView t = Ui.text(this, labels[i], 12, Color.parseColor("#9AA5A9"), false);
            t.setGravity(i == 0 ? Gravity.START : i == labels.length - 1 ? Gravity.END : Gravity.CENTER);
            scale.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        card.addView(scale);
        return card;
    }

    private View timeBox(String label, int minutes, final boolean start) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.rounded(this, Color.parseColor("#F4F7F7"), 12));
        box.setPadding(dp(14), dp(10), dp(14), dp(10));
        box.addView(Ui.text(this, label, 13, Ui.MUTED, false));
        box.addView(Ui.text(this, Prefs.hhmm(minutes), 24, Ui.INK, true));
        box.setOnClickListener(v -> new TimePickerDialog(this, (tp, h, m) -> {
            if (start) prefs.setBedStart(h * 60 + m); else prefs.setBedEnd(h * 60 + m);
            show(TIME);
        }, minutes / 60, minutes % 60, true).show());
        return box;
    }

    // =================================================================
    // 3. Palabras bloqueadas
    // =================================================================

    private void wordsStep() {
        header(3, "Palabras bloqueadas",
                "Si las escribe en un buscador o cuadro de texto (YouTube Kids, Play Store, Chrome), se borran y aparece un aviso.");
        LinearLayout c = body();

        if (!WordFilterService.isEnabled(this)) {
            c.addView(Ui.banner(this, "Falta activar el filtro.",
                    "Android pide encender \"Mi Espacio\" en Ajustes → Accesibilidad.",
                    "Activar", v -> openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS,
                            "Toca \"Mi Espacio\" y actívalo")),
                    Ui.matchWrap(this, 14));
        }

        LinearLayout add = new LinearLayout(this);
        final EditText in = new EditText(this);
        in.setHint("Escribe una palabra…");
        in.setSingleLine();
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setTextSize(16);
        in.setBackground(Ui.outlined(this, Color.WHITE, Ui.TEAL, 12));
        in.setPadding(dp(14), dp(11), dp(14), dp(11));
        add.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button plus = Ui.button(this, "Agregar", Ui.TEAL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        plp.leftMargin = dp(10);
        add.addView(plus, plp);
        Runnable doAdd = () -> {
            String w = in.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            if (WordFilterService.normalize(w).length() < 2) {
                Toast.makeText(this, "Escribe al menos 2 letras", Toast.LENGTH_SHORT).show();
                return;
            }
            Set<String> ws = prefs.words();
            ws.add(w);
            prefs.setWords(ws);
            show(WORDS);
        };
        plus.setOnClickListener(v -> doAdd.run());
        in.setOnEditorActionListener((v, id, ev) -> { doAdd.run(); return true; });
        c.addView(add, Ui.matchWrap(this, 4));

        final Set<String> words = prefs.words();
        c.addView(Ui.sectionLabel(this, "Bloqueadas (" + words.size() + ")"));
        FlowLayout flow = new FlowLayout(this);
        for (final String w : words) {
            TextView chip = Ui.text(this, w + "   ✕", 15, Ui.RED_TEXT, false);
            chip.setBackground(Ui.outlined(this, Color.WHITE, Ui.RED_LINE, 20));
            chip.setPadding(dp(14), dp(8), dp(12), dp(8));
            chip.setOnClickListener(v -> {
                Set<String> ws = prefs.words();
                ws.remove(w);
                prefs.setWords(ws);
                show(WORDS);
            });
            flow.addView(chip);
        }
        if (words.isEmpty()) flow.addView(Ui.text(this, "Ninguna por ahora.", 15, Ui.MUTED, false));
        c.addView(flow);

        FlowLayout sug = new FlowLayout(this);
        for (final String w : Prefs.SUGGESTED_WORDS) {
            if (words.contains(w)) continue;
            TextView chip = Ui.text(this, "+ " + w, 14, Ui.MUTED, false);
            GradientDrawable dashed = Ui.rounded(this, Color.WHITE, 20);
            dashed.setStroke(dp(1.5f), Color.parseColor("#B9C6C9"), dp(4), dp(3));
            chip.setBackground(dashed);
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            chip.setOnClickListener(v -> {
                Set<String> ws = prefs.words();
                ws.add(w);
                prefs.setWords(ws);
                show(WORDS);
            });
            sug.addView(chip);
        }
        if (sug.getChildCount() > 0) {
            c.addView(Ui.sectionLabel(this, "Sugerencias (toca para agregar)"));
            c.addView(sug);
        }

        c.addView(Ui.sectionLabel(this, "Cuando la escriba"));
        LinearLayout card = Ui.card(this);
        RadioGroup rg = new RadioGroup(this);
        RadioButton r1 = radio(1, "Borrar lo escrito y avisarle", "Le aparece \"Esa búsqueda no está permitida\"");
        RadioButton r2 = radio(2, "Borrar y cerrar la app", "Vuelve a la pantalla de inicio");
        rg.addView(r1);
        rg.addView(r2);
        rg.check(prefs.wordAction() == Prefs.WORD_CLEAR_AND_CLOSE ? 2 : 1);
        rg.setOnCheckedChangeListener((g, id) ->
                prefs.setWordAction(id == 2 ? Prefs.WORD_CLEAR_AND_CLOSE : Prefs.WORD_CLEAR_AND_WARN));
        card.addView(rg);
        c.addView(card, Ui.matchWrap(this, 8));

        TextView note = Ui.text(this, "Mi Espacio no guarda ni envía lo que se escribe: solo lo compara con esta lista.",
                13, Ui.MUTED, false);
        note.setPadding(dp(2), dp(4), 0, 0);
        c.addView(note);

        footer(() -> show(PIN));
    }

    private RadioButton radio(int id, String title, String sub) {
        RadioButton r = new RadioButton(this);
        r.setId(id);
        r.setText(Html.fromHtml("<b>" + title + "</b><br><small>" + sub + "</small>"));
        r.setTextColor(Ui.INK);
        r.setTextSize(15);
        r.setPadding(dp(8), dp(8), 0, dp(8));
        return r;
    }

    // =================================================================
    // 4. PIN
    // =================================================================

    private void pinStep() {
        boolean confirming = pinFirst != null;
        String title = returnToSummary ? "Nuevo PIN de papás" : "Crea el PIN de papás";
        header(4, confirming ? "Repite el PIN" : title,
                confirming ? "Escríbelo de nuevo para confirmar."
                        : "Lo vas a necesitar para cambiar esta configuración o dar tiempo extra. No se lo muestres al niño.");
        LinearLayout c = body();
        c.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout dots = new LinearLayout(this);
        dots.setPadding(0, dp(26), 0, dp(26));
        for (int i = 0; i < 4; i++) {
            View d = new View(this);
            boolean on = i < pinTyped.length();
            GradientDrawable g = Ui.rounded(this, on ? Ui.TEAL : Color.TRANSPARENT, 10);
            g.setStroke(dp(2), Ui.TEAL);
            d.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(20));
            lp.leftMargin = lp.rightMargin = dp(9);
            dots.addView(d, lp);
        }
        c.addView(dots);

        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫"};
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < 3; k++) {
                final String key = keys[r * 3 + k];
                TextView b = Ui.text(this, key, 28, Ui.INK, false);
                b.setGravity(Gravity.CENTER);
                if (!key.isEmpty() && !key.equals("⌫")) {
                    b.setBackground(Ui.rounded(this, Color.WHITE, 36));
                    b.setElevation(dp(1.5f));
                } else {
                    b.setTextColor(Ui.MUTED);
                    b.setTextSize(22);
                }
                if (!key.isEmpty()) b.setOnClickListener(v -> pinKey(key));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(88), dp(70));
                lp.setMargins(dp(7), dp(7), dp(7), dp(7));
                row.addView(b, lp);
            }
            c.addView(row);
        }
        footer(null);
    }

    private void pinKey(String key) {
        if (key.equals("⌫")) {
            if (pinTyped.length() > 0) pinTyped.setLength(pinTyped.length() - 1);
            show(PIN);
            return;
        }
        if (pinTyped.length() >= 4) return;
        pinTyped.append(key);
        if (pinTyped.length() < 4) { show(PIN); return; }

        String entered = pinTyped.toString();
        pinTyped.setLength(0);
        if (pinFirst == null) {
            pinFirst = entered;
            root.postDelayed(() -> show(PIN), 150);
        } else if (pinFirst.equals(entered)) {
            pinFirst = null;
            prefs.setPin(entered);
            if (editMode) prefs.unlockParent();
            Toast.makeText(this, "PIN guardado", Toast.LENGTH_SHORT).show();
            show(SUMMARY);
        } else {
            pinFirst = null;
            Toast.makeText(this, "Los PIN no coinciden. Intenta de nuevo.", Toast.LENGTH_LONG).show();
            show(PIN);
        }
    }

    // =================================================================
    // 5. Resumen (al terminar el asistente) y modo papás
    // =================================================================

    private void summary() {
        root.setBackground(Ui.background());
        LinearLayout c = body();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(24), dp(editMode ? 24 : 40), dp(24), dp(16));

        if (editMode) {
            TextView t = Ui.text(this, "Modo papás", 30, Ui.INK, true);
            c.addView(t, Ui.matchWrap(this, 4));
            Map<String, Long> used = Usage.todayByPackage(this);
            int usedMin = (int) (Usage.sum(used, prefs.allowed()) / 60000);
            int limit = prefs.dailyLimitMin();
            String line = "Usado hoy: " + (usedMin == 0 ? "0 min" : Ui.formatMin(usedMin))
                    + (limit > 0 ? " de " + Ui.formatMin(limit + prefs.bonusTodayMin()) : " · sin límite");
            c.addView(Ui.text(this, line, 16, Ui.TEAL, false), Ui.matchWrap(this, 16));
        } else {
            TextView check = Ui.text(this, "✓", 44, Color.WHITE, true);
            check.setGravity(Gravity.CENTER);
            check.setBackground(Ui.rounded(this, Ui.TEAL, 48));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(96), dp(96));
            lp.bottomMargin = dp(22);
            c.addView(check, lp);
            TextView t = Ui.text(this, "¡Todo listo!", 30, Ui.INK, true);
            t.setGravity(Gravity.CENTER);
            c.addView(t);
            TextView s = Ui.text(this, "Así quedó configurada la tablet. Puedes cambiarlo cuando quieras: "
                    + "mantén presionado el candado 🔒 en el inicio.", 16, Ui.MUTED, false);
            s.setGravity(Gravity.CENTER);
            s.setPadding(dp(10), dp(8), dp(10), dp(22));
            c.addView(s);
        }

        if (!Usage.hasPermission(this)) {
            c.addView(Ui.banner(this, "Falta un permiso.", "Sin \"Acceso a datos de uso\" no se puede bloquear ni medir el tiempo.",
                    "Dar permiso", v -> openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS,
                            "Busca \"Mi Espacio\" y activa el permiso")), Ui.matchWrap(this, 12));
        }

        if (!isDefaultHome()) {
            c.addView(Ui.banner(this, "Falta un paso.", "Elige Mi Espacio como \"App de pantalla principal\" para que se abra siempre.",
                    "Elegir", v -> openSettings(Settings.ACTION_HOME_SETTINGS,
                            "Elige \"Mi Espacio\"")), Ui.matchWrap(this, 12));
        }

        LinearLayout card = Ui.card(this);
        card.setPadding(dp(18), dp(4), dp(18), dp(4));
        summaryRow(card, "📱", appsSummaryTitle(), appsSummaryText(), APPS, true);
        summaryRow(card, "⏱", Ui.formatMin(prefs.limitWeekday()) + " de lunes a viernes · "
                + Ui.formatMin(prefs.limitWeekend()) + " fin de semana", "Se reinicia cada día a medianoche", TIME, true);
        summaryRow(card, "⏸", prefs.continuousMin() > 0
                        ? "Máximo " + Ui.formatMin(prefs.continuousMin()) + " seguidos"
                        : "Sin límite de uso seguido",
                prefs.continuousMin() > 0 ? "Luego " + prefs.breakMin() + " min de descanso" : "Puede usarla sin pausas",
                TIME, true);
        summaryRow(card, "🔊", prefs.maxVolumePct() >= 100 ? "Volumen sin límite"
                        : "Volumen máximo " + prefs.maxVolumePct() + "%",
                "Videos y juegos", TIME, true);
        summaryRow(card, "🌙", prefs.bedtimeOn()
                        ? "Dormir de " + Prefs.hhmm(prefs.bedStart()) + " a " + Prefs.hhmm(prefs.bedEnd())
                        : "Sin hora de dormir",
                prefs.bedtimeOn() ? nightsText(prefs.bedDays()) : "Las apps no se bloquean de noche", TIME, true);
        Set<String> w = prefs.words();
        summaryRow(card, "🚫", w.size() + (w.size() == 1 ? " palabra bloqueada" : " palabras bloqueadas"),
                (WordFilterService.isEnabled(this) ? "" : "⚠️ Filtro sin activar · ") + firstWords(w), WORDS, true);
        summaryRow(card, "🔒", editMode ? "PIN de papás" : "PIN creado",
                "Pídelo para cambios y tiempo extra", PIN, editMode);
        c.addView(card, Ui.matchWrap(this, 16));

        if (editMode) {
            Button extra = Ui.button(this, "Dar 30 minutos extra hoy", Ui.ORANGE);
            extra.setOnClickListener(v -> {
                prefs.addBonusToday(30);
                Toast.makeText(this, "Se agregaron 30 minutos por hoy", Toast.LENGTH_SHORT).show();
                show(SUMMARY);
            });
            c.addView(extra, Ui.matchWrap(this, 10));
            Button settings = Ui.button(this, "Abrir Ajustes de Android", Ui.INK);
            settings.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_SETTINGS)));
            c.addView(settings, Ui.matchWrap(this, 10));
            Button store = Ui.button(this, "Abrir Play Store (instalar juegos)", Ui.INK);
            store.setOnClickListener(v -> {
                Intent i = getPackageManager().getLaunchIntentForPackage("com.android.vending");
                if (i != null) startActivity(i);
                else Toast.makeText(this, "Play Store no está instalada", Toast.LENGTH_SHORT).show();
            });
            c.addView(store, Ui.matchWrap(this, 10));
            c.addView(Ui.sectionLabel(this, "Control desde el celular"));
            c.addView(remoteCard(), Ui.matchWrap(this, 12));
            c.addView(Ui.sectionLabel(this, "Actualizaciones"));
            c.addView(updateCard(), Ui.matchWrap(this, 12));
            TextView note = Ui.text(this, "Mientras el modo papás está abierto (15 minutos) no se bloquea nada.",
                    14, Ui.MUTED, false);
            note.setGravity(Gravity.CENTER);
            c.addView(note, Ui.matchWrap(this, 8));
        }

        LinearLayout f = new LinearLayout(this);
        f.setPadding(dp(24), dp(12), dp(24), dp(20));
        Button go = Ui.button(this, editMode ? "Terminar modo papás" : "Ir a la pantalla de inicio", Ui.TEAL);
        go.setOnClickListener(v -> {
            if (!prefs.hasPin()) { show(PIN); return; }
            prefs.setSetupDone();
            prefs.lockParent();
            GuardService.start(this);
            Ui.goHome(this);
            finish();
        });
        f.addView(go, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(f);
    }

    private View remoteCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Cambia la configuración desde tu celular", 16, Ui.INK, true));
        TextView d = Ui.text(this, "Mira el uso de hoy, da tiempo extra o pausa la tablet desde cualquier lugar con internet.",
                14, Ui.MUTED, false);
        d.setPadding(0, dp(4), 0, dp(8));
        card.addView(d);

        org.json.JSONArray ps = Remote.parents(this);
        for (int i = 0; i < ps.length(); i++) {
            final org.json.JSONObject o = ps.optJSONObject(i);
            if (o == null) continue;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.rounded(this, Ui.SOFT, 12));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(Ui.text(this, "📲 " + o.optString("name", "Celular"), 15, Ui.INK, true));
            texts.addView(Ui.text(this, seenText(o.optString("last_seen", "")), 13, Ui.MUTED, false));
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView rm = Ui.text(this, "Quitar", 14, Ui.RED_TEXT, true);
            rm.setPadding(dp(10), dp(6), 0, dp(6));
            rm.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("¿Quitar " + o.optString("name", "este celular") + "?")
                    .setMessage("Ese celular ya no podrá ver ni cambiar la configuración.")
                    .setPositiveButton("Quitar", (dl, w) -> new Thread(() -> {
                        String msg;
                        try { Remote.removeParent(this, o.optString("id")); msg = "Celular quitado"; }
                        catch (Exception e) { msg = "Sin conexión. Inténtalo de nuevo."; }
                        final String m = msg;
                        runOnUiThread(() -> { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); show(SUMMARY); });
                    }).start())
                    .setNegativeButton("Cancelar", null)
                    .show());
            row.addView(rm);
            card.addView(row, Ui.matchWrap(this, 8));
        }
        if (Remote.registered(this) && Remote.lastSync(this) > 0) {
            TextView last = Ui.text(this, "Última conexión con el servidor: "
                    + android.text.format.DateFormat.format("dd/MM HH:mm", Remote.lastSync(this)), 12, Ui.MUTED, false);
            last.setPadding(0, 0, 0, dp(4));
            card.addView(last);
        }
        Button b = Ui.button(this, ps.length() == 0 ? "Vincular celular" : "Vincular otro celular", Ui.TEAL);
        b.setOnClickListener(v -> startActivity(new Intent(this, PairActivity.class)));
        card.addView(b, Ui.matchWrap(this, 0));
        return card;
    }

    /** "Visto hace 3 min" a partir de una fecha ISO del servidor. */
    private static String seenText(String iso) {
        if (iso == null || iso.length() < 19 || iso.equals("null")) return "Todavía no se ha conectado";
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.ROOT);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            long t = f.parse(iso.substring(0, 19)).getTime();
            long min = (System.currentTimeMillis() - t) / 60000;
            if (min < 1) return "Conectado hace un momento";
            if (min < 60) return "Conectado hace " + min + " min";
            if (min < 48 * 60) return "Conectado hace " + (min / 60) + " h";
            return "Conectado hace " + (min / 1440) + " días";
        } catch (Exception e) {
            return "";
        }
    }

    private View updateCard() {
        LinearLayout card = Ui.card(this);
        final String available = Updater.availableName(this);
        String sub;
        if (available != null) {
            sub = "Hay una versión nueva: " + available + ". Al instalarla se mantiene toda la configuración.";
        } else {
            long at = Updater.lastCheck(this);
            sub = at == 0 ? "Todavía no se ha revisado." : "Última revisión: "
                    + android.text.format.DateFormat.format("dd/MM/yyyy HH:mm", at);
        }
        card.addView(Ui.text(this, "Versión instalada: " + Updater.installedName(this), 16, Ui.INK, true));
        TextView s = Ui.text(this, sub, 14, available != null ? Ui.TEAL_DARK : Ui.MUTED, available != null);
        s.setPadding(0, dp(4), 0, dp(12));
        card.addView(s);
        Button b = available != null ? Ui.button(this, "Instalar versión " + available, Ui.ORANGE)
                : Ui.outlineButton(this, "Buscar actualizaciones");
        b.setOnClickListener(v -> {
            if (available == null) {
                Toast.makeText(this, "Buscando…", Toast.LENGTH_SHORT).show();
                Updater.check(this, msg -> { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); show(SUMMARY); });
            } else if (!Updater.canInstall(this)) {
                Toast.makeText(this, "Activa \"Permitir de esta fuente\" y vuelve con ◀", Toast.LENGTH_LONG).show();
                startActivity(Updater.installPermissionIntent(this));
            } else {
                Toast.makeText(this, "Descargando…", Toast.LENGTH_SHORT).show();
                Updater.downloadAndInstall(this, msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
            }
        });
        card.addView(b, Ui.matchWrap(this, 0));
        return card;
    }

    private void summaryRow(LinearLayout card, String emoji, String title, String sub, final int target, boolean editable) {
        if (card.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(Ui.LINE);
            card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));
        TextView e = Ui.text(this, emoji, 24, Ui.INK, false);
        e.setGravity(Gravity.CENTER);
        row.addView(e, new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(12), 0, dp(8), 0);
        tx.addView(Ui.text(this, title, 16, Ui.INK, true));
        tx.addView(Ui.text(this, sub, 14, Ui.MUTED, false));
        row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (editable) {
            TextView ed = Ui.text(this, target == PIN ? "Cambiar" : "Editar", 14, Ui.TEAL, true);
            ed.setPadding(dp(8), dp(8), 0, dp(8));
            row.addView(ed);
            row.setOnClickListener(v -> {
                returnToSummary = true;
                pinFirst = null;
                pinTyped.setLength(0);
                show(target);
            });
        }
        card.addView(row);
    }

    private String appsSummaryTitle() {
        int n = prefs.allowed().size();
        return n == 1 ? "1 app permitida" : n + " apps permitidas";
    }

    private String appsSummaryText() {
        loadApps();
        Set<String> allowed = prefs.allowed();
        List<String> parts = new ArrayList<>();
        for (AppEntry e : apps) {
            if (!allowed.contains(e.pkg)) continue;
            int lim = prefs.appLimit(e.pkg);
            parts.add(lim > 0 ? e.label + " (" + Ui.formatMin(lim) + ")" : e.label);
        }
        if (parts.isEmpty()) return "Ninguna todavía: toca Editar para elegir";
        if (parts.size() <= 3) return android.text.TextUtils.join(", ", parts);
        return parts.get(0) + ", " + parts.get(1) + " y " + (parts.size() - 2) + " más";
    }

    private static String firstWords(Set<String> w) {
        if (w.isEmpty()) return "Ninguna";
        List<String> l = new ArrayList<>(w);
        String s = android.text.TextUtils.join(", ", l.subList(0, Math.min(3, l.size())));
        return l.size() > 3 ? s + "…" : s;
    }

    static String nightsText(int mask) {
        int sunThu = (1 << Calendar.SUNDAY) | (1 << Calendar.MONDAY) | (1 << Calendar.TUESDAY)
                | (1 << Calendar.WEDNESDAY) | (1 << Calendar.THURSDAY);
        int all = sunThu | (1 << Calendar.FRIDAY) | (1 << Calendar.SATURDAY);
        if (mask == all) return "Todas las noches";
        if (mask == sunThu) return "Domingo a jueves (noches antes del colegio)";
        if (mask == 0) return "Ninguna noche elegida";
        final int[] order = {Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
                Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY};
        final String[] names = {"lun", "mar", "mié", "jue", "vie", "sáb", "dom"};
        List<String> on = new ArrayList<>();
        for (int i = 0; i < 7; i++) if ((mask & (1 << order[i])) != 0) on.add(names[i]);
        String s = android.text.TextUtils.join(", ", on);
        return "Noches: " + s;
    }

    // =================================================================
    // Utilidades
    // =================================================================

    private void openSettings(String action, String hint) {
        try {
            startActivity(new Intent(action));
            Toast.makeText(this, hint, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private boolean isDefaultHome() {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
    }

    private boolean isInstalled(String pkg) {
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
