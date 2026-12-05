package tr.rx300.launcher;

import android.graphics.Bitmap;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;

/**
 * Çizilmiş harita karolarının diskteki önbelleği (ham RGB_565, karo başına ~128 KB).
 * Sık geçilen yerler bir kez çizilir; uygulama açılınca harita çizilmeden diskten gelir.
 * Harita dosyası, çizim biçimi ya da ekran ölçeği değişince eski önbellek silinir. Üst sınır 30 MB.
 * Yalnızca haritanın arka plan iş parçacığından kullanılır.
 */
final class TileDisk {
    /** Çizim stili (renkler, çizgi kalınlıkları) değişince artır: eski karolar geçersiz olur. */
    static final int VER = 1;
    static final long MAX = 30L << 20;

    private final File dir;
    private final int px;
    private ByteBuffer buf;
    private long total = -1;
    private int hits, misses;
    private long readMs, drawMs;

    TileDisk(android.content.Context c, File data, int px) {
        this.px = px;
        String tag = "v" + VER + "_" + data.length() + "_" + (data.lastModified() / 1000) + "_" + px;
        File root = new File(c.getCacheDir(), "karo");
        File[] old = root.listFiles();
        if (old != null) for (File o : old) if (!o.getName().equals(tag)) deleteTree(o);
        dir = new File(root, tag);
        dir.mkdirs();
    }

    private File file(boolean night, int z, int tx, int ty) {
        return new File(dir, (night ? "n" : "d") + z + "_" + tx + "_" + ty);
    }

    /** Diskte varsa karo (reuse bitmap'ine yazar); yoksa null. */
    Bitmap read(boolean night, int z, int tx, int ty, Bitmap reuse) {
        File f = file(night, z, tx, ty);
        int n = px * px * 2;
        if (f.length() != n) return null;
        long t0 = Perf.now();
        try (FileInputStream in = new FileInputStream(f)) {
            ByteBuffer b = buffer(n);
            byte[] arr = b.array();
            int off = 0, r;
            while (off < n && (r = in.read(arr, off, n - off)) > 0) off += r;
            if (off != n) return null;
            Bitmap bm = reuse != null && reuse.getWidth() == px && reuse.isMutable() && reuse.getConfig() == Bitmap.Config.RGB_565
                    ? reuse : Bitmap.createBitmap(px, px, Bitmap.Config.RGB_565);
            b.rewind();
            bm.copyPixelsFromBuffer(b);
            f.setLastModified(System.currentTimeMillis());
            hits++;
            readMs += Perf.now() - t0;
            stats();
            return bm;
        } catch (Throwable t) {
            RxLog.w(t);
            f.delete();
            return null;
        }
    }

    /** Yeni çizilen karoyu kaydet. drawn: çizim süresi (ölçüm için). */
    void write(boolean night, int z, int tx, int ty, Bitmap bm, long drawn) {
        misses++;
        drawMs += drawn;
        stats();
        if (bm == null || bm.getWidth() != px || bm.getConfig() != Bitmap.Config.RGB_565) return;
        int n = px * px * 2;
        File f = file(night, z, tx, ty), tmp = new File(dir, "tmp" + System.identityHashCode(this));
        try {
            ByteBuffer b = buffer(n);
            b.rewind();
            bm.copyPixelsToBuffer(b);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(b.array(), 0, n);
            }
            if (!tmp.renameTo(f)) return;
            if (total < 0) total = size();
            total += n;
            if (total > MAX) trim();
        } catch (Throwable t) {
            RxLog.w(t);
            tmp.delete();
        }
    }

    private ByteBuffer buffer(int n) {
        if (buf == null || buf.capacity() < n) buf = ByteBuffer.allocate(n);
        buf.clear();
        buf.limit(n);
        return buf;
    }

    private long size() {
        long s = 0;
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) s += f.length();
        return s;
    }

    /** En uzun süredir kullanılmayanları sil (sınırın %80'ine kadar). */
    private void trim() {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        long s = size();
        for (File f : fs) {
            if (s <= MAX * 8 / 10) break;
            s -= f.length();
            f.delete();
        }
        total = s;
    }

    private void stats() {
        if ((hits + misses) % 40 != 0) return;
        android.util.Log.i("RXPERF", "harita karoları: " + hits + " diskten (ort " + (hits == 0 ? 0 : readMs / hits) + " ms), "
                + misses + " çizildi (ort " + (misses == 0 ? 0 : drawMs / misses) + " ms)");
    }

    private static void deleteTree(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File c : k) deleteTree(c);
        f.delete();
    }
}
