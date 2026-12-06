package tr.rx300.launcher;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.File;
import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Uygulamanın bütün sesli çıktısı (v140, baştan yazıldı).
 *
 * Neden böyle:
 *  - Eskiden konuşmayı Google konuşma motoru kendi sürecinde çalıyordu. Ünite navigasyon sesini müziğin
 *    üstüne karıştırırken sesi çalan uygulamaya bakıyor; ayarlı navigasyon uygulaması bizim paketimiz,
 *    sesi çalan ise motorun paketiydi. Artık motor sesi önce dosyaya yazıyor, dosyayı biz kendi
 *    sürecimizde "navigasyon yönlendirmesi" türünde çalıyoruz.
 *  - BT müziği anons için duraklatmak kaldırıldı: konuşma duyulmadığında müzik boşuna kesiliyordu.
 *    Karıştırma çalışırsa ünite müziği kendisi kısar.
 *  - Sıra tek: anonslar ve cevaplar üst üste binmez, biri bitmeden diğeri başlamaz.
 *  - Her konuşma kayda yazılır (RXSES): o anki ses kaynağı, odak sonucu, başladı/bitti/hata. Bir çalışıp
 *    bir çalışmamanın sebebi buradan görülür.
 */
final class Speech {
    interface Done {
        void run();
    }

    private static Speech inst;

    static synchronized Speech get(Context c) {
        if (inst == null) inst = new Speech(c.getApplicationContext());
        return inst;
    }

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final AudioManager am;
    private final AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();

    private TextToSpeech tts;
    private int engine = -2;            // -2 başlamadı, -1 başlatılıyor, 0 hazır, >0 hata kodu
    private String engineInfo = "başlamadı";
    private final ArrayDeque<Item> queue = new ArrayDeque<>();
    private Item cur;
    private MediaPlayer player;
    private AudioFocusRequest focus;
    private int seq;

    /** Son durum (Performans sayfası / tanılama için). */
    volatile String last = "henüz konuşmadı";

    private static final class Item {
        final String text;
        final boolean nav;
        final Done done;
        final int id;
        File file;

        Item(String text, boolean nav, Done done, int id) {
            this.text = text;
            this.nav = nav;
            this.done = done;
            this.id = id;
        }
    }

    private Speech(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    }

    /** Konuşma motoru ve dil durumu (kısa metin). */
    String engineInfo() {
        return engineInfo;
    }

    /**
     * Söyle. queue=false: sıradaki her şeyi ve çalanı kes (yeni komut cevabı), true: arkaya ekle.
     */
    void say(String text, boolean queueIt, boolean nav, Done done) {
        if (text == null || text.trim().isEmpty()) {
            if (done != null) done.run();
            return;
        }
        if (!queueIt) stopAll();
        queue.add(new Item(text, nav, done, ++seq));
        ensureEngine();
        if (cur == null) next();
    }

