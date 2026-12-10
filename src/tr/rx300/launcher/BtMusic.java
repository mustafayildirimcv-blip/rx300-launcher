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
    private static final int T_PLAY_CONTROL = 0x17, T_IS_PLAYING = 0x18, T_QUERY_ID3 = 0x3c, T_IS_A2DP = 0x24, T_SET_BT_MUTE = 39;

    private final Context ctx;
    private final Listener ls;
    private IBinder svc;
    String title, artist, artUri;
    boolean playing;
    private boolean bound, registered;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable checkPlayback = new Runnable() {
        @Override public void run() {
            if (svc == null) return;
            playing = isPlaying();
            if (playing) {
                unmute();
                BtSource.request(ctx);
            }
            notifyL();
        }
    };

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
            if (playing) {
                unmute();
                BtSource.request(ctx);
            }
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
                unmute();
            } else if ("com.bt.ACTION_BT_MUSIC_PAUSE".equals(a) || "com.bt.ACTION_A2DP_RELEASE".equals(a)) {
                main.removeCallbacks(checkPlayback);
                playing = false;
            } else if ("com.bt.ACTION_A2DP_ESTABLISHED".equals(a)) {
                main.removeCallbacks(checkPlayback);
                main.postDelayed(checkPlayback, 800);
            }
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
            f.addAction("com.bt.ACTION_A2DP_ESTABLISHED");
            f.addAction("com.bt.ACTION_A2DP_RELEASE");
            try {
                ctx.registerReceiver(rx, f);
                registered = true;
            } catch (Throwable t) {
                RxLog.w(t);
            }
        }
        if (bound) {
            if (isPlaying()) {
                unmute();
                BtSource.request(ctx);
            }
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
        main.removeCallbacks(checkPlayback);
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

    /** playControl: PLAY / PAUSE / NEXT / PREV. */
    boolean cmd(int c) {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            if (svc == null) return false;
            d.writeInterfaceToken(DESC);
            d.writeInt(c);
            if (!svc.transact(T_PLAY_CONTROL, d, r, 0)) return false;
            r.readException();
            boolean accepted = r.readInt() != 0;
            if (accepted) {
                if (c == PLAY) {
                    playing = true;
                    unmute();
                    BtSource.request(ctx);
                } else if (c == PAUSE) {
                    playing = false;
                    BtSource.paused(ctx);
                } else if (isPlaying()) {
                    unmute();
                    BtSource.request(ctx);
                }
                notifyL();
            }
            return accepted;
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

    /** BT Müzik uygulamasını açmadan A2DP sesini açar (BTFeature.setBtMusicMute(false), tx 39). */
    void unmute() {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            if (svc != null) {
                d.writeInterfaceToken(DESC);
                d.writeInt(0);
                svc.transact(T_SET_BT_MUTE, d, r, 0);
                r.readException();
                android.util.Log.i("RXSES", "BT ses açıldı (setBtMusicMute=false)");
            }
        } catch (Throwable t) {
            RxLog.w(t);
        } finally {
            d.recycle();
            r.recycle();
        }
        try {
            ctx.sendBroadcast(new Intent("com.bt.ACTION_A2DP_UNMUTE"));
        } catch (Throwable ignored) {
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
