package tr.rx300.launcher;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ana ekran haritasının verisi (tools/mapgen.py ile üretilen harita.bin).
 * Sadece karo dizini bellekte tutulur; karolar istendikçe diskten okunup açılır (son 40 karo önbellekte).
 * Saf Java: bilgisayarda test edilebilir.
 */
final class MapData {
    static final int EXT = 4096;
    static final int DETAIL_Z = 14, LOW_Z = 10;

    /** Bir veri karosu. pts[öğe][parça] = x0,y0,x1,y1… (karo birimi, 0..4096, tampon taşabilir). */
    static final class Tile {
        int z, x, y;
        String[] names;
        byte[] cls;
        int[] name;      // -1 = adsız
        int[][][] pts;
        /** Öğe başına sınır kutusu: minx, miny, maxx, maxy (karo dışındakileri çizmeden atlamak için). */
        int[] bb;
    }

    private final RandomAccessFile f;
    private final HashMap<Long, long[]> idx = new HashMap<>();
    private final LinkedHashMap<Long, Tile> cache = new LinkedHashMap<Long, Tile>(48, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Tile> e) {
            return size() > 40;
        }
    };
    private static final Tile EMPTY = new Tile();

    static {
        EMPTY.names = new String[0];
        EMPTY.cls = new byte[0];
        EMPTY.name = new int[0];
        EMPTY.pts = new int[0][][];
        EMPTY.bb = new int[0];
    }

    private MapData(RandomAccessFile f) throws IOException {
        this.f = f;
        byte[] m = new byte[6];
        f.readFully(m);
        if (!"RXMAP1".equals(new String(m, "ASCII"))) throw new IOException("harita.bin biçimi tanınmadı");
        int n = f.readInt();
        byte[] ix = new byte[n * 17];
        f.readFully(ix);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(ix);
        for (int i = 0; i < n; i++) {
            int z = b.get(), x = b.getInt(), y = b.getInt(), o = b.getInt(), l = b.getInt();
            idx.put(key(z, x, y), new long[]{o, l});
        }
    }

    /** Son açılış hatası (ekranda gösterilir). */
    static volatile String lastError = "";

    static MapData open(File file) {
        try {
            if (file == null || !file.isFile()) {
                lastError = "dosya yok";
                return null;
            }
            return new MapData(new RandomAccessFile(file, "r"));
        } catch (Throwable t) {
            lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            t.printStackTrace();
            return null;
        }
    }

    private boolean decodeWarned;

    /** Dosyayı kapat (görünüm ayrılınca; sonra get() boş karo döner). */
    synchronized void close() {
        try {
            f.close();
        } catch (Throwable ignored) {
        }
        cache.clear();
    }

    int tileCount() {
        return idx.size();
    }

    static long key(int z, int x, int y) {
        return ((long) z << 50) | ((long) x << 25) | (long) y;
    }

    /** Karo yoksa (bölge dışı ya da boş) boş karo döner, null dönmez. */
    synchronized Tile get(int z, int x, int y) {
        long k = key(z, x, y);
        Tile t = cache.get(k);
        if (t != null) return t;
        long[] e = idx.get(k);
        t = EMPTY;
        if (e != null) {
            try {
                byte[] raw = new byte[(int) e[1]];
                f.seek(e[0]);
                f.readFully(raw);
                t = decode(inflate(raw));
                t.z = z;
                t.x = x;
                t.y = y;
            } catch (Throwable err) {
                if (!decodeWarned) {          // bozuk karo: bir kez kayda yaz, boş karo göster
                    decodeWarned = true;
                    System.err.println("RX harita karosu okunamadı " + z + "/" + x + "/" + y + ": " + err);   // masaüstü testlerinde de derlensin
                }
                t = EMPTY;
            }
        }
        cache.put(k, t);
        return t;
    }

    private static byte[] inflate(byte[] in) throws java.util.zip.DataFormatException {
        java.util.zip.Inflater inf = new java.util.zip.Inflater();
        inf.setInput(in);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(in.length * 3);
        byte[] buf = new byte[8192];
        while (!inf.finished()) {
            int n = inf.inflate(buf);
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break;
            o.write(buf, 0, n);
        }
        inf.end();
        return o.toByteArray();
    }

    private static final class R {
        final byte[] b;
        int p;

        R(byte[] b) {
            this.b = b;
        }

        int v() {
            int r = 0, s = 0;
            while (true) {
                int c = b[p++] & 0xFF;
                r |= (c & 0x7F) << s;
                if (c < 0x80) return r;
                s += 7;
            }
        }

        int z() {
            int u = v();
            return (u >>> 1) ^ -(u & 1);
        }
    }

    static Tile decode(byte[] b) throws IOException {
        R r = new R(b);
        Tile t = new Tile();
        int nn = r.v();
        t.names = new String[nn];
        for (int i = 0; i < nn; i++) {
            int l = r.v();
            t.names[i] = new String(b, r.p, l, "UTF-8");
            r.p += l;
        }
        int n = r.v();
        t.cls = new byte[n];
        t.name = new int[n];
        t.pts = new int[n][][];
        t.bb = new int[n * 4];
        for (int i = 0; i < n; i++) {
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
            t.cls[i] = b[r.p++];
            t.name[i] = r.v() - 1;
            int np = r.v();
            int[][] parts = new int[np][];
            for (int j = 0; j < np; j++) {
                int c = r.v();
                int[] a = new int[c * 2];
                int x = 0, y = 0;
                for (int k = 0; k < c; k++) {
                    x += r.z();
                    y += r.z();
                    a[2 * k] = x;
                    a[2 * k + 1] = y;
                    if (x < x0) x0 = x;
                    if (x > x1) x1 = x;
                    if (y < y0) y0 = y;
                    if (y > y1) y1 = y;
                }
                parts[j] = a;
            }
            t.pts[i] = parts;
            t.bb[4 * i] = x0;
            t.bb[4 * i + 1] = y0;
            t.bb[4 * i + 2] = x1;
            t.bb[4 * i + 3] = y1;
        }
        return t;
    }

    /** Takipte hıza göre yakınlık: şehir içi yakın, otoyolda uzak. */
    static float autoZoom(float kmh) {
        return kmh < 35 ? 16f : kmh < 70 ? 15f : kmh < 105 ? 14.5f : 14f;
    }

    /**
     * Dinamik takip yakınlığı: otoyolda (> 90 km/h) geniş açı, kavşağa 300 m kala yumuşak yakınlaşma.
     * distToTurnM < 0 ise aktif dönüş yok.
     */
    static float autoZoom(float kmh, double distToTurnM) {
        float base;
        if (kmh <= 30f) base = 16.2f;
        else if (kmh <= 70f) base = 16.2f - (kmh - 30f) / 40f * 1.0f;      // 16.2 -> 15.2
        else if (kmh <= 90f) base = 15.2f - (kmh - 70f) / 20f * 0.6f;      // 15.2 -> 14.6
        else base = Math.max(13.7f, 14.6f - (kmh - 90f) / 40f * 0.9f);     // >90 km/h: 14.6 -> 13.7 (geniş açı)

        if (distToTurnM >= 0 && distToTurnM < 300.0) {
            float t = (float) ((300.0 - distToTurnM) / 300.0);
            float smooth = t * t * (3f - 2f * t);
            float junctionZ = 16.4f;
            if (junctionZ > base) base += (junctionZ - base) * smooth;
        }
        return base;
    }

    // ---------------- Web Mercator (dünya 0..1)

    static double mx(double lon) {
        return (lon + 180.0) / 360.0;
    }

    static double my(double lat) {
        double s = Math.sin(Math.toRadians(lat));
        return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
    }

    static double lon(double x) {
        return x * 360.0 - 180.0;
    }

    static double lat(double y) {
        double n = Math.PI - 2 * Math.PI * y;
        return Math.toDegrees(Math.atan(Math.sinh(n)));
    }
}