    /** Motoru önceden aç; açılamazsa bir kez ekranda uyar (eskiden sessizce susuyordu). */
    void warm(final Context ui) {
        ensureEngine();
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (engine > 0) android.widget.Toast.makeText(ui, "Sesli cevap yok: " + engineInfo, android.widget.Toast.LENGTH_LONG).show();
            }
        }, 6000);
    }

    void stopAll() {
        queue.clear();
        h.removeCallbacksAndMessages(null);
        if (cur != null) {
            Item c = cur;
            cur = null;
            if (tts != null && engine == 0) tts.stop();
            releasePlayer();
            abandon();
            deleteFile(c);
        }
    }

    void shutdown() {
        stopAll();
        if (tts != null) tts.shutdown();
        tts = null;
        engine = -2;
    }

    // ---------------------------------------------------------------- motor

    private void ensureEngine() {
        if (engine != -2) return;
        engine = -1;
        engineInfo = "başlatılıyor";
        try {
            tts = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
                @Override
                public void onInit(int status) {
                    if (status != TextToSpeech.SUCCESS) {
                        engine = 1;
                        engineInfo = "konuşma motoru yok ya da açılmadı (" + status + ")";
                        android.util.Log.w("RXSES", engineInfo);
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                failAll();
                            }
                        });
                        return;
                    }
                    int lang = tts.setLanguage(new Locale("tr", "TR"));
                    String eng = tts.getDefaultEngine();
                    if (lang < 0) {
                        engineInfo = eng + ": Türkçe ses yok (" + lang + ")";
                        android.util.Log.w("RXSES", engineInfo);
                    } else engineInfo = eng + " · Türkçe hazır";
                    tts.setOnUtteranceProgressListener(listener);
                    engine = 0;
                    android.util.Log.i("RXSES", "konuşma motoru: " + engineInfo);
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            if (cur == null) next();
                            else synth(cur);
                        }
                    });
                }
            });
        } catch (Throwable t) {
            engine = 2;
            engineInfo = "konuşma motoru hatası: " + t;
            RxLog.w(t);
        }
    }

    private final UtteranceProgressListener listener = new UtteranceProgressListener() {
        @Override
        public void onStart(String u) {
        }

        @Override
        public void onDone(final String u) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    if (cur != null && u.equals("rx" + cur.id)) play(cur);
                }
            });
        }

        @Override
        public void onError(final String u) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    if (cur != null && u.equals("rx" + cur.id)) finish(cur, "dosyaya yazılamadı");
                }
            });
        }
    };

    // ---------------------------------------------------------------- sıra

    private void next() {
        if (cur != null) return;
        cur = queue.poll();
        if (cur == null) return;
        if (engine == 0) synth(cur);
        else if (engine > 0) finish(cur, engineInfo);
        // engine == -1: hazır olunca synth
    }

    private void synth(final Item it) {
        try {
            File dir = new File(ctx.getCacheDir(), "ses");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            it.file = new File(dir, "s" + it.id + ".wav");
            int r = tts.synthesizeToFile(it.text, new Bundle(), it.file, "rx" + it.id);
            if (r != TextToSpeech.SUCCESS) {
                finish(it, "motor dosya istemini reddetti (" + r + ")");
                return;
            }
            // emniyet: motor hiç "bitti" demezse
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (cur == it && player == null) finish(it, "motor zaman aşımı");
                }
            }, 8000 + it.text.length() * 60L);
        } catch (Throwable t) {
            RxLog.w(t);
            finish(it, "dosyaya yazma hatası");
        }
    }

    private void play(final Item it) {
        int src = setting("mcu_current_source");
        int arm = setting("nwd_arm_volume_type");
        int f = requestFocus();
        try {
            releasePlayer();
            MediaPlayer mp = new MediaPlayer();
            player = mp;
            mp.setAudioAttributes(attrs);
            mp.setDataSource(it.file.getAbsolutePath());
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    if (cur == it) finish(it, null);
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer m, int what, int extra) {
                    if (cur == it) finish(it, "oynatıcı hatası " + what + "/" + extra);
                    return true;
                }
            });
            mp.prepare();
            final int ms = mp.getDuration();
            mp.start();
            last = "konuşuyor: “" + it.text + "” · kaynak " + src + " · odak " + focusName(f);
            android.util.Log.i("RXSES", "konuş" + (it.nav ? " (yön)" : "") + ": “" + it.text + "” süre " + ms
                    + " ms · kaynak " + src + " · arm " + arm + " · odak " + focusName(f));
            // emniyet: oynatıcı bitti demezse
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (cur == it) finish(it, "oynatıcı zaman aşımı");
                }
            }, Math.max(ms, 500) + 3000);
        } catch (Throwable t) {
            RxLog.w(t);
            finish(it, "oynatılamadı: " + t.getClass().getSimpleName());
        }
    }

    private void finish(Item it, String err) {
        if (cur != it) return;
        cur = null;
        releasePlayer();
        abandon();
        deleteFile(it);
        if (err != null) {
            last = "söylenemedi: “" + it.text + "” · " + err;
            android.util.Log.w("RXSES", last);
        } else android.util.Log.i("RXSES", "bitti: “" + it.text + "”");
        if (it.done != null) {
            try {
                it.done.run();
            } catch (Throwable t) {
                RxLog.w(t);
            }
        }
        next();
    }

    private void failAll() {
        if (cur != null) finish(cur, engineInfo);
        while (!queue.isEmpty()) {
            cur = queue.poll();
            finish(cur, engineInfo);
        }
    }

    private void releasePlayer() {
        MediaPlayer p = player;
        player = null;
        if (p != null) {
            try {
                p.release();
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
        }
    }

    private static void deleteFile(Item it) {
        if (it != null && it.file != null) {
            //noinspection ResultOfMethodCallIgnored
            it.file.delete();
        }
    }

    // ---------------------------------------------------------------- ses odağı

    private int requestFocus() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attrs)
                        .setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                            @Override
                            public void onAudioFocusChange(int c) {
                            }
                        })
                        .build();
                return am.requestAudioFocus(focus);
            }
        } catch (Throwable t) {
            RxLog.w(t);
        }
        return -1;
    }

    private void abandon() {
        try {
            if (focus != null && android.os.Build.VERSION.SDK_INT >= 26) am.abandonAudioFocusRequest(focus);
        } catch (Throwable t) {
            RxLog.w(t);
        }
        focus = null;
    }

    private static String focusName(int f) {
        return f == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ? "verildi" : f == AudioManager.AUDIOFOCUS_REQUEST_FAILED ? "reddedildi"
                : f == 2 ? "ertelendi" : "?";
    }

    int setting(String key) {
        try {
            return android.provider.Settings.System.getInt(ctx.getContentResolver(), key, -1);
        } catch (Throwable t) {
            return -1;
        }
    }
}
