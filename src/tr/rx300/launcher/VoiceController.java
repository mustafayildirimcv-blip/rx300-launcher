package tr.rx300.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;
import java.util.List;
import java.util.Locale;

/** MainActivity'den ayrıldı (davranış aynı). */
final class VoiceController {
    MicOverlay mic;

    final MainActivity a;

    VoiceController(MainActivity a) {
        this.a = a;
    }

    // ---------------------------------------------------------------- sesli komut
    android.speech.SpeechRecognizer recog;
    android.speech.tts.TextToSpeech tts;
    private boolean ttsOk;

    /** Komut çalışırken true: say() yazıyı ortadaki mikrofonda ✓ ile gösterir (Toast yerine). */
    private boolean confirming;
    private boolean confirmed;
    private android.media.ToneGenerator tone;

    /** Kısa onay sesi (ses motoru olmasa da duyulur). */
    private void beep(boolean ok) {
        try {
            if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 85);
            tone.startTone(ok ? android.media.ToneGenerator.TONE_PROP_ACK : android.media.ToneGenerator.TONE_PROP_NACK, ok ? 180 : 300);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    void say(String text) {
        boolean queue = false;
        if (confirming && mic != null) {
            mic.result(text, true);
            confirmed = true;
            queue = true;              // önce söylediğin tekrar edilir, cevap arkasından
        } else if (mic != null && mic.isShown()) {
            mic.result(text, false);
        } else {
            Toast.makeText(a, text, Toast.LENGTH_SHORT).show();
        }
        if (queue && text.equalsIgnoreCase(echoed)) return;
        speak(text, queue);
    }

    /** Son tekrar edilen söz (cevap aynıysa iki kez söylenmesin). */
    private String echoed = "";

    /** Sadece sesli söyle (ekranda yazı yok): navigasyon yönergeleri. */
    void speak(String text) {
        speak(text, false);
    }

    /** Navigasyon anonsu: BT müzik anons süresince duraklar, diğer oynatıcılar kısılır. */
    void speakNav(String text) {
        if (a.music != null) a.music.pauseForAnnounce();
        try {
            android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
            am.requestAudioFocus(navFocus, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
        } catch (Throwable t) {
            RxLog.w(t);
        }
        navSpeaking = true;
        speak(text, true, "nav" + (++navSeq));
        // emniyet: konuşma motoru "bitti" demezse
        a.handler.removeCallbacks(navDone);
        a.handler.postDelayed(navDone, 1500 + text.length() * 90L);
    }

    private boolean navSpeaking;
    private volatile int navSeq;
    private final android.media.AudioManager.OnAudioFocusChangeListener navFocus = new android.media.AudioManager.OnAudioFocusChangeListener() {
        @Override
        public void onAudioFocusChange(int f) {
        }
    };

    private final Runnable navDone = new Runnable() {
        @Override
        public void run() {
            if (!navSpeaking) return;
            navSpeaking = false;
            a.handler.removeCallbacks(this);
            try {
                ((android.media.AudioManager) a.getSystemService(Context.AUDIO_SERVICE)).abandonAudioFocus(navFocus);
            } catch (Throwable t) {
                RxLog.w(t);
            }
            if (a.music != null) a.music.resumeAfterAnnounce();
        }
    };

    private void speak(String text, final boolean queue) {
        speak(text, queue, "rx");
    }

    private void speak(String text, final boolean queue, final String id) {
        if (tts == null) {
            final String first = text;
            tts = new android.speech.tts.TextToSpeech(a.getApplicationContext(), new android.speech.tts.TextToSpeech.OnInitListener() {
                @Override
                public void onInit(int status) {
                    ttsOk = status == android.speech.tts.TextToSpeech.SUCCESS;
                    if (ttsOk) {
                        tts.setLanguage(new java.util.Locale("tr", "TR"));
                        tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                            @Override
                            public void onStart(String u) {
                            }

                            @Override
                            public void onDone(String u) {
                                if (("nav" + navSeq).equals(u)) a.handler.postDelayed(navDone, 400);   // son anons bitti
                            }

                            @Override
                            public void onError(String u) {
                                if (("nav" + navSeq).equals(u)) a.handler.post(navDone);
                            }
                        });
                        tts.speak(first, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, id);
                    }
                }
            });
            return;
        }
        if (ttsOk) tts.speak(text, queue ? android.speech.tts.TextToSpeech.QUEUE_ADD : android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, id);
    }

