package tr.rx300.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.SystemClock;

/**
 * Telefon Bluetooth'a bağlanınca sesli "Bluetooth bağlandı" der.
 * Ünitenin Bluetooth modülünün yayınları: A2DP (müzik) ya da HFP (görüşme) kuruldu / koptu.
 * Bir bağlantıda bir kez söylenir (müzik ve görüşme ayrı ayrı bağlansa da); iki duyuru arasında en az 60 sn.
 * Ünite yeni açıldıysa ve telefon uygulama başlamadan bağlandıysa ilk kontrolde söylenir.
 */
final class BtAnnounce {
    private final MainActivity a;
    private boolean registered, a2dp, hfp;
    private long lastSaid;

    BtAnnounce(MainActivity a) {
        this.a = a;
    }

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String act = i.getAction();
            if (act == null) return;
            boolean before = a2dp || hfp;
            switch (act) {
                case "com.bt.ACTION_A2DP_ESTABLISHED": a2dp = true; break;
                case "com.bt.ACTION_A2DP_RELEASE": a2dp = false; break;
                case "com.bt.ACTION_BT_HFP_ESTABLISHED": hfp = true; break;
                case "com.bt.ACTION_BT_HFP_RELEASE": hfp = false; break;
                default: return;
            }
            android.util.Log.i("RX", "bt bağlantı: " + act + " (müzik " + a2dp + ", görüşme " + hfp + ")");
            if (!before && (a2dp || hfp)) say();
        }
    };

    void start() {
        if (registered) return;
        IntentFilter f = new IntentFilter();
        f.addAction("com.bt.ACTION_A2DP_ESTABLISHED");
        f.addAction("com.bt.ACTION_A2DP_RELEASE");
        f.addAction("com.bt.ACTION_BT_HFP_ESTABLISHED");
        f.addAction("com.bt.ACTION_BT_HFP_RELEASE");
        try {
            a.getApplicationContext().registerReceiver(rx, f);
            registered = true;
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    /**
     * Ünite yeni açıldıysa (3 dk içinde) telefon bizden önce bağlanmış olabilir: müzik bağlantısı varsa bir kez söyle.
     * Bağlıysa (uygulama sonradan açıldı) sonraki kopma/bağlanma için durumu da bilmiş oluruz.
     */
    void checkAtBoot(BtMusic bt) {
        if (bt == null) return;
        Boolean c = bt.a2dpConnected();
        if (c == null) return;
        boolean wasKnown = a2dp || hfp;
        a2dp = a2dp || c;
        if (c && !wasKnown && SystemClock.elapsedRealtime() < 180000) say();
    }

    private void say() {
        long now = SystemClock.elapsedRealtime();
        if (lastSaid != 0 && now - lastSaid < 60000) return;
        lastSaid = now;
        a.voice.speak("Bluetooth bağlandı");
    }

    void stop() {
        if (!registered) return;
        try {
            a.getApplicationContext().unregisterReceiver(rx);
        } catch (Throwable t) {
            RxLog.w(t);
        }
        registered = false;
    }
}
