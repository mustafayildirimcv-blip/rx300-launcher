package tr.rx300.launcher;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;

/**
 * İnternetsiz rota ağı (tools/routegen.py → route.bin) ve A* rota motoru.
 * Dosya belleğe eşlenir (MappedByteBuffer): Java yığınına yüklenmez, çöp toplayıcıya yük olmaz.
 * Saf Java: bilgisayarda test edilir.
 */
final class RouteGraph {
    final int N, M, A, G, R, S, rows, cols, K;
    final double la0, lo0, dLa, dLo;
    private final IntBuffer nLat, nLon, first, arcTo, arcEdge, arcCost, eFrom, eTo, eGeo, eLen, eName, eInfo, gLat, gLon,
            rVia, rFrom, rTo, rType, cellFirst, cellEdge, nameOfs;
    private final java.nio.ByteBuffer buf;
    private final int namesBase;

    static final int REV = 0x80000000;

    private RouteGraph(java.nio.ByteBuffer b) throws java.io.IOException {
        buf = b;
        b.order(ByteOrder.LITTLE_ENDIAN);
        byte[] m = new byte[8];
        b.get(m);
        if (m[0] != 'R' || m[1] != 'X' || m[2] != 'R' || m[3] != 'T' || m[4] != '1') throw new java.io.IOException("route.bin biçimi tanınmadı");
        N = b.getInt(); M = b.getInt(); A = b.getInt(); G = b.getInt(); R = b.getInt(); S = b.getInt();
        rows = b.getInt(); cols = b.getInt();
        la0 = b.getInt() / 1e6; lo0 = b.getInt() / 1e6; dLa = b.getInt() / 1e6; dLo = b.getInt() / 1e6;
        K = b.getInt();
        int p = b.position();
        int[] pos = {p};
        nLat = view(pos, N); nLon = view(pos, N); first = view(pos, N + 1);
        arcTo = view(pos, A); arcEdge = view(pos, A); arcCost = view(pos, A);
        eFrom = view(pos, M); eTo = view(pos, M); eGeo = view(pos, M + 1); eLen = view(pos, M); eName = view(pos, M); eInfo = view(pos, M);
        gLat = view(pos, G); gLon = view(pos, G);
        rVia = view(pos, R); rFrom = view(pos, R); rTo = view(pos, R); rType = view(pos, R);
        cellFirst = view(pos, rows * cols + 1); cellEdge = view(pos, K);
        nameOfs = view(pos, S + 1);
        namesBase = pos[0];
    }

    private IntBuffer view(int[] pos, int n) {
        java.nio.ByteBuffer d = buf.duplicate();
        d.order(ByteOrder.LITTLE_ENDIAN);
        d.position(pos[0]);
        d.limit(pos[0] + n * 4);
        pos[0] += n * 4;
        return d.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
    }

    /** Son açılış hatası (ekranda gösterilir). */
    static volatile String lastError = "";

    static RouteGraph open(File f) {
        if (f == null || !f.isFile()) {
            lastError = "dosya yok: " + f;
            return null;
        }
        RandomAccessFile r = null;
        try {
            r = new RandomAccessFile(f, "r");
            FileChannel ch = r.getChannel();
            MappedByteBuffer mb = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
            return new RouteGraph(mb);             // eşleme kanal kapanınca da geçerli kalır; kanalı açık bırakıyoruz
        } catch (Throwable t) {
            lastError = t.getClass().getSimpleName() + ": " + t.getMessage() + " (" + f.length() + " bayt)";
            t.printStackTrace();
            if (r != null) try { r.close(); } catch (Throwable ignored) { /* yok */ }
            return null;
        }
    }

    // ---------------- kenar bilgisi

    int edgeLenM10(int e) { return eLen.get(e); }
    int edgeClass(int e) { return eInfo.get(e) & 255; }
    boolean roundabout(int e) { return (eInfo.get(e) & 256) != 0; }
    boolean fwd(int e) { return (eInfo.get(e) & 512) != 0; }
    boolean bwd(int e) { return (eInfo.get(e) & 1024) != 0; }
    int from(int e) { return eFrom.get(e); }
    int to(int e) { return eTo.get(e); }

    String name(int e) {
        int i = eName.get(e);
        int a = nameOfs.get(i), b = nameOfs.get(i + 1);
        if (b <= a) return "";
        byte[] s = new byte[b - a];
        java.nio.ByteBuffer d = buf.duplicate();
        d.position(namesBase + a);
        d.get(s);
        try {
            return new String(s, "UTF-8");
        } catch (Exception ex) {
            return "";
        }
    }

