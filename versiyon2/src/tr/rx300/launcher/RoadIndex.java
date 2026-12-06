package tr.rx300.launcher;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.util.Calendar;

/**
 * OpenStreetMap'ten hazırlanmış çevrimdışı yol dosyası (roads.bin, "RXR1").
 * Konuma en yakın yolu, o yönde geçerli hız sınırını, ileriki sınır değişimini ve radarları bulur.
 */
final class RoadIndex {

    static final int NONE = 255;           // sınırsız
    static final Charset UTF8 = Charset.forName("UTF-8");

    static final class Result {
        String ref, name;
        int type;
        int limit;                // 0 bilinmiyor, 255 sınırsız
        boolean estimated;        // yol tipinden tahmin
        boolean conditional;      // saate bağlı sınır şu an geçerli
        boolean tunnel;
        double dist;              // yola uzaklık (m)
        // ileride
        int nextLimit = -1;
        double nextDist;
        // radar
        double camDist = -1;
        int camLimit;

        String label() {
            if (ref != null && !ref.isEmpty()) return ref.replace(" ", "");
            return name == null ? "" : name;
        }
    }

    private final MappedByteBuffer m;
    private final float minLat, minLon, cellLat, cellLon;
    private final int rows, cols, nCams;
    private final int oWays, oNodes, oChunks, oCellOff, oCellList, oStrOff, oStrBlob, oCams;
    private final int nChunks;

    RoadIndex(File f) throws Exception {
        RandomAccessFile raf = new RandomAccessFile(f, "r");
        FileChannel ch = raf.getChannel();
        m = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
        m.order(ByteOrder.LITTLE_ENDIAN);
        if (m.get(0) != 'R' || m.get(1) != 'X' || m.get(2) != 'R' || m.get(3) != '1') throw new Exception("roads.bin biçimi yanlış");
        minLat = m.getFloat(8);
        minLon = m.getFloat(12);
        cellLat = m.getFloat(16);
        cellLon = m.getFloat(20);
        rows = m.getInt(24);
        cols = m.getInt(28);
        nChunks = m.getInt(40);
        nCams = m.getInt(48);
        oWays = m.getInt(52);
        oNodes = m.getInt(56);
        oChunks = m.getInt(60);
        oCellOff = m.getInt(64);
        oCellList = m.getInt(68);
        oStrOff = m.getInt(72);
        oStrBlob = m.getInt(76);
        oCams = m.getInt(80);
    }

    // ---- temel okuyucular
    private int wType(int w) { return m.get(oWays + 16 * w) & 255; }
    private int wFw(int w) { return m.get(oWays + 16 * w + 1) & 255; }
    private int wBw(int w) { return m.get(oWays + 16 * w + 2) & 255; }
    private int wFlags(int w) { return m.get(oWays + 16 * w + 3) & 255; }
    private int wRef(int w) { return m.getInt(oWays + 16 * w + 4); }
    private int wName(int w) { return m.getInt(oWays + 16 * w + 8); }
    private int wCond(int w) { return m.getInt(oWays + 16 * w + 12); }
    private int nLat(int n) { return m.getInt(oNodes + 8 * n); }
    private int nLon(int n) { return m.getInt(oNodes + 8 * n + 4); }
    private int cWay(int c) { return m.getInt(oChunks + 12 * c); }
    private int cStart(int c) { return m.getInt(oChunks + 12 * c + 4); }
    private int cCount(int c) { return m.getShort(oChunks + 12 * c + 8) & 0xFFFF; }

    private String str(int i) {
        if (i < 0) return "";
        int a = m.getInt(oStrOff + 4 * i), b = m.getInt(oStrOff + 4 * i + 4);
        byte[] buf = new byte[b - a];
        for (int k = 0; k < buf.length; k++) buf[k] = m.get(oStrBlob + a + k);
        return new String(buf, UTF8);
    }

    private static double bearing(double la1, double lo1, double la2, double lo2) {
        double kx = Math.cos(Math.toRadians(la1));
        return (Math.toDegrees(Math.atan2((lo2 - lo1) * kx, la2 - la1)) + 360) % 360;
    }

    private static double angDiff(double a, double b) {
        double d = Math.abs(((a - b) % 360 + 540) % 360 - 180);
        return d;
    }

