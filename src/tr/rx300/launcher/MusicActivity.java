package tr.rx300.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * Tam ekran Bluetooth müzik sayfası (ünitenin kendi müzik uygulamasının yerine). Komutlar ünitenin Bluetooth
 * modülüne gider (BtMusic). "Bluetooth ayarları" eşleştirme için ünitenin kendi uygulamasını açar.
 */
public class MusicActivity extends Activity {
    private BtMusic bt;
    private final MusicArt art = new MusicArt();
    private View view;
    private String title, artist, artUri;
    private Bitmap cover;
    private boolean playing;
    private Boolean connected;
    private float downX, downY;
    private boolean swiped;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this);
        ufuk = Ufuk.enabled(this);
        getWindow().setStatusBarColor(0xFF07090D);
        getWindow().setNavigationBarColor(0xFF07090D);
        bt = new BtMusic(this, new BtMusic.Listener() {
            @Override
            public void onBtMusic(String t, String a, boolean pl) {
                title = t;
                artist = a;
                playing = pl;
                loadCover(bt.artUri);
                view.invalidate();
            }
        });
        view = new View(this) {
            @Override
            protected void onDraw(Canvas c) {
                int st = playing ? 1 : (Boolean.FALSE.equals(connected) || (!bt.available() && title == null)) ? 2 : 0;
                if (ufuk) {
                    drawUfuk(c, getWidth(), getHeight(), st);
                    if (playing && isShown()) postInvalidateDelayed(1000);
                    return;
                }
                art.draw(c, getWidth(), getHeight(), title, artist, st, SystemClock.uptimeMillis(), cover);
                if (playing && isShown()) postInvalidateDelayed(80);   // dalga ve eşitleyici (12 kare/sn yeter)
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                return touch(e);
            }
        };
        if (ufuk) {
            Ufuk.Pal pl = Ufuk.pal(this);
            getWindow().setStatusBarColor(pl.skyTop);
            getWindow().setNavigationBarColor(pl.dark ? pl.ground : pl.skyBot);
            setContentView(view);
        } else setContentView(LeftBar.wrap(this, view, -1));
    }

    private boolean ufuk;
    private final UfukArt ua = new UfukArt();
    private final android.graphics.RectF cr = new android.graphics.RectF();
    private final android.graphics.Path tri = new android.graphics.Path();

    /** Ufuk tasarımı: kapak ufkun üstünde parlar, zeminde yansıması; ilerleme ufuk çizgisi; ince oynatma düğmeleri. */
    private void drawUfuk(Canvas c, int w, int h, int st) {
        float u = Math.min(w / 1280f, h / 720f), gx = (w - 1280 * u) / 2f, gy = (h - 720 * u) / 2f;
        float hz = gy + 380 * u;
        ua.prepare(this, w, h, hz, 0);
        Ufuk.Pal pl = ua.pal;
        ua.sky(c, w, h, hz);
        ua.grid(c, w, h, hz, pl.acc);
        ua.bottomFade(c, w, h, 150 * u);
        c.save();
        c.translate(gx, gy);
        hz = 380 * u;                    // bundan sonrası tasarım koordinatında (kaydırılmış tuval)
        // kapak
        cr.set(530 * u, 120 * u, 750 * u, 340 * u);
        android.graphics.Paint p = ua.p;
        p.setStyle(android.graphics.Paint.Style.FILL);
        p.setShader(new android.graphics.RadialGradient(640 * u, 230 * u, 200 * u, new int[]{Ufuk.alpha(pl.acc, pl.dark ? 0x70 : 0x40), Ufuk.alpha(pl.acc, 0)}, null, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(640 * u, 230 * u, 200 * u, p);
        p.setShader(null);
        if (cover != null) {
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(cr, 20 * u, 20 * u, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            c.drawBitmap(cover, null, cr, p);
            c.restore();
            // yansıma
            c.save();
            c.translate(0, 2 * (hz + 4 * u));
            c.scale(1, -1);
            c.clipRect(cr.left, hz + 4 * u - 90 * u, cr.right, hz + 4 * u);
            p.setAlpha(60);
            c.drawBitmap(cover, null, cr, p);
            p.setAlpha(255);
            c.restore();
        } else {
            p.setShader(new android.graphics.LinearGradient(0, cr.top, 0, cr.bottom, pl.acc, Ufuk.mix(pl.acc, 0xFF000000, 0.35f), android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(cr, 20 * u, 20 * u, p);
            p.setShader(null);
            ua.stroke(0xEEFFFFFF, 4 * u);
            float x = 640 * u, y = 230 * u;
            c.drawCircle(x - 22 * u, y + 30 * u, 14 * u, p);
            c.drawCircle(x + 22 * u, y + 18 * u, 14 * u, p);
            c.drawLine(x - 8 * u, y + 30 * u, x - 8 * u, y - 40 * u, p);
            c.drawLine(x - 8 * u, y - 40 * u, x + 36 * u, y - 52 * u, p);
            c.drawLine(x + 36 * u, y - 52 * u, x + 36 * u, y + 18 * u, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
        }
        // yazılar
        String t = title != null && !title.isEmpty() ? title : (st == 2 ? "Bağlı telefon yok" : "Bluetooth müzik");
        ua.text(c, ua.fit(t, 420 * u, 64 * u, ua.thin), 80 * u, 200 * u, 64 * u, ua.thin, pl.txt, android.graphics.Paint.Align.LEFT);
        if (artist != null && !artist.isEmpty())
            ua.text(c, ua.fit(artist, 420 * u, 24 * u, ua.light), 84 * u, 240 * u, 24 * u, ua.light, pl.dim, android.graphics.Paint.Align.LEFT);
        ua.text(c, st == 1 ? "BLUETOOTH · ÇALIYOR" : st == 2 ? "BLUETOOTH · BAĞLI DEĞİL" : "BLUETOOTH · DURAKLATILDI", 84 * u, 280 * u, 13 * u, ua.med, pl.acc, android.graphics.Paint.Align.LEFT);
        // ufuk = ilerleme izi (süre bilinmiyor: çalarken parlak çizgi)
        ua.stroke(st == 1 ? pl.acc : pl.line, 2 * u);
        c.drawLine(80 * u, hz, 1200 * u, hz, p);
        // düğmeler
        float cy = 560 * u;
        int col = pl.txt;
        boolean pd = art.down == MusicArt.B_PLAY;
        p.setStyle(android.graphics.Paint.Style.FILL);
        p.setColor(pd ? Ufuk.alpha(pl.acc, 0x38) : (pl.dark ? 0xCC0B121E : 0xDDFFFFFF));
        c.drawCircle(640 * u, cy, 46 * u, p);
        ua.stroke(Ufuk.alpha(pl.acc, 0x38), 10 * u);
        c.drawCircle(640 * u, cy, 46 * u, p);
        ua.stroke(pl.acc, 2f * u);
        c.drawCircle(640 * u, cy, 46 * u, p);
        p.setStyle(android.graphics.Paint.Style.FILL);
        p.setColor(col);
        if (playing) {
            c.drawRect(628 * u, cy - 16 * u, 635 * u, cy + 16 * u, p);
            c.drawRect(645 * u, cy - 16 * u, 652 * u, cy + 16 * u, p);
        } else {
            tri.rewind();
            tri.moveTo(630 * u, cy - 18 * u);
            tri.lineTo(656 * u, cy);
            tri.lineTo(630 * u, cy + 18 * u);
            tri.close();
            c.drawPath(tri, p);
        }
        for (int sd = -1; sd <= 1; sd += 2) {
            float x = 640 * u + sd * 200 * u;
            boolean dwn = art.down == (sd < 0 ? MusicArt.B_PREV : MusicArt.B_NEXT);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(dwn ? Ufuk.alpha(pl.acc, 0x30) : (pl.dark ? 0x990B121E : 0xBBFFFFFF));
            c.drawCircle(x, cy, 34 * u, p);
            ua.stroke(Ufuk.alpha(dwn ? pl.acc : pl.line, 0xBB), 1.4f * u);
            c.drawCircle(x, cy, 34 * u, p);
            ua.stroke(dwn ? pl.acc : col, 1.6f * u);
            for (int j = 0; j < 2; j++) {
                float o = sd * (j * 16 - 8) * u;
                tri.rewind();
                tri.moveTo(x + o + sd * 12 * u, cy);
                tri.lineTo(x + o - sd * 6 * u, cy - 14 * u);
                tri.lineTo(x + o - sd * 6 * u, cy + 14 * u);
                tri.close();
                c.drawPath(tri, p);
            }
        }
        p.setStyle(android.graphics.Paint.Style.FILL);
        ua.text(c, "sola / sağa kaydır: sonraki · önceki", 640 * u, 660 * u, 14 * u, ua.light, pl.faint, android.graphics.Paint.Align.CENTER);
        ua.back(c, "Müzik", u);
        ua.text(c, "Bluetooth ayarları", 1232 * u, 52 * u, 15 * u, ua.light, art.down == MusicArt.B_PHONE ? pl.acc : pl.dim, android.graphics.Paint.Align.RIGHT);
        c.restore();
        art.hit[MusicArt.B_BACK].set(0, 0, gx + 260 * u, gy + 80 * u);
        art.hit[MusicArt.B_PHONE].set(gx + 1040 * u, 0, w, gy + 80 * u);
        art.hit[MusicArt.B_PLAY].set(gx + 580 * u, gy + cy - 60 * u, gx + 700 * u, gy + cy + 60 * u);
        art.hit[MusicArt.B_PREV].set(gx + 380 * u, gy + cy - 60 * u, gx + 520 * u, gy + cy + 60 * u);
        art.hit[MusicArt.B_NEXT].set(gx + 760 * u, gy + cy - 60 * u, gx + 900 * u, gy + cy + 60 * u);
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            connected = bt.a2dpConnected();
            if (bt.available()) playing = bt.isPlaying();
            view.invalidate();
            view.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        bt.start();
        title = bt.title;
        artist = bt.artist;
        playing = bt.playing;
        bt.query();
        view.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.removeCallbacks(poll);
        bt.release();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        art.release();
    }

    private boolean touch(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = y;
                swiped = false;
                art.down = -1;
                for (int i = 0; i < art.hit.length; i++) if (art.hit[i].contains(x, y)) art.down = i;
                view.invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = x - downX;
                if (!swiped && Math.abs(dx) > view.getWidth() * 0.12f && Math.abs(dx) > Math.abs(y - downY) * 1.5f) {
                    swiped = true;
                    art.down = -1;
                    bt.cmd(dx < 0 ? BtMusic.NEXT : BtMusic.PREV);   // sola kaydır: sonraki
                    view.invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                int d = art.down;
                art.down = -1;
                view.invalidate();
                if (swiped || d < 0 || !art.hit[d].contains(x, y)) return true;
                press(d);
                return true;
            case MotionEvent.ACTION_CANCEL:
                art.down = -1;
                view.invalidate();
                return true;
        }
        return true;
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        BtSource.foreground(this, focused);
    }

    private void press(int id) {
        switch (id) {
            case MusicArt.B_PREV: bt.cmd(BtMusic.PREV); break;
            case MusicArt.B_NEXT: bt.cmd(BtMusic.NEXT); break;
            case MusicArt.B_PLAY:
                bt.cmd(playing ? BtMusic.PAUSE : BtMusic.PLAY);
                break;
            case MusicArt.B_BACK: finish(); break;
            case MusicArt.B_PHONE:
                Intent i = getPackageManager().getLaunchIntentForPackage(MusicCard.BT_PKG);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(i, Apps.fullscreen());
                    } catch (Throwable t) {
                        startActivity(i);
                    }
                }
                break;
        }
        view.invalidate();
    }

    /** Modül kapak resmi gönderiyorsa (dosya yolu ya da content://) arka planda, ekrandaki boyuta küçültülerek yükle. */
    private void loadCover(final String uri) {
        if (uri == null || uri.equals(artUri)) return;
        artUri = uri;
        final int target = Math.round(420 * getResources().getDisplayMetrics().density);
        Bg.run(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                try {
                    android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    decode(uri, o);
                    int s = 1;
                    while (o.outWidth / (s * 2) >= target && o.outHeight / (s * 2) >= target) s *= 2;
                    o = new android.graphics.BitmapFactory.Options();
                    o.inSampleSize = s;
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    b = decode(uri, o);
                } catch (Throwable t) {
                    RxLog.w(t);
                }
                final Bitmap fb = b;
                view.post(new Runnable() {
                    @Override
                    public void run() {
                        if (uri.equals(artUri)) {
                            cover = fb;
                            view.invalidate();
                        }
                    }
                });
            }
        });
    }

    private Bitmap decode(String uri, android.graphics.BitmapFactory.Options o) throws java.io.IOException {
        if (uri.startsWith("content:") || uri.startsWith("file:")) {
            try (java.io.InputStream in = getContentResolver().openInputStream(android.net.Uri.parse(uri))) {
                return android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
        }
        return android.graphics.BitmapFactory.decodeFile(uri, o);
    }
}
