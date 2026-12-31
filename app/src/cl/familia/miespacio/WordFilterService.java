package cl.familia.miespacio;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/**
 * Filtro de palabras: cuando se escribe en un cuadro de texto de otra app, compara
 * el texto con la lista de palabras bloqueadas. Si coincide, borra el texto y avisa.
 * No guarda ni envía nada de lo que se escribe. Ignora los campos de contraseña.
 */
public class WordFilterService extends AccessibilityService {

    private long lastHit;

    static boolean isEnabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.toLowerCase(Locale.ROOT).contains(c.getPackageName().toLowerCase(Locale.ROOT) + "/");
    }

    /** "Mr. Béast" -> "mrbeast": minúsculas, sin tildes, solo letras y números. */
    static String normalize(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) b.append(ch);
        }
        return b.toString();
    }

    /** Devuelve la palabra bloqueada encontrada en el texto, o null. */
    static String findBlocked(String text, Set<String> words) {
        String t = normalize(text);
        if (t.isEmpty()) return null;
        for (String w : words) {
            String nw = normalize(w);
            if (nw.length() >= 2 && t.contains(nw)) return w;
        }
        return null;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return;
        if (e.isPassword()) return;
        CharSequence pkg = e.getPackageName();
        if (pkg == null || pkg.toString().equals(getPackageName())) return;   // nuestra propia app (lista de palabras)

        Prefs p = new Prefs(this);
        if (!p.setupDone() || p.parentUnlocked()) return;                     // un adulto está usando la tablet

        StringBuilder sb = new StringBuilder();
        for (CharSequence cs : e.getText()) if (cs != null) sb.append(cs).append(' ');
        String word = findBlocked(sb.toString(), p.words());
        if (word == null) return;

        AccessibilityNodeInfo src = e.getSource();
        if (src != null) {
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "");
            src.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            src.recycle();
        }

        long now = System.currentTimeMillis();
        if (now - lastHit < 1500) return;
        lastHit = now;
        Remote.event(this, "word", word + " · " + Remote.label(this, pkg.toString()));

        boolean close = p.wordAction() == Prefs.WORD_CLEAR_AND_CLOSE;
        if (close) Ui.goHome(this);
        Intent i = new Intent(this, BlockedWordActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    @Override
    public void onInterrupt() { }
}
