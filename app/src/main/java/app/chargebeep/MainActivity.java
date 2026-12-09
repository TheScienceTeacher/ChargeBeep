package app.chargebeep;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** The settings screen: switch the watch on or off, choose what it does, and try it out. */
public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private TextView volumeWarn;

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = ChargeService.prefs(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(18));

        TextView h = new TextView(this);
        h.setText("Charge Beep");
        h.setTextSize(24);
        h.setTypeface(null, Typeface.BOLD);
        box.addView(h);
        TextView intro = new TextView(this);
        intro.setText("While the phone charges, it beeps at every 10% (10, 20 … 100) and says how it is charging: fast, normal or slow, the watts, the percent gained each minute and the time until full. It also speaks when the charger goes in or out.");
        intro.setPadding(0, dp(6), 0, dp(12));
        box.addView(intro);

        Switch on = new Switch(this);
        on.setText("Battery watch on");
        on.setTextSize(18);
        on.setChecked(prefs.getBoolean("on", true));
        on.setOnCheckedChangeListener((v, checked) -> {
            prefs.edit().putBoolean("on", checked).apply();
            if (checked) ChargeService.start(this); else stopService(new Intent(this, ChargeService.class));
        });
        box.addView(on);

        box.addView(option("beep", true, "Beep at every 10%"));
        box.addView(option("speak", true, "Say the charging state and rate"));
        box.addView(option("plug", true, "Speak when the charger is plugged in or out"));
        box.addView(option("battery", false, "Also beep and speak at every 10% on battery"));
        box.addView(option("quiet", false, "Quiet at night (10 pm to 7 am)"));

        TextView sh = new TextView(this);
        sh.setText("Play the sound through");
        sh.setTypeface(null, Typeface.BOLD);
        sh.setPadding(0, dp(12), 0, 0);
        box.addView(sh);
        RadioGroup rg = new RadioGroup(this);
        String[][] opts = {{"alarm", "Alarm volume (plays even on silent)"}, {"media", "Media volume"}, {"notif", "Notification volume"}};
        String cur = prefs.getString("sound", "alarm");
        for (int k = 0; k < opts.length; k++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(100 + k);
            rb.setText(opts[k][1]);
            rb.setTextSize(16);
            rg.addView(rb);
            if (opts[k][0].equals(cur)) rb.setChecked(true);
        }
        rg.setOnCheckedChangeListener((g, id) -> {
            prefs.edit().putString("sound", opts[id - 100][0]).apply();
            checkVolume();
        });
        box.addView(rg);
        volumeWarn = new TextView(this);
        volumeWarn.setTextColor(0xFFDC2626);
        volumeWarn.setTypeface(null, Typeface.BOLD);
        box.addView(volumeWarn);

        Button now = new Button(this);
        now.setText("🔊 Announce now");
        now.setAllCaps(false);
        now.setOnClickListener(v -> send(ChargeService.ACTION_ANNOUNCE));
        box.addView(now);
        Button test = new Button(this);
        test.setText("🔔 Test the sound (beep and voice)");
        test.setAllCaps(false);
        test.setOnClickListener(v -> send(ChargeService.ACTION_BEEP));
        box.addView(test);

        TextView tip = new TextView(this);
        tip.setText("If the watch stops after a while, open Settings → Apps → Charge Beep → Battery and choose Unrestricted (No restrictions). The voice uses the phone's text-to-speech engine (Settings → Text-to-speech).");
        tip.setTextColor(0xFF64748B);
        tip.setPadding(0, dp(14), 0, 0);
        box.addView(tip);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        setContentView(sv);
        if (on.isChecked()) ChargeService.start(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkVolume();
    }

    private void checkVolume() {
        if (volumeWarn == null) return;
        AudioManager am = getSystemService(AudioManager.class);
        int st = ChargeService.stream(this);
        int v = am.getStreamVolume(st), max = am.getStreamMaxVolume(st);
        if (v == 0) volumeWarn.setText("⚠ That volume is at 0, so you will hear nothing. Turn it up in the phone's sound settings.");
        else if (v * 3 < max) volumeWarn.setText("That volume is low (" + v + " of " + max + ").");
        else volumeWarn.setText("");
    }

    private View option(String key, boolean def, String label) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextSize(16);
        c.setChecked(prefs.getBoolean(key, def));
        c.setOnCheckedChangeListener((v, checked) -> prefs.edit().putBoolean(key, checked).apply());
        return c;
    }

    private void send(String action) {
        if (!prefs.getBoolean("on", true)) {
            prefs.edit().putBoolean("on", true).apply();
            recreate();
        }
        Intent i = new Intent(this, ChargeService.class).setAction(action);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }
}
