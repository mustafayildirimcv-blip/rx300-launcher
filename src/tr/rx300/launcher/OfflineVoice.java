package tr.rx300.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Google'sız, internetsiz ses tanıma (Vosk). Sadece komut kelimelerini dinler.
 * Model: files/vosk-tr/ klasörü; yoksa files/ ya da /sdcard/Download içindeki vosk-model*.zip açılır.
 */
final class OfflineVoice {

    interface Callback {
        void onStatus(String s);

        void onText(String text); // boş = anlaşılamadı

        void onFail(String why);
    }

    // Sadece vosk-model-small-tr-0.3 sözlüğünde olan kelimeler (sürüş, buğu, fanı, serinlet modelde YOK).
    static final String[] WORDS = {
            "klima", "klimayı", "aç", "kapat", "otomatik", "derece", "sıcaklık", "sıcaklığı", "yap", "ayarla",
            "on", "yirmi", "otuz", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz", "buçuk",
            "bire", "ikiye", "üçe", "dörde", "beşe", "al", "getir",
            "fan", "kademe", "artır", "azalt", "kıs", "yükselt", "düşür",
            "üşüdüm", "soğuk", "sıcak", "çok", "biraz", "ısıt", "serin", "ılık",
            "buhar", "terledi", "nem", "sis", "buz", "cam", "camlar", "camı", "çöz", "dondu", "ön", "arka",
            "iç", "dış", "hava", "havaya", "geç", "temiz",
            "eve", "işe", "git", "götür", "seyir", "modu", "hız", "ekranı", "ekran", "sayfa", "sayfası", "gösterge", "spor",
            "harita", "haritaya", "haritayı", "dön", "göster", "kompresör", "her", "şeyi", "hepsini",
            "radar", "radarlar", "en", "yakın", "nerede", "var", "mı", "kilometre", "kaç", "uzak", "park", "otopark", "yeri", "benzin", "benzinlik", "yakıt", "akaryakıt", "mazot", "dizel",
            "telefona", "telefonu", "bağlan", "bağla",
            "müzik", "müziği", "şarkı", "şarkıyı", "çal", "sonraki", "önceki", "durdur", "duraklat", "devam", "et", "atla", "geri"};

    private static OfflineVoice inst;

