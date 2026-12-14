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
    private android.speech.SpeechRecognizer recog;
    private boolean listening, confirming, confirmed;
    private long captureId;
    private Runnable captureTimeout;

    void say(String text) {
        if (confirming && mic != null) {
            mic.result(text, true);
            confirmed = true;
        } else if (mic != null && mic.isShown()) {
            mic.result(text, false);
        } else {
            UfukToast.makeText(a, text, Toast.LENGTH_SHORT).show();
        }
        speak(text);
    }

    void speak(String text) {
        Speech.get(a).say(text, false, null);
    }

    void speakNav(String text) {
        if (!navVoiceOn(a)) return;          // sürücü sesli yönlendirmeyi kapattıysa sessiz
        Speech.get(a).say(text, true, null);
    }

    /** Sesli yönlendirme (dönüş anonsları) açık mı; varsayılan açık. */
    static boolean navVoiceOn(android.content.Context c) {
        return c.getSharedPreferences("rx", 0).getBoolean("nav_ses", true);
    }

    static void setNavVoice(android.content.Context c, boolean on) {
        c.getSharedPreferences("rx", 0).edit().putBoolean("nav_ses", on).apply();
        if (!on) Speech.get(c).clearNavigation();       // sırada bekleyen anonslar da susar
    }

    /** Direksiyondaki sesli komut tuşu: ünite 89 kodlu tuş yayını gönderiyor. */
    static final int WHEEL_VOICE_KEY = 89;
    /** Direksiyondaki MODE tuşu (ünite 23 kodlu tuş yayını gönderiyor): Ufuk sayfaları arasında geçiş. */
    static final int WHEEL_MODE_KEY = 23;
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
            Object kv = b.get("extra_key_value");
            if (kv instanceof Number && (((Number) kv).intValue() & 0xFF) == WHEEL_MODE_KEY) {
                a.modeKey();
                return;
            }
            // İleri/geri (ünite kodları: 5 ileri, 6 geri; 16/17 arama): radyo çalıyorsa favoriler arasında geç
            if (kv instanceof Number && (RadioService.playing || RadioService.loading)) {
                int k = ((Number) kv).intValue() & 0xFF;
                int dir = (k == 5 || k == 16) ? 1 : (k == 6 || k == 17) ? -1 : 0;
                if (dir != 0 && RadioService.skipFav(c, dir)) return;
            }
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
        cancelListening();
        if (mic != null) mic.result("Klima kapanıyor", true);
        speak("Klima kapanıyor");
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
    private android.media.AudioFocusRequest voiceFocusReq;
    private final android.media.AudioManager.OnAudioFocusChangeListener voiceFocusL =
            new android.media.AudioManager.OnAudioFocusChangeListener() {
                @Override public void onAudioFocusChange(int change) { }
            };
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
                RadioService.duck(true);
                try {
                    android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(android.content.Context.AUDIO_SERVICE);
                    if (am != null) {
                        if (voiceFocusReq == null) {
                            voiceFocusReq = new android.media.AudioFocusRequest.Builder(
                                    android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                                    .setAudioAttributes(new android.media.AudioAttributes.Builder()
                                            .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                            .build())
                                    .setOnAudioFocusChangeListener(voiceFocusL)
                                    .build();
                        }
                        am.requestAudioFocus(voiceFocusReq);
                    }
                } catch (Throwable ignored) {
                }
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
            } else {
                a.handler.removeCallbacks(unduck);
                RadioService.duck(false);
                try {
                    android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(android.content.Context.AUDIO_SERVICE);
                    if (am != null && voiceFocusReq != null) am.abandonAudioFocusRequest(voiceFocusReq);
                } catch (Throwable ignored) {
                }
                if (radioMuted) {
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
            }
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    /** Cevap söylendikten sonra radyoyu geri aç. */
    private void unduckLater() {
        a.handler.removeCallbacks(unduck);
        a.handler.postDelayed(unduck, 5000);
    }

    void listen() {
        if (listening) return;
        if (a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 78);
            return;
        }
        if (mic == null) mic = new MicOverlay(a);
        final long id = ++captureId;
        listening = true;
        Speech.get(a).startListening();
        radioDuck(true);
        final OfflineVoice offline = OfflineVoice.get(a);
        captureTimeout = new Runnable() {
            @Override public void run() {
                complete(id, null, "Dinleme zaman aşımı");
            }
        };
        a.handler.postDelayed(captureTimeout, 14000);
        try {
            if (offline.available()) {
                mic.show(offline.ready() ? "Dinliyorum…" : "Hazırlanıyor…");
                offline.listen(new OfflineVoice.Callback() {
                    @Override public void onStatus(String message) {
                        if (isCapture(id)) mic.show(message);
                    }

                    @Override public void onText(String text) {
                        complete(id, java.util.Collections.singletonList(text), null);
                    }

                    @Override public void onFail(String why) {
                        complete(id, null, why);
                    }
                });
            } else {
                listenAndroid(id);
            }
        } catch (RuntimeException e) {
            complete(id, null, "Mikrofon açılamadı: " + e.getClass().getSimpleName());
        }
    }

    private boolean isCapture(long id) {
        return listening && captureId == id;
    }

    private void listenAndroid(final long id) {
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(a)) {
            complete(id, null, "Ses tanıma servisi yok");
            return;
        }
        recog = android.speech.SpeechRecognizer.createSpeechRecognizer(a);
        recog.setRecognitionListener(new android.speech.RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) {
                if (isCapture(id)) mic.show("Dinliyorum…");
            }

            @Override public void onBeginningOfSpeech() { }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onPartialResults(Bundle b) { }
            @Override public void onEvent(int type, Bundle b) { }

            @Override public void onRmsChanged(float value) {
                if (isCapture(id)) MicOverlay.level = Math.max(0f, Math.min(1f, value / 10f));
            }

            @Override public void onError(int error) {
                String message;
                if (error == android.speech.SpeechRecognizer.ERROR_NO_MATCH
                        || error == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT) message = "Anlayamadım";
                else if (error == android.speech.SpeechRecognizer.ERROR_NETWORK
                        || error == android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT) message = "İnternet yok";
                else message = "Ses tanıma hatası " + error;
                complete(id, null, message);
            }

            @Override public void onResults(Bundle b) {
                complete(id, b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION), null);
            }
        });
        Intent intent = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, a.getPackageName());
        mic.show("Hazırlanıyor…");
        recog.startListening(intent);
    }

    private void endCapture() {
        listening = false;
        a.handler.removeCallbacks(captureTimeout);
        OfflineVoice.get(a).stop();
        if (recog != null) {
            try {
                recog.destroy();
            } catch (RuntimeException e) {
                RxLog.w(e);
            }
            recog = null;
        }
    }

    private void cancelListening() {
        if (!listening) return;
        endCapture();
        Speech.get(a).endListening();
    }

    void destroy() {
        cancelListening();
        if (mic != null) mic.hide();
        radioDuck(false);
    }

    private void complete(long id, java.util.List<String> texts, String error) {
        if (!isCapture(id)) return;
        endCapture();
        try {
            if (error != null) {
                BtSource.record(a, "mikrofon #" + id + " · " + error);
                say(error);
            } else {
                BtSource.record(a, "mikrofon #" + id + " · sonuç alındı");
                handleTexts(texts);
            }
        } finally {
            Speech.get(a).endListening();
            unduckLater();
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

    private void handleTexts(java.util.List<String> results) {
        if (results != null) for (String text : results) {
            if (text == null) continue;
            if (ufukColorCmd(text)) return;
            if (navVoiceCmd(text)) return;
            VoiceCmd command = VoiceCmd.parse(text);
            if (command == null) continue;
            if (mic != null) mic.heard(text.trim());
            confirming = true;
            confirmed = false;
            try {
                run(command);
            } finally {
                confirming = false;
            }
            if (!confirmed && mic != null) mic.result("Tamam", true);
            return;
        }
        say("Anlayamadım");
    }

    /** Ufuk renk komutları: "gece modu", "gündüz modu", "otomatik renk", "renk kum" vb. */
    /** "sesli yönlendirmeyi kapat / aç", "navigasyonu sustur". */
    private boolean navVoiceCmd(String text) {
        String t = " " + text.toLowerCase(new java.util.Locale("tr", "TR")).trim() + " ";
        boolean nav = t.contains("yönlendirme") || t.contains("navigasyon") || t.contains("anons");
        if (!nav) return false;
        boolean off = t.contains("kapat") || t.contains("sustur") || t.contains("sessiz");
        boolean on = !off && t.contains(" aç");
        if (!off && !on) return false;
        setNavVoice(a, on);
        String msg = on ? "Sesli yönlendirme açık" : "Sesli yönlendirme kapalı";
        if (a.ufukHome != null) a.ufukHome.note(Lang.t("YÖNLENDİRME", "GUIDANCE"), msg, 2500);
        if (mic != null) mic.result(msg, true);
        if (on) speak(msg);
        return true;
    }

    private boolean ufukColorCmd(String text) {
        if (!Ufuk.enabled(a)) return false;
        String t = " " + text.toLowerCase(new java.util.Locale("tr", "TR")).trim() + " ";
        String msg = null;
        if (t.contains("gece mod") || t.contains("karanlık mod")) {
            Ufuk.setMode(a, Ufuk.NIGHT_MODE);
            msg = "Gece rengi";
        } else if (t.contains("gündüz mod") || t.contains("aydınlık mod")) {
            Ufuk.setMode(a, Ufuk.DAY_MODE);
            msg = "Gündüz rengi";
        } else if (t.contains("otomatik renk") || t.contains("renk otomatik")) {
            Ufuk.setMode(a, Ufuk.AUTO);
            msg = "Renk otomatik";
        } else if (t.contains(" renk") || t.contains("renk ") || t.contains("rengi")) {
            String[] keys = {"buz", "kum", "adaçayı", "lavanta", "grafit"};
            String[] alt = {"mavi", "bej", "yeşil", "mor", "gri"};
            for (int i = 0; i < keys.length; i++) {
                if (t.contains(keys[i]) || t.contains(alt[i]) || (i == 2 && t.contains("ada çayı"))) {
                    Ufuk.setDay(a, i);
                    if (Ufuk.mode(a) == Ufuk.NIGHT_MODE) Ufuk.setMode(a, Ufuk.DAY_MODE);
                    msg = "Renk " + Ufuk.DAY[i].name;
                    break;
                }
            }
        }
        if (msg == null) return false;
        if (mic != null) mic.heard(text.trim());
        say(msg);
        if (a.ufukHome != null) a.ufukHome.invalidate();
        if (a.map != null) a.map.invalidate();
        return true;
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
                if (a.map != null) a.map.invalidate();
                say("Radar uyarısı açık");
                return;
            case RADAR_OFF:
                Drive.get(a).setRadar(false);
                if (a.map != null) a.map.invalidate();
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
                a.hvac.runMode(ClimateMacro.DEFOG);
                return;
            case DEFROST:
                say("Buz çözücü");
                a.hvac.runMode(ClimateMacro.DEFROST);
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
                        if (a.ctl != null) a.ctl.modeTo(0);
                    }
                }, pw ? 0 : 1500);
                // fan: 2. kademe (yön ayarı bittikten sonra, komutlar çakışmasın)
                a.handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (a.ctl != null) a.ctl.fanTo(2);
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
                a.ctl.tempTo(true, t);
                a.ctl.tempTo(false, t);
                say(deg(t));
                break;
            }
            case TEMP_UP: {
                float t = Math.min(32, curL + 2);
                a.ctl.tempTo(true, t);
                a.ctl.tempTo(false, Math.min(32, curR + 2));
                say("Isıtıyorum, " + deg(t));
                break;
            }
            case TEMP_DOWN: {
                float t = Math.max(16, curL - 2);
                a.ctl.tempTo(true, t);
                a.ctl.tempTo(false, Math.max(16, curR - 2));
                say("Serinletiyorum, " + deg(t));
                break;
            }
            case FAN_SET:
                a.ctl.fanTo((int) c.value);
                say("Fan " + (int) c.value);
                break;
            case FAN_UP:
                a.ctl.fanTo(Math.min(5, st.fan + 1));
                say("Fan " + Math.min(5, st.fan + 1));
                break;
            case FAN_DOWN:
                a.ctl.fanTo(Math.max(1, st.fan - 1));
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
