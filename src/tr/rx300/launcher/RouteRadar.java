package tr.rx300.launcher;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import java.util.ArrayList;

/** Rota üzerindeki iki yakın olayı mevcut harita katmanının üzerinde gösterir. */
final class RouteRadar {
    private static final double RANGE = 2400;
    private static final double STEP = 40;
    private static final double REFRESH_DISTANCE = 600;
    private static final int TUNNEL_COLOR = 0xFF63DDD1;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF card = new RectF();
    private final RectF arch = new RectF();
    private final Handler ui;
    private final Runnable redraw;
    private RoutePlan plan;
    private NavSession session;
    private double scannedThrough;
    private boolean scanning;
    private double[] tunnels = new double[0];
    private final Event near = new Event(), far = new Event();

    private static final class Event {
        double at;
        String label = "", distance = "";
        boolean tunnel;

        void set(double at, String label, boolean tunnel, double progress) {
            double meters = Math.max(0, at - progress);
            if (this.at != at || this.tunnel != tunnel || !this.label.equals(label)
                    || Math.round(lastMeters / 10) != Math.round(meters / 10)) {
                this.at = at;
                this.label = label;
                this.tunnel = tunnel;
                this.distance = RoutePlan.distShort(meters);
                lastMeters = meters;
            }
        }

        double lastMeters;
    }

    RouteRadar(Handler ui, Runnable redraw) {
        this.ui = ui;
        this.redraw = redraw;
    }

    void routeChanged(RoutePlan route) {
        plan = route;
        session = null;
        tunnels = new double[0];
        scannedThrough = -1;
        near.label = far.label = "";
    }

    void update(NavSession progress, RoadIndex roads) {
        session = progress;
        updateEvents();
        if (progress != null && progress.plan == plan && !progress.arrived && roads != null
                && !scanning && (scannedThrough < 0 || (scannedThrough < plan.length
                && progress.progress + RANGE - REFRESH_DISTANCE >= scannedThrough))) {
            scan(progress, roads);
        }
    }

    private void scan(NavSession progress, final RoadIndex roads) {
        final RoutePlan target = progress.plan;
        final double from = Math.max(0, progress.progress - STEP);
        final double to = Math.min(target.length, progress.progress + RANGE);
        scanning = true;
        Bg.run(new Runnable() {
            @Override public void run() {
                double[] found = new double[0];
                try {
                    found = findTunnels(target, roads, from, to);
                } catch (RuntimeException e) {
                    RxLog.w(e);
                }
                final double[] result = found;
                ui.post(new Runnable() {
                    @Override public void run() {
                        scanning = false;
                        if (plan != target) return;
                        tunnels = result;
                        scannedThrough = to;
                        updateEvents();
                        redraw.run();
                    }
                });
            }
        });
    }

    private static double[] findTunnels(RoutePlan route, RoadIndex roads, double from, double to) {
        ArrayList<Double> entries = new ArrayList<>();
        double candidate = -1;
        int samples = 0;
        for (double at = from; at <= to; at += STEP) {
            int i = route.indexAt(at);
            if (i >= route.lat.length - 1) break;
            double span = route.cum[i + 1] - route.cum[i];
            if (span <= 0) continue;
            double t = (at - route.cum[i]) / span;
            double la = route.lat[i] + t * (route.lat[i + 1] - route.lat[i]);
            double lo = route.lon[i] + t * (route.lon[i + 1] - route.lon[i]);
            double east = (route.lon[i + 1] - route.lon[i]) * Math.cos(Math.toRadians(la));
            double heading = (Math.toDegrees(Math.atan2(east, route.lat[i + 1] - route.lat[i])) + 360) % 360;
            RoadIndex.Result match = roads.query(la, lo, heading, 12, false);
            if (match == null || !match.tunnel || match.dist > 12) {
                samples = 0;
                continue;
            }
            if (samples++ == 0) candidate = at;
            // İki tutarlı eşleşme, kesişen bir tünelin tek noktada seçilmesini önler.
            if (samples == 2) entries.add(candidate);
        }
        double[] result = new double[entries.size()];
        for (int i = 0; i < result.length; i++) result[i] = entries.get(i);
        return result;
    }

