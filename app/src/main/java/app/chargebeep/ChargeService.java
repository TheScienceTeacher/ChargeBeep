package app.chargebeep;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.tts.TextToSpeech;

import java.util.Calendar;
import java.util.Locale;

/**
 * Runs in the background (with a small notification, as Android requires) and listens to the battery.
 * While charging it beeps at every 10% (10, 20 … 100) and says the charging state and rate.
 * It also speaks when the charger is plugged in or out, and (if switched on) at every 10% on battery.
 */
public class ChargeService extends Service {
    static final String ACTION_ANNOUNCE = "app.chargebeep.ANNOUNCE";
    static final String ACTION_BEEP = "app.chargebeep.BEEP";
    static final String PREFS = "settings";
    private static final String CHANNEL = "watch";
    private static final int NOTE_ID = 1;

    private final Rate rate = new Rate();
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ttsReady;
    private String pendingSpeech;
    private boolean ttsFailed;
    private ToneGenerator tone;
    private int toneStream = -1;
    private int lastLevel = -1;
    private int lastPlugged = -1;
    private Intent lastBattery;
    private int utter;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            onBattery(i);
        }
    };

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    /** Which volume the beep and the voice use: "alarm" (default, plays even on silent), "media" or "notif". */
    static int stream(Context c) {
        String v = prefs(c).getString("sound", "alarm");
        return "media".equals(v) ? AudioManager.STREAM_MUSIC : "notif".equals(v) ? AudioManager.STREAM_NOTIFICATION : AudioManager.STREAM_ALARM;
    }

    private static int usage(Context c) {
        String v = prefs(c).getString("sound", "alarm");
        return "media".equals(v) ? AudioAttributes.USAGE_MEDIA : "notif".equals(v) ? AudioAttributes.USAGE_NOTIFICATION : AudioAttributes.USAGE_ALARM;
    }

    static void start(Context c) {
        Intent i = new Intent(c, ChargeService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Battery watch", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        Notification n = note("Watching the battery…");
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(NOTE_ID, n);
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.UK);
                ttsReady = true;
                if (pendingSpeech != null) {
                    speakNow(pendingSpeech);
                    pendingSpeech = null;
                }
            } else {
                ttsFailed = true;
                getSystemService(NotificationManager.class).notify(NOTE_ID, note("The phone's speech engine did not start, so only the beeps will play. Check Settings → Text-to-speech."));
            }
        });
        Intent sticky = registerReceiver(receiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) onBattery(sticky);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (ACTION_ANNOUNCE.equals(a) && lastBattery != null) {
            beep(1);
            say(describe(lastBattery));
        } else if (ACTION_BEEP.equals(a)) {            // the test button: always plays, even in quiet hours
            playBeep(1);
            if (ttsFailed) return START_STICKY;
            if (ttsReady) speakNow("This is Charge Beep. The sound is working.");
            else pendingSpeech = "This is Charge Beep. The sound is working.";
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(receiver);
        } catch (RuntimeException ignored) {
        }
        if (tts != null) tts.shutdown();
        if (tone != null) tone.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------------ the battery

    private static int level(Intent i) {
        int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return l < 0 || s <= 0 ? -1 : Math.round(l * 100f / s);
    }

    private double watts(Intent i) {
        BatteryManager bm = getSystemService(BatteryManager.class);
        int now = bm == null ? Integer.MIN_VALUE : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        return Rate.watts(now, i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0));
    }

    private String describe(Intent i) {
        int lvl = level(i), plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        return plugged > 0 ? Rate.charging(lvl, watts(i), rate.percentPerMinute()) : Rate.discharging(lvl, rate.percentPerMinute());
    }

    private void onBattery(Intent i) {
        lastBattery = i;
        int lvl = level(i), plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (lvl < 0) return;
        SharedPreferences p = prefs(this);
        long now = System.currentTimeMillis();
        if (lastPlugged >= 0 && (plugged > 0) != (lastPlugged > 0)) {            // plugged in or out
            rate.reset();
            if (p.getBoolean("plug", true)) {
                beep(1);
                say(plugged > 0 ? "Charger connected, " + Rate.plug(plugged) + ". " + lvl + " percent." : "Charger unplugged at " + lvl + " percent.");
            }
        }
        rate.add(now, lvl);
        if (plugged > 0 && Rate.crossedUp(lastLevel, lvl)) {
            beep(lvl >= 100 ? 3 : 1);
            say(Rate.charging(lvl, watts(i), rate.percentPerMinute()));
        } else if (plugged == 0 && p.getBoolean("battery", false) && Rate.crossedDown(lastLevel, lvl)) {
            beep(lvl <= 20 ? 2 : 1);
            say(Rate.discharging(lvl, rate.percentPerMinute()));
        }
        lastLevel = lvl;
        lastPlugged = plugged;
        getSystemService(NotificationManager.class).notify(NOTE_ID, note(describe(i)));
    }

    // ------------------------------------------------------------------ sound

    private boolean quietNow() {
        if (!prefs(this).getBoolean("quiet", false)) return false;
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h >= 22 || h < 7;
    }

    private void beep(int times) {
        if (!prefs(this).getBoolean("beep", true) || quietNow()) return;
        playBeep(times);
    }

    private void playBeep(int times) {
        int st = stream(this);
        if (tone == null || toneStream != st) {                 // (re)make it for the chosen volume
            if (tone != null) tone.release();
            try {
                tone = new ToneGenerator(st, ToneGenerator.MAX_VOLUME);
                toneStream = st;
            } catch (RuntimeException e) {
                tone = null;
                return;
            }
        }
        final ToneGenerator t = tone;
        for (int k = 0; k < times; k++) main.postDelayed(() -> t.startTone(ToneGenerator.TONE_PROP_BEEP2, 250), k * 400L);
    }

    private void say(String text) {
        if (!prefs(this).getBoolean("speak", true) || quietNow()) return;
        if (!ttsReady) {
            pendingSpeech = text;
            return;
        }
        speakNow(text);
    }

    private void speakNow(String text) {
        tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(usage(this)).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        Bundle b = new Bundle();
        b.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, stream(this));
        main.postDelayed(() -> tts.speak(text, TextToSpeech.QUEUE_ADD, b, "cb" + (utter++)), 700);   // after the beep
    }

    private Notification note(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Charge Beep")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setOngoing(true)
                .build();
    }
}
