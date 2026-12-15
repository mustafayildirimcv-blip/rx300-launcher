package tr.rx300.launcher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.HashSet;

/** Bir 256×256 harita karosunu MapData'dan çizer (arka plan iş parçacığında çalışır). */
final class MapRender {
    static final int TS = 256;

    /** Renk düzeni: gündüz açık, gece koyu (sistem karanlık modundan bağımsız, güneşe göre). */
    static final class Style {
        int land, urban, green, forest, water, rail, casing, minor, tertiary, secondary, primary, trunk, motorway, text, halo;
        boolean drawLabels = true;
    }

    static final Style DAY = new Style(), NIGHT = new Style();

    static {
        Style d = DAY;
        d.land = 0xFFF1EEE8; d.urban = 0xFFE7E2DA; d.green = 0xFFD5E8C6; d.forest = 0xFFC6DDB5; d.water = 0xFFA9D1EA;
        d.rail = 0xFFB4AEA6; d.casing = 0xFFCBC3B6; d.minor = 0xFFFFFFFF; d.tertiary = 0xFFFFFFFF;
        d.secondary = 0xFFFFF1B8; d.primary = 0xFFFDD98E; d.trunk = 0xFFF9C27A; d.motorway = 0xFFF2A65E;
        d.text = 0xFF4A4540; d.halo = 0xFFFFFFFF;
        Style n = NIGHT;
        n.land = 0xFF1D2229; n.urban = 0xFF232931; n.green = 0xFF1E2C25; n.forest = 0xFF1B2921; n.water = 0xFF143047;
        n.rail = 0xFF3C434C; n.casing = 0xFF12161B; n.minor = 0xFF39414C; n.tertiary = 0xFF454E5A;
        n.secondary = 0xFF59616E; n.primary = 0xFF7E6A45; n.trunk = 0xFF94703E; n.motorway = 0xFFA8743A;
        n.text = 0xFFC8CDD5; n.halo = 0xFF1D2229;
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        UfukFont.tnum(txt);
    }
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path labelPath = new Path();

