package tr.rx300.launcher;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

/**
 * Video açılış (res/raw/ufuk_intro_video.mp4, 1280×720 H.264, donanım çözücüyle).
 * Siyah zemin üstünde oynar, sona doğru ana ekrana erir (TextureView olduğu için saydamlık çalışır).
 * Dokununca geçilir. Video yoksa ya da açılamazsa hemen fotoğraflı açılışa (UfukIntro) döner.
 */
final class UfukVideoIntro extends FrameLayout implements TextureView.SurfaceTextureListener {
    private static final long FADE_MS = 600;

    private final TextureView tv;
    private MediaPlayer mp;
    private Surface surface;
    private boolean done;

    static boolean available(Context c) {
        return c.getResources().getIdentifier("ufuk_intro_video", "raw", c.getPackageName()) != 0;
    }

    UfukVideoIntro(Context c) {
        super(c);
        setBackgroundColor(0xFF000000);
        setClickable(true);
        tv = new TextureView(c);
        tv.setSurfaceTextureListener(this);
        tv.setAlpha(0f);          // ilk kare gelene kadar siyah kalsın
        addView(tv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        // güvenlik: video bir sebeple bitmezse 12 sn sonra kapat
        postDelayed(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }, 12000);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) fadeOut();
        return true;
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        fit(w, h);
        try {
            int id = getResources().getIdentifier("ufuk_intro_video", "raw", getContext().getPackageName());
            surface = new Surface(st);
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            mp.setDataSource(getContext(), Uri.parse("android.resource://" + getContext().getPackageName() + "/" + id));
            mp.setSurface(surface);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer p) {
                    if (done) return;
                    requestAudio();
                    p.start();
                    long left = Math.max(0, p.getDuration() - FADE_MS);
                    postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            fadeOut();
                        }
                    }, left);
                }
            });
            mp.setOnInfoListener(new MediaPlayer.OnInfoListener() {
                @Override
                public boolean onInfo(MediaPlayer p, int what, int extra) {
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) tv.setAlpha(1f);
                    return false;
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer p) {
                    fadeOut();
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer p, int what, int extra) {
                    RxLog.w(new RuntimeException("açılış videosu: " + what + "/" + extra));
                    fallback();
                    return true;
                }
            });
            mp.prepareAsync();
        } catch (Throwable t) {
            RxLog.w(t);
            fallback();
        }
    }

    /** Video oynatılamadı: fotoğraflı açılışa geç. */
    private void fallback() {
        if (done) return;
        done = true;
        release();
        ViewParent vp = getParent();
        if (vp instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) vp;
            int i = g.indexOfChild(this);
            g.removeView(this);
            g.addView(new UfukIntro(getContext()), i, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
    }

    private boolean fading;

    private void fadeOut() {
        if (done || fading) return;
        fading = true;
        animate().alpha(0f).setDuration(FADE_MS).withEndAction(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }).start();
        if (mp != null) {
            // ses de yumuşakça kısılsın
            final long t0 = android.os.SystemClock.uptimeMillis();
            post(new Runnable() {
                @Override
                public void run() {
                    if (mp == null) return;
                    float k = 1f - Math.min(1f, (android.os.SystemClock.uptimeMillis() - t0) / (float) FADE_MS);
                    try {
                        mp.setVolume(k, k);
                    } catch (Throwable ignored) {
                    }
                    if (k > 0) postDelayed(this, 40);
                }
            });
        }
    }

    void finish() {
        if (done) return;
        done = true;
        release();
        ViewParent vp = getParent();
        if (vp instanceof ViewGroup) ((ViewGroup) vp).removeView(this);
    }

    // açılış sesi çalarken radyo/müzik kısılsın (geçici, kısarak), bitince geri bırakılır
    private Object focusReq;

    private void requestAudio() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 26) return;
            android.media.AudioManager am = (android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            android.media.AudioFocusRequest r = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()).build();
            if (am != null) am.requestAudioFocus(r);
            focusReq = r;
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    private void abandonFocus() {
        try {
            if (focusReq == null || android.os.Build.VERSION.SDK_INT < 26) return;
            android.media.AudioManager am = (android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocusRequest((android.media.AudioFocusRequest) focusReq);
        } catch (Throwable t) {
            RxLog.w(t);
        } finally {
            focusReq = null;
        }
    }

    private void release() {
        abandonFocus();
        if (mp != null) {
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
            mp = null;
        }
        if (surface != null) {
            surface.release();
            surface = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        release();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
        fit(w, h);
    }

    /** 16:9 oranını koru (ekranda sistem çubukları varsa ezilmesin, kenarda siyah kalsın). */
    private void fit(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float sx = 1, sy = 1;
        if (w / (float) h > 16f / 9f) sx = (h * 16f / 9f) / w;
        else sy = (w * 9f / 16f) / h;
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(sx, sy, w / 2f, h / 2f);
        tv.setTransform(m);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        release();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
    }
}
