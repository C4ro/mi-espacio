package cl.familia.miespacio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Arranca la vigilancia al encender la tablet o al actualizar la app. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            GuardService.start(c);
        }
    }
}