    private void updateEvents() {
        if (session == null || session.plan != plan || session.arrived) return;
        double progress = session.progress;
        int tunnel = 0;
        while (tunnel < tunnels.length && tunnels[tunnel] < progress) tunnel++;
        int maneuver = session.next;
        for (Event event : new Event[]{near, far}) {
            double tunnelAt = tunnel < tunnels.length ? tunnels[tunnel] : Double.POSITIVE_INFINITY;
            RoutePlan.Man man = maneuver < plan.mans.size() ? plan.mans.get(maneuver) : null;
            double manAt = man != null && man.type != RoutePlan.ARRIVE ? man.at : Double.POSITIVE_INFINITY;
            if (Math.min(tunnelAt, manAt) > progress + RANGE) {
                event.label = "";
            } else if (tunnelAt <= manAt) {
                event.set(tunnelAt, "Tünel", true, progress);
                tunnel++;
                if (Math.abs(tunnelAt - manAt) < STEP) maneuver++;
            } else {
                String label = man.type == RoutePlan.EXIT ? (man.right ? "Sağ çıkış" : "Sol çıkış") : "Kavşak";
                event.set(manAt, label, false, progress);
                maneuver++;
            }
        }
    }

    void draw(Canvas canvas, float visibleWidth, float visibleHeight) {
        if (plan == null || session == null || session.plan != plan || session.arrived) return;
        float right = visibleWidth - 14;
        float top = 84;
        float bottom = visibleHeight / 2 - 64;
        float left = right - 160;
        if (left < 72 + Math.min(420, visibleWidth * .5f) || bottom - top < 142) return;
        card.set(left, top, right, bottom);
        Theme.glass(canvas, paint, card, Theme.R_CARD, 1, false);
        paint.setTextSize(15);
        paint.setTypeface(Theme.bold());
        paint.setColor(Theme.TXT1);
        canvas.drawText("Sürüş Radarı", left + 14, top + 23, paint);
        float rail = left + 21;
        float car = bottom - 15;
        paint.setColor(Theme.ACC_SOFT);
        paint.setStrokeWidth(2);
        canvas.drawLine(rail, top + 42, rail, car, paint);
        paint.setColor(Theme.ACC);
        canvas.drawCircle(rail, car, 4, paint);
        if (near.label.isEmpty()) {
            paint.setColor(Theme.TXT3);
            paint.setTypeface(Theme.regular());
            paint.setTextSize(13);
            canvas.drawText("Yakında olay yok", left + 38, top + 61, paint);
            return;
        }
        if (!far.label.isEmpty()) drawEvent(canvas, far, rail, top + 54);
        drawEvent(canvas, near, rail, car - 29);
    }

    private void drawEvent(Canvas c, Event event, float x, float y) {
        paint.setColor(event.tunnel ? TUNNEL_COLOR : Theme.ACC);
        if (event.tunnel) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f);
            arch.set(x - 5, y - 6, x + 5, y + 4);
            c.drawArc(arch, 180, 180, false, paint);
            c.drawLine(x - 5, y - 1, x - 5, y + 5, paint);
            c.drawLine(x + 5, y - 1, x + 5, y + 5, paint);
            paint.setStyle(Paint.Style.FILL);
        } else {
            c.drawCircle(x, y, 4, paint);
        }
        paint.setTypeface(Theme.bold());
        paint.setTextSize(16);
        c.drawText(event.distance, x + 15, y - 2, paint);
        paint.setTypeface(Theme.regular());
        paint.setTextSize(13);
        paint.setColor(Theme.TXT2);
        c.drawText(event.label, x + 15, y + 14, paint);
    }
}
