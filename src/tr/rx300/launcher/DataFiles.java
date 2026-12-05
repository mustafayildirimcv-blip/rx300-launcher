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

    /** Ekranda gösterilecek kısa durum: asıl klasörde dosya var mı, boyutu, okunabiliyor mu. */
    static String why(Context c, String name) {
        File ext = c.getExternalFilesDir(null);
        File f = new File(ext, name);
        if (!f.exists()) return name + " yok: " + (ext == null ? "(klasör yok)" : ext.getPath());
        if (!f.canRead()) return name + " okunamıyor (izin): " + f.getPath();
        return name + " bozuk/eksik (" + f.length() + " bayt)";
    }
}
