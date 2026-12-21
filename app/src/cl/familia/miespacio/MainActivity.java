package cl.familia.miespacio;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/** Pantalla de inicio infantil: muestra solo las apps permitidas. */
public class MainActivity extends Activity {

    static final class Tile {
        String pkg;
        String label;
        Drawable icon;
        boolean exhausted;   // se acabó el tiempo propio de esta app
    }

    private Prefs prefs;
    private final List<Tile> tiles = new ArrayList<>();
    private TilesAdapter adapter;
    private TextView clock, status, empty;
    private GridView grid;
    private final Handler handler = new Handler();
    private boolean blocked;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refreshStatus();
            handler.postDelayed(this, 30_000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        buildUi();
        GuardService.start(this);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background());
        int pad = Ui.dp(this, 20);
        root.setPadding(pad, pad, pad, pad);

        // Barra superior: reloj + estado + candado para papás
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        clock = Ui.text(this, "", 34, Ui.INK, true);
        status = Ui.text(this, "", 17, Ui.TEAL, false);
        texts.addView(clock);
        texts.addView(status);
        top.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView lock = Ui.text(this, "🔒", 26, Ui.INK, false);
        lock.setPadding(pad, pad / 2, 0, pad / 2);
        lock.setAlpha(0.45f);
        lock.setOnClickListener(v ->
                Toast.makeText(this, "Mantén presionado para el modo papás", Toast.LENGTH_SHORT).show());
        lock.setOnLongClickListener(v -> {
            Ui.askPin(this, () -> startActivity(
                    new Intent(this, SetupActivity.class).putExtra(SetupActivity.EXTRA_EDIT, true)));
            return true;
        });
        top.addView(lock);
        root.addView(top);

        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(Ui.dp(this, 130));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(Ui.dp(this, 16));
        grid.setHorizontalSpacing(Ui.dp(this, 16));
        grid.setPadding(0, Ui.dp(this, 24), 0, 0);
        grid.setClipToPadding(false);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        adapter = new TilesAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, pos, id) -> {
            Tile t = tiles.get(pos);
            if (t.exhausted) Toast.makeText(this, "Se acabó el tiempo de " + t.label + " por hoy", Toast.LENGTH_SHORT).show();
            else launch(t.pkg);
        });

        empty = Ui.text(this, "", 20, Ui.INK, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(pad, pad * 2, pad, pad);

        root.addView(empty);
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!prefs.setupDone()) {           // primera vez: asistente de configuración
            startActivity(new Intent(this, SetupActivity.class));
            return;
        }
        loadTiles();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    @Override
    public void onBackPressed() {
        // Es la pantalla de inicio: el botón atrás no hace nada.
    }

    private void loadTiles() {
        PackageManager pm = getPackageManager();
        java.util.Map<String, Long> usage = Usage.todayByPackage(this);
        tiles.clear();
        for (String pkg : prefs.allowed()) {
            try {
                if (pm.getLaunchIntentForPackage(pkg) == null) continue;
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                if (!ai.enabled) continue;
                Tile t = new Tile();
                t.pkg = pkg;
                t.label = pm.getApplicationLabel(ai).toString();
                t.icon = pm.getApplicationIcon(ai);
                t.exhausted = Usage.appRemainingMin(prefs, pkg, usage) <= 0;
                tiles.add(t);
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        Collections.sort(tiles, (x, y) -> x.label.compareToIgnoreCase(y.label));
        adapter.notifyDataSetChanged();
        refreshStatus();
    }

    private void refreshStatus() {
        clock.setText(DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date()));
        int left = Usage.remainingMin(this, prefs);
        boolean bedtime = prefs.isBedtimeNow();
        blocked = bedtime || left <= 0;

        if (bedtime) {
            status.setText("🌙 Es hora de descansar");
        } else if (left == Integer.MAX_VALUE) {
            status.setText("¡Hola! Elige qué quieres hacer");
        } else if (left <= 0) {
            status.setText("⏰ Se terminó el tiempo de hoy");
        } else {
            status.setText("Te quedan " + formatMin(left) + " hoy");
        }

        if (blocked) {
            empty.setText(bedtime
                    ? "Las apps vuelven mañana a las " + Prefs.hhmm(prefs.bedEnd()) + ".\n¡Que descanses! 🌙"
                    : "Las apps vuelven mañana.\nPuedes leer, dibujar o jugar afuera ☀️");
            empty.setVisibility(View.VISIBLE);
            grid.setVisibility(View.GONE);
        } else if (tiles.isEmpty()) {
            empty.setText("Todavía no hay apps.\nPídele a un adulto que las agregue 😊");
            empty.setVisibility(View.VISIBLE);
            grid.setVisibility(View.GONE);
        } else {
            empty.setVisibility(View.GONE);
            grid.setVisibility(View.VISIBLE);
        }
    }

    static String formatMin(int m) {
        if (m < 60) return m + " min";
        int h = m / 60, r = m % 60;
        return r == 0 ? h + " h" : h + " h " + r + " min";
    }

    private void launch(String pkg) {
        if (blocked) return;
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    private final class TilesAdapter extends BaseAdapter {
        @Override public int getCount() { return tiles.size(); }
        @Override public Object getItem(int i) { return tiles.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            Context c = MainActivity.this;
            LinearLayout box;
            if (convert instanceof LinearLayout) {
                box = (LinearLayout) convert;
            } else {
                box = new LinearLayout(c);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setGravity(Gravity.CENTER);
                box.setBackground(Ui.rounded(c, Color.WHITE, 22));
                box.setElevation(Ui.dp(c, 3));
                int p = Ui.dp(c, 14);
                box.setPadding(p, p, p, p);
                ImageView img = new ImageView(c);
                int s = Ui.dp(c, 72);
                box.addView(img, new LinearLayout.LayoutParams(s, s));
                TextView label = Ui.text(c, "", 15, Ui.INK, true);
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(3);
                label.setPadding(0, Ui.dp(c, 8), 0, 0);
                box.addView(label);
            }
            Tile t = tiles.get(pos);
            ((ImageView) box.getChildAt(0)).setImageDrawable(t.icon);
            ((TextView) box.getChildAt(1)).setText(t.exhausted ? t.label + "\n⏰ mañana" : t.label);
            box.setAlpha(t.exhausted ? 0.45f : 1f);
            return box;
        }
    }
}
