package tr.rx300.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Arka planda kesintisiz internet radyosu çalan hafif MediaPlayer + MediaSession servisi.
 */
public class RadioService extends Service {
    interface Listener {
        void onRadioState();
    }

    static final String ACT_PLAY = "tr.rx300.radio.PLAY";
    static final String ACT_TOGGLE = "tr.rx300.radio.TOGGLE";
    static final String ACT_STOP = "tr.rx300.radio.STOP";

    static volatile String curName = "";
    static volatile String curSub = "";
    static volatile String curUrl = "";
    static volatile boolean playing = false;
    static volatile boolean loading = false;
    static volatile String lastError = "";
    static Listener listener;

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static volatile RadioService activeInst;
    private MediaPlayer mp;
    private MediaSession ms;

    /** TTS anonsu sırasında çalan radyo sesini kısar veya normale döndürür. */
    static void duck(final boolean on) {
        UI.post(new Runnable() {
            @Override
            public void run() {
                RadioService s = activeInst;
                if (s == null || s.mp == null) return;
                float v = on ? 0.10f : 1.0f;
                try {
                    s.mp.setVolume(v, v);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static long lastSkip;

    /**
     * Direksiyondaki ileri/geri: favori istasyonlar arasında dolaş (RadioActivity'nin "rx_radio"/"favs" listesi).
     * Aynı basış hem tuş yayını hem medya düğmesi olarak gelebiliyor; 600 ms içindeki ikincisi yok sayılır.
     */
    static boolean skipFav(Context c, int dir) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastSkip < 600) return true;
        try {
            org.json.JSONArray arr = new org.json.JSONArray(c.getSharedPreferences("rx_radio", Context.MODE_PRIVATE)
                    .getString("favs", "[]"));
            int n = arr.length();
            if (n == 0) return false;
            int cur = -1;
            for (int i = 0; i < n; i++) {
                if (arr.getJSONObject(i).getString("url").equals(curUrl)) cur = i;
            }
            int next = cur < 0 ? (dir > 0 ? 0 : n - 1) : ((cur + dir) % n + n) % n;
            org.json.JSONObject o = arr.getJSONObject(next);
            lastSkip = now;
            android.util.Log.i("RXSES", "radyo favori " + (dir > 0 ? "ileri" : "geri") + " → " + o.getString("name"));
            play(c, o.getString("name"), o.optString("sub", ""), o.getString("url"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static void play(Context c, String name, String sub, String url) {
        Intent i = new Intent(c, RadioService.class);
        i.setAction(ACT_PLAY);
        i.putExtra("name", name);
        i.putExtra("sub", sub);
        i.putExtra("url", url);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    static void toggle(Context c) {
        Intent i = new Intent(c, RadioService.class);
        i.setAction(ACT_TOGGLE);
        c.startService(i);
    }

    static void stop(Context c) {
        Intent i = new Intent(c, RadioService.class);
        i.setAction(ACT_STOP);
        c.startService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        activeInst = this;
        ms = new MediaSession(this, "RX300Radio");
        ms.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        ms.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resumeOrReplay(); }
            @Override public void onPause() { pauseRadio(); }
            @Override public void onStop() { stopRadio(); }
            @Override public void onSkipToNext() { skipFav(RadioService.this, 1); }
            @Override public void onSkipToPrevious() { skipFav(RadioService.this, -1); }
        });
        ms.setActive(true);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        String act = i != null ? i.getAction() : null;
        if (ACT_PLAY.equals(act)) {
            curName = i.getStringExtra("name");
            curSub = i.getStringExtra("sub");
            curUrl = i.getStringExtra("url");
            if (curName == null) curName = "Radyo";
            if (curSub == null) curSub = "";
            startFg();
            startStream(curUrl);
        } else if (ACT_TOGGLE.equals(act)) {
            if (playing) pauseRadio();
            else resumeOrReplay();
        } else if (ACT_STOP.equals(act)) {
            stopRadio();
        }
        return START_NOT_STICKY;
    }

    private void startFg() {
        String chId = "rx300_radio";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(chId) == null) {
                nm.createNotificationChannel(new NotificationChannel(chId, "Radyo", NotificationManager.IMPORTANCE_LOW));
            }
            Notification n = new Notification.Builder(this, chId)
                    .setContentTitle(curName)
                    .setContentText(loading ? "Bağlanıyor..." : (playing ? "Çalıyor" : "Duraklatıldı"))
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .build();
            startForeground(88, n);
        }
    }

    private void startStream(String url) {
        releaseMp();
        android.util.Log.i("RXRAD", "startStream url=" + url);
        if (url == null || url.isEmpty()) return;
        loading = true;
        playing = false;
        lastError = "";
        notifyUi();

        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            mp.setDataSource(url);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer player) {
                    loading = false;
                    playing = true;
                    try {
                        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                        if (am != null) am.requestAudioFocus(null, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN);
                    } catch (Throwable ignored) {
                    }
                    player.start();
                    android.util.Log.i("RXRAD", "playing: " + curName);
                    startFg();
                    publishSession();
                    notifyUi();
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer player, int what, int extra) {
                    loading = false;
                    playing = false;
                    lastError = "Akış açılamadı (" + what + ")";
                    android.util.Log.w("RXRAD", "mp error " + what + "/" + extra + " url=" + curUrl);
                    publishSession();
                    notifyUi();
                    return true;
                }
            });
            mp.prepareAsync();
        } catch (Throwable t) {
            android.util.Log.w("RXRAD", "startStream err: " + t);
            loading = false;
            playing = false;
            lastError = t.getMessage() != null ? t.getMessage() : "Hata";
            notifyUi();
        }
    }

    private void pauseRadio() {
        if (mp != null && playing) {
            try {
                mp.pause();
            } catch (IllegalStateException ignored) {
            }
        }
        playing = false;
        startFg();
        publishSession();
        notifyUi();
    }

    private void resumeOrReplay() {
        if (mp != null && !loading) {
            try {
                mp.start();
                playing = true;
                startFg();
                publishSession();
                notifyUi();
                return;
            } catch (IllegalStateException ignored) {
            }
        }
        if (curUrl != null && !curUrl.isEmpty()) {
            startStream(curUrl);
        }
    }

    private void stopRadio() {
        releaseMp();
        playing = false;
        loading = false;
        publishSession();
        notifyUi();
        stopForeground(true);
        stopSelf();
    }

    private void releaseMp() {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocus(null);
        } catch (Throwable ignored) {
        }
        if (mp != null) {
            try {
                mp.reset();
                mp.release();
            } catch (Throwable ignored) {
            }
            mp = null;
        }
    }

    private void publishSession() {
        if (ms == null) return;
        ms.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, curName)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, curSub.isEmpty() ? "İnternet Radyosu" : curSub)
                .build());
        int st = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        ms.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(st, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1.0f)
                .build());
    }

    private void notifyUi() {
        UI.post(new Runnable() {
            @Override
            public void run() {
                if (listener != null) listener.onRadioState();
            }
        });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (activeInst == this) activeInst = null;
        releaseMp();
        if (ms != null) {
            ms.setActive(false);
            ms.release();
            ms = null;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
