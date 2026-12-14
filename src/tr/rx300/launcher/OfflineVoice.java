package tr.rx300.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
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
            "sesli", "yönlendirme", "yönlendirmeyi", "navigasyon", "navigasyonu", "anons", "anonsları", "sustur",
            "gece", "gündüz", "mod", "renk", "rengi", "bul",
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
    private long captureGeneration;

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
                        if (cb == null) return;
                        if (e != null) cb.onFail("Ses modeli açılamadı: " + e);
                        else begin(cb);
                    }
                });
            }
        }.start();
    }

    void listen(final Callback cb) {
        stop();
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
        final long generation = captureGeneration;
        org.vosk.Recognizer recognizer = null;
        android.media.AudioRecord recorder = null;
        try {
            recognizer = new org.vosk.Recognizer(model, 16000f, grammar());
            int min = android.media.AudioRecord.getMinBufferSize(16000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT);
            int bufSz = Math.max(min, 16000);
            recorder = new android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, bufSz);
            if (recorder.getState() != android.media.AudioRecord.STATE_INITIALIZED) {
                recorder.release();
                recorder = new android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC, 16000,
                        android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, bufSz);
            }
            if (recorder.getState() != android.media.AudioRecord.STATE_INITIALIZED) throw new java.io.IOException("mikrofon başlatılamadı");
            recorder.startRecording();
        } catch (Throwable t) {
            if (recorder != null) recorder.release();
            if (recognizer != null) recognizer.close();
            android.util.Log.e("RXSES", "vosk start", t);
            cb.onFail("Mikrofon açılamadı: " + t.getMessage());
            return;
        }
        final org.vosk.Recognizer rec = recognizer;
        final android.media.AudioRecord ar = recorder;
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
                        if (n < 0) break;
                        if (n == 0) continue;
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
                final String r = out;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (generation != captureGeneration) return;
                        worker = null;
                        cb.onText(r);
                    }
                });
            }
        };
        worker = th;
        th.start();
    }

    void stop() {
        ++captureGeneration;
        pending = null;
        Thread w = worker;
        worker = null;
        if (w != null && w != Thread.currentThread()) {
            try {
                w.join(250);
            } catch (InterruptedException ignored) {
            }
        }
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
