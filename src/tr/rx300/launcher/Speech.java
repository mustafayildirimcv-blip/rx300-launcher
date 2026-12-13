package tr.rx300.launcher;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

import static tr.rx300.launcher.SpeechQueue.Stage;

/** Türkçe TTS dosyası uygulamanın tek oynatıcısında çalınır. */
final class Speech {
    interface Done {
        void run(boolean completed);
    }

    private static final Locale TURKISH = new Locale("tr", "TR");
    private static final long RETRY_MS = 5000;
    private static Speech inst;

    static synchronized Speech get(Context context) {
        if (inst == null) inst = new Speech(context.getApplicationContext());
        return inst;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SpeechQueue queue = new SpeechQueue();
    private final HashMap<Long, Done> callbacks = new HashMap<>();
    static final String MEDIA_OUTPUT = "speech_media_output";

    private TextToSpeech tts;
    private boolean initializing, ready, warnOnFailure, webTtsFallback;
    private long retryAt;
    private int engineGeneration;
    private Runnable initTimeout, timeout;
    private MediaPlayer player;
    private File wave;
    private android.media.AudioFocusRequest focusReq;
    private final AudioManager.OnAudioFocusChangeListener focusL = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) { }
    };
    private String engineInfo = "başlamadı";
    String last = "henüz konuşmadı";

    private Speech(Context context) {
        app = context;
    }

    String engineInfo() {
        return engineInfo;
    }

    boolean busy() {
        return queue.busy();
    }

    void warm() {
        if (!ready) {
            warnOnFailure = true;
            ensureEngine();
        }
    }

    void say(String text, boolean nav, Done done) {
        if (text == null || text.trim().isEmpty()) {
            notifyDone(done, false);
            return;
        }
        SpeechQueue.Job job = queue.submit(text, nav, SystemClock.elapsedRealtime());
        if (job == null) {
            BtSource.record(app, "konuşma: tekrar veya dolu sıra, istek atlandı");
            notifyDone(done, false);
            return;
        }
        if (done != null) callbacks.put(job.id, done);
        pump();
    }

    void startListening() {
        queue.setListening(true);
        SpeechQueue.Job active = queue.active();
        if (active != null) finish(active.id, "mikrofon açıldı");
    }

    void endListening() {
        queue.setListening(false);
        pump();
    }

    void clearNavigation() {
        Iterator<SpeechQueue.Job> pending = queue.pendingNavigation();
        while (pending.hasNext()) {
            SpeechQueue.Job job = pending.next();
            pending.remove();
            final Done done = callbacks.remove(job.id);
            if (done != null) main.post(new Runnable() {
                @Override public void run() {
                    notifyDone(done, false);
                }
            });
        }
        SpeechQueue.Job active = queue.active();
        if (active != null && active.nav) finish(active.id, "rota kapandı");
    }

    private void pump() {
        SpeechQueue.Job job = queue.take();
        if (job == null) return;
        if (SpeechQueue.expired(job, SystemClock.elapsedRealtime())) {
            finish(job.id, "sırada zaman aşımı");
        } else if (ready) {
            synthesize(job);
        } else if (!ensureEngine()) {
            long wait = retryAt - SystemClock.elapsedRealtime();
            if (wait > 0 && wait <= 6000) {
                main.postDelayed(new Runnable() {
                    @Override public void run() {
                        SpeechQueue.Job a = queue.active();
                        if (a != null && queue.at(a.id, Stage.ENGINE)) {
                            if (ready) synthesize(a);
                            else if (!ensureEngine()) finish(a.id, engineInfo);
                        }
                    }
                }, wait + 50);
            } else {
                finish(job.id, engineInfo);
            }
        }
    }

    private boolean ensureEngine() {
        if (ready || initializing) return true;
        if (SystemClock.elapsedRealtime() < retryAt) return false;
        initializing = true;
        engineInfo = "başlatılıyor";
        final int generation = ++engineGeneration;
        initTimeout = new Runnable() {
            @Override
            public void run() {
                failEngine(generation, "konuşma motoru açılış zaman aşımı");
            }
        };
        main.postDelayed(initTimeout, 8000);
        try {
            tts = new TextToSpeech(app, new TextToSpeech.OnInitListener() {
                @Override
                public void onInit(final int status) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            onEngineReady(generation, status);
                        }
                    });
                }
            });
        } catch (RuntimeException e) {
            failEngine(generation, "motor başlatılamadı: " + e.getClass().getSimpleName());
        }
        return initializing || ready;
    }

    private void onEngineReady(int generation, int status) {
        if (generation != engineGeneration || !initializing) return;
        if (status != TextToSpeech.SUCCESS) {
            failEngine(generation, "konuşma motoru açılamadı (" + status + ")");
            return;
        }
        try {
            tts.setLanguage(TURKISH);
            Voice voice = tts.getVoice();
            if (!offlineTurkish(voice)) {
                Set<Voice> voices = tts.getVoices();
                if (voices != null) for (Voice candidate : voices) {
                    if (offlineTurkish(candidate) && tts.setVoice(candidate) == TextToSpeech.SUCCESS) {
                        voice = candidate;
                        break;
                    }
                }
            }
            if (tts.isLanguageAvailable(TURKISH) < TextToSpeech.LANG_AVAILABLE) {
                failEngine(generation, "Türkçe TTS sesi yüklü değil");
                return;
            }
            if (tts.setOnUtteranceProgressListener(listener) != TextToSpeech.SUCCESS) {
                failEngine(generation, "motor olayları dinlenemedi");
                return;
            }
            main.removeCallbacks(initTimeout);
            initializing = false;
            ready = true;
            engineInfo = tts.getDefaultEngine() + " · Türkçe hazır";
            warnOnFailure = false;
            BtSource.record(app, engineInfo);
            SpeechQueue.Job job = queue.active();
            if (job != null && queue.at(job.id, Stage.ENGINE)) synthesize(job);
        } catch (RuntimeException e) {
            failEngine(generation, "Türkçe ses başlatılamadı: " + e.getClass().getSimpleName());
        }
    }

    private static boolean offlineTurkish(Voice voice) {
        if (voice == null || voice.getLocale() == null) return false;
        String lang = voice.getLocale().getLanguage();
        return ("tr".equals(lang) || "tur".equals(lang))
                && !voice.isNetworkConnectionRequired()
                && (voice.getFeatures() == null || !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED));
    }

    private void failEngine(int generation, String detail) {
        if (generation != engineGeneration) return;
        ++engineGeneration;
        main.removeCallbacks(initTimeout);
        initializing = false;
        closeEngine();
        // Sistemde yerel TTS motoru yoksa (status=-1) online Turkce TTS fallback'e gec
        webTtsFallback = true;
        ready = true;
        warnOnFailure = false;
        engineInfo = "online Türkçe TTS (" + detail + ")";
        BtSource.record(app, engineInfo);
        SpeechQueue.Job job = queue.active();
        if (job != null && queue.at(job.id, Stage.ENGINE)) synthesize(job);
    }

    private void closeEngine() {
        TextToSpeech old = tts;
        tts = null;
        ready = false;
        if (old == null) return;
        try {
            old.shutdown();
        } catch (RuntimeException e) {
            RxLog.w(e);
        }
    }

    private final UtteranceProgressListener listener = new UtteranceProgressListener() {
        @Override public void onStart(String id) { }

        @Override
        public void onDone(String id) {
            synthesisResult(id, null);
        }

        @Override
        public void onError(String id) {
            synthesisResult(id, "TTS dosyası üretilemedi");
        }

        @Override
        public void onError(String id, int code) {
            synthesisResult(id, "TTS hatası " + code);
        }
    };

    private void synthesisResult(final String id, final String error) {
        main.post(new Runnable() {
            @Override
            public void run() {
                SpeechQueue.Job job = queue.active();
                if (job == null || !Long.toString(job.id).equals(id) || !queue.at(job.id, Stage.SYNTHESIS)) return;
                if (error == null) prepare(job);
                else finish(job.id, error);
            }
        });
    }

    private void synthesize(final SpeechQueue.Job job) {
        if (!queue.advance(job.id, Stage.ENGINE, Stage.SYNTHESIS)) return;
        if (webTtsFallback || tts == null) {
            synthesizeWeb(job);
            return;
        }
        try {
            wave = File.createTempFile("rx-speech-", ".wav", app.getCacheDir());
            if (tts.synthesizeToFile(job.text, new Bundle(), wave, Long.toString(job.id)) != TextToSpeech.SUCCESS) {
                finish(job.id, "TTS dosya isteği reddedildi");
                return;
            }
            deadline(job.id, Stage.SYNTHESIS, 8000, "TTS zaman aşımı");
        } catch (IOException | RuntimeException e) {
            finish(job.id, "TTS dosya hatası: " + e.getClass().getSimpleName());
        }
    }

    private void synthesizeWeb(final SpeechQueue.Job job) {
        deadline(job.id, Stage.SYNTHESIS, 9000, "Online TTS zaman aşımı");
        Bg.run(new Runnable() {
            @Override
            public void run() {
                java.net.HttpURLConnection conn = null;
                try {
                    String q = java.net.URLEncoder.encode(job.text, "UTF-8");
                    String u = "https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=tr&q=" + q;
                    conn = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
                    conn.setConnectTimeout(4000);
                    conn.setReadTimeout(6000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                    conn.setRequestProperty("Connection", "close");
                    int code = conn.getResponseCode();
                    if (code != 200) {
                        synthesisResult(Long.toString(job.id), "Online TTS HTTP " + code);
                        return;
                    }
                    File tmp = File.createTempFile("rx-speech-", ".mp3", app.getCacheDir());
                    try (java.io.InputStream in = conn.getInputStream();
                         java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    wave = tmp;
                    synthesisResult(Long.toString(job.id), null);
                } catch (Throwable t) {
                    synthesisResult(Long.toString(job.id), "Online TTS hata: " + t.getClass().getSimpleName());
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        });
    }

    private void prepare(final SpeechQueue.Job job) {
        if (!queue.advance(job.id, Stage.SYNTHESIS, Stage.PREPARING)) return;
        try {
            if (wave == null || wave.length() <= 44) {
                finish(job.id, "TTS boş ses dosyası üretti");
                return;
            }
            player = new MediaPlayer();
            int usage = app.getSharedPreferences("rx", 0).getBoolean(MEDIA_OUTPUT, true)
                    ? AudioAttributes.USAGE_MEDIA : AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE;
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            BtSource.record(app, "ses yönü #" + job.id + " · " + (usage == AudioAttributes.USAGE_MEDIA ? "medya" : "navigasyon"));
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    play(job, mp);
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    if (queue.at(job.id, Stage.PLAYING)) finish(job.id, null);
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                    finish(job.id, "oynatıcı hatası " + what + "/" + extra);
                    return true;
                }
            });
            player.setDataSource(wave.getAbsolutePath());
            deadline(job.id, Stage.PREPARING, 4000, "oynatıcı hazırlanamadı");
            player.prepareAsync();
        } catch (IOException | RuntimeException e) {
            finish(job.id, "oynatıcı hazırlanamadı: " + e.getClass().getSimpleName());
        }
    }

    private void play(SpeechQueue.Job job, MediaPlayer mp) {
        if (!queue.advance(job.id, Stage.PREPARING, Stage.PLAYING)) return;
        try {
            int duration = mp.getDuration();
            if (duration <= 0) {
                finish(job.id, "TTS ses süresi sıfır");
                return;
            }
            AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            requestFocus(audio);
            mp.setVolume(1.0f, 1.0f);
            mp.start();
            int volume = -1;
            if (audio != null) {
                try {
                    volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                } catch (RuntimeException e) {
                    RxLog.w(e);
                }
            }
            last = "çalıyor #" + job.id + " · " + kind(job);
            BtSource.record(app, last + " · " + duration + " ms · medya seviyesi " + volume);
            deadline(job.id, Stage.PLAYING, duration + 3000L, "oynatma zaman aşımı");
        } catch (RuntimeException e) {
            finish(job.id, "oynatma hatası: " + e.getClass().getSimpleName());
        }
    }

    private void deadline(final long id, final Stage stage, long delay, final String reason) {
        if (timeout != null) main.removeCallbacks(timeout);
        timeout = new Runnable() {
            @Override public void run() {
                if (queue.at(id, stage)) finish(id, reason);
            }
        };
        main.postDelayed(timeout, delay);
    }

    private static String kind(SpeechQueue.Job job) {
        return job.nav ? "rota" : "geri bildirim";
    }

    private void finish(long id, String error) {
        SpeechQueue.Job job = queue.active();
        if (!queue.finish(id)) return;
        if (timeout != null) main.removeCallbacks(timeout);
        timeout = null;
        if (job.stage == Stage.SYNTHESIS && tts != null) {
            try {
                tts.stop();
            } catch (RuntimeException e) {
                RxLog.w(e);
            }
        }
        if (job.stage == Stage.SYNTHESIS && error != null && !"mikrofon açıldı".equals(error) && !"rota kapandı".equals(error)) {
            closeEngine();
            engineInfo = "motor yeniden açılacak · " + error;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        abandonFocus();
        if (wave != null) {
            wave.delete();
            wave = null;
        }
        last = (error == null ? "oynatıcı tamamladı" : "söylenemedi") + " #" + id + " · " + kind(job)
                + (error == null ? "" : " · " + job.stage + ": " + error);
        BtSource.record(app, last);
        notifyDone(callbacks.remove(id), error == null);
        pump();
    }

    private void requestFocus(AudioManager audio) {
        RadioService.duck(true);
        if (audio == null) return;
        try {
            int usage = app.getSharedPreferences("rx", 0).getBoolean(MEDIA_OUTPUT, true)
                    ? AudioAttributes.USAGE_MEDIA : AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE;
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                focusReq = new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setOnAudioFocusChangeListener(focusL)
                        .build();
                audio.requestAudioFocus(focusReq);
            } else {
                audio.requestAudioFocus(focusL, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            }
        } catch (RuntimeException e) {
            RxLog.w(e);
        }
    }

    private void abandonFocus() {
        RadioService.duck(false);
        try {
            AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return;
            if (android.os.Build.VERSION.SDK_INT >= 26 && focusReq != null) {
                audio.abandonAudioFocusRequest(focusReq);
                focusReq = null;
            } else {
                audio.abandonAudioFocus(focusL);
            }
        } catch (RuntimeException e) {
            RxLog.w(e);
        }
    }

    private static void notifyDone(Done done, boolean completed) {
        if (done == null) return;
        try {
            done.run(completed);
        } catch (RuntimeException e) {
            RxLog.w(e);
        }
    }
}