    MapRender() {
        fill.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        txt.setTypeface(UfukFont.reg());
        halo.setTypeface(txt.getTypeface());
        halo.setStyle(Paint.Style.STROKE);
        halo.setStrokeWidth(3f);
        halo.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Sınıfın z16'daki çizgi genişliği (piksel). */
    private static float baseW(int c) {
        switch (c) {
            case 10: return 12f;
            case 11: return 11f;
            case 12: return 10f;
            case 13: return 9f;
            case 14: return 8f;
            case 15: return 6f;
            default: return 1f;
        }
    }

    private static int roadColor(Style s, int c) {
        switch (c) {
            case 10: return s.motorway;
            case 11: return s.trunk;
            case 12: return s.primary;
            case 13: return s.secondary;
            case 14: return s.tertiary;
            default: return s.minor;
        }
    }

    static float roadW(int c, int z) {
        float w = baseW(c) * (float) Math.pow(2, (z - 16) * 0.8);
        float min = c <= 12 ? 2.2f : c == 13 ? 1.8f : c == 14 ? 1.4f : 1f;
        return Math.max(min, Math.min(w, baseW(c) * 1.6f));
    }

    /** Karonun çizimi için gereken veri karoları. */
    static int dataZ(int z) {
        return z >= 13 ? MapData.DETAIL_Z : MapData.LOW_Z;
    }

    /** scale: ekran ölçeği (Ui); karo scale×256 piksel çizilir, çizgi ve yazılar da k kat. */
    Bitmap render(MapData md, Style s, int z, int tx, int ty, float scale) {
        return render(md, s, z, tx, ty, scale, null);
    }

    /** reuse: boyutu uyan eski bir karo bitmap'i varsa yenisi ayrılmaz (çöp toplayıcı yükü azalır). */
    Bitmap render(MapData md, Style s, int z, int tx, int ty, float scale, Bitmap reuse) {
        int px = Math.max(64, Math.round(TS * scale));
        Bitmap b = reuse != null && reuse.getWidth() == px && reuse.isMutable() ? reuse : Bitmap.createBitmap(px, px, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(b);
        c.scale(px / (float) TS, px / (float) TS);
        c.drawColor(s.land);
        if (md == null) return b;
        int dz = dataZ(z);
        ArrayList<MapData.Tile> tiles = new ArrayList<>();
        if (z >= dz) {
            tiles.add(md.get(dz, tx >> (z - dz), ty >> (z - dz)));
        } else {
            int k = 1 << (dz - z);
            for (int i = 0; i < k; i++)
                for (int j = 0; j < k; j++) tiles.add(md.get(dz, tx * k + i, ty * k + j));
        }
        int n = tiles.size();
        float[] sc = new float[n], ox = new float[n], oy = new float[n];
        winX0 = new int[n]; winY0 = new int[n]; winX1 = new int[n]; winY1 = new int[n];
        for (int i = 0; i < n; i++) {
            MapData.Tile t = tiles.get(i);
            double f = Math.pow(2, z - dz);
            sc[i] = (float) (TS * f / MapData.EXT);
            ox[i] = (float) ((t.x * f - tx) * TS);
            oy[i] = (float) ((t.y * f - ty) * TS);
            // bu render karosunun veri karosu birimindeki penceresi (+ kalın çizgi/yazı payı)
            float pad = 24f / sc[i];
            winX0[i] = (int) Math.floor(-ox[i] / sc[i] - pad);
            winY0[i] = (int) Math.floor(-oy[i] / sc[i] - pad);
            winX1[i] = (int) Math.ceil((TS - ox[i]) / sc[i] + pad);
            winY1[i] = (int) Math.ceil((TS - oy[i]) / sc[i] + pad);
        }
        // 1) alanlar
        for (int i = 0; i < n; i++) {
            MapData.Tile t = tiles.get(i);
            for (int k = 0; k < t.cls.length; k++) {
                int cl = t.cls[k] & 63;
                if (cl > 3 || !vis(t, i, k)) continue;
                fill.setColor(cl == 0 ? s.water : cl == 1 ? s.green : cl == 2 ? s.forest : s.urban);
                path.rewind();
                path.setFillType(Path.FillType.EVEN_ODD);
                for (int[] p : t.pts[k]) addPath(p, sc[i], ox[i], oy[i], true);
                c.drawPath(path, fill);
            }
        }
        // 2) nehir, demiryolu, tüneller
        for (int i = 0; i < n; i++) {
            MapData.Tile t = tiles.get(i);
            for (int k = 0; k < t.cls.length; k++) {
                int raw = t.cls[k] & 0xFF, cl = raw & 63;
                if (cl < 4 || !vis(t, i, k)) continue;
                boolean tunnel = raw >= 64;
                if (cl == 4) {
                    line.setColor(s.water);
                    line.setStrokeWidth(Math.max(1.5f, 6f * (float) Math.pow(2, (z - 16) * 0.7)));
                } else if (cl == 5) {
                    if (tunnel || z < 12) continue;
                    line.setColor(s.rail);
                    line.setStrokeWidth(z >= 15 ? 1.6f : 1f);
                } else if (cl >= 10 && tunnel) {
                    line.setColor(roadColor(s, cl));
                    line.setAlpha(110);
                    line.setStrokeWidth(roadW(cl, z));
                } else continue;
                strokeItem(c, t.pts[k], sc[i], ox[i], oy[i]);
                line.setAlpha(255);
            }
        }
        // 3) yol kenarları, 4) yol dolguları (küçükten büyüğe)
        for (int pass = 0; pass < 2; pass++) {
            for (int cl = 15; cl >= 10; cl--) {
                if (cl == 15 && z < 13) continue;
                float w = roadW(cl, z);
                for (int i = 0; i < n; i++) {
                    MapData.Tile t = tiles.get(i);
                    for (int k = 0; k < t.cls.length; k++) {
                        if ((t.cls[k] & 0xFF) != cl || !vis(t, i, k)) continue;
                        if (pass == 0) {
                            if (w < 2.5f) continue;
                            line.setColor(s.casing);
                            line.setStrokeWidth(w + 1.6f);
                        } else {
                            line.setColor(w < 2.5f && cl >= 14 ? s.casing : roadColor(s, cl));
                            line.setStrokeWidth(w);
                        }
                        strokeItem(c, t.pts[k], sc[i], ox[i], oy[i]);
                    }
                }
            }
        }
        // 5) yol adları
        if (z >= 15 && s.drawLabels) labels(c, s, tiles, sc, ox, oy, z);
        return b;
    }

    private int[] winX0, winY0, winX1, winY1;

    /** Öğe bu render karosunda görünüyor mu (sınır kutusu kesişimi). */
    private boolean vis(MapData.Tile t, int i, int k) {
        int[] b = t.bb;
        return b[4 * k + 2] >= winX0[i] && b[4 * k] <= winX1[i] && b[4 * k + 3] >= winY0[i] && b[4 * k + 1] <= winY1[i];
    }

    private void addPath(int[] p, float s, float ox, float oy, boolean close) {
        path.moveTo(ox + p[0] * s, oy + p[1] * s);
        for (int j = 2; j < p.length; j += 2) path.lineTo(ox + p[j] * s, oy + p[j + 1] * s);
        if (close) path.close();
    }

    private void strokeItem(Canvas c, int[][] parts, float s, float ox, float oy) {
        path.rewind();
        path.setFillType(Path.FillType.WINDING);
        for (int[] p : parts) addPath(p, s, ox, oy, false);
        c.drawPath(path, line);
    }

    private void labels(Canvas c, Style s, ArrayList<MapData.Tile> tiles, float[] sc, float[] ox, float[] oy, int z) {
        float size = z >= 16 ? 12f : 11f;
        txt.setTextSize(size);
        halo.setTextSize(size);
        txt.setColor(s.text);
        halo.setColor(s.halo);
        ArrayList<RectF> used = new ArrayList<>();
        HashSet<String> done = new HashSet<>();
        for (int cl = 10; cl <= 15; cl++) {
            if (cl == 15 && z < 16) continue;
            for (int i = 0; i < tiles.size(); i++) {
                MapData.Tile t = tiles.get(i);
                for (int k = 0; k < t.cls.length; k++) {
                    if ((t.cls[k] & 0xFF) != cl || t.name[k] < 0 || !vis(t, i, k)) continue;
                    String name = t.names[t.name[k]];
                    if (done.contains(name)) continue;
                    float tw = txt.measureText(name);
                    for (int[] p : t.pts[k]) {
                        if (placeLabel(c, p, sc[i], ox[i], oy[i], name, tw, size, used)) {
                            done.add(name);
                            break;
                        }
                    }
                }
            }
        }
    }

    /** Yazıyı yolun ortasında, yol boyunca yerleştirir; karonun içine sığmıyorsa ya da çakışıyorsa yazmaz. */
    private boolean placeLabel(Canvas c, int[] p, float s, float ox, float oy, String name, float tw, float size, ArrayList<RectF> used) {
        int n = p.length / 2;
        if (n < 2) return false;
        float[] x = new float[n], y = new float[n], cum = new float[n];
        for (int j = 0; j < n; j++) {
            x[j] = ox + p[2 * j] * s;
            y[j] = oy + p[2 * j + 1] * s;
            if (j > 0) cum[j] = cum[j - 1] + (float) Math.hypot(x[j] - x[j - 1], y[j] - y[j - 1]);
        }
        float L = cum[n - 1], need = tw + 10;
        if (L < need) return false;
        float s0 = L / 2 - tw / 2, s1 = L / 2 + tw / 2;
        float[] a = at(x, y, cum, s0), b = at(x, y, cum, s1);
        if (Math.hypot(b[0] - a[0], b[1] - a[1]) < tw * 0.85f) return false; // çok kıvrımlı
        float minx = Float.MAX_VALUE, miny = Float.MAX_VALUE, maxx = -Float.MAX_VALUE, maxy = -Float.MAX_VALUE;
        for (int j = 0; j < n; j++) {
            if (cum[j] < s0 - 1 || cum[j] > s1 + 1) continue;
            minx = Math.min(minx, x[j]); maxx = Math.max(maxx, x[j]);
            miny = Math.min(miny, y[j]); maxy = Math.max(maxy, y[j]);
        }
        minx = Math.min(minx, Math.min(a[0], b[0]));
        maxx = Math.max(maxx, Math.max(a[0], b[0]));
        miny = Math.min(miny, Math.min(a[1], b[1]));
        maxy = Math.max(maxy, Math.max(a[1], b[1]));
        RectF r = new RectF(minx - size * 0.6f, miny - size * 0.6f, maxx + size * 0.6f, maxy + size * 0.6f);
        if (r.left < 2 || r.top < 2 || r.right > TS - 2 || r.bottom > TS - 2) return false;
        for (RectF u : used) if (RectF.intersects(u, r)) return false;
        used.add(r);
        boolean rev = b[0] < a[0];
        Path tp = labelPath;
        tp.rewind();
        if (!rev) {
            tp.moveTo(x[0], y[0]);
            for (int j = 1; j < n; j++) tp.lineTo(x[j], y[j]);
        } else {
            tp.moveTo(x[n - 1], y[n - 1]);
            for (int j = n - 2; j >= 0; j--) tp.lineTo(x[j], y[j]);
        }
        float off = rev ? L - s1 : s0, v = size * 0.35f;
        c.drawTextOnPath(name, tp, off, v, halo);
        c.drawTextOnPath(name, tp, off, v, txt);
        return true;
    }

    private static float[] at(float[] x, float[] y, float[] cum, float d) {
        for (int j = 1; j < cum.length; j++) {
            if (cum[j] >= d) {
                float seg = cum[j] - cum[j - 1];
                float t = seg <= 0 ? 0 : (d - cum[j - 1]) / seg;
                return new float[]{x[j - 1] + (x[j] - x[j - 1]) * t, y[j - 1] + (y[j] - y[j - 1]) * t};
            }
        }
        return new float[]{x[x.length - 1], y[y.length - 1]};
    }
}