    /** Kenarın geçiş süresi (desisaniye), verilen yönde; yön kapalıysa -1. */
    int edgeCost(int e, boolean reverse) {
        int v = reverse ? eTo.get(e) : eFrom.get(e);
        int want = reverse ? (e | REV) : e;
        for (int k = first.get(v); k < first.get(v + 1); k++) if (arcEdge.get(k) == want) return arcCost.get(k);
        return -1;
    }

    /** Kenar geometrisi (lat, lon dizileri), from→to yönünde. */
    double[][] geom(int e) {
        int a = eGeo.get(e), b = eGeo.get(e + 1);
        double[] la = new double[b - a], lo = new double[b - a];
        for (int i = a; i < b; i++) {
            la[i - a] = gLat.get(i) / 1e6;
            lo[i - a] = gLon.get(i) / 1e6;
        }
        return new double[][]{la, lo};
    }

    // ---------------- yola oturtma

    /** Bir noktanın en yakın yola izdüşümü. */
    static final class Snap {
        int edge;
        double along;   // kenar başından metre
        double len;     // kenar uzunluğu (m)
        double dist;    // noktaya uzaklık (m)
        double lat, lon;
        boolean allowFwd, allowBwd;
    }

    /**
     * heading: araç yönü (derece) ya da NaN. Verilirse yönüne ters akan tarafı kapatır (yeniden hesaplamada geri dönüş önerme).
     */
    Snap snap(double lat, double lon, double heading, double maxM) {
        int r0 = (int) ((lat - la0) / dLa), c0 = (int) ((lon - lo0) / dLo);
        double kx = Math.cos(Math.toRadians(lat)) * 111320.0, ky = 110540.0;
        Snap best = null;
        for (int ring = 1; ring <= 2 && best == null; ring++) {
            for (int r = r0 - ring; r <= r0 + ring; r++) {
                for (int c = c0 - ring; c <= c0 + ring; c++) {
                    if (r < 0 || c < 0 || r >= rows || c >= cols) continue;
                    int cell = r * cols + c;
                    for (int q = cellFirst.get(cell); q < cellFirst.get(cell + 1); q++) {
                        int e = cellEdge.get(q);
                        int a = eGeo.get(e), b = eGeo.get(e + 1);
                        double acc = 0;
                        for (int i = a; i < b - 1; i++) {
                            double x1 = (gLon.get(i) / 1e6 - lon) * kx, y1 = (gLat.get(i) / 1e6 - lat) * ky;
                            double x2 = (gLon.get(i + 1) / 1e6 - lon) * kx, y2 = (gLat.get(i + 1) / 1e6 - lat) * ky;
                            double dx = x2 - x1, dy = y2 - y1, L2 = dx * dx + dy * dy, sl = Math.sqrt(L2);
                            double t = L2 == 0 ? 0 : Math.max(0, Math.min(1, -(x1 * dx + y1 * dy) / L2));
                            double px = x1 + t * dx, py = y1 + t * dy;
                            double d = Math.sqrt(px * px + py * py);
                            double score = d;
                            boolean f = fwd(e), bw = bwd(e);
                            if (!Double.isNaN(heading) && sl > 0) {
                                double brg = Math.toDegrees(Math.atan2(dx, dy));
                                double diff = Math.abs(((brg - heading) % 360 + 540) % 360 - 180);
                                if (diff < 60) { bw = false; }
                                else if (diff > 120) { f = false; }
                                else score += 15;            // yola dik: muhtemelen bu yol değil
                                if (!f && !bw) score += 1e9;
                            }
                            if (score <= maxM && (best == null || score < best.dist)) {
                                if (best == null) best = new Snap();
                                best.edge = e;
                                best.along = acc + t * sl;
                                best.dist = score;
                                best.lat = lat + py / ky;
                                best.lon = lon + px / kx;
                                best.allowFwd = f;
                                best.allowBwd = bw;
                            }
                            acc += sl;
                        }
                    }
                }
            }
        }
        if (best != null) {
            best.len = eLen.get(best.edge) / 10.0;
            best.dist = Math.min(best.dist, 1e6);
        }
        return best;
    }

    // ---------------- A*

    private float[] g;
    private int[] pred, stamp;
    private int gen;
    private int[] heap;
    private float[] hkey;
    private int hn;

    /** Bir rota adımı: kenar + yön. */
    static final class Step {
        int edge;
        boolean rev;

        Step(int e, boolean r) {
            edge = e;
            rev = r;
        }
    }

    /** Sonuç: adımlar (ilk ve son kenar kısmi), toplam süre. */
    static final class Path {
        ArrayList<Step> steps = new ArrayList<>();
        Snap start, end;
        double timeS;
        int visited;
    }

