package cl.familia.miespacio;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Aviso amable que aparece encima de la app cuando escribe una palabra bloqueada. */
public class BlockedWordActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(Color.parseColor("#8C264653"));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.BG_TOP, Color.WHITE});
        bg.setCornerRadius(Ui.dp(this, 24));
        card.setBackground(bg);
        card.setElevation(Ui.dp(this, 12));
        int p = Ui.dp(this, 30);
        card.setPadding(p, p, p, Ui.dp(this, 24));

        card.addView(Ui.text(this, "🙈", 56, Ui.INK, false));
        TextView t = Ui.text(this, "Esa búsqueda no está permitida", 25, Ui.INK, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(t);
        TextView s = Ui.text(this, "Prueba buscando otra cosa, como dibujos, animales o canciones.", 17, Ui.MUTED, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 22));
        card.addView(s);
        Button ok = Ui.button(this, "Entendido", Ui.TEAL);
        ok.setOnClickListener(v -> finish());
        card.addView(ok, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 440),
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        int screen = getResources().getDisplayMetrics().widthPixels;
        if (lp.width > screen - Ui.dp(this, 32)) lp.width = screen - Ui.dp(this, 32);
        scrim.addView(card, lp);
        setContentView(scrim);
    }
}