    static synchronized OfflineVoice get(Context c) {
        if (inst == null) inst = new OfflineVoice(c.getApplicationContext());
        return inst;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private org.vosk.Model model;
    private volatile boolean loading;

    private OfflineVoice(Context c) {
        ctx = c;
    }

    static boolean libraryPresent() {
        try {
            Class.forName("org.vosk.LibVosk");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    File modelDir() {
        return new File(ctx.getExternalFilesDir(null), "vosk-tr");
    }

    /** Model klasörü ya da açılabilecek bir zip var mı? */
    /** Model bellekte mi (hemen dinleyebilir mi). */
    boolean ready() {
        return model != null;
    }

    boolean available() {
        return libraryPresent() && (modelReady(modelDir()) || findZip() != null);
    }

    /** Eski modeller (tr-0.3) dosyaları düz koyar, yeniler am/ altında. */
    static boolean modelReady(File dir) {
        return new File(dir, "final.mdl").isFile() || new File(dir, "am/final.mdl").isFile();
    }

    private File findZip() {
        File[] dirs = {ctx.getExternalFilesDir(null), new File("/sdcard/Download"), new File("/sdcard")};
        for (File d : dirs) {
            File[] fs = d == null ? null : d.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                String n = f.getName().toLowerCase();
                if (n.startsWith("vosk-model") && n.endsWith(".zip") && f.canRead()) return f;
            }
        }
        return null;
    }

    private static String grammar() {
        StringBuilder sb = new StringBuilder("[");
        for (String w : WORDS) sb.append('"').append(w).append("\", ");
        sb.append("\"[unk]\"]");
        return sb.toString();
    }

    /** Dinleme isteği model yüklenirken gelirse yükleme bitince başlar. */
    private Callback pending;

    /** Modeli arka planda açar (açılışta çağrılır; ilk sesli komut beklemesin). */
    void preload() {
        if (model == null && !loading) load();
    }

    private void load() {
        loading = true;
        new Thread("vosk-yukle") {
            @Override
            public void run() {
                long t0 = Perf.now();
                String err = null;
                try {
                    File dir = modelDir();
                    if (!modelReady(dir)) {
                        File z = findZip();
                        if (z == null) throw new java.io.IOException("model zip bulunamadı");
                        unzip(z, dir);
                    }
                    model = new org.vosk.Model(dir.getAbsolutePath());
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                    android.util.Log.e("RXSES", "vosk model", t);
                }
                Perf.mark("ses modeli", t0);
                final String e = err;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        loading = false;
                        Callback cb = pending;
                        pending = null;
                        if (cb == null) {
                            if (wakeCb != null && e == null) beginWake();
                            return;
                        }
                        if (e != null) cb.onFail("Ses modeli açılamadı: " + e);
                        else begin(cb);
                    }
                });
            }
        }.start();
    }

    void listen(final Callback cb) {
        stop();
        stopWake();
        if (model != null) {
            begin(cb);
            return;
        }
        pending = cb;
        cb.onStatus("Ses modeli hazırlanıyor…");
        if (!loading) load();
    }

    private volatile Thread worker;

    /** Mikrofonu kendimiz okuyoruz (Vosk'un Android yardımcısı lambda kullandığı için bu ünitede çalışmaz). */
    private void begin(final Callback cb) {
        final org.vosk.Recognizer rec;
        final android.media.AudioRecord ar;
        try {
            rec = new org.vosk.Recognizer(model, 16000f, grammar());
            int min = android.media.AudioRecord.getMinBufferSize(16000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT);
            ar = new android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 16000));
            if (ar.getState() != android.media.AudioRecord.STATE_INITIALIZED) throw new java.io.IOException("mikrofon başlatılamadı");
            ar.startRecording();
        } catch (Throwable t) {
            android.util.Log.e("RXSES", "vosk start", t);
            cb.onFail("Mikrofon açılamadı: " + t.getMessage());
            return;
        }
        cb.onStatus("Dinliyorum…");
        Thread th = new Thread("vosk") {
            @Override
            public void run() {
                String out = "";
                short[] buf = new short[3200]; // 0.2 sn
                long end = System.currentTimeMillis() + 6000;
                try {
                    while (worker == this && System.currentTimeMillis() < end) {
                        int n = ar.read(buf, 0, buf.length);
                        if (n <= 0) continue;
                        long sum = 0;
                        for (int k = 0; k < n; k += 4) sum += Math.abs(buf[k]);
                        MicOverlay.level = Math.min(1f, (sum / (n / 4f)) / 3500f);
                        if (rec.acceptWaveForm(buf, n)) {
                            String t = text(rec.getResult());
                            if (!t.isEmpty()) {
                                out = t;
                                break;
                            }
                        }
                    }
                    if (out.isEmpty() && worker == this) out = text(rec.getFinalResult());
                } catch (Throwable t) {
                    android.util.Log.e("RXSES", "vosk okuma", t);
                } finally {
                    try {
                        ar.stop();
                    } catch (Throwable ignored) {
                        RxLog.w(ignored);
                    }
                    ar.release();
                    rec.close();
                }
                if (worker != this) return; // iptal edildi
                worker = null;
                final String r = out;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onText(r);
                    }
                });
            }
        };
        worker = th;
        th.start();
    }

    void stop() {
        worker = null;
    }

    /** Modeli bellekten at (harita için yer aç). Bir sonraki dinlemede yeniden yüklenir. */
    void release() {
        if (worker != null || loading) return;
        org.vosk.Model m = model;
        model = null;
        if (m != null) {
            try {
                m.close();
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
            android.util.Log.i("RXSES", "ses modeli bellekten atıldı");
        }
    }

    /** {"text" : "fanı üç yap"} -> fanı üç yap ; [unk] temizlenir. */
    static String text(String json) {
        return field(json, "text");
    }

    static String field(String json, String key) {
        if (json == null) return "";
        int i = json.indexOf("\"" + key + "\"");
        if (i < 0) return "";
        int a = json.indexOf('"', json.indexOf(':', i) + 1);
        int b = a < 0 ? -1 : json.indexOf('"', a + 1);
        if (a < 0 || b < 0) return "";
        return json.substring(a + 1, b).replace("[unk]", " ").replaceAll("\\s+", " ").trim();
    }

    // ---------------------------------------------------------------- "Kaptan" ile uyanma
    interface WakeCb {
        void onWake();

        void onUnavailable(String why);
    }

    /**
     * Uyandırma kelimesi. "Lexus" küçük Türkçe modelin sözlüğünde yok (model onu tanıyamıyor, benzer
     * uzunluktaki başka sözleri yanlışlıkla uyandırma sanıyordu); bu yüzden sözlükte olan bir kelime.
     */
    static final String[] WAKE_ONE = {"kaptan"};
    /** Tek kelime sözlükte yoksa iki kelimelik yedek. */
    static final String[][] WAKE_TWO = {{"tamam", "araba"}};
    /**
     * Sese benzeyen ama uyandırma olmayan kelimeler: dilbilgisinde bunlar da olunca model yakın bir
     * sözü "kaptan"a zorlamaz, bunlardan birine yazar (yanlış uyanma azalır). Sözlükte olmayan atlanır.
     */
    static final String[] WAKE_DECOY = {"kapan", "kaplan", "kapat", "kaptı", "kapı", "kaftan", "kaban", "tavan", "kaşkan", "balina", "bayan", "sapan", "tamam", "araba", "hayır", "evet", "lütfen"};
    /** Uyandırma kelimesinin her sözcüğü için gereken en düşük güven (0..1). */
    static final double WAKE_CONF = 0.80;

    private WakeCb wakeCb;
    private volatile Thread wakeWorker;
    private String[] wakePhrases;
    private String wakeGrammar;

    /** Arka planda uyandırma kelimesini dinlemeye başla (model yoksa önce yükler). */
    void startWake(WakeCb cb) {
        wakeCb = cb;
        if (model == null) {
            if (!loading) load();
            return;
        }
        beginWake();
    }

    /** Uyanma dinlemesini durdur ve mikrofonu bırakmasını kısa süre bekle. */
    void stopWake() {
        Thread t = wakeWorker;
        wakeWorker = null;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(500);
            } catch (InterruptedException ignored) {
                RxLog.w(ignored);
            }
        }
    }

    /** Uyanmayı tamamen kapat (bir sonraki startWake'e kadar). */
    void disableWake() {
        wakeCb = null;
        stopWake();
    }

    boolean wakeActive() {
        return wakeWorker != null;
    }

    /** Modelin sözlüğünden uyandırma kelimesini seç. */
    private boolean pickWake() {
        if (wakeGrammar != null) return wakePhrases.length > 0;
        java.util.HashSet<String> have = new java.util.HashSet<>();
        java.util.HashSet<String> want = new java.util.HashSet<>(java.util.Arrays.asList(WAKE_ONE));
        for (String[] p : WAKE_TWO) want.addAll(java.util.Arrays.asList(p));
        want.addAll(java.util.Arrays.asList(WAKE_DECOY));
        // 1) en güvenilir yol: modele sor (libvosk'taki vosk_model_find_word; Java sarmalayıcısında yok)
        int asked = findWords(want, have);
        if (asked < 0) scanVocabulary(want, have);
        android.util.Log.i("RXSES", "sözlük denetimi: " + (asked >= 0 ? "modelden" : "dosya taramasıyla"));
        return choose(have);
    }

    /** vosk_model_find_word ile sözlükte olanları bul; sonuç: bulunan sayısı, çağrı yapılamazsa -1. */
    private int findWords(java.util.Set<String> want, java.util.Set<String> have) {
        org.vosk.Model m = model;
        if (m == null) return -1;
        try {
            com.sun.jna.Function f = com.sun.jna.NativeLibrary.getInstance("vosk").getFunction("vosk_model_find_word");
            int n = 0;
            for (String w : want) {
                int id = f.invokeInt(new Object[]{m.getPointer(), w});
                if (id >= 0) {
                    have.add(w);
                    n++;
                }
            }
            return n;
        } catch (Throwable t) {
            android.util.Log.w("RXSES", "vosk_model_find_word çağrılamadı", t);
            return -1;
        }
    }

    /** Yedek: words.txt ya da FST sembol tablosu taraması. */
    private void scanVocabulary(java.util.Set<String> want, java.util.Set<String> have) {
        File dir = modelDir();
        File wordsTxt = null;
        for (File f : new File[]{new File(dir, "graph/words.txt"), new File(dir, "words.txt")}) if (f.isFile()) wordsTxt = f;
        if (wordsTxt != null) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(wordsTxt), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) {
                    int sp = line.indexOf(' ');
                    String w = sp > 0 ? line.substring(0, sp) : line.trim();
                    if (want.contains(w)) have.add(w);
                }
            } catch (Throwable t) {
                RxLog.w(t);
            }
        } else {
            // küçük modellerde words.txt yok: kelime listesi Gr.fst'nin içindeki sembol tablosunda
            File fst = new File(dir, "graph/Gr.fst");
            if (!fst.isFile()) fst = new File(dir, "graph/HCLG.fst");
            // anahtar aranan kelime listesine de bağlı: liste değişince eski önbellek kullanılmaz
            java.util.TreeSet<String> sorted = new java.util.TreeSet<>(want);
            String key = "wakewords_" + sorted.toString().hashCode() + "_" + fst.length() + "_" + fst.lastModified();
            android.content.SharedPreferences sp = ctx.getSharedPreferences("rx", Context.MODE_PRIVATE);
            String cached = sp.getString(key, null);
            if (cached != null) {
                for (String w : cached.split(",")) if (!w.isEmpty()) have.add(w);
            } else if (fst.isFile()) {
                long t0 = Perf.now();
                have.addAll(scanSymbols(fst, want));
                Perf.mark("uyandırma kelimesi taraması", t0);
                StringBuilder sb = new StringBuilder();
                for (String w : have) sb.append(w).append(',');
                sp.edit().putString(key, sb.toString()).apply();
            }
        }
    }

    private boolean choose(java.util.Set<String> have) {
        java.util.ArrayList<String> phrases = new java.util.ArrayList<>();
        java.util.LinkedHashSet<String> words = new java.util.LinkedHashSet<>();
        for (String w : WAKE_ONE) if (have.contains(w)) {
            phrases.add(w);
            words.add(w);
        }
        if (phrases.isEmpty()) for (String[] p : WAKE_TWO) if (have.contains(p[0]) && have.contains(p[1])) {
            phrases.add(p[0] + " " + p[1]);
            words.add(p[0]);
            words.add(p[1]);
        }
        if (!phrases.isEmpty()) for (String w : WAKE_DECOY) if (have.contains(w)) words.add(w);
        StringBuilder g = new StringBuilder("[");
        for (String w : words) g.append('"').append(w).append("\", ");
        g.append("\"[unk]\"]");
        wakePhrases = phrases.toArray(new String[0]);
        wakeGrammar = g.toString();
        android.util.Log.i("RXSES", "uyandırma kelimesi: " + phrases + " (sözlükte bulunanlar " + have + ")");
        return !phrases.isEmpty();
    }

    /** FST sembol tablosunda kelimeler "int32 uzunluk + UTF-8" olarak durur: bu baytları dosyada ara. */
    static java.util.Set<String> scanSymbols(File f, java.util.Set<String> want) {
        java.util.HashSet<String> found = new java.util.HashSet<>();
        java.util.ArrayList<byte[]> pats = new java.util.ArrayList<>();
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        int maxLen = 0;
        for (String w : want) {
            try {
                byte[] u = w.getBytes("UTF-8");
                byte[] p = new byte[u.length + 4];
                p[0] = (byte) u.length;               // küçük uç (little-endian) int32
                System.arraycopy(u, 0, p, 4, u.length);
                pats.add(p);
                names.add(w);
                maxLen = Math.max(maxLen, p.length);
            } catch (java.io.UnsupportedEncodingException ignored) {
                RxLog.w(ignored);
            }
        }
        byte[] buf = new byte[1 << 20];
        int keep = 0;
        try (FileInputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf, keep, buf.length - keep)) > 0) {
                int len = keep + n;
                for (int i = 0; i + 4 <= len; i++) {
                    if (buf[i + 1] != 0 || buf[i + 2] != 0 || buf[i + 3] != 0 || buf[i] == 0) continue;
                    for (int k = 0; k < pats.size(); k++) {
                        byte[] p = pats.get(k);
                        if (buf[i] != p[0] || i + p.length > len) continue;
                        boolean ok = true;
                        for (int j = 4; j < p.length && ok; j++) ok = buf[i + j] == p[j];
                        if (ok) found.add(names.get(k));
                    }
                }
                keep = Math.min(maxLen, len);
                System.arraycopy(buf, len - keep, buf, 0, keep);
                if (found.size() == pats.size()) break;
            }
        } catch (Throwable t) {
            RxLog.w(t);
        }
        return found;
    }

    /** Sonuçtaki uyandırma sözcüklerinin en düşük güveni ("result":[{"conf":0.93,"word":"kaptan"},…]). */
    double wakeConf(String json) {
        java.util.HashSet<String> ws = new java.util.HashSet<>();
        for (String p : wakePhrases) ws.addAll(java.util.Arrays.asList(p.split(" ")));
        double min = 1;
        boolean any = false;
        java.util.regex.Matcher m = WORD_CONF.matcher(json);
        while (m.find()) {
            String w = m.group(2);
            if (!ws.contains(w)) continue;
            any = true;
            try {
                min = Math.min(min, Double.parseDouble(m.group(1)));
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return any ? min : 0;
    }

    private static final java.util.regex.Pattern WORD_CONF =
            java.util.regex.Pattern.compile("\"conf\"\\s*:\\s*([0-9.eE+-]+)[^}]*?\"word\"\\s*:\\s*\"([^\"]*)\"");

    /** Ekranda gösterilecek uyandırma sözü ("Kaptan"). */
    String wakeLabel() {
        String w = wakePhrases != null && wakePhrases.length > 0 ? wakePhrases[0] : WAKE_ONE[0];
        return w.substring(0, 1).toUpperCase(new java.util.Locale("tr", "TR")) + w.substring(1);
    }

    private boolean isWake(String t) {
        if (t == null || t.isEmpty()) return false;
        String s = " " + t + " ";
        for (String p : wakePhrases) if (s.contains(" " + p + " ")) return true;
        return false;
    }

    /** Telefon görüşmesi ya da başka bir uygulama (ZLink/Siri) mikrofonu kullanıyorsa susarız. */
    private String lastBusy = "";

    private boolean micBusy(android.media.AudioManager am, int mySession) {
        String why = "";
        try {
            int m = am.getMode();
            if (m == android.media.AudioManager.MODE_IN_CALL || m == android.media.AudioManager.MODE_IN_COMMUNICATION || m == android.media.AudioManager.MODE_RINGTONE) why = "telefon (mod " + m + ")";
            else for (android.media.AudioRecordingConfiguration c : am.getActiveRecordingConfigurations()) {
                if (c.getClientAudioSessionId() != mySession) {
                    why = "başka kayıt (kaynak " + c.getClientAudioSource() + ")";
                    break;
                }
                if (android.os.Build.VERSION.SDK_INT >= 29 && c.isClientSilenced()) {
                    why = "mikrofon başka uygulamada";
                    break;
                }
            }
        } catch (Throwable t) {
            RxLog.w(t);
        }
        if (!why.equals(lastBusy)) {
            lastBusy = why;
            android.util.Log.i("RXSES", why.isEmpty() ? "uyanma: dinliyor" : "uyanma: bekliyor, " + why);
        }
        return !why.isEmpty();
    }

    private void beginWake() {
        if (wakeWorker != null || worker != null || model == null || wakeCb == null) return;
        Thread th = new Thread("vosk-uyan") {
            @Override
            public void run() {
                if (!pickWake()) {
                    wakeWorker = null;
                    final WakeCb cb = wakeCb;
                    wakeCb = null;                 // bir daha denenmez (uyarı bir kez)
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (cb != null) cb.onUnavailable("uyandırma kelimesi ses modelinin sözlüğünde yok");
                        }
                    });
                    return;
                }
                android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                short[] buf = new short[1600]; // 0,1 sn
                boolean woke = false;
                while (wakeWorker == this && !woke) {
                    if (micBusy(am, -1)) {
                        sleepQuiet(2000);
                        continue;
                    }
                    org.vosk.Recognizer rec = null;
                    android.media.AudioRecord ar = null;
                    try {
                        rec = new org.vosk.Recognizer(model, 16000f, wakeGrammar);
                        rec.setWords(true);   // kelime başına güven değeri
                        int min = android.media.AudioRecord.getMinBufferSize(16000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT);
                        ar = new android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                                android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 16000));
                        if (ar.getState() != android.media.AudioRecord.STATE_INITIALIZED) throw new java.io.IOException("mikrofon başlatılamadı");
                        ar.startRecording();
                        int session = ar.getAudioSessionId();
                        long check = System.currentTimeMillis() + 1500;
                        while (wakeWorker == this) {
                            int n = ar.read(buf, 0, buf.length);
                            if (n <= 0) continue;
                            // yalnız tam sonuç (ara sonuçta güven değeri yok) ve her sözcük yeterince güvenli
                            if (rec.acceptWaveForm(buf, n)) {
                                String res = rec.getResult();
                                if (isWake(text(res))) {
                                    double c = wakeConf(res);
                                    android.util.Log.i("RXSES", "uyandırma adayı, güven " + Math.round(c * 100) + "%");
                                    if (c >= WAKE_CONF) {
                                        woke = true;
                                        break;
                                    }
                                }
                            }
                            long now = System.currentTimeMillis();
                            if (now > check) {
                                check = now + 1500;
                                if (micBusy(am, session)) break;
                            }
                        }
                    } catch (Throwable t) {
                        android.util.Log.e("RXSES", "uyanma dinlemesi", t);
                        sleepQuiet(3000);
                    } finally {
                        if (ar != null) {
                            try {
                                ar.stop();
                            } catch (Throwable ignored) {
                                RxLog.w(ignored);
                            }
                            ar.release();
                        }
                        if (rec != null) rec.close();
                    }
                }
                if (wakeWorker == this) wakeWorker = null;
                if (!woke) return;
                android.util.Log.i("RXSES", "uyandırma kelimesi duyuldu");
                final WakeCb cb = wakeCb;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (cb != null) cb.onWake();
                    }
                });
            }
        };
        wakeWorker = th;
        th.start();
    }

    /** Komuttan sonra uyanma dinlemesine dön. */
    void resumeWake() {
        if (wakeCb != null && model != null) beginWake();
    }

    private static void sleepQuiet(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            RxLog.w(ignored);
        }
    }

    private static void unzip(File zip, File dest) throws java.io.IOException {
        File tmp = new File(dest.getParentFile(), "vosk-tmp");
        deleteTree(tmp);
        tmp.mkdirs();
        ZipFile zf = new ZipFile(zip);
        try {
            java.util.Enumeration<? extends ZipEntry> en = zf.entries();
            byte[] buf = new byte[1 << 16];
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                int slash = name.indexOf('/');
                if (slash >= 0) name = name.substring(slash + 1); // üst klasörü at
                if (name.isEmpty() || name.contains("..")) continue;
                File out = new File(tmp, name);
                if (e.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                out.getParentFile().mkdirs();
                InputStream in = zf.getInputStream(e);
                FileOutputStream os = new FileOutputStream(out);
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                os.close();
                in.close();
            }
        } finally {
            zf.close();
        }
        deleteTree(dest);
        if (!tmp.renameTo(dest)) throw new java.io.IOException("model klasörü taşınamadı");
    }

    private static void deleteTree(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File c : k) deleteTree(c);
        f.delete();
    }
}
