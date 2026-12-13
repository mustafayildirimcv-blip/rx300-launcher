package tr.rx300.launcher;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Extreme (Kinetic Monolith) tam ekran kokpit katmanı:
 * - Derin obsidyen zemin + perspektif/vektör yol hissiyatı
 * - Solda dev İsviçre tipografisi hız + parlayan kırmızı hız limiti halkası (+ tünel yayı)
 * - Sağda parlak camgöbeği manevra oku + mesafe + sokak adı (veya minimal medya)
 * - Altta sadece süzülen "21.5° / 22.0°" klima özeti + kenarlarda neon Ambient Glow
 */
final class ExtremeHudView extends View {
    private final MainActivity a;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF(), arcR = new RectF();
    private final Path roadP = new Path(), arrowP = new Path();
    private final Typeface lightTf = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final java.text.SimpleDateFormat etaFmt = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
    private final java.util.Date etaDate = new java.util.Date();
    private LinearGradient topAmberGrad, botCyanGrad, edgeGlowTop, edgeGlowBot;
    private RadialGradient redRingGlow;
    private int cachedW, cachedH;
    private float d;

    ExtremeHudView(MainActivity a) {
        super(a);
        this.a = a;
        this.d = a.getResources().getDisplayMetrics().density;
    }

    private void ensureShaders(int w, int h) {
        if (cachedW == w && cachedH == h && topAmberGrad != null) return;
        cachedW = w;
        cachedH = h;
        topAmberGrad = new LinearGradient(0, 0, 0, 56 * d, 0xCCF59E0B, 0x00F59E0B, Shader.TileMode.CLAMP);
        botCyanGrad = new LinearGradient(0, h - 44 * d, 0, h, 0x0022D3EE, 0x6622D3EE, Shader.TileMode.CLAMP);
        edgeGlowTop = new LinearGradient(0, 0, 0, 28 * d, 0x6638BDF8, 0x0038BDF8, Shader.TileMode.CLAMP);
        edgeGlowBot = new LinearGradient(0, h - 28 * d, 0, h, 0x0038BDF8, 0x6638BDF8, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        d = getResources().getDisplayMetrics().density;
        ensureShaders(w, h);

        Drive dr = Drive.get(a);
        RoadIndex.Result rd = dr.road;
        int kmh = (int) Math.round(Math.max(0, dr.kmh));
        int lim = rd != null ? rd.limit : 0;
        boolean hasLim = lim > 0 && lim < 255;
        boolean over = hasLim && kmh > lim + 3;
        boolean tunnel = rd != null && rd.tunnel;

        // 1. Koyu obsidyen atmosferik katman (gerçek harita + camgöbeği rota alttan net ama sakin görünür)
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0xA603060B);
        c.drawRect(0, 0, w, h, p);

        if (a.map == null || dr.loc == null) drawPerspectiveRoad(c, w, h, tunnel);

        // 2. Kenar Ambient Glow (hız aşımında üstte kehribar, normal/tünelde buz mavisi neon çerçeve)
        if (over) {
            p.setShader(topAmberGrad);
            c.drawRect(0, 0, w, 56 * d, p);
            p.setShader(null);
            p.setColor(0xFFF59E0B);
            c.drawRect(0, 0, w, 3 * d, p);
        } else {
            p.setShader(edgeGlowTop);
            c.drawRect(0, 0, w, 28 * d, p);
            p.setShader(edgeGlowBot);
            c.drawRect(0, h - 28 * d, w, h, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth((tunnel ? 3.5f : 2.2f) * d);
            p.setColor(tunnel ? 0xEE38BDF8 : 0xAA22D3EE);
            rf.set(2 * d, 2 * d, w - 2 * d, h - 2 * d);
            c.drawRoundRect(rf, 14 * d, 14 * d, p);
            p.setStyle(Paint.Style.FILL);
        }

        // 3. SOL TARAF: Dev İsviçre Tipografisi Hız + Hız Limiti Halkası (+ Tünel İlerleme Yayı)
        float leftX = w * 0.14f;
        float spdY = h * 0.48f;
        Theme.tabular(p, true);
        p.setTypeface(lightTf);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(108 * d);
        p.setColor(over ? 0xFFFBBF24 : 0xFFFFFFFF);
        String spdStr = String.valueOf(kmh);
        c.drawText(spdStr, leftX, spdY, p);
        float spdW = p.measureText(spdStr);

        p.setTypeface(Theme.medium());
        p.setTextSize(20 * d);
        p.setColor(0x9994A3B8);
        c.drawText("km/h", leftX + spdW * 0.25f, spdY + 30 * d, p);

        // Hız limiti kırmızı halka (hızın sağında)
        float ringCx = leftX + spdW + 58 * d;
        float ringCy = spdY - 36 * d;
        float ringR = 34 * d;
        if (redRingGlow == null) {
            redRingGlow = new RadialGradient(0, 0, 48 * d, 0x66EF4444, 0x00EF4444, Shader.TileMode.CLAMP);
        }
        c.save();
        c.translate(ringCx, ringCy);
        p.setShader(redRingGlow);
        c.drawCircle(0, 0, 48 * d, p);
        p.setShader(null);
        p.setColor(0xFF0A0F18);
        c.drawCircle(0, 0, ringR, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4.5f * d);
        p.setColor(hasLim ? 0xFFEF4444 : 0x4464748B);
        c.drawCircle(0, 0, ringR, p);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Theme.bold());
        p.setTextSize((hasLim && lim >= 100 ? 24 : 28) * d);
        p.setColor(0xFFFFFFFF);
        c.drawText(hasLim ? String.valueOf(lim) : "--", 0, 9 * d, p);
        c.restore();

        // Tünel aktifse sol altta parlayan buz mavisi yay
        if (tunnel) {
            float arcCx = leftX + 68 * d, arcCy = h * 0.72f, arcRad = 52 * d;
            arcR.set(arcCx - arcRad, arcCy - arcRad, arcCx + arcRad, arcCy + arcRad);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(7 * d);
            p.setColor(0x2838BDF8);
            c.drawArc(arcR, 135f, 270f, false, p);
            p.setColor(0xFF38BDF8);
            c.drawArc(arcR, 135f, 195f, false, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Theme.medium());
            p.setTextSize(14 * d);
            p.setColor(0xFF94A3B8);
            c.drawText("Tünel", arcCx, arcCy - 6 * d, p);
            p.setTypeface(Theme.bold());
            p.setTextSize(22 * d);
            p.setColor(0xFFFFFFFF);
            c.drawText("AKTİF", arcCx, arcCy + 18 * d, p);
        }

        // 4. SAĞ TARAF: Navigasyon varsa parlak camgöbeği ok + mesafe + yol; yoksa minimal medya/radyo
        float rightCx = w * 0.78f;
        RoutePlan route = a.map != null ? a.map.route() : null;
        NavSession ns = a.map != null ? a.map.navSession() : null;
        if (route != null) {
            RoutePlan.Man m = ns != null ? ns.nextMan() : (route.mans.isEmpty() ? null : route.mans.get(0));
            double dist = ns != null ? ns.distToNext() : (m != null ? m.at : 0);
            boolean arrived = ns != null && ns.arrived;
            if (route.destName != null && !route.destName.trim().isEmpty()) {
                String dStr = route.destName.trim();
                if (dStr.length() > 26) dStr = dStr.substring(0, 25) + "…";
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Theme.bold());
                p.setTextSize(22 * d);
                p.setColor(0xFFE2C478);
                c.drawText("→ " + dStr, rightCx, h * 0.16f, p);
            }
            drawCyanArrow(c, rightCx, h * 0.34f, 64 * d, m == null || m.right);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Theme.bold());
            p.setTextSize(56 * d);
            p.setColor(0xFFFFFFFF);
            c.drawText(arrived ? "Vardınız" : RoutePlan.distShort(dist), rightCx, h * 0.57f, p);
            p.setTypeface(Theme.bold());
            p.setTextSize(28 * d);
            p.setColor(0xFFE2E8F0);
            String stName = arrived ? route.destName : (m != null && m.road != null && !m.road.isEmpty() ? m.road : (m != null ? m.verb() : ""));
            if (stName.length() > 22) stName = stName.substring(0, 21) + "…";
            c.drawText(stName, rightCx, h * 0.67f, p);
        } else {
            boolean rad = RadioService.playing || RadioService.loading;
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Theme.bold());
            p.setTextSize(13 * d);
            p.setColor(rad ? 0xFF34D399 : 0xFF67E8F9);
            c.drawText(rad ? "ONLINE RADYO" : "RX300 MONOLITH", rightCx, h * 0.44f, p);
            p.setTypeface(Theme.light());
            p.setTextSize(24 * d);
            p.setColor(0xFFE2E8F0);
            String title = rad ? RadioService.curName : (rd != null && rd.name != null && !rd.name.isEmpty() ? rd.name : "Hazır");
            if (title.length() > 22) title = title.substring(0, 21) + "…";
            c.drawText(title, rightCx, h * 0.51f, p);
        }

        // 5. ALT ORTA: Kutusuz "21.5° / 22.0°" klima derecesi (+ rota varsa sade ETA satırı)
        if (route != null) {
            double remS = ns != null ? ns.remainingS() : route.timeS, remM = ns != null ? ns.remainingM() : route.length;
            etaDate.setTime(System.currentTimeMillis() + (long) (remS * 1000));
            String eta = etaFmt.format(etaDate);
            String dur = remS >= 3600 ? (long) (remS / 3600) + " sa " + Math.round((remS % 3600) / 60) + " dk" : Math.max(1, Math.round(remS / 60)) + " dk";
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Theme.bold());
            p.setTextSize(26 * d);
            p.setColor(0xFF67E8F9);
            c.drawText(eta + "  ·  " + dur + "  ·  " + RoutePlan.distShort(remM), w * 0.5f, h - 58 * d, p);
        }
        Climate.State cst = a.climate != null ? a.climate.last : null;
        String tL = ClimateArt.tempText(ClimateArt.tempOf(cst != null ? cst.tempL : -1));
        String tR = ClimateArt.tempText(ClimateArt.tempOf(cst != null ? cst.tempR : -1));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Theme.medium());
        p.setTextSize(22 * d);
        p.setColor(0xFFE2E8F0);
        c.drawText(tL + "  /  " + tR, w * 0.5f, h - 22 * d, p);
        Theme.tabular(p, false);
        p.setTypeface(Typeface.DEFAULT);
    }

    private void drawPerspectiveRoad(Canvas c, int w, int h, boolean tunnel) {
        float cx = w * 0.52f;
        float topY = h * 0.14f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        // Dış şerit sınırları
        p.setStrokeWidth(2f * d);
        p.setColor(tunnel ? 0x4438BDF8 : 0x2864748B);
        roadP.rewind();
        roadP.moveTo(cx - 24 * d, topY);
        roadP.quadTo(cx - 48 * d, h * 0.52f, cx - 150 * d, h);
        c.drawPath(roadP, p);

        roadP.rewind();
        roadP.moveTo(cx + 24 * d, topY);
        roadP.quadTo(cx + 48 * d, h * 0.52f, cx + 150 * d, h);
        c.drawPath(roadP, p);

        // Sağ çıkış kıvrımı
        p.setColor(0x2222D3EE);
        roadP.rewind();
        roadP.moveTo(cx + 38 * d, h * 0.54f);
        roadP.quadTo(cx + 120 * d, h * 0.42f, cx + 220 * d, h * 0.44f);
        c.drawPath(roadP, p);

        // Orta kesikli şerit çizgisi
        p.setColor(tunnel ? 0x5538BDF8 : 0x3094A3B8);
        for (int i = 0; i < 8; i++) {
            float t0 = i / 8f, t1 = (i + 0.45f) / 8f;
            float y0 = topY + (h - topY) * t0 * t0;
            float y1 = topY + (h - topY) * t1 * t1;
            c.drawLine(cx, y0, cx, y1, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void drawCyanArrow(Canvas c, float cx, float cy, float s, boolean right) {
        float k = right ? 1f : -1f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(12 * d);
        p.setColor(0xFF22D3EE);
        arrowP.rewind();
        arrowP.moveTo(cx - k * s * 0.25f, cy + s * 0.65f);
        arrowP.quadTo(cx - k * s * 0.25f, cy - s * 0.1f, cx + k * s * 0.45f, cy - s * 0.45f);
        c.drawPath(arrowP, p);
        // Ok ucu
        c.drawLine(cx + k * s * 0.45f, cy - s * 0.45f, cx + k * s * 0.10f, cy - s * 0.52f, p);
        c.drawLine(cx + k * s * 0.45f, cy - s * 0.45f, cx + k * s * 0.35f, cy - s * 0.10f, p);
        p.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            float x = e.getX(), y = e.getY();
            int w = getWidth(), h = getHeight();
            if (y > h - 64 * d && x > w * 0.35f && x < w * 0.65f) {
                a.startActivity(new Intent(a, ClimateActivity.class));
                return true;
            }
            if (x > w * 0.6f && y < h * 0.7f) {
                a.startActivity(new Intent(a, NereyeActivity.class));
                return true;
            }
        }
        return true;
    }
}
