package tr.rx300.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.util.List;

/**
 * Ana ekranda Bluetooth müzik kartı: şarkı, sanatçı, kapak, ⏮ ⏯ ⏭. Karta dokununca ünitenin
 * Bluetooth müzik uygulaması (com.nwd.bt.music) açılır. Şarkı bilgisi MediaSession'dan gelir
 * (bildirim dinleyici izni gerekir); izin yoksa tuşlar yine çalışır (medya tuşu gönderilir).
 */
final class MusicCard extends View implements MediaSessionManager.OnActiveSessionsChangedListener {
    static final String BT_PKG = "com.nwd.bt.music";
    private final MainActivity a;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        UfukFont.tnum(p);
    }
    private final RectF bPrev = new RectF(), bPlay = new RectF(), bNext = new RectF(), info = new RectF();
    private final RectF tmp = new RectF(), cov = new RectF();
    private final Path tmpPath = new Path();
    private LinearGradient cardShader;
    private int cardShaderH;
    private boolean extreme;

    void setExtreme(boolean on) {
        if (extreme == on) return;
        extreme = on;
        invalidate();
    }
    private int down = -1;
    private MediaSessionManager msm;
    private MediaController ctl;
    private String title, artist;

    /** Tanıtım modu: çalan şarkıyı taklit et. */
    void demo(String t, String ar, boolean pl) {
        title = t;
        artist = ar;
        playing = pl;
        pos = t == null ? 0 : 64000;
        dur = t == null ? 0 : 245000;
        posAt = android.os.SystemClock.elapsedRealtime();
        invalidate();
    }

    // Ufuk ana ekranı için okuma
    String uTitle() {
        return title;
    }

    String uArtist() {
        return artist;
    }

    boolean uPlaying() {
        return playing;
    }

    /** Şarkının ilerlemesi 0..1 (bilinmiyorsa -1). */
    float uProgress() {
        if (dur <= 0) return -1;
        long now = playing ? pos + (android.os.SystemClock.elapsedRealtime() - posAt) : pos;
        return Math.max(0f, Math.min(1f, now / (float) dur));
    }
    private Bitmap art;
    private boolean playing;
    private long pos, dur, posAt;
    private float d;
    /** Ünitenin kendi Bluetooth modülü (varsa tuşlar ve şarkı bilgisi buradan). */
    private final BtMusic bt;

    BtMusic bt() {
        return bt;
    }

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata m) {
            read();
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState s) {
            read();
        }

        @Override
        public void onSessionDestroyed() {
            pick(null);
        }
    };

    MusicCard(MainActivity c) {
        super(c);
        a = c;
        d = c.getResources().getDisplayMetrics().density;
        bt = new BtMusic(c, new BtMusic.Listener() {
            @Override
            public void onBtMusic(String t, String ar, boolean pl) {
                invalidate();
            }
        });
    }

    /** Ünitede Bluetooth modülü servisi var mı (bağlantı birkaç saniye sonra kurulabilir). */
    private boolean btPresent;

    /** Ana ekran önde mi (start/stop): arkadayken ilerleme çubuğu için yeniden çizilmez. */
    private boolean active;

    void start() {
        active = true;
        // son seçim müzikse ve Spotify kuruluysa, açılışta da Spotify öncelikli (ana ekranda onun şarkısı görünür)
        if (prefer == null && a.prefs != null && "music".equals(a.prefs.getString("np_src", null))) {
            try {
                a.getPackageManager().getPackageInfo(HomeOverlays.SPOTIFY, 0);
                prefer = HomeOverlays.SPOTIFY;
            } catch (Throwable ignored) {
            }
        }
        btPresent |= bt.start();
        try {
            msm = (MediaSessionManager) a.getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(a, MediaListener.class);
            msm.addOnActiveSessionsChangedListener(this, cn);
            onActiveSessionsChanged(msm.getActiveSessions(cn));
        } catch (Throwable t) {
            // izin yok: sadece tuşlar
            msm = null;
        }
    }

    void stop() {
        active = false;
        try {
            if (msm != null) msm.removeOnActiveSessionsChangedListener(this);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        if (ctl != null) ctl.unregisterCallback(cb);
    }

    /** Kart ekrana bağlı olmasa da (Ufuk modunda çizilmiyor) gecikmeli işler çalışsın diye View.postDelayed değil. */
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Sürücünün seçtiği müzik uygulaması (ör. Spotify); null: Bluetooth öncelikli. */
    private String prefer;

    boolean prefersSpotify() {
        return HomeOverlays.SPOTIFY.equals(prefer);
    }

    void prefer(String pkg) {
        prefer = pkg;
        try {
            if (msm != null) onActiveSessionsChanged(msm.getActiveSessions(new ComponentName(a, MediaListener.class)));
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    /**
     * Spotify'a doğrudan komut: oturumu varsa onun üzerinden, yoksa (uygulama kapalı) medya düğmesi yayını;
     * Spotify ekranı açılmadan arka planda son çalınanı (ör. indirilen liste) sürdürür.
     */
    void spotifyKey(int code) {
        touchedAt = System.currentTimeMillis();
        if (ctl != null && HomeOverlays.SPOTIFY.equals(ctl.getPackageName())) {
            MediaController.TransportControls t = ctl.getTransportControls();
            if (code == KeyEvent.KEYCODE_MEDIA_NEXT) t.skipToNext();
            else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) t.skipToPrevious();
            else if (code == KeyEvent.KEYCODE_MEDIA_PAUSE) t.pause();
            else if (code == KeyEvent.KEYCODE_MEDIA_PLAY) t.play();
            else if (playing) t.pause();
            else t.play();
            return;
        }
        spotifyButton(code);
        // Spotify kapalıysa (son uygulamalardan kaydırıldıysa) yayın onu her zaman uyandırmıyor:
        // 3 sn içinde çalmaya başlamadıysa Spotify'ı bir an açıp çal komutu verilir, sonra ana ekrana dönülür.
        if (code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            MAIN.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (spotifyPlaying()) return;
                    Intent l = a.getPackageManager().getLaunchIntentForPackage(HomeOverlays.SPOTIFY);
                    if (l == null) return;
                    android.util.Log.i("RXSES", "Spotify kapalı: açılıp çal komutu veriliyor");
                    l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        a.startActivity(l);
                    } catch (Throwable t) {
                        RxLog.w(t);
                        return;
                    }
                    MAIN.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (ctl != null && HomeOverlays.SPOTIFY.equals(ctl.getPackageName())) ctl.getTransportControls().play();
                            else spotifyButton(KeyEvent.KEYCODE_MEDIA_PLAY);
                            Intent h = new Intent(a, MainActivity.class);
                            h.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                            a.startActivity(h);
                        }
                    }, 2500);
                }
            }, 3000);
        }
    }

    private void spotifyButton(int code) {
        for (int act : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
            Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
            i.setPackage(HomeOverlays.SPOTIFY);
            i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);      // kaydırılıp kapatılmış Spotify'a da ulaşsın
            i.putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(act, code));
            a.sendBroadcast(i);
        }
    }

    private boolean spotifyPlaying() {
        if (ctl != null && HomeOverlays.SPOTIFY.equals(ctl.getPackageName())) {
            PlaybackState st = ctl.getPlaybackState();
            if (st != null && st.getState() == PlaybackState.STATE_PLAYING) return true;
        }
        android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        return am != null && am.isMusicActive() && !RadioService.playing;
    }

    @Override
    public void onActiveSessionsChanged(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            if (prefer != null) for (MediaController m : list) if (prefer.equals(m.getPackageName())) best = m;
            if (best == null) for (MediaController m : list) if (BT_PKG.equals(m.getPackageName())) best = m;
            if (best == null) for (MediaController m : list) {
                PlaybackState s = m.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) best = m;
            }
            if (best == null && !list.isEmpty()) best = list.get(0);
        }
        pick(best);
    }

    private void pick(MediaController m) {
        if (ctl != null) ctl.unregisterCallback(cb);
        ctl = m;
        if (ctl != null) ctl.registerCallback(cb);
        read();
    }

    private void read() {
        title = artist = null;
        art = null;
        playing = false;
        if (ctl != null) {
            MediaMetadata m = ctl.getMetadata();
            if (m != null) {
                title = m.getString(MediaMetadata.METADATA_KEY_TITLE);
                artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
                art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
                dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
            }
            PlaybackState s = ctl.getPlaybackState();
            if (s != null) {
                playing = s.getState() == PlaybackState.STATE_PLAYING;
                pos = s.getPosition();
                posAt = s.getLastPositionUpdateTime();
            }
        }
        invalidate();
    }

    /** Kullanıcı müzik tuşlarına dokunduysa otomatik çalma/devam etme karışmaz. */
    private long touchedAt;
    private int resumeTries;

    /**
     * Araç açılınca: telefon Bluetooth'a bağlanır bağlanmaz son çalan şarkıya "oynat" gönderilir.
     * 3 dakika boyunca 5 sn'de bir bakılır; müzik çalınca ya da tuşlara dokunulunca durur.
     */
    void autoResume() {
        resumeTries = 0;
        removeCallbacks(resumeTick);
        post(resumeTick);
    }

    private final Runnable resumeTick = new Runnable() {
        @Override
        public void run() {
            if (touchedAt != 0 || ++resumeTries > 36) return;
            if (bt.available()) {
                if (bt.isPlaying()) {
                    BtSource.request(a);
                    if (BtRouteAttempt.isBluetooth(BtSource.setting(a, "mcu_current_source"))) {
                        android.util.Log.i("RX", "otomatik devam: müzik çalıyor");
                        return;
                    }
                } else if (Boolean.TRUE.equals(bt.a2dpConnected())) {
                    bt.cmd(BtMusic.PLAY);
                }
            }
            postDelayed(this, 5000);
        }
    };

    /** Bluetooth modülü var mı (yoksa eski Spotify yolu). */
    boolean btAvailable() {
        return btPresent || bt.available();
    }

    boolean bluetoothKey(int code) {
        if (!bt.available()) return false;
        touchedAt = System.currentTimeMillis();
        switch (code) {
            case KeyEvent.KEYCODE_MEDIA_PLAY: bt.cmd(BtMusic.PLAY); break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: bt.cmd(BtMusic.PAUSE); break;
            case KeyEvent.KEYCODE_MEDIA_NEXT: bt.cmd(BtMusic.NEXT); break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: bt.cmd(BtMusic.PREV); break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: bt.toggle(); break;
            default: return false;
        }
        postDelayed(new Runnable() {
            @Override public void run() {
                bt.query();
            }
        }, 1200);
        return true;
    }

    void releaseBluetooth() {
        removeCallbacks(resumeTick);
        bt.release();
    }

    private boolean isRadioActive() {
        return RadioService.playing || RadioService.loading
                || (!bt.playing && !playing && RadioService.curName != null && !RadioService.curName.isEmpty());
    }

    private void key(int code) {
        touchedAt = System.currentTimeMillis();
        if (isRadioActive() && (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PAUSE)) {
            RadioService.toggle(a);
            postInvalidateDelayed(200);
            return;
        }
        if (bluetoothKey(code)) return;
        if (ctl != null) {
            MediaController.TransportControls t = ctl.getTransportControls();
            if (code == KeyEvent.KEYCODE_MEDIA_NEXT) t.skipToNext();
            else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) t.skipToPrevious();
            else if (playing) t.pause();
            else t.play();
            return;
        }
        a.mediaKey(code);
    }

    /** Karta dokununca: Online Radyo aktifse Radyo sayfasını, değilse Müzik sayfasını açar. */
    private void openApp() {
        Intent i = new Intent(a, isRadioActive() ? RadioActivity.class : MusicActivity.class);
        try {
            a.startActivity(i);
            a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    // ------------------------------------------------------------ çizim
    @Override
    protected void onDraw(Canvas c) {
        d = getResources().getDisplayMetrics().density;
        int w = getWidth(), h = getHeight();
        h -= (int) (4 * d);                          // alt gölge payı
        tmp.set(0, 0, w, h);
        float rad = Theme.R_CARD * d;
        // Liquid glass (Daily) veya kutusuz süzülen medya (Extreme)
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        if (!extreme) {
            p.setColor(0x38000000);
            c.drawRoundRect(tmp.left, tmp.top + 3 * d, tmp.right, tmp.bottom + 4 * d, rad, rad, p);
            p.setColor(0x66141922);
            c.drawRoundRect(tmp, rad, rad, p);
            if (cardShader == null || cardShaderH != h) {
                cardShaderH = h;
                cardShader = new LinearGradient(0, 0, 0, h, 0x26FFFFFF, 0x06FFFFFF, Shader.TileMode.CLAMP);
            }
            p.setShader(cardShader);
            c.drawRoundRect(tmp, rad, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, 1.2f * d));
            p.setColor(0x44FFFFFF);
            c.drawRoundRect(tmp.left + d * 0.6f, tmp.top + d * 0.6f, tmp.right - d * 0.6f, tmp.bottom - d * 0.6f, rad, rad, p);
        } else {
            p.setColor(0x8805070B);
            c.drawRoundRect(tmp, rad, rad, p);
        }
        p.setStyle(Paint.Style.FILL);
        float pad = 22 * d, cs = Math.min(h * 0.46f, 130 * d);
        RectF cov = this.cov;
        cov.set(pad, pad, pad + cs, pad + cs);
        info.set(0, 0, w, cov.bottom + 10 * d);
        if (art != null) {
            c.save();
            Path clip = tmpPath;
            clip.rewind();
            clip.addRoundRect(cov, 16 * d, 16 * d, Path.Direction.CW);
            c.clipPath(clip);
            c.drawBitmap(art, null, cov, p);
            c.restore();
        } else {
            p.setColor(0x18FFFFFF);
            c.drawRoundRect(cov, 16 * d, 16 * d, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4 * d);
            p.setColor(0x78FFFFFF);
            c.drawCircle(cov.centerX(), cov.centerY(), cs * 0.2f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x8CFFFFFF);
            c.drawCircle(cov.centerX(), cov.centerY(), cs * 0.04f, p);
        }
        boolean radio = isRadioActive();
        float tx = cov.right + 22 * d, tw = w - tx - pad;
        p.setTypeface(UfukFont.semi());
        p.setTextSize(13 * d);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(radio ? 0xFF34D399 : 0xFF96AAFF);
        c.drawText(radio ? "ONLINE RADYO" : "BLUETOOTH", tx, cov.top + 14 * d, p);
        p.setTextSize(27 * d);
        p.setColor(0xFFF4F6FA);
        String tt = radio ? RadioService.curName : (bt.title != null && !bt.title.isEmpty() ? bt.title : title);
        String aa = radio
                ? (RadioService.loading ? "Bağlanıyor…" : (RadioService.playing ? (RadioService.curSub.isEmpty() ? "Canlı Yayın" : RadioService.curSub) : "Duraklatıldı"))
                : (bt.title != null && !bt.title.isEmpty() ? bt.artist : artist);
        c.drawText(fit(tt != null && !tt.isEmpty() ? tt : "Bluetooth müzik", tw), tx, cov.top + 52 * d, p);
        p.setTypeface(UfukFont.reg());
        p.setTextSize(18 * d);
        p.setColor(0xFFAAB2C3);
        c.drawText(fit(aa != null && !aa.isEmpty() ? aa : (ctl == null && !bt.available() && !radio ? "Telefonu bağla, çalmaya başla" : ""), tw), tx, cov.top + 84 * d, p);
        // ilerleme
        float py = cov.bottom + 22 * d;
        p.setColor(0x28FFFFFF);
        tmp.set(pad, py, w - pad, py + 4 * d);
        c.drawRoundRect(tmp, 2 * d, 2 * d, p);
        if (dur > 0) {
            long now = playing ? pos + (android.os.SystemClock.elapsedRealtime() - posAt) : pos;
            float f = Math.max(0, Math.min(1, now / (float) dur));
            p.setColor(0xFF96AAFF);
            tmp.set(pad, py, pad + (w - 2 * pad) * f, py + 4 * d);
            c.drawRoundRect(tmp, 2 * d, 2 * d, p);
        }
        // tuşlar
        float by = (py + h) / 2 + 4 * d, r = Math.min(34 * d, (h - py) * 0.36f);
        float cx = w / 2f, gap = Math.min(w * 0.26f, 160 * d);
        bPrev.set(cx - gap - r, by - r, cx - gap + r, by + r);
        bPlay.set(cx - r, by - r, cx + r, by + r);
        bNext.set(cx + gap - r, by - r, cx + gap + r, by + r);
        if (down >= 0) {
            RectF q = down == 0 ? bPrev : down == 1 ? bPlay : bNext;
            p.setColor(0x30FFFFFF);
            c.drawCircle(q.centerX(), q.centerY(), r * 1.2f, p);
        }
        p.setColor(0xFFFFFFFF);
        c.drawCircle(bPlay.centerX(), by, r, p);
        int dark = 0xFF141622;
        p.setColor(dark);
        float s = r * 0.36f;
        boolean pl = radio ? RadioService.playing : (bt.available() ? bt.playing : playing);
        if (pl) {
            c.drawRect(cx - s * 0.85f, by - s, cx - s * 0.3f, by + s, p);
            c.drawRect(cx + s * 0.3f, by - s, cx + s * 0.85f, by + s, p);
        } else {
            Path t = tmpPath;
            t.rewind();
            t.moveTo(cx - s * 0.6f, by - s);
            t.lineTo(cx + s, by);
            t.lineTo(cx - s * 0.6f, by + s);
            t.close();
            c.drawPath(t, p);
        }
        skip(c, bPrev.centerX(), by, r * 0.34f, -1);
        skip(c, bNext.centerX(), by, r * 0.34f, 1);
        if (playing && dur > 0 && active && isShown()) postInvalidateDelayed(1000);
    }

    private void skip(Canvas c, float x, float y, float s, int dir) {
        p.setColor(0xFFEBEEF5);
        for (int i = 0; i < 2; i++) {
            float ox = x + dir * (i == 0 ? -s * 0.5f : s * 0.5f);
            Path t = tmpPath;
            t.rewind();
            t.moveTo(ox + dir * s * 0.5f, y);
            t.lineTo(ox - dir * s * 0.5f, y - s);
            t.lineTo(ox - dir * s * 0.5f, y + s);
            t.close();
            c.drawPath(t, p);
        }
        c.drawRect(x + dir * s * 1.0f - (dir > 0 ? 0 : 2 * d), y - s, x + dir * s * 1.0f + (dir > 0 ? 2 * d : 0), y + s, p);
    }

    private String fit(String s, float w) {
        if (p.measureText(s) <= w) return s;
        while (s.length() > 1 && p.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        float grow = 14 * d;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = in(bPrev, x, y, grow) ? 0 : in(bPlay, x, y, grow) ? 1 : in(bNext, x, y, grow) ? 2 : in(info, x, y, 0) ? 3 : -1;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                if (down == 0) key(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                else if (down == 1) key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                else if (down == 2) key(KeyEvent.KEYCODE_MEDIA_NEXT);
                else if (down == 3) openApp();
            case MotionEvent.ACTION_CANCEL:
                down = -1;
                invalidate();
                return true;
        }
        return true;
    }

    private static boolean in(RectF r, float x, float y, float g) {
        return x >= r.left - g && x <= r.right + g && y >= r.top - g && y <= r.bottom + g;
    }
}
