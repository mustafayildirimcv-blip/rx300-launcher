package tr.rx300.launcher;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.ResolveInfo;
import android.os.IBinder;
import android.os.Parcel;
import java.util.List;

/**
 * Ünitenin kendi Bluetooth modülüne (com.bt.bc03, arayüz "com.bt.BTFeature") doğrudan bağlanır.
 * Bu ünitede Bluetooth müzik standart Android medya tuşlarını dinlemiyor; ünitenin BT Müzik uygulaması
 * da şarkıyı bu servisin playControl komutuyla değiştiriyor (bt_music.apk: toggleNext/Previous/PlayPause).
 *  - playControl(int): 0 oynat, 1 duraklat, 2 ileri, 3 geri (işlem kodu 0x17)
 *  - isBTMusicPlaying(): 0x18, queryA2dpId3Info(): 0x3c (şarkı bilgisini yeniden yayınlatır)
 *  - Şarkı bilgisi yayını: com.bt.ACTION_AVRCP_MUSIC_ID3 (extra_avrcp_id3_title / extra_avrcp_id3_artist)
 *  - Durum: com.bt.ACTION_BT_MUSIC_PLAY / com.bt.ACTION_BT_MUSIC_PAUSE
 */
final class BtMusic {
    interface Listener {
        void onBtMusic(String title, String artist, boolean playing);
    }

    static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREV = 3;
    private static final String DESC = "com.bt.BTFeature";
    private static final int T_PLAY_CONTROL = 0x17, T_IS_PLAYING = 0x18, T_QUERY_ID3 = 0x3c, T_IS_A2DP = 0x24;

    private final Context ctx;
    private final Listener ls;
    private IBinder svc;
    String title, artist, artUri;
    boolean playing;
    private boolean bound, registered;

    BtMusic(Context c, Listener l) {
        ctx = c.getApplicationContext();
        ls = l;
    }

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, IBinder b) {
            svc = b;
            android.util.Log.i("RX", "bt servisi bağlandı: " + n);
            playing = isPlaying();
            if (playing) BtSource.onPlaying(ctx);
            query();
            notifyL();
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            svc = null;
        }
    };

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if ("com.bt.ACTION_AVRCP_MUSIC_ID3".equals(a)) {
                title = i.getStringExtra("extra_avrcp_id3_title");
                artist = i.getStringExtra("extra_avrcp_id3_artist");
                // modül kapak resmi gönderiyorsa (BTDefine'da tanımlı; her modül göndermiyor)
                artUri = i.getStringExtra("extra_avrcp_album_artist_uri");
                if (artUri != null) android.util.Log.i("RX", "bt kapak: " + artUri);
            } else if ("com.bt.ACTION_BT_MUSIC_PLAY".equals(a)) {
                playing = true;
                BtSource.onPlaying(c);
            } else if ("com.bt.ACTION_A2DP_RELEASE".equals(a)) {
                BtSource.connectionReset();
                return;
            }
            else if ("com.bt.ACTION_BT_MUSIC_PAUSE".equals(a)) playing = false;
            notifyL();
        }
    };

    private void notifyL() {
        if (ls != null) ls.onBtMusic(title, artist, playing);
    }

    /** Bağlan ve yayınları dinle. Servis yoksa (ör. telefon) false. */
    boolean start() {
        if (!registered) {
            IntentFilter f = new IntentFilter();
            f.addAction("com.bt.ACTION_AVRCP_MUSIC_ID3");
            f.addAction("com.bt.ACTION_BT_MUSIC_PLAY");
            f.addAction("com.bt.ACTION_BT_MUSIC_PAUSE");
            f.addAction("com.bt.ACTION_A2DP_RELEASE");
            try {
                ctx.registerReceiver(rx, f);
                registered = true;
            } catch (Throwable t) {
                RxLog.w(t);
            }
        }
        if (bound) {
            query();
            return svc != null;
        }
        try {
            Intent i = new Intent("com.bt.ACTION_START_SERVICE");
            List<ResolveInfo> l = ctx.getPackageManager().queryIntentServices(i, 0);
            if (l == null || l.isEmpty()) return false;
            ResolveInfo r = l.get(0);
            i.setComponent(new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name));
            bound = ctx.bindService(i, conn, Context.BIND_AUTO_CREATE);
            return bound;
        } catch (Throwable t) {
            RxLog.w(t);
            return false;
        }
    }

    boolean available() {
        return svc != null;
    }

    /** Yayınları bırak ve servisten ayrıl (geçici ekranlar için: müzik sayfası). */
    void release() {
        if (registered) {
            try {
                ctx.unregisterReceiver(rx);
            } catch (Throwable t) {
                RxLog.w(t);
            }
            registered = false;
        }
        if (bound) {
            try {
                ctx.unbindService(conn);
            } catch (Throwable t) {
                RxLog.w(t);
            }
            bound = false;
            svc = null;
        }
    }

    private static long claimedAt;

    /**
     * Ünitenin ses kanalını Bluetooth müziğe geçir. NWD üniteler sesi ancak kaynak "BT müzik"
     * olunca hoparlöre verir; kendi BT Müzik uygulaması açılışta bunu yapar, biz o uygulamayı
     * açmadığımız için aynı yayını gönderiyoruz (com.nwd.kernel KernelUtils.appStart,
     * APPID_BT_MUSIC = 15). Art arda gelen çağrılar 3 sn içinde tek yayına iner.
     */
    static void claimAudio(Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (claimedAt != 0 && now - claimedAt < 3000) return;
        claimedAt = now;
        try {
            Intent i = new Intent("com.nwd.action.ACTION_APP_IN_OUT");
            i.putExtra("extra_app_id", 15);
            i.putExtra("extra_app_operation", 1);
            i.putExtra("extra_app_event", 0);
            c.sendBroadcast(i);
            android.util.Log.i("RX", "ses kaynağı: BT müzik istendi");
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    /** playControl: PLAY / PAUSE / NEXT / PREV. */
    boolean cmd(int c) {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            if (svc == null) return false;
            if (c != PAUSE) claimAudio(ctx);
            d.writeInterfaceToken(DESC);
            d.writeInt(c);
            svc.transact(T_PLAY_CONTROL, d, r, 0);
            r.readException();
            if (c == PLAY) playing = true;
            if (c == PAUSE) playing = false;
            notifyL();
            return r.readInt() != 0;
        } catch (Throwable t) {
            android.util.Log.w("RX", "bt komut " + c, t);
            return false;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    void toggle() {
        cmd(isPlaying() ? PAUSE : PLAY);
    }

    /** Telefon müzik için (A2DP) bağlı mı; servis yoksa null. */
    Boolean a2dpConnected() {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            if (svc == null) return null;
            d.writeInterfaceToken(DESC);
            svc.transact(T_IS_A2DP, d, r, 0);
            r.readException();
            return r.readInt() != 0;
        } catch (Throwable t) {
            return null;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    boolean isPlaying() {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            if (svc == null) return playing;
            d.writeInterfaceToken(DESC);
            svc.transact(T_IS_PLAYING, d, r, 0);
            r.readException();
            return r.readInt() != 0;
        } catch (Throwable t) {
            return playing;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    /** Şarkı bilgisini yeniden iste (cevap yayınla gelir). */
    void query() {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            if (svc == null) return;
            d.writeInterfaceToken(DESC);
            svc.transact(T_QUERY_ID3, d, r, 0);
            r.readException();
        } catch (Throwable t) {
            RxLog.w(t);
        } finally {
            d.recycle();
            r.recycle();
        }
    }
}