    // ---------------------------------------------------------------- "Kaptan" ile uyanma
    private final Runnable resumeWake = new Runnable() {
        @Override
        public void run() {
            OfflineVoice.get(a).resumeWake();
        }
    };

    /**
     * Uyandırma kelimesiyle sürekli dinleme. Kapalı (v133, kullanıcı isteği): mikrofon yalnız
     * direksiyondaki ses tuşuyla ya da ekrandaki mikrofonla açılır. Kod duruyor; açmak için true.
     */
    static final boolean WAKE_ENABLED = false;

    /** Arka planda "Kaptan" dinlemeyi başlatır. false: kapalı ya da mümkün değil. */
    boolean startWake() {
        if (!WAKE_ENABLED || !a.prefs.getBoolean("wake", true)) return false;
        if (a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        final OfflineVoice ov = OfflineVoice.get(a);
        if (!ov.available()) return false;
        MicOverlay.wakeOn = true;
        ov.startWake(new OfflineVoice.WakeCb() {
            @Override
            public void onWake() {
                try {
                    if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 85);
                    tone.startTone(android.media.ToneGenerator.TONE_PROP_PROMPT, 120);
                } catch (Throwable t) {
                    RxLog.w(t);
                }
                listen();
            }

            @Override
            public void onUnavailable(String why) {
                MicOverlay.wakeOn = false;
                android.util.Log.w("RXSES", why);
                Toast.makeText(a, why + ". Direksiyondaki tuş çalışmaya devam eder.", Toast.LENGTH_LONG).show();
            }
        });
        return true;
    }

    /** Komut bitince (cevap söylendikten sonra) yeniden "Kaptan" dinle. */
    private void resumeWakeLater(long ms) {
        a.handler.removeCallbacks(resumeWake);
        a.handler.postDelayed(resumeWake, ms);
    }

