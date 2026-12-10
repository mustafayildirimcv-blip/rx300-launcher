package tr.rx300.launcher;

import android.content.Context;
import java.io.File;
import java.util.ArrayList;

/**
 * Veri dosyalarını (harita, rota, adres, yol) birkaç olası yerde arar.
 * Asıl yer: /sdcard/Android/data/tr.rx300.launcher/files/. Yedek: /data/local/tmp, /sdcard, /sdcard/Download, /sdcard/rx300.
 */
final class DataFiles {
    private DataFiles() {
    }

    static ArrayList<File> dirs(Context c) {
        ArrayList<File> d = new ArrayList<>();
        File ext = null;
        try {
            ext = c.getExternalFilesDir(null);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        if (ext != null) d.add(ext);
        String pkg = c.getPackageName();
        d.add(new File("/sdcard/Android/data/" + pkg + "/files"));
        d.add(new File("/storage/emulated/0/Android/data/" + pkg + "/files"));
        d.add(c.getFilesDir());
        d.add(new File("/data/local/tmp"));
        d.add(new File("/sdcard/rx300"));
        d.add(new File("/sdcard"));
        d.add(new File("/sdcard/Download"));
        return d;
    }

    /** İlk okunabilir dosya (adlardan herhangi biri), yoksa null. */
    static File find(Context c, String... names) {
        for (File dir : dirs(c))
            for (String n : names) {
                File f = new File(dir, n);
                try {
                    if (f.isFile() && f.canRead() && f.length() > 1000) return f;
                } catch (Throwable ignored) {
                    RxLog.w(ignored);
                }
            }
        return null;
    }

    /**
     * Bulunan dosyayı bir kez uygulama iç depolamasına (getFilesDir) kopyalar ve oradan açar.
     * Hem /sdcard emülasyon katmanından daha hızlıdır hem de boot sonrası /sdcard gecikmesini önler.
     */
    static File findCached(Context c, String innerName, String... names) {
        File inner = new File(c.getFilesDir(), innerName);
        File src = find(c, names);
        if (src != null && !src.equals(inner)) {
            if (!inner.isFile() || inner.length() != src.length() || inner.lastModified() < src.lastModified()) {
                File tmp = new File(c.getFilesDir(), innerName + ".tmp");
                try (java.io.InputStream in = new java.io.FileInputStream(src);
                     java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                    byte[] b = new byte[1 << 16];
                    int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                    out.flush();
                } catch (Throwable t) {
                    RxLog.w(t);
                    tmp.delete();
                }
                if (tmp.isFile() && tmp.length() == src.length()) {
                    tmp.renameTo(inner);
                    inner.setLastModified(src.lastModified());
                } else {
                    tmp.delete();
                }
            }
        }
        if (inner.isFile() && inner.canRead() && inner.length() > 1000) return inner;
        return src;
    }

    /** Ekranda gösterilecek kısa durum: asıl klasörde dosya var mı, boyutu, okunabiliyor mu. */
    static String why(Context c, String name) {
        File ext = c.getExternalFilesDir(null);
        File f = new File(ext, name);
        if (!f.exists()) return name + " yok: " + (ext == null ? "(klasör yok)" : ext.getPath());
        if (!f.canRead()) return name + " okunamıyor (izin): " + f.getPath();
        return name + " bozuk/eksik (" + f.length() + " bayt)";
    }
}
