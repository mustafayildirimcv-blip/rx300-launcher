package tr.rx300.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Ünitenin ses kaynağını Bluetooth müziğe geçirir.
 *
 * NWD ünitede BT müziğin sesi ancak kaynak "BT müzik" olunca hoparlöre gider. Kaynak değiştirme
 * yayını (ACTION_APP_IN_OUT, appId 15) bizim uygulamadan gönderilince ünite kabul etmedi (v130/v131
 * kaydı: yayın gitti, ses gelmedi). Kesin çalışan yol: ünitenin kendi BT Müzik ekranını bir an açıp
 * bizim ekrana geri dönmek. Bunu yalnız bizim ekranlarımızdan biri öndeyken ve seyrek yaparız:
 * telefon bağlandıktan sonraki ilk çalmada bir kez, kullanıcı oynat'a bastığında en çok dakikada bir.
 */
final class BtSource {
    static final String PKG = "com.nwd.bt.music";
    private static final long BACK_MS = 1500, USER_GAP_MS = 60_000;

    private static int resumed;              // öndeki kendi ekranımız sayısı
    private static int taskId = -1;
    private static boolean doneThisConnection;
    private static long lastFlash;
    private static boolean installed;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private BtSource() {
    }

    /** MainActivity.onCreate: hangi ekranımızın önde olduğunu izle. */
    static void install(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(Activity a) {
                resumed++;
                taskId = a.getTaskId();
            }

            @Override
            public void onActivityPaused(Activity a) {
                if (resumed > 0) resumed--;
            }

            @Override
            public void onActivityCreated(Activity a, Bundle b) {
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        });
    }

    /** Telefon BT müzik bağlantısı koptu: sonraki bağlantıda yeniden geçiş yapılır. */
    static void connectionReset() {
        doneThisConnection = false;
    }

    /** Telefon çalmaya başladı (yayın ya da açılış): bağlantı başına bir kez. */
    static void onPlaying(Context c) {
        BtMusic.claimAudio(c);
        if (doneThisConnection) return;
        if (flash(c)) doneThisConnection = true;
    }

    /** Kullanıcı bizim ekranda oynat/ileri/geri'ye bastı: en çok dakikada bir. */
    static void onUserPlay(Context c) {
        BtMusic.claimAudio(c);
        if (SystemClock.elapsedRealtime() - lastFlash < USER_GAP_MS) return;
        if (flash(c)) doneThisConnection = true;
    }

    private static boolean flash(final Context c) {
        if (resumed <= 0 || taskId < 0) {
            android.util.Log.i("RX", "ses kaynağı: ekranımız önde değil, BT müzik ekranı açılmadı");
            return false;
        }
        final Context app = c.getApplicationContext();
        Intent i = app.getPackageManager().getLaunchIntentForPackage(PKG);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        final int back = taskId;
        try {
            app.startActivity(i);
        } catch (Throwable t) {
            RxLog.w(t);
            return false;
        }
        lastFlash = SystemClock.elapsedRealtime();
        android.util.Log.i("RX", "ses kaynağı: BT müzik ekranı bir an açıldı");
        H.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
                    am.moveTaskToFront(back, ActivityManager.MOVE_TASK_NO_USER_ACTION);
                } catch (Throwable t) {
                    RxLog.w(t);
                    Intent h = new Intent(app, MainActivity.class);
                    h.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                    try {
                        app.startActivity(h);
                    } catch (Throwable ignored) {
                        RxLog.w(ignored);
                    }
                }
            }
        }, BACK_MS);
        return true;
    }
}