    /**
     * Hedefe rota: en yakın yola oturtulan hedef ulaşılamıyorsa (ör. çift şeritli yolun yalnız bir yönü, dönüş
     * yasaklarıyla kapalı kenar) yakındaki diğer yön/kenarlar da denenir, en kısa süreli rota seçilir.
     */
    Path routeTo(Snap s, double lat, double lon, double maxM) {
        Snap t = snap(lat, lon, Double.NaN, maxM);
        if (s == null || t == null) return null;
        Path p = route(s, t);
        return p != null ? p : routeAround(s, t, lat, lon, maxM);
    }

    /** {@link #routeTo} için: {@code failed} hedefine rota yoksa yakındaki diğer yön/kenarları dener. */
    Path routeAround(Snap s, Snap failed, double lat, double lon, double maxM) {
        if (s == null) return null;
        Path best = null;
        java.util.HashSet<Integer> tried = new java.util.HashSet<>();
        if (failed != null) tried.add(failed.edge);
        for (double hd = 0; hd < 360; hd += 45) {
            Snap u = snap(lat, lon, hd, Math.min(maxM, 150));
            if (u == null || !tried.add(u.edge)) continue;
            Path q = route(s, u);
            if (q != null && (best == null || q.timeS < best.timeS)) best = q;
        }
        return best;
    }

    synchronized Path route(Snap s, Snap t) {
        if (s == null || t == null) return null;
        if (g == null) {
            g = new float[N];
            pred = new int[N];
            stamp = new int[N];
            heap = new int[1024];
            hkey = new float[1024];
        }
        gen++;
        hn = 0;
        double tLat = t.lat, tLon = t.lon, kx = Math.cos(Math.toRadians(tLat)) * 111320.0;
        Path out = new Path();
        out.start = s;
        out.end = t;
        // aynı kenarda, doğru yönde ve ileride: doğrudan
        double best = Double.MAX_VALUE;
        int bestNode = -1;
        boolean bestViaFwdEnd = false;
        int cs = edgeCost(s.edge, false), csr = edgeCost(s.edge, true);
        int ct = edgeCost(t.edge, false), ctr = edgeCost(t.edge, true);
        if (s.edge == t.edge) {
            if (s.allowFwd && cs >= 0 && t.along >= s.along) best = cs * (t.along - s.along) / Math.max(1, s.len);
            else if (s.allowBwd && csr >= 0 && t.along <= s.along) best = csr * (s.along - t.along) / Math.max(1, s.len);
            if (best < Double.MAX_VALUE) {
                out.steps.add(new Step(s.edge, t.along < s.along));
                out.timeS = best / 10.0;
                return out;
            }
        }
        if (s.allowFwd && cs >= 0) push(to(s.edge), (float) (cs * (s.len - s.along) / Math.max(1, s.len)), -2, tLat, tLon, kx);
        if (s.allowBwd && csr >= 0) push(from(s.edge), (float) (csr * s.along / Math.max(1, s.len)), -3, tLat, tLon, kx);
        int vis = 0;
        while (hn > 0) {
            int v = heap[0];
            float fk = hkey[0];
            pop();
            if (fk >= best) break;
            float gv = g[v];
            if (fk - h(v, tLat, tLon, kx) > gv + 0.01f) continue;   // eski kayıt
            vis++;
            // hedef kenara ulaştı mı
            if (v == from(t.edge) && ct >= 0) {
                double c = gv + ct * t.along / Math.max(1, t.len);
                if (c < best && allowed(v, pred[v], t.edge)) { best = c; bestNode = v; bestViaFwdEnd = false; }
            }
            if (v == to(t.edge) && ctr >= 0) {
                double c = gv + ctr * (t.len - t.along) / Math.max(1, t.len);
                if (c < best && allowed(v, pred[v], t.edge | REV)) { best = c; bestNode = v; bestViaFwdEnd = true; }
            }
            int inEdge = inEdge(v, s);
            for (int k = first.get(v); k < first.get(v + 1); k++) {
                int ae = arcEdge.get(k);
                int e = ae & 0x7FFFFFFF;
                if (inEdge >= 0 && e == inEdge && first.get(v + 1) - first.get(v) > 1) continue;   // aynı yoldan geri dönme
                if (!allowed(v, pred[v], ae)) continue;
                int w = arcTo.get(k);
                float ng = gv + arcCost.get(k);
                if (stamp[w] != gen || ng < g[w]) {
                    pred[w] = k;
                    push(w, ng, k, tLat, tLon, kx);
                }
            }
        }
        out.visited = vis;
        if (bestNode < 0) return null;
        // geri izle
        ArrayList<Step> rev = new ArrayList<>();
        rev.add(new Step(t.edge, bestViaFwdEnd));
        int v = bestNode;
        while (true) {
            int k = pred[v];
            if (k == -2) { rev.add(new Step(s.edge, false)); break; }
            if (k == -3) { rev.add(new Step(s.edge, true)); break; }
            int ae = arcEdge.get(k);
            rev.add(new Step(ae & 0x7FFFFFFF, (ae & REV) != 0));
            v = (ae & REV) != 0 ? eTo.get(ae & 0x7FFFFFFF) : eFrom.get(ae & 0x7FFFFFFF);
        }
        for (int i = rev.size() - 1; i >= 0; i--) out.steps.add(rev.get(i));
        out.timeS = best / 10.0;
        return out;
    }

