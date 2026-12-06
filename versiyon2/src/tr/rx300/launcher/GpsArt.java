package tr.rx300.launcher;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

/** GPS durum sayfasının çizimi: solda gökyüzü haritası, sağda özet ve uydu sinyal çubukları. Tasarım 1280×720. */
final class GpsArt {
    static final class Sat {
        int svid, type;
        float cn0, el, az;
        boolean used;
    }

    /** Ekranda gösterilen özet (null alanlar "—"). */
    static final class Info {
        boolean fix;
        long fixAgeMs = -1, ttffMs = -1;
        float acc = -1, speedKmh = -1, alt = Float.NaN;
        float hdop = -1;
        boolean gpsOff;
    }

    // uydu sistemi renkleri ve adları (GnssStatus.CONSTELLATION_*: 1 GPS, 2 SBAS, 3 GLONASS, 4 QZSS, 5 BEIDOU, 6 GALILEO)
    static int color(int t) {
        switch (t) {
            case 1: return 0xFF3B82F6;
            case 3: return 0xFFEF4444;
            case 6: return 0xFF22C55E;
            case 5: return 0xFFF59E0B;
            case 4: return 0xFFA855F7;
            case 2: return 0xFF94A3B8;
            default: return 0xFF64748B;
        }
    }

    static String name(int t) {
        switch (t) {
            case 1: return "GPS (ABD)";
            case 3: return "GLONASS (Rusya)";
            case 6: return "Galileo (AB)";
            case 5: return "BeiDou (Çin)";
            case 4: return "QZSS (Japonya)";
            case 2: return "SBAS (düzeltme)";
            default: return "diğer";
        }
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface bold = Typeface.DEFAULT_BOLD;

    /** En güçlü 4 kullanılan uydunun ortalama sinyali (dB-Hz); konum yoksa en güçlü 4 görünen. */
    static float strength(java.util.List<Sat> s) {
        java.util.ArrayList<Float> v = new java.util.ArrayList<>();
        for (Sat x : s) if (x.used) v.add(x.cn0);
        if (v.size() < 4) {
            v.clear();
            for (Sat x : s) if (x.cn0 > 0) v.add(x.cn0);
        }
        if (v.isEmpty()) return 0;
        java.util.Collections.sort(v, java.util.Collections.reverseOrder());
        float t = 0;
        int n = Math.min(4, v.size());
        for (int i = 0; i < n; i++) t += v.get(i);
        return t / n;
    }

    void draw(Canvas c, float w, float h, java.util.List<Sat> sats, Info in) {
        float k = Math.min(w / 1280f, h / 720f);
        c.drawColor(0xFF0E1116);

        // başlık
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(light);
        p.setTextSize(24 * k);
        p.setColor(0xFFE5E7EB);
        c.drawText("‹  GPS durumu", 32 * k, 46 * k, p);

        int used = 0;
        for (Sat s : sats) if (s.used) used++;

        // ---- gökyüzü haritası
        float cx = 330 * k, cy = 390 * k, R = 270 * k;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF151A22);
        c.drawCircle(cx, cy, R, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * k);
        p.setColor(0xFF2A3240);
        for (int e = 0; e < 90; e += 30) c.drawCircle(cx, cy, R * (90 - e) / 90f, p);
        c.drawLine(cx - R, cy, cx + R, cy, p);
        c.drawLine(cx, cy - R, cx, cy + R, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(med);
        p.setTextSize(18 * k);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xFF8A94A6);
        c.drawText("K", cx, cy - R - 10 * k, p);
        c.drawText("G", cx, cy + R + 26 * k, p);
        c.drawText("D", cx + R + 16 * k, cy + 6 * k, p);
        c.drawText("B", cx - R - 16 * k, cy + 6 * k, p);
        p.setTextSize(12 * k);
        p.setColor(0xFF4B5563);
        c.drawText("30°", cx + 4 * k, cy - R * 2 / 3f - 4 * k, p);
        c.drawText("60°", cx + 4 * k, cy - R / 3f - 4 * k, p);
        for (Sat s : sats) {
            double a = Math.toRadians(s.az);
            float rr = R * (90 - Math.max(0, Math.min(90, s.el))) / 90f;
            float x = cx + (float) Math.sin(a) * rr, y = cy - (float) Math.cos(a) * rr;
            float dr = (s.used ? 15 : 12) * k;
            int col = color(s.type);
            if (s.used) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(col);
                c.drawCircle(x, y, dr, p);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF151A22);
                c.drawCircle(x, y, dr, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.5f * k);
                p.setColor(s.cn0 > 0 ? col : (col & 0x00FFFFFF) | 0x66000000);
                c.drawCircle(x, y, dr, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(bold);
            p.setTextSize(11 * k);
            p.setColor(s.used ? 0xFFFFFFFF : 0xFFCBD5E1);
            c.drawText(String.valueOf(s.svid), x, y + 4 * k, p);
        }

        // ---- sağ: durum
        float x0 = 660 * k, x1 = 1248 * k;
        float st = strength(sats);
        String head;
        int hc;
        if (in.gpsOff) {
            head = "GPS kapalı";
            hc = 0xFFEF4444;
        } else if (in.fix && in.fixAgeMs >= 0 && in.fixAgeMs < 5000) {
            head = "Konum var";
            hc = 0xFF22C55E;
        } else {
            head = sats.isEmpty() ? "Uydu aranıyor…" : "Konum aranıyor…";
            hc = 0xFFF59E0B;
        }
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(med);
        p.setTextSize(38 * k);
        p.setColor(hc);
        c.drawText(head, x0, 110 * k, p);

        // değerlendirme
        String verdict;
        int vc;
        if (sats.isEmpty()) {
            verdict = in.gpsOff ? "Ünitenin konum ayarını aç" : "Henüz uydu görünmüyor (açık havada birkaç dakika bekle)";
            vc = 0xFF8A94A6;
        } else if (st >= 32) {
            verdict = "Sinyal iyi · anten yerinde";
            vc = 0xFF86EFAC;
        } else if (st >= 25) {
            verdict = "Sinyal orta · açık havada daha iyi olmalı";
            vc = 0xFFFDE68A;
        } else {
            verdict = "Sinyal zayıf · anteni torpidonun üstüne taşımayı dene";
            vc = 0xFFFCA5A5;
        }
        p.setTypeface(light);
        p.setTextSize(20 * k);
        p.setColor(vc);
        c.drawText(verdict, x0, 144 * k, p);

        // değer kutuları (3×2)
        String[][] cells = {
                {"UYDU", used + " / " + sats.size(), "kullanılan / görünen"},
                {"SİNYAL", st > 0 ? Math.round(st) + " dB-Hz" : "—", "en güçlü 4 uydu"},
                {"DOĞRULUK", in.acc >= 0 ? "± " + Math.round(in.acc) + " m" : "—", in.hdop > 0 ? "HDOP " + String.format(java.util.Locale.US, "%.1f", in.hdop) : ""},
                {"İLK KONUM", in.ttffMs >= 0 ? Math.round(in.ttffMs / 1000f) + " sn" : "—", "açılıştan bu yana"},
                {"HIZ", in.speedKmh >= 0 ? Math.round(in.speedKmh) + " km/sa" : "—", ""},
                {"YÜKSEKLİK", !Float.isNaN(in.alt) ? Math.round(in.alt) + " m" : "—", ""},
        };
        float cw = (x1 - x0 - 2 * 12 * k) / 3f, ch = 104 * k;
        for (int i = 0; i < 6; i++) {
            float bx = x0 + (i % 3) * (cw + 12 * k), by = 172 * k + (i / 3) * (ch + 12 * k);
            r.set(bx, by, bx + cw, by + ch);
            p.setColor(0xFF161B23);
            c.drawRoundRect(r, 14 * k, 14 * k, p);
            p.setTypeface(med);
            p.setTextSize(13 * k);
            p.setColor(0xFF6B7280);
            c.drawText(cells[i][0], bx + 16 * k, by + 28 * k, p);
            p.setTypeface(bold);
            p.setTextSize(30 * k);
            p.setColor(0xFFF3F4F6);
            c.drawText(cells[i][1], bx + 16 * k, by + 66 * k, p);
            p.setTypeface(light);
            p.setTextSize(13 * k);
            p.setColor(0xFF6B7280);
            c.drawText(cells[i][2], bx + 16 * k, by + 90 * k, p);
        }

        // ---- sinyal çubukları
        float gy0 = 420 * k, gy1 = 640 * k;
        java.util.ArrayList<Sat> sorted = new java.util.ArrayList<>(sats);
        java.util.Collections.sort(sorted, new java.util.Comparator<Sat>() {
            @Override
            public int compare(Sat a, Sat b) {
                return Float.compare(b.cn0, a.cn0);
            }
        });
        int n = Math.min(24, sorted.size());
        p.setStrokeWidth(1 * k);
        for (int db = 10; db <= 50; db += 10) {
            float y = gy1 - (db / 50f) * (gy1 - gy0);
            p.setColor(db == 30 ? 0xFF374151 : 0xFF1F2530);
            c.drawLine(x0 + 30 * k, y, x1, y, p);
            p.setTypeface(light);
            p.setTextSize(12 * k);
            p.setColor(0xFF4B5563);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText(String.valueOf(db), x0 + 24 * k, y + 4 * k, p);
        }
        p.setTextAlign(Paint.Align.CENTER);
        float slot = (x1 - x0 - 34 * k) / 24f;
        for (int i = 0; i < n; i++) {
            Sat s = sorted.get(i);
            float bx = x0 + 34 * k + i * slot;
            float top = gy1 - Math.min(1f, s.cn0 / 50f) * (gy1 - gy0);
            r.set(bx + 3 * k, top, bx + slot - 3 * k, gy1);
            int col = color(s.type);
            p.setColor(s.used ? col : (col & 0x00FFFFFF) | 0x66000000);
            c.drawRoundRect(r, 4 * k, 4 * k, p);
            p.setTypeface(med);
            p.setTextSize(11 * k);
            p.setColor(0xFF9CA3AF);
            c.drawText(String.valueOf(s.svid), bx + slot / 2, gy1 + 16 * k, p);
        }
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(light);
        p.setTextSize(13 * k);
        p.setColor(0xFF6B7280);
        c.drawText("sinyal gücü (dB-Hz) · koyu: konumda kullanılan", x0 + 34 * k, gy0 - 12 * k, p);

        // ---- renk açıklaması
        java.util.LinkedHashSet<Integer> types = new java.util.LinkedHashSet<>();
        for (Sat s : sats) types.add(s.type);
        if (types.isEmpty()) for (int t : new int[]{1, 3, 6, 5}) types.add(t);
        float lx = x0;
        float ly = 690 * k;
        p.setTextSize(15 * k);
        for (int t : types) {
            p.setColor(color(t));
            c.drawCircle(lx + 7 * k, ly - 5 * k, 7 * k, p);
            p.setColor(0xFFB6BDC9);
            String s = name(t);
            c.drawText(s, lx + 20 * k, ly, p);
            lx += 20 * k + p.measureText(s) + 26 * k;
            if (lx > x1 - 120 * k) break;
        }
    }
}