    /** Direksiyondaki sesli komut tuşu: ünite 89 kodlu tuş yayını gönderiyor. */
    static final int WHEEL_VOICE_KEY = 89;
    private long lastWheel;
    final android.content.BroadcastReceiver wheelKey = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            Bundle b = i.getExtras();
            if (b == null) return;
            boolean hit = false;
            StringBuilder dbg = new StringBuilder();
            for (String k : b.keySet()) {
                Object v = b.get(k);
                dbg.append(k).append('=').append(v).append(' ');
                if (v instanceof Integer && (Integer) v == WHEEL_VOICE_KEY) hit = true;
                if (v instanceof Byte && ((Byte) v & 0xFF) == WHEEL_VOICE_KEY) hit = true;
            }
            android.util.Log.i("RXSES", "tuş: " + dbg);
            if (!hit) return;
            long now = System.currentTimeMillis();
            if (now - lastWheel < 150) return;          // aynı basışın kopyası
            // Uzun basış: ünite bunu ayrı bildiriyorsa (uzun basış bayrağı ya da farklı tuş türü) klimayı kapat
            if (longPress(b)) {
                lastWheel = now;
                climateOffByKey("uzun basış");
                return;
            }
            // Çift basış (1,5 sn içinde ikinci kez): dinlemeyi bırak, klimayı kapat.
            // Fan gürültüsünde "kapat" duyulmayabiliyor; tuş her zaman çalışır.
            if (now - lastWheel < 1500) {
                lastWheel = 0;
                climateOffByKey("çift basış");
                return;
            }
            lastWheel = now;
            listen();
        }
    };

    /** Yayında uzun basış izi var mı: adında "long" geçen doğru değer ya da 2 (normal basış) dışında tuş türü. */
    static boolean longPress(Bundle b) {
        for (String k : b.keySet()) {
            Object v = b.get(k);
            String n = k.toLowerCase(java.util.Locale.ROOT);
            if (n.contains("long") && (Boolean.TRUE.equals(v) || Integer.valueOf(1).equals(v))) return true;
            if (n.contains("key_type") && v instanceof Integer && (Integer) v != 2 && (Integer) v != 0) return true;
        }
        return false;
    }

    /** Direksiyon tuşuyla klimayı kapat: dinlemeyi iptal et, kısa onay sesi, klimayı kapat. */
    void climateOffByKey(String how) {
        android.util.Log.i("RXSES", "klima kapat: " + how);
        OfflineVoice.get(a).stop();
        if (recog != null) {
            try {
                recog.cancel();
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
        }
        if (mic != null) mic.result("Klima kapanıyor", true);
        beep(true);
        unduckLater();
        a.macro.run(ClimateMacro.ALL_OFF, new ClimateMacro.Progress() {
            @Override
            public void onStatus(String text, boolean done) {
            }
        });
    }

    // ---- Dinlerken radyoyu sustur. Aracın radyosu ünitenin ses devresinden geçmiyor (sessiz tuşu bile susturmuyor);
    // ünitenin CAN servisi (CanAllInOne, CanSourceManager) araca kaynak komutu gönderiyor:
    //  - ACTION_START_ACTIVITY, extra_package_name == ayarlı navigasyon paketi  → kaynak 32 → radyo susar
    //  - ACTION_CHANGE_SOURCE, extra_source_id (byte) = 14                       → kaynak radyo → radyo geri gelir
    // Sadece o anki kaynak radyoysa (mcu_current_source = 14) yapılır.
    static final int SRC_RADIO = 14;
    private boolean radioMuted;
    private final Runnable unduck = new Runnable() {
        @Override
        public void run() {
            radioDuck(false);
        }
    };

    void radioDuck(boolean on) {
        try {
            if (on) {
                a.handler.removeCallbacks(unduck);
                if (!radioMuted && android.provider.Settings.System.getInt(a.getContentResolver(), "mcu_current_source", -1) == SRC_RADIO) {
                    String nav = android.provider.Settings.System.getString(a.getContentResolver(), "navigation_packagename");
                    if (nav == null || nav.isEmpty()) nav = "none";
                    Intent i = new Intent("com.nwd.action.ACTION_START_ACTIVITY");
                    i.putExtra("extra_package_name", nav);
                    a.sendBroadcast(i);
                    radioMuted = true;
                    android.util.Log.i("RXSES", "radyo susturuldu (CAN kaynak → navigasyon)");
                }
                a.handler.postDelayed(unduck, 15000); // emniyet: ne olursa olsun 15 sn sonra geri aç
            } else if (radioMuted) {
                a.handler.removeCallbacks(unduck);
                radioMuted = false;
                // Bu araç tipinde CAN servisi "kaynak = radyo"yu araca iletmiyor; radyoyu araçta yeniden açan komutu
                // ünitenin radyo ekranı açılırken kendisi gönderiyor. Radyo ekranını kısa aç, sonra ana ekrana dön.
                Intent r = new Intent();
                r.setComponent(new android.content.ComponentName("com.nwd.can.setting", "com.nwd.can.setting.ui.common.fragment.CarRadioActivity"));
                r.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                a.startActivity(r, Apps.fullscreen());
                a.handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        Intent h = new Intent(a, MainActivity.class);
                        h.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                        a.startActivity(h);
                    }
                }, 900);
                android.util.Log.i("RXSES", "radyo geri açıldı (radyo ekranı kısa açıldı)");
            }
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    /** Cevap söylendikten sonra radyoyu geri aç. */
    private void unduckLater() {
        a.handler.removeCallbacks(unduck);
        a.handler.postDelayed(unduck, 5000);
        resumeWakeLater(3500);
    }

    void listen() {
        if (a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 78);
            return;
        }
        if (mic == null) mic = new MicOverlay(a);
        a.handler.removeCallbacks(resumeWake);
        OfflineVoice.get(a).stopWake();   // mikrofonu komut dinlemesine bırak
        radioDuck(true);
        final OfflineVoice ov = OfflineVoice.get(a);
        if (ov.available()) {
            mic.show(ov.ready() ? "Dinliyorum…" : "Hazırlanıyor…");
            if (tts != null && ttsOk) tts.stop();
            ov.listen(new OfflineVoice.Callback() {
                @Override
                public void onStatus(String m) {
                    mic.show(m.startsWith("Dinliyorum") ? "Dinliyorum…" : "Hazırlanıyor…");
                }

                @Override
                public void onText(String t) {
                    android.util.Log.i("RXSES", "vosk: " + t);
                    handleTexts(java.util.Collections.singletonList(t));
                }

                @Override
                public void onFail(String why) {
                    unduckLater();
                    beep(false);
                    say(why);
                }
            });
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(a)) {
            Toast.makeText(a, "Ses tanıma servisi yok", Toast.LENGTH_LONG).show();
            return;
        }
        if (tts != null && ttsOk) tts.stop();
        if (recog == null) {
            recog = android.speech.SpeechRecognizer.createSpeechRecognizer(a);
            recog.setRecognitionListener(new android.speech.RecognitionListener() {
                public void onReadyForSpeech(Bundle b) {
                    mic.show("Dinliyorum…");
                }

                public void onBeginningOfSpeech() {
                }

                public void onRmsChanged(float v) {
                    MicOverlay.level = Math.max(0f, Math.min(1f, v / 10f));
                }

                public void onBufferReceived(byte[] b) {
                }

                public void onEndOfSpeech() {
                }

                public void onError(int e) {
                    unduckLater();
                    beep(false);
                    String m = e == android.speech.SpeechRecognizer.ERROR_NO_MATCH || e == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "Anlayamadım"
                            : e == android.speech.SpeechRecognizer.ERROR_NETWORK || e == android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "İnternet yok"
                            : "Ses tanıma hatası " + e;
                    say(m);
                    android.util.Log.w("RXSES", "hata " + e);
                }

                public void onResults(Bundle b) {
                    java.util.ArrayList<String> r = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    android.util.Log.i("RXSES", "sonuç " + r);
                    handleTexts(r);
                }

                public void onPartialResults(Bundle b) {
                }

                public void onEvent(int t, Bundle b) {
                }
            });
        }
        Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
        i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, a.getPackageName());
        try {
            recog.startListening(i);
        } catch (Throwable t) {
            mic.hide();
            Toast.makeText(a, "Dinleme başlamadı: " + t, Toast.LENGTH_LONG).show();
        }
    }

    /** ZLink'i (CarPlay) tam ekran açar; Bluetooth kapalıysa açar, telefon ZLink ile otomatik bağlanır. */
    void startCarPlay() {
        if (SpeedActivity.current != null) SpeedActivity.current.finish();
        try {
            android.bluetooth.BluetoothAdapter bt = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (bt != null && !bt.isEnabled()) bt.enable();
        } catch (Throwable t) {
            android.util.Log.w("RXSES", "bluetooth", t);
        }
        Intent z = a.getPackageManager().getLaunchIntentForPackage("com.zjinnova.zlink");
        if (z == null) {
            say("ZLink yüklü değil");
            return;
        }
        say("Telefona bağlanıyor");
        z.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            a.startActivity(z, Apps.fullscreen());
        } catch (Throwable t) {
            a.startActivity(z);
        }
    }

    private void handleTexts(java.util.List<String> r) {
        unduckLater();
        if (r != null) for (String t : r) {
            VoiceCmd c = VoiceCmd.parse(t);
            if (c != null) {
                beep(true);
                // söylediğini tekrar et, sonra komutu çalıştır
                echoed = t.trim();
                if (mic != null) mic.heard(echoed);
                speak(echoed, false);
                confirming = true;
                confirmed = false;
                try {
                    run(c);
                } finally {
                    confirming = false;
                }
                if (!confirmed && mic != null) mic.result("Tamam", true);
                return;
            }
        }
        beep(false);
        say(r == null || r.isEmpty() || r.get(0).isEmpty() ? "Anlayamadım" : "Anlamadım: " + r.get(0));
    }

    private static String deg(float v) {
        return (v == Math.floor(v) ? String.valueOf((int) v) : String.valueOf((int) v) + " buçuk") + " derece";
    }

    private void run(VoiceCmd c) {
        Climate.State st = a.climate == null ? null : a.climate.last;
        boolean pw = st != null && st.valid && st.power;
        float curL = st != null && st.tempL > 0 && st.tempL < 0xFE ? st.tempL / 2f : 22;
        float curR = st != null && st.tempR > 0 && st.tempR < 0xFE ? st.tempR / 2f : curL;
        switch (c.kind) {
            case GO_HOME:
                say("Eve rota");
                a.nav.goTo("ev");
                return;
            case GO_WORK:
                say("İşe rota");
                a.nav.goTo("is");
                return;
            case CARPLAY:
                startCarPlay();
                return;
            case MUSIC_PLAY:
                say("Müzik çalıyor");
                a.ov.musicPlay();
                return;
            case MUSIC_PAUSE:
                say("Müzik durdu");
                a.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE);
                return;
            case MUSIC_NEXT:
                say("Sonraki şarkı");
                a.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
                return;
            case MUSIC_PREV:
                say("Önceki şarkı");
                a.mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                return;
            case RADAR_ON:
                Drive.get(a).setRadar(true);
                say("Radar uyarısı açık");
                return;
            case RADAR_OFF:
                Drive.get(a).setRadar(false);
                say("Radar uyarısı kapalı");
                return;
            case RADAR_NEAR: {
                Drive d = Drive.get(a);
                RoadIndex ri = d.roads();
                if (ri == null || d.loc == null) {
                    say(ri == null ? "Yol dosyası yüklü değil" : "Konum yok");
                    return;
                }
                double[] cam = ri.nearestCam(d.loc.getLatitude(), d.loc.getLongitude(), d.heading);
                if (cam == null || cam[0] > 50000) {
                    say("Yakında kayıtlı radar yok");
                    return;
                }
                String dist = cam[0] < 1000 ? ((int) (Math.round(cam[0] / 50.0) * 50)) + " metre"
                        : String.format(new java.util.Locale("tr", "TR"), "%.1f", cam[0] / 1000).replace(",0", "") + " kilometre";
                String where = d.heading < 0 ? "" : (cam[2] > 0 ? " ileride" : " uzakta, gidiş yönünde değil");
                String lim = cam[1] > 0 && cam[1] < 255 ? ", sınır " + (int) cam[1] : "";
                say("En yakın radar " + dist + where + lim + (d.radarOn() ? "" : ". Radar uyarısı kapalı"));
                return;
            }
            case FUEL:
                say("En yakın benzinlikler");
                a.startActivity(new Intent(a, FuelActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            case PARK:
                say("En yakın park yerleri");
                a.startActivity(new Intent(a, ParkPopup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            case SPEED_PAGE:
                say("Sürüş modu");
                if (SpeedActivity.current == null) a.openSpeed();
                return;
            case MAP_PAGE:
                say("Harita");
                if (SpeedActivity.current != null) SpeedActivity.current.finish();
                if (ClimateActivity.current != null) ClimateActivity.current.finish();
                return;
            case CLIMATE_PAGE:
                say("Klima ekranı");
                a.startActivity(new Intent(a, ClimateActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            case DEFOG:
                say("Buğu giderici");
                a.hvac.runMode(ClimateMacro.DEFOG, a.oem.defogView());
                return;
            case DEFROST:
                say("Buz çözücü");
                a.hvac.runMode(ClimateMacro.DEFROST, a.oem.defrostView());
                return;
            case CLIMATE_OFF:
                say("Klima kapanıyor");
                a.macro.run(ClimateMacro.ALL_OFF, new ClimateMacro.Progress() {
                    @Override
                    public void onStatus(String text, boolean done) {
                    }
                });
                return;
            case CLIMATE_ON:
                if (a.climate == null) {
                    say("Klimaya bağlanılamadı");
                    return;
                }
                say(pw ? "Klima yüze, fan iki" : "Klima açık, yüze, fan iki");
                if (!pw) a.climate.send(Climate.AUTO, 0);
                // yön: YÜZ (doğrudan yön komutu)
                a.handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (a.oem != null) a.oem.modeTo(0);
                    }
                }, pw ? 0 : 1500);
                // fan: 2. kademe (yön ayarı bittikten sonra, komutlar çakışmasın)
                a.handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (a.oem != null) a.oem.fanTo(2);
                    }
                }, pw ? 2500 : 4000);
                return;
            case AUTO:
                if (pw && st.auto) {
                    say("Klima zaten açık");
                    return;
                }
                say("Klima otomatik");
                a.climate.send(Climate.AUTO, 0);
                return;
        }
        if (a.climate == null) {
            say("Klimaya bağlanılamadı");
            return;
        }
        if (!pw) {
            // önce klimayı aç, sonra komutu uygula
            a.climate.send(Climate.AUTO, 0);
            final VoiceCmd again = c;
            a.handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    Climate.State s2 = a.climate.last;
                    if (s2 != null && s2.valid && s2.power) VoiceController.this.run(again);
                    else say("Klima açılamadı");
                }
            }, 1500);
            return;
        }
        switch (c.kind) {
            case TEMP_SET: {
                float t = Math.max(16, Math.min(32, c.value));
                a.oem.tempTo(true, t);
                a.oem.tempTo(false, t);
                say(deg(t));
                break;
            }
            case TEMP_UP: {
                float t = Math.min(32, curL + 2);
                a.oem.tempTo(true, t);
                a.oem.tempTo(false, Math.min(32, curR + 2));
                say("Isıtıyorum, " + deg(t));
                break;
            }
            case TEMP_DOWN: {
                float t = Math.max(16, curL - 2);
                a.oem.tempTo(true, t);
                a.oem.tempTo(false, Math.max(16, curR - 2));
                say("Serinletiyorum, " + deg(t));
                break;
            }
            case FAN_SET:
                a.oem.fanTo((int) c.value);
                say("Fan " + (int) c.value);
                break;
            case FAN_UP:
                a.oem.fanTo(Math.min(5, st.fan + 1));
                say("Fan " + Math.min(5, st.fan + 1));
                break;
            case FAN_DOWN:
                a.oem.fanTo(Math.max(1, st.fan - 1));
                say("Fan " + Math.max(1, st.fan - 1));
                break;
            case RECIRC_ON:
                if (!st.recirc) a.climate.send(Climate.RECIRC, 0);
                say("İç hava");
                break;
            case RECIRC_OFF:
                if (st.recirc) a.climate.send(Climate.RECIRC, 0);
                say("Dış hava");
                break;
            case AC_ON:
                if (!st.ac) a.climate.send(Climate.AC, 0);
                say("A C açık");
                break;
            case AC_OFF:
                if (st.ac) a.climate.send(Climate.AC, 0);
                say("A C kapalı");
                break;
            default:
                break;
        }
    }

}
