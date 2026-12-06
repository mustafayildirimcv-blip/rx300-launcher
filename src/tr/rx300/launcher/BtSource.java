package tr.rx300.launcher;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Ünitenin ses kaynağını Bluetooth'a geçirir, ekranda hiçbir şey açmadan.
 *
 * NWD ünitede BT müziğin sesi ancak kaynak Bluetooth olunca hoparlöre gider. Ünitenin kendi
 * uygulamaları kaynağı com.nwd.kernel KernelUtils.requestChangeSourceDirect ile değiştirir:
 * ACTION_REQUEST_CHANGE_SOURCE yayını, extra_source_id (byte). Bluetooth'un kaynak numarası -125
 * (nwdconfig/ApplicationList.xml: com.nwd.bt.music ve telefon, Source = "-125").
 * v132'deki "BT Müzik ekranını bir an açıp dön" yöntemi kaldırıldı (görünür ve rahatsız ediciydi).
 */
final class BtSource {
    static final byte SRC_BT = (byte) -125;
    private static final long GAP_MS = 3000;
    private static long last;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private BtSource() {
    }

    /** Telefon çalmaya başladı ya da kullanıcı oynat/ileri/geri'ye bastı. */
    static void request(Context c) {
        long now = SystemClock.elapsedRealtime();
        if (last != 0 && now - last < GAP_MS) return;
        last = now;
        final Context app = c.getApplicationContext();
        final int before = current(app);
        try {
            Intent i = new Intent("com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE");
            i.putExtra("extra_source_id", SRC_BT);
            app.sendBroadcast(i);
        } catch (Throwable t) {
            RxLog.w(t);
            return;
        }
        // sonuç kayda: hangi numaranın Bluetooth olduğunu ve geçişin tuttuğunu görmek için
        H.postDelayed(new Runnable() {
            @Override
            public void run() {
                android.util.Log.i("RX", "ses kaynağı: " + before + " -> " + current(app) + " (Bluetooth istendi)");
            }
        }, 1200);
    }

    private static int current(Context c) {
        try {
            return android.provider.Settings.System.getInt(c.getContentResolver(), "mcu_current_source", -1);
        } catch (Throwable t) {
            return -1;
        }
    }
}
