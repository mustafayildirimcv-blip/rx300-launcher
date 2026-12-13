package tr.rx300.launcher;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Çevrimdışı adres araması (RXA1 dosyası, OSM'den üretilir).
 * Kayıt türleri: 0 = numaralı sokak, 1 = numarasız sokak, 2 = yer adı (şehir/köy/mahalle).
 * Android'e bağımlı değil; masaüstünde test edilebilir.
 */
final class AddressIndex {

    static final class Hit {
        final String title, sub;
        final double lat, lon;
        final int type;
        double km = -1;

        Hit(String t, String s, double la, double lo, int ty) {
            title = t;
            sub = s;
            lat = la;
            lon = lo;
            type = ty;
        }
    }

    private final File file;
    private final long hnBase;
    private final int n;
    private final byte[] type;
    private final int[] lat, lon, hnOff, keyOff, dispOff;
    private final char[] hnCnt;
    /** Bütün kayıtların normalize anahtarları tek dizede: " ad | şehir pk \n" (ASCII). */
    /** Anahtarlar Latin-1 bayt olarak (Java String'i 2 bayt/karakter tutar: yarı bellek). */
    private final byte[] keys;
    private final byte[] disp;

    AddressIndex(File f) throws IOException {
        file = f;
        DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16));
        try {
            byte[] mg = new byte[4];
            in.readFully(mg);
            if (mg[0] != 'R' || mg[1] != 'X' || mg[2] != 'A' || mg[3] != '2') throw new IOException("adres dosyası eski ya da bozuk (RXA2 bekleniyor)");
            n = in.readInt();
            int keyLen = in.readInt(), dispLen = in.readInt();
            in.readInt(); // numara bloğu uzunluğu
            type = new byte[n];
            in.readFully(type);
            lat = ints(in, n);
            lon = ints(in, n);
            hnOff = ints(in, n);
            byte[] hc = new byte[n * 2];
            in.readFully(hc);
            hnCnt = new char[n];
            for (int i = 0; i < n; i++) hnCnt[i] = (char) (((hc[2 * i] & 0xFF) << 8) | (hc[2 * i + 1] & 0xFF));
            keyOff = ints(in, n + 1);
            dispOff = ints(in, n);
            byte[] kb = new byte[keyLen];
            in.readFully(kb);
            keys = kb;
            disp = new byte[dispLen];
            in.readFully(disp);
            hnBase = 4 + 16 + n + 12L * n + 2L * n + 4L * (n + 1) + 4L * n + keyLen + dispLen;
        } finally {
            in.close();
        }
    }

    private String str(int a, int b) {
        try {
            return new String(keys, a, b - a, "ISO-8859-1");
        } catch (java.io.UnsupportedEncodingException e) {
            return "";
        }
    }

    private static byte[] latin1(String s) {
        byte[] b = new byte[s.length()];
        for (int i = 0; i < b.length; i++) {
            char c = s.charAt(i);
            if (c > 0xFF) return null;
            b[i] = (byte) c;
        }
        return b;
    }

    /** Bayt dizisinde alt dizi arama (String.indexOf karşılığı). */
    static int indexOf(byte[] h, byte[] p, int from) {
        if (p.length == 0) return from <= h.length ? from : -1;
        byte f = p[0];
        int max = h.length - p.length;
        for (int i = Math.max(0, from); i <= max; i++) {
            if (h[i] != f) continue;
            int j = 1;
            while (j < p.length && h[i + j] == p[j]) j++;
            if (j == p.length) return i;
        }
        return -1;
    }

    private static int[] ints(DataInputStream in, int c) throws IOException {
        byte[] b = new byte[c * 4];
        in.readFully(b);
        int[] o = new int[c];
        java.nio.ByteBuffer.wrap(b).asIntBuffer().get(o);
        return o;
    }

    /** Görünen ad / şehir / posta kodu (k = 0, 1, 2), sadece sonuçlar için çözülür. */
    private String dispField(int i, int k) {
        int p = dispOff[i];
        for (int j = 0; j < k; j++) while (disp[p++] != 0) ;
        int e = p;
        while (disp[e] != 0) e++;
        try {
            return new String(disp, p, e - p, "UTF-8");
        } catch (java.io.UnsupportedEncodingException x) {
            return "";
        }
    }

    private int entryAt(int pos) {
        int lo = 0, hi = n - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (keyOff[mid] <= pos) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    int size() {
        return n;
    }

    /** Küçük harf, aksansız; ä/ae→a, ö/oe→o, ü/ue→u, ß/ss→s; "straße" → "str"; sadece harf/rakam. Hızlı, regex'siz. */
    static String norm(String s) {
        StringBuilder b = new StringBuilder(s.length() + 4);
        boolean sp = true;
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            String r = null;
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
            } else if (c == 'ß') r = "ss";
            else if (c == 'ä' || c == 'á' || c == 'à' || c == 'â') c = 'a';
            else if (c == 'ö' || c == 'ó' || c == 'ò' || c == 'ô') c = 'o';
            else if (c == 'ü' || c == 'ú' || c == 'ù' || c == 'û') c = 'u';
            else if (c == 'é' || c == 'è' || c == 'ê') c = 'e';
            else if (c == 'ı' || c == 'í' || c == 'î') c = 'i';
            else if (c == 'ş') c = 's';
            else if (c == 'ç') c = 'c';
            else if (c == 'ğ') c = 'g';
            else c = ' ';
            if (r != null) {
                b.append(r);
                sp = false;
            } else if (c == ' ') {
                if (!sp) b.append(' ');
                sp = true;
            } else {
                b.append(c);
                sp = false;
            }
        }
        String o = b.toString().trim();
        // Almanca harfsiz klavye: ä/ae/a, ö/oe/o, ü/ue/u, ß/ss/s hepsi aynı sayılır
        o = o.replace("ae", "a").replace("oe", "o").replace("ue", "u");
        while (o.contains("ss")) o = o.replace("ss", "s");
        int k;
        while ((k = o.indexOf("strase")) >= 0) o = o.substring(0, k) + "str" + o.substring(k + 6); // straße / strasse / strase → str
        return o;
    }

    private static boolean isHn(String t) {
        return t.length() <= 4 && Character.isDigit(t.charAt(0));
    }

    /** "Senefelderstra" / "Senefelderstras(s)" ara yazımlarını indeksteki "str" biçimine eşler. */
    private static String trimPartialStr(String t) {
        if (t.length() >= 6 && t.endsWith("stras")) return t.substring(0, t.length() - 2);
        if (t.length() >= 5 && t.endsWith("stra")) return t.substring(0, t.length() - 1);
        return null;
    }

    /** Sorgu: "leopold 10", "10 leopold", "marienplatz muenchen", "80802", "dachau". */
    List<Hit> search(String q, double refLat, double refLon, int max) {
        String qn = norm(q);
        ArrayList<Hit> out = new ArrayList<>();
        if (qn.isEmpty()) return out;
        String[] all = qn.split(" ");
        ArrayList<String> words = new ArrayList<>();
        String hn = null;
        for (int i = 0; i < all.length; i++) {
            String t = all[i];
            if (hn == null && isHn(t)) hn = t;
            else words.add(t);
        }
        if (words.isEmpty()) return out;
        String first = words.get(0);

        final int K = 60;
        int[] best = new int[K];
        int[] bestS = new int[K];
        int cnt = 0;
        boolean ref = !Double.isNaN(refLat);
        // aday üretimi: en uzun kelime anahtarlar dizesinde aranır (83 bin kaydı tek tek gezmek yerine)
        String anchor = words.get(0);
        for (String w : words) if (w.length() > anchor.length()) anchor = w;
        String anchorAlt = trimPartialStr(anchor);
        String anchorPat = anchorAlt != null ? anchorAlt : anchor;
        String pat = anchorPat.length() >= 3 ? anchorPat : " " + anchorPat;
        int last = -1;
        byte[] pb = latin1(pat);
        if (pb == null) return out;          // Latin-1 dışı karakter: anahtarlarda olamaz (eskiden de eşleşmezdi)
        for (int pos = indexOf(keys, pb, 0); pos >= 0; pos = indexOf(keys, pb, pos + 1)) {
            int i = entryAt(pos);
            if (i == last) continue;
            last = i;
            String k = str(keyOff[i], keyOff[i + 1] - 1);
            int bar = k.indexOf(" | ");
            String nm = k.substring(0, bar + 1), ct = k.substring(bar + 2);
            int score = 0;
            boolean ok = true;
            for (int w = 0; w < words.size(); w++) {
                String t = words.get(w);
                String tAlt = trimPartialStr(t);
                int s = 0;
                if (nm.contains(" " + t) || (tAlt != null && nm.contains(" " + tAlt))) {
                    boolean startMatch = nm.startsWith(" " + t) || (tAlt != null && nm.startsWith(" " + tAlt));
                    s = (w == 0 && startMatch) ? 100 : 60;
                } else if (t.length() >= 3 && (nm.contains(t) || (tAlt != null && nm.contains(tAlt)))) s = 35;
                else if (ct.contains(" " + t) || (tAlt != null && ct.contains(" " + tAlt))) s = 25;
                if (s == 0) {
                    ok = false;
                    break;
                }
                score += s;
            }
            if (!ok) continue;
            String nt = nm.trim();
            if (nt.equals(qn) || nt.equals(first)) score += 40;
            if (type[i] == 2 && words.size() == 1) score += 30;
            if (type[i] == 0) score += 5;
            if (hn != null && type[i] != 0) score -= 40;
            if (ref) {
                double km = dist(refLat, refLon, lat[i] / 1e6, lon[i] / 1e6);
                score -= (int) Math.min(60, km / 2.5);
            }
            if (cnt < K) {
                best[cnt] = i;
                bestS[cnt++] = score;
            } else {
                int mi = 0;
                for (int q2 = 1; q2 < K; q2++) if (bestS[q2] < bestS[mi]) mi = q2;
                if (score > bestS[mi]) {
                    best[mi] = i;
                    bestS[mi] = score;
                }
            }
        }
        Integer[] ord = new Integer[cnt];
        for (int k = 0; k < cnt; k++) ord[k] = k;
        final int[] bs = bestS;
        java.util.Arrays.sort(ord, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return bs[b] - bs[a];
            }
        });
        RandomAccessFile raf = null;
        ArrayList<Hit> streetsOnly = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        try {
            for (int k = 0; k < cnt; k++) {
                int i = best[ord[k]];
                String sub = place(i);
                if (hn != null && type[i] == 0 && hnCnt[i] > 0) {
                    if (raf == null) raf = new RandomAccessFile(file, "r");
                    for (Hit x : numbers(raf, i, hn, sub)) if (seen.add(x.title + "|" + x.sub)) out.add(x);
                    if (out.size() >= max) break;
                }
                String nmD = dispField(i, 0);
                if (seen.add(nmD + "|" + dispField(i, 1))) streetsOnly.add(new Hit(nmD, sub, lat[i] / 1e6, lon[i] / 1e6, type[i]));
            }
        } catch (IOException ignored) {
            RxLog.w(ignored);
        } finally {
            if (raf != null) try {
                raf.close();
            } catch (IOException ignored) {
                RxLog.w(ignored);
            }
        }
        for (Hit h : streetsOnly) {
            if (out.size() >= max) break;
            out.add(h);
        }
        if (ref) for (Hit h : out) h.km = dist(refLat, refLon, h.lat, h.lon);
        return out;
    }

    private String place(int i) {
        String c = dispField(i, 1), p = dispField(i, 2);
        if (type[i] == 2) {
            String t = c.isEmpty() ? "Yerleşim" : c;
            return p.isEmpty() ? t : p + " · " + t;
        }
        if (p.isEmpty()) return c;
        if (c.isEmpty()) return p;
        return p + " " + c;
    }

    private List<Hit> numbers(RandomAccessFile raf, int i, String hn, String sub) throws IOException {
        ArrayList<Hit> exact = new ArrayList<>(), pre = new ArrayList<>();
        raf.seek(hnBase + hnOff[i]);
        DataInputStream in = new DataInputStream(new BufferedInputStream(new java.io.FileInputStream(raf.getFD()), 8192));
        // FileInputStream(getFD) RandomAccessFile konumundan okur
        int c = hnCnt[i];
        String nmD = dispField(i, 0);
        for (int k = 0; k < c; k++) {
            String num = in.readUTF();
            int la = in.readInt(), lo = in.readInt();
            String nn = num.toLowerCase(Locale.GERMAN).replace(" ", "");
            if (nn.equals(hn)) exact.add(new Hit(nmD + " " + num, sub, la / 1e6, lo / 1e6, 0));
            else if (nn.startsWith(hn) && pre.size() < 4) pre.add(new Hit(nmD + " " + num, sub, la / 1e6, lo / 1e6, 0));
        }
        exact.addAll(pre);
        return exact;
    }

    static double dist(double la1, double lo1, double la2, double lo2) {
        double x = (lo2 - lo1) * Math.cos(Math.toRadians((la1 + la2) / 2));
        double y = la2 - la1;
        return Math.sqrt(x * x + y * y) * 111.2;
    }
}
