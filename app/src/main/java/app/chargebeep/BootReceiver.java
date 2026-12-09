package app.chargebeep;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts the battery watch again after the phone restarts (or the app is updated), if it was switched on. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (ChargeService.prefs(c).getBoolean("on", true)) {
            try {
                ChargeService.start(c);
            } catch (RuntimeException ignored) {
                // Android may refuse a start in the background; the app starts it next time it is opened
            }
        }
    }
}