    /** Yol tipi ve yöne göre geçerli sınır. */
    private int limitOf(int w, boolean forward, Result r) {
        int v = forward ? wFw(w) : wBw(w);
        if (r != null) {
            r.estimated = false;
            r.conditional = false;
        }
        int cond = wCond(w);
        if (cond >= 0) {
            int c = conditional(str(cond));
            if (c > 0) {
                if (r != null) r.conditional = true;
                return c;
            }
        }
        if (v != 0) return v;
        int t = wType(w);
        if (t == 12) {   // residential
            if (r != null) r.estimated = true;
            return 50;
        }
        if (t == 13) {   // living_street: yapı hızı
            if (r != null) r.estimated = true;
            return 7;
        }
        if (t == 1) return NONE;
        return 0;
    }

    /** "30 @ (Mo-Fr 07:00-18:00)" gibi koşullu sınırları şu ana göre değerlendirir; geçerli değilse 0. */
    static int conditional(String s) {
        return conditional(s, Calendar.getInstance());
    }

    /** Test edilebilir sürüm: verilen zamana göre. */
    static int conditional(String s, Calendar now) {
        if (s == null || s.isEmpty()) return 0;
        for (String part : s.split(";(?![^()]*\\))")) {
            String[] kv = part.split("@", 2);
            if (kv.length < 2) continue;
            int val;
            try {
                val = Integer.parseInt(kv[0].trim().replaceAll("[^0-9]", ""));
            } catch (Exception e) {
                continue;
            }
            String c = kv[1].trim();
            if (c.startsWith("(")) c = c.substring(1);
            if (c.endsWith(")")) c = c.substring(0, c.length() - 1);
            String lc = c.toLowerCase();
            if (lc.contains("wet") || lc.contains("snow") || lc.contains("weight") || lc.contains("hgv")) continue;
            if (matchesTime(c, now)) return val;
        }
        return 0;
    }

    private static final String[] DAYS = {"Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"};

    private static boolean matchesTime(String spec, Calendar now) {
        int dow = now.get(Calendar.DAY_OF_WEEK) - 1;
        int min = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        for (String rule : spec.split(";")) {
            rule = rule.trim();
            if (rule.isEmpty() || rule.toLowerCase().contains("off")) continue;
            boolean dayOk = true;
            String times = rule;
            java.util.regex.Matcher dm = java.util.regex.Pattern.compile("^([A-Z][a-z](?:[-,][A-Z][a-z])*)\\s*(.*)$").matcher(rule);
            if (dm.find()) {
                dayOk = dayMatch(dm.group(1), dow);
                times = dm.group(2);
            }
            if (!dayOk) continue;
            if (times.trim().isEmpty()) return true;
            java.util.regex.Matcher tm = java.util.regex.Pattern.compile("(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})").matcher(times);
            while (tm.find()) {
                int a = Integer.parseInt(tm.group(1)) * 60 + Integer.parseInt(tm.group(2));
                int b = Integer.parseInt(tm.group(3)) * 60 + Integer.parseInt(tm.group(4));
                if (a <= b ? (min >= a && min < b) : (min >= a || min < b)) return true;
            }
        }
        return false;
    }

    private static boolean dayMatch(String d, int dow) {
        for (String p : d.split(",")) {
            String[] r = p.split("-");
            int a = idx(r[0]), b = r.length > 1 ? idx(r[1]) : a;
            if (a < 0 || b < 0) continue;
            if (a <= b ? (dow >= a && dow <= b) : (dow >= a || dow <= b)) return true;
        }
        return false;
    }

    private static int idx(String s) {
        for (int i = 0; i < 7; i++) if (DAYS[i].equals(s.trim())) return i;
        return -1;
    }

    // ---- sorgu

