package tr.rx300.launcher;

/**
 * Konsept A Faz 2: perspektif haritada dik cadde etiketleri için aday seçimi (saf Java, test edilebilir).
 * Arka planda çalışır; MapView çizimde yalnız izdüşüm ve çakışma kontrolü yapar.
 */
final class UfukLabels {
    private UfukLabels() {
    }

    /** Aday etiketler: dünya koordinatı (Web Mercator 0..1), puana göre sıralı (önce ana yollar ve ileridekiler). */
    static final class Set {
        int n;
        String[] name = new String[96];
        double[] wx = new double[96], wy = new double[96];
        byte[] cls = new byte[96];
        double qx, qy;
    }

    /** Görüş alanındaki ana yolların (sınıf 10–14) adları; ada başına en fazla 3 nokta, ileri bakan noktaya yakın olan önce. */
    static Set build(MapData md, double qx, double qy, double r, double ax, double ay) {
        Set ls = new Set();
        ls.qx = qx;
        ls.qy = qy;
        int dz = MapData.DETAIL_Z;
        double n = 1 << dz;
        int tx0 = (int) Math.floor((qx - r) * n), tx1 = (int) Math.floor((qx + r) * n);
        int ty0 = (int) Math.floor((qy - r) * n), ty1 = (int) Math.floor((qy + r) * n);
        // uzak zumda yüzlerce karo okunmasın (karo önbelleği haritayla paylaşılıyor): en fazla 3×3
        int mx = (int) Math.floor(qx * n), my = (int) Math.floor(qy * n);
        tx0 = Math.max(tx0, mx - 1); tx1 = Math.min(tx1, mx + 1);
        ty0 = Math.max(ty0, my - 1); ty1 = Math.min(ty1, my + 1);
        int cap = ls.name.length;
        double[] score = new double[cap];
        java.util.HashMap<String, Integer> per = new java.util.HashMap<>();
        for (int tx = tx0; tx <= tx1; tx++) {
            for (int ty = ty0; ty <= ty1; ty++) {
                MapData.Tile t = md.get(dz, tx, ty);
                if (t == null || t.cls == null) continue;
                for (int k = 0; k < t.cls.length; k++) {
                    int cl = t.cls[k] & 0xFF;
                    if (cl < 10 || cl > 14 || t.name[k] < 0) continue;
                    String nm = t.names[t.name[k]];
                    if (nm == null || nm.isEmpty()) continue;
                    for (int[] pp : t.pts[k]) {
                        int m = pp.length / 2;
                        if (m < 2) continue;
                        int stride = Math.max(1, m / 4);
                        for (int j = stride / 2; j < m; j += stride) {
                            double wx = (tx + pp[2 * j] / (double) MapData.EXT) / n, wy = (ty + pp[2 * j + 1] / (double) MapData.EXT) / n;
                            if (Math.abs(wx - qx) > r || Math.abs(wy - qy) > r) continue;
                            Integer c0 = per.get(nm);
                            if (c0 != null && c0 >= 3) break;
                            double sc = Math.hypot(wx - ax, wy - ay) / r + (cl - 10) * 0.35;   // önce ana yollar, ileridekiler
                            int at = ls.n;
                            if (at >= cap) {                     // en kötü adayın yerine
                                int worst = 0;
                                for (int q = 1; q < cap; q++) if (score[q] > score[worst]) worst = q;
                                if (score[worst] <= sc) continue;
                                at = worst;
                            } else ls.n++;
                            ls.name[at] = nm;
                            ls.wx[at] = wx;
                            ls.wy[at] = wy;
                            ls.cls[at] = (byte) cl;
                            score[at] = sc;
                            per.put(nm, c0 == null ? 1 : c0 + 1);
                        }
                    }
                }
            }
        }
        // puana göre sırala (küçük önce), basit eklemeli sıralama (n ≤ 96)
        for (int a = 1; a < ls.n; a++) {
            for (int b = a; b > 0 && score[b] < score[b - 1]; b--) {
                double ts = score[b]; score[b] = score[b - 1]; score[b - 1] = ts;
                String tn = ls.name[b]; ls.name[b] = ls.name[b - 1]; ls.name[b - 1] = tn;
                double t1 = ls.wx[b]; ls.wx[b] = ls.wx[b - 1]; ls.wx[b - 1] = t1;
                double t2 = ls.wy[b]; ls.wy[b] = ls.wy[b - 1]; ls.wy[b - 1] = t2;
                byte tc = ls.cls[b]; ls.cls[b] = ls.cls[b - 1]; ls.cls[b - 1] = tc;
            }
        }
        return ls;
    }
}
