package tr.rx300.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** NWD kaynak doğrulaması ve ünite üzerindeki ortak ses olay kaydı. */
final class BtSource {
    private static final byte SRC_BT = (byte) -125;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final BtRouteAttempt ATTEMPT = new BtRouteAttempt();
    private static final ArrayDeque<String> HISTORY = new ArrayDeque<>();
    private static final SimpleDateFormat CLOCK = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);
    private static final String SOURCE = "mcu_current_source", ARM = "nwd_arm_volume_type";
    private static WeakReference<Activity> foreground = new WeakReference<>(null);
    private static Context app;
    private static int lastSrc = Integer.MIN_VALUE, lastArm = Integer.MIN_VALUE;
    private static boolean playing;
    private static long lastRequest = -3000;
    private static int verifyRetries;
    private static final Runnable VERIFY = new Runnable() {
        @Override public void run() {
            verify();
        }
    };

    private BtSource() { }

    static void watch(Context context) {
        if (app != null) return;
        app = context.getApplicationContext();
        ContentObserver observer = new ContentObserver(MAIN) {
            @Override public void onChange(boolean self) {
                note();
                if (ATTEMPT.pending() && BtRouteAttempt.isBluetooth(setting(app, SOURCE))) {
                    ATTEMPT.pause();
                    MAIN.removeCallbacks(VERIFY);
                    record(app, "BT kaynak geçişi doğrulandı");
                }
            }
        };
        try {
            app.getContentResolver().registerContentObserver(Settings.System.getUriFor(SOURCE), false, observer);
            app.getContentResolver().registerContentObserver(Settings.System.getUriFor(ARM), false, observer);
            IntentFilter filter = new IntentFilter("com.bt.ACTION_BT_MUSIC_PLAY");
            filter.addAction("com.bt.ACTION_BT_MUSIC_PAUSE");
            filter.addAction("com.bt.ACTION_A2DP_ESTABLISHED");
            filter.addAction("com.bt.ACTION_A2DP_RELEASE");
            app.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    String action = i.getAction();
                    if ("com.bt.ACTION_BT_MUSIC_PLAY".equals(action)) {
                        if (!playing) record(app, "telefon: oynatıyor");
                        playing = true;
                        request(app);
                    } else if ("com.bt.ACTION_BT_MUSIC_PAUSE".equals(action)) {
                        paused(app);
                    } else if ("com.bt.ACTION_A2DP_RELEASE".equals(action)) {
                        playing = false;
                        ATTEMPT.disconnect();
                        MAIN.removeCallbacks(VERIFY);
                        lastRequest = -3000;
                        record(app, "A2DP bağlantısı koptu");
                    } else if ("com.bt.ACTION_A2DP_ESTABLISHED".equals(action)) {
                        record(app, "A2DP bağlandı");
                    }
                }
            }, filter);
        } catch (RuntimeException e) {
            RxLog.w(e);
        }
        note();
    }

    static void foreground(Activity activity, boolean visible) {
        if (visible) {
            foreground = new WeakReference<>(activity);
            if (ATTEMPT.pending()) verify();
        } else if (foreground.get() == activity) {
            foreground.clear();
        }
    }

    /** Doğrudan istek yalnız çalma gözlendiğinde veya kullanıcının komutu kabul edildiğinde gelir. */
    static void request(Context context) {
        watch(context);
        playing = true;
        long now = SystemClock.elapsedRealtime();
        if (now - lastRequest < 1500 || !ATTEMPT.request(setting(app, SOURCE), now)) return;
        lastRequest = now;
        verifyRetries = 0;
        sendSourceChange("Bluetooth kaynağı istendi");
        MAIN.postDelayed(VERIFY, 1400);
    }

    private static void sendSourceChange(String label) {
        try {
            Intent intent = new Intent("com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE");
            intent.putExtra("extra_source_id", SRC_BT);
            app.sendBroadcast(intent);
            record(app, label);
        } catch (RuntimeException e) {
            record(app, "Bluetooth kaynak isteği hatası: " + e.getClass().getSimpleName());
        }
    }

    static void paused(Context context) {
        boolean wasPlaying = playing;
        playing = false;
        ATTEMPT.pause();
        MAIN.removeCallbacks(VERIFY);
        if (wasPlaying) record(context, "telefon: durakladı");
    }

    private static void verify() {
        MAIN.removeCallbacks(VERIFY);
        if (!ATTEMPT.pending()) return;
        int source = setting(app, SOURCE);
        if (BtRouteAttempt.isBluetooth(source)) {
            ATTEMPT.pause();
            record(app, "BT kaynak geçişi doğrulandı");
            return;
        }
        if (playing && verifyRetries < 5) {
            verifyRetries++;
            sendSourceChange("BT kaynağı yeniden istendi (" + verifyRetries + ")");
            MAIN.postDelayed(VERIFY, 1500);
        } else {
            ATTEMPT.pause();
            record(app, "BT kaynak geçişi doğrulanamadı");
        }
    }

    private static void note() {
        int source = setting(app, SOURCE), arm = setting(app, ARM);
        if (source == lastSrc && arm == lastArm) return;
        lastSrc = source;
        lastArm = arm;
        record(app, "ünite ses durumu değişti");
    }

    static synchronized void record(Context context, String event) {
        String line = CLOCK.format(new Date()) + "  " + event
                + " · kaynak " + setting(context, SOURCE) + " · arm " + setting(context, ARM)
                + " · BT " + (playing ? "çalıyor" : "sessiz/bilinmiyor");
        HISTORY.addLast(line);
        while (HISTORY.size() > 48) HISTORY.removeFirst();
        Log.i("RXSES", line);
    }

    static synchronized List<String> history() {
        return new ArrayList<>(HISTORY);
    }

    static int setting(Context c, String key) {
        try {
            return Settings.System.getInt(c.getContentResolver(), key, -1);
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