    /**
     * @param heading gidiş yönü (derece) ya da -1
     * @param kmh     hız
     */
    Result query(double lat, double lon, double heading, double kmh, boolean cams) {
        int r = (int) ((lat - minLat) / cellLat), c = (int) ((lon - minLon) / cellLon);
        if (r < 1 || c < 1 || r >= rows - 1 || c >= cols - 1) return null;
        double kx = 111320 * Math.cos(Math.toRadians(lat)), ky = 110540;
        double best = 1e18;
        int bChunk = -1, bSeg = -1;
        double bU = 0;
        boolean useHead = heading >= 0 && kmh > 8;
        for (int rr = r - 1; rr <= r + 1; rr++) {
            for (int cc = c - 1; cc <= c + 1; cc++) {
                int cell = rr * cols + cc;
                int a = m.getInt(oCellOff + 4 * cell), b = m.getInt(oCellOff + 4 * cell + 4);
                for (int k = a; k < b; k++) {
                    int ci = m.getInt(oCellList + 4 * k);
                    int w = cWay(ci), st = cStart(ci), n = cCount(ci);
                    int t = wType(w);
                    double pen = t == 15 ? 25 : (t == 13 ? 10 : 0);
                    if (kmh > 70 && t >= 11) pen += 30;      // hızlıyken küçük sokak olamaz
                    for (int j = 0; j < n - 1; j++) {
                        double ax = (nLon(st + j) / 1e6 - lon) * kx, ay = (nLat(st + j) / 1e6 - lat) * ky;
                        double bx = (nLon(st + j + 1) / 1e6 - lon) * kx, by = (nLat(st + j + 1) / 1e6 - lat) * ky;
                        double dx = bx - ax, dy = by - ay, L = dx * dx + dy * dy;
                        double u = L == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / L));
                        double d = Math.hypot(ax + u * dx, ay + u * dy) + pen;
                        if (useHead && L > 0) {
                            double brg = (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;
                            double diff = angDiff(brg, heading);
                            int fl = wFlags(w) & 3;
                            if (fl == 1 && diff > 100) d += 40;        // tek yön, ters
                            if (fl == 2 && diff < 80) d += 40;
                            d += Math.min(diff, 180 - diff) * 0.4;
                        }
                        if (d < best) {
                            best = d;
                            bChunk = ci;
                            bSeg = j;
                            bU = u;
                        }
                    }
                }
            }
        }
        if (bChunk < 0 || best > 60) return null;
        Result res = new Result();
        int w = cWay(bChunk), st = cStart(bChunk);
        res.type = wType(w);
        res.ref = str(wRef(w));
        res.name = str(wName(w));
        res.tunnel = (wFlags(w) & 4) != 0;
        res.dist = best;
        double segBrg = bearing(nLat(st + bSeg) / 1e6, nLon(st + bSeg) / 1e6, nLat(st + bSeg + 1) / 1e6, nLon(st + bSeg + 1) / 1e6);
        boolean forward = heading < 0 || angDiff(segBrg, heading) <= 90;
        if (heading < 0 && (wFlags(w) & 3) == 2) forward = false;
        res.limit = limitOf(w, forward, res);
        if (kmh > 15 && heading >= 0) ahead(res, bChunk, bSeg, bU, forward);
        if (cams && heading >= 0) radar(res, lat, lon, heading, Math.max(800, kmh / 3.6 * 30));
        return res;
    }

    /** Gidiş yönünde 1500 m'ye kadar ilerleyip ilk sınır değişimini bulur. */
    private void ahead(Result res, int ci, int seg, double u, boolean forward) {
        int cur = res.limit;
        int w = cWay(ci);
        // segmentteki kalan mesafe
        int st = cStart(ci);
        int g = forward ? st + seg + 1 : st + seg;     // varılacak düğüm
        double plat = nLat(st + seg) / 1e6 + (nLat(st + seg + 1) - nLat(st + seg)) / 1e6 * u;
        double plon = nLon(st + seg) / 1e6 + (nLon(st + seg + 1) - nLon(st + seg)) / 1e6 * u;
        double dist = dm(plat, plon, nLat(g) / 1e6, nLon(g) / 1e6);
        int chunk = ci;
        int pos = forward ? seg + 1 : seg;           // chunk içindeki düğüm konumu
        int dir = forward ? 1 : -1;
        double lastBrg = forward
                ? bearing(nLat(st + seg) / 1e6, nLon(st + seg) / 1e6, nLat(st + seg + 1) / 1e6, nLon(st + seg + 1) / 1e6)
                : bearing(nLat(st + seg + 1) / 1e6, nLon(st + seg + 1) / 1e6, nLat(st + seg) / 1e6, nLon(st + seg) / 1e6);
        int hops = 0;
        while (dist < 1500 && hops < 40) {
            hops++;
            int n = cCount(chunk);
            int cst = cStart(chunk);
            int next = pos + dir;
            if (next >= 0 && next < n) {
                double d = dm(nLat(cst + pos) / 1e6, nLon(cst + pos) / 1e6, nLat(cst + next) / 1e6, nLon(cst + next) / 1e6);
                lastBrg = bearing(nLat(cst + pos) / 1e6, nLon(cst + pos) / 1e6, nLat(cst + next) / 1e6, nLon(cst + next) / 1e6);
                dist += d;
                pos = next;
                continue;
            }
            // chunk sonu: aynı yolun devamı mı?
            int nc = chunk + dir;
            if (nc >= 0 && nc < nChunks && cWay(nc) == w) {
                chunk = nc;
                pos = dir > 0 ? 0 : cCount(nc) - 1;
                continue;
            }
            // kavşak: bu düğümden devam eden en uygun yolu bul
            int vLat = nLat(cst + pos), vLon = nLon(cst + pos);
            int[] nextStep = junction(vLat, vLon, w, lastBrg);
            if (nextStep == null) return;
            chunk = nextStep[0];
            pos = nextStep[1];
            dir = nextStep[2];
            int nw = cWay(chunk);
            int lim = limitOf(nw, dir > 0, null);
            w = nw;
            if (lim != 0 && lim != cur) {
                res.nextLimit = lim;
                res.nextDist = dist;
                return;
            }
        }
    }

    /** {chunk, konum, yön} ya da null. */
    private int[] junction(int vLat, int vLon, int fromWay, double brg) {
        double lat = vLat / 1e6, lon = vLon / 1e6;
        int r = (int) ((lat - minLat) / cellLat), c = (int) ((lon - minLon) / cellLon);
        if (r < 0 || c < 0 || r >= rows || c >= cols) return null;
        int cell = r * cols + c;
        int a = m.getInt(oCellOff + 4 * cell), b = m.getInt(oCellOff + 4 * cell + 4);
        double bestDiff = 70;
        int[] best = null;
        for (int k = a; k < b; k++) {
            int ci = m.getInt(oCellList + 4 * k);
            int w = cWay(ci);
            if (w == fromWay) continue;
            int t = wType(w);
            if (t == 15) continue;
            int st = cStart(ci), n = cCount(ci);
            for (int j = 0; j < n; j++) {
                if (nLat(st + j) != vLat || nLon(st + j) != vLon) continue;
                int fl = wFlags(w) & 3;
                for (int dir = -1; dir <= 1; dir += 2) {
                    if (fl == 1 && dir < 0) continue;
                    if (fl == 2 && dir > 0) continue;
                    int cc = ci, pj = j, nj = j + dir;
                    if (nj < 0 || nj >= n) {
                        int nc = ci + dir;
                        if (nc < 0 || nc >= nChunks || cWay(nc) != w) continue;
                        cc = nc;
                        pj = dir > 0 ? 0 : cCount(nc) - 1;
                        nj = pj + dir;
                    }
                    int cs = cStart(cc);
                    double nb = bearing(lat, lon, nLat(cs + nj) / 1e6, nLon(cs + nj) / 1e6);
                    double diff = angDiff(nb, brg);
                    if (diff < bestDiff) {
                        bestDiff = diff;
                        best = new int[]{cc, pj, dir};
                    }
                }
            }
        }
        return best;
    }

    /** En yakın radar: {mesafe m, sınır, 1=ileride 0=değil}; yoksa null. */
    double[] nearestCam(double lat, double lon, double heading) {
        double bestD = 1e18;
        double[] best = null;
        for (int i = 0; i < nCams; i++) {
            int o = oCams + 12 * i;
            double cl = m.getInt(o) / 1e6, co = m.getInt(o + 4) / 1e6;
            double d = dm(lat, lon, cl, co);
            if (d < bestD) {
                bestD = d;
                boolean ahead = heading >= 0 && angDiff(bearing(lat, lon, cl, co), heading) < 60;
                best = new double[]{d, m.get(o + 8) & 255, ahead ? 1 : 0};
            }
        }
        return best;
    }

    private void radar(Result res, double lat, double lon, double heading, double range) {
        double bestD = 1e9;
        for (int i = 0; i < nCams; i++) {
            int o = oCams + 12 * i;
            double cl = m.getInt(o) / 1e6, co = m.getInt(o + 4) / 1e6;
            double d = dm(lat, lon, cl, co);
            if (d > range || d < 15) continue;
            double brg = bearing(lat, lon, cl, co);
            if (angDiff(brg, heading) > 25) continue;
            int dir = m.getShort(o + 10);
            if (dir >= 0 && angDiff(dir, heading) > 60) continue;
            if (d < bestD) {
                bestD = d;
                res.camDist = d;
                res.camLimit = m.get(o + 8) & 255;
            }
        }
    }

    static double dm(double la1, double lo1, double la2, double lo2) {
        double kx = 111320 * Math.cos(Math.toRadians(la1));
        return Math.hypot((lo2 - lo1) * kx, (la2 - la1) * 110540);
    }
}
