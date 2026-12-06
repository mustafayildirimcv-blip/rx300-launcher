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
                art.draw(c, getWidth(), getHeight(), title, artist, st, SystemClock.uptimeMillis(), cover);
                if (playing && isShown()) postInvalidateDelayed(80);   // dalga ve eşitleyici (12 kare/sn yeter)
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                return touch(e);
            }
        };
        setContentView(view);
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

    private void press(int id) {
        switch (id) {
            case MusicArt.B_PREV: BtSource.onUserPlay(this); bt.cmd(BtMusic.PREV); break;
            case MusicArt.B_NEXT: BtSource.onUserPlay(this); bt.cmd(BtMusic.NEXT); break;
            case MusicArt.B_PLAY:
                if (!playing) BtSource.onUserPlay(this);
                bt.cmd(playing ? BtMusic.PAUSE : BtMusic.PLAY);
                playing = !playing;      // yayın gelene kadar hemen göster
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