    /** v'ye hangi kenarla gelindi (başlangıç kenarı dahil), yoksa -1. */
    private int inEdge(int v, Snap s) {
        int k = pred[v];
        if (k == -2 || k == -3) return s.edge;
        if (k < 0) return -1;
        return arcEdge.get(k) & 0x7FFFFFFF;
    }

    /** Dönüş yasakları: v düğümünde, predArc ile gelinip outArcEdge'e geçilebilir mi. */
    private boolean allowed(int v, int predArc, int outArcEdge) {
        if (R == 0 || predArc < 0) return true;
        int ein = arcEdge.get(predArc) & 0x7FFFFFFF, eout = outArcEdge & 0x7FFFFFFF;
        int lo = 0, hi = R - 1, at = -1;
        while (lo <= hi) {
            int m = (lo + hi) >>> 1;
            int x = rVia.get(m);
            if (x < v) lo = m + 1;
            else { if (x == v) at = m; hi = m - 1; }
        }
        if (at < 0) return true;
        boolean onlyExists = false, onlyMatch = false;
        for (int i = at; i < R && rVia.get(i) == v; i++) {
            if (rFrom.get(i) != ein) continue;
            if (rType.get(i) == 0 && rTo.get(i) == eout) return false;
            if (rType.get(i) == 1) {
                onlyExists = true;
                if (rTo.get(i) == eout) onlyMatch = true;
            }
        }
        return !onlyExists || onlyMatch;
    }

    private float h(int v, double tLat, double tLon, double kx) {
        double dx = (nLon.get(v) / 1e6 - tLon) * kx, dy = (nLat.get(v) / 1e6 - tLat) * 110540.0;
        return (float) (Math.sqrt(dx * dx + dy * dy) / 33.0 * 10.0);   // 33 m/sn (~120 km/s) üst sınır, desisaniye
    }

    private void push(int v, float gv, int p, double tLat, double tLon, double kx) {
        if (stamp[v] == gen && gv >= g[v]) return;
        stamp[v] = gen;
        g[v] = gv;
        pred[v] = p;
        float f = gv + h(v, tLat, tLon, kx);
        if (hn == heap.length) {
            heap = java.util.Arrays.copyOf(heap, hn * 2);
            hkey = java.util.Arrays.copyOf(hkey, hn * 2);
        }
        int i = hn++;
        while (i > 0) {
            int par = (i - 1) >> 1;
            if (hkey[par] <= f) break;
            heap[i] = heap[par];
            hkey[i] = hkey[par];
            i = par;
        }
        heap[i] = v;
        hkey[i] = f;
    }

    private void pop() {
        int v = heap[--hn];
        float f = hkey[hn];
        int i = 0;
        while (true) {
            int c = 2 * i + 1;
            if (c >= hn) break;
            if (c + 1 < hn && hkey[c + 1] < hkey[c]) c++;
            if (hkey[c] >= f) break;
            heap[i] = heap[c];
            hkey[i] = hkey[c];
            i = c;
        }
        if (hn > 0) {
            heap[i] = v;
            hkey[i] = f;
        }
    }

    /** Düğümden çıkış yayları: {hedef, kenar|REV} listesi (manevra hesabı için). */
    int[] outArcs(int v) {
        int a = first.get(v), b = first.get(v + 1);
        int[] r = new int[b - a];
        for (int k = a; k < b; k++) r[k - a] = arcEdge.get(k);
        return r;
    }

    /** Kenarın v düğümünden çıkış yönü (derece), ~25 m ileriye bakarak. */
    double bearingFrom(int e, boolean rev) {
        int a = eGeo.get(e), b = eGeo.get(e + 1);
        int i0 = rev ? b - 1 : a, step = rev ? -1 : 1;
        double la = gLat.get(i0) / 1e6, lo = gLon.get(i0) / 1e6, kx = Math.cos(Math.toRadians(la)) * 111320.0;
        double tx = 0, ty = 0;
        for (int i = i0 + step; rev ? i >= a : i < b; i += step) {
            tx = (gLon.get(i) / 1e6 - lo) * kx;
            ty = (gLat.get(i) / 1e6 - la) * 110540.0;
            if (tx * tx + ty * ty > 625) break;
        }
        return Math.toDegrees(Math.atan2(tx, ty));
    }
}
