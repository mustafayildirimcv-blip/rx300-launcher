package tr.rx300.launcher;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import java.util.ArrayList;

/** Rota üzerindeki iki yakın olayı mevcut harita katmanının üzerinde gösterir. */
final class RouteRadar {
    private static final double RANGE = 2400;
    private static final double STEP = 40;
    private static final double REFRESH_DISTANCE = 600;
    private static final int TUNNEL_COLOR = 0xFF63DDD1;
    private static final double MANEUVER_AFTER_EXIT = 350;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF card = new RectF();
    private final Handler ui;
    private final Runnable redraw;
    private RoutePlan plan;
    private NavSession session;
    private double scannedThrough;
    private boolean scanning;
    boolean visible;
    private Tunnel[] tunnels = new Tunnel[0];
    private final Event near = new Event(), far = new Event();
    private double gpsProgress;
    private long gpsFixNs;
    private float gpsSpeed;
    private Tunnel activeTunnel;
    private int liveTunnelLimit;
    private boolean tunnelOnMatchedRoad;
    private String exitInstruction = "";

    private static final class Tunnel {
        final double entry, exit;
        final int entryLimit;

        Tunnel(double entry, double exit, int entryLimit) {
            this.entry = entry;
            this.exit = exit;
            this.entryLimit = entryLimit;
        }

        boolean contains(double distance) {
            return distance >= entry && (Double.isNaN(exit) || distance < exit);
        }
    }

    private static final class Event {
        double at;
        String label = "", distance = "";
        boolean tunnel;
        String detail = "";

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
        tunnels = new Tunnel[0];
        scannedThrough = -1;
        near.label = far.label = "";
        gpsFixNs = 0;
        activeTunnel = null;
        liveTunnelLimit = 0;
        tunnelOnMatchedRoad = false;
        exitInstruction = "";
    }

    void update(NavSession progress, RoadIndex roads, Location fix, RoadIndex.Result road) {
        session = progress;
        if (progress != null && progress.plan == plan && freshGps(fix) && fix.getElapsedRealtimeNanos() > gpsFixNs) {
            gpsFixNs = fix.getElapsedRealtimeNanos();
            gpsProgress = progress.progress;
            gpsSpeed = fix.hasSpeed() ? fix.getSpeed() : 0;
            tunnelOnMatchedRoad = progress.offM < NavSession.OFF_ROUTE_M && road != null && road.tunnel;
            liveTunnelLimit = tunnelOnMatchedRoad ? explicitLimit(road) : 0;
            selectActiveTunnel();
        }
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
                Tunnel[] found = new Tunnel[0];
                try {
                    found = findTunnels(target, roads, from, to);
                } catch (RuntimeException e) {
                    RxLog.w(e);
                }
                final Tunnel[] result = found;
                ui.post(new Runnable() {
                    @Override public void run() {
                        scanning = false;
                        if (plan != target) return;
                        tunnels = result;
                        scannedThrough = to;
                        selectActiveTunnel();
                        updateEvents();
                        redraw.run();
                    }
                });
            }
        });
    }

    private static Tunnel[] findTunnels(RoutePlan route, RoadIndex roads, double from, double to) {
        ArrayList<Tunnel> entries = new ArrayList<>();
        double candidate = -1;
        int limit = 0;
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
                if (samples >= 2) entries.add(new Tunnel(candidate, at, limit));
                samples = 0;
                continue;
            }
            if (samples++ == 0) {
                candidate = at;
                limit = explicitLimit(match);
            }
        }
        // Bir tünel tarama penceresinin sonunda sürüyorsa çıkışı biliniyormuş gibi gösterme.
        if (samples >= 2) entries.add(new Tunnel(candidate, Double.NaN, limit));
        return entries.toArray(new Tunnel[0]);
    }

    private static boolean freshGps(Location location) {
        if (location == null || !LocationManager.GPS_PROVIDER.equals(location.getProvider())) return false;
        long age = SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos();
        return location.getElapsedRealtimeNanos() > 0 && age >= 0
                && age < TunnelProgress.GPS_GAP_MS * 1_000_000;
    }

    private static int explicitLimit(RoadIndex.Result road) {
        return road != null && !road.estimated && !road.conditional && road.limit > 0 && road.limit < RoadIndex.NONE
                ? road.limit : 0;
    }

    boolean holdPosition(Location next) {
        if (session == null || session.arrived || !inTunnel() || next == null) return false;
        return !freshGps(next) || next.getElapsedRealtimeNanos() <= gpsFixNs;
    }

    private boolean inTunnel() {
        return activeTunnel != null || tunnelOnMatchedRoad;
    }

    private void selectActiveTunnel() {
        activeTunnel = null;
        exitInstruction = "";
        if (gpsFixNs <= 0 || session == null || session.plan != plan || session.offM >= NavSession.OFF_ROUTE_M) return;
        for (Tunnel tunnel : tunnels) {
            if (tunnel.contains(gpsProgress) && (!Double.isNaN(tunnel.exit)
                    || (gpsProgress <= scannedThrough && tunnelOnMatchedRoad))) {
                activeTunnel = tunnel;
                exitInstruction = afterExit(tunnel);
                return;
            }
        }
    }

    private String afterExit(Tunnel tunnel) {
        if (Double.isNaN(tunnel.exit)) return "";
        for (int i = session.next; i < plan.mans.size(); i++) {
            RoutePlan.Man man = plan.mans.get(i);
            if (man.at < tunnel.exit) continue;
            if (man.at - tunnel.exit > MANEUVER_AFTER_EXIT) break;
            switch (man.type) {
                case RoutePlan.EXIT: return man.right ? "Çıkışta sağ çıkış" : "Çıkışta sol çıkış";
                case RoutePlan.KEEP: return man.right ? "Çıkışta sağdan git" : "Çıkışta soldan git";
                case RoutePlan.TURN:
                case RoutePlan.SLIGHT:
                case RoutePlan.SHARP: return man.right ? "Çıkışta sağa dön" : "Çıkışta sola dön";
                case RoutePlan.ROUND: return "Çıkışta döner kavşak";
                default: return "";
            }
        }
        return "";
    }

    private void updateEvents() {
        if (session == null || session.plan != plan || session.arrived) return;
        double progress = session.progress;
        int tunnel = 0;
        while (tunnel < tunnels.length && tunnels[tunnel].entry < progress) tunnel++;
        int maneuver = session.next;
        for (Event event : new Event[]{near, far}) {
            double tunnelAt = tunnel < tunnels.length ? tunnels[tunnel].entry : Double.POSITIVE_INFINITY;
            RoutePlan.Man man = maneuver < plan.mans.size() ? plan.mans.get(maneuver) : null;
            double manAt = man != null && man.type != RoutePlan.ARRIVE ? man.at : Double.POSITIVE_INFINITY;
            if (Math.min(tunnelAt, manAt) > progress + RANGE) {
                event.label = "";
            } else if (tunnelAt <= manAt) {
                Tunnel upcoming = tunnels[tunnel];
                String label = upcoming.entryLimit > 0 ? "Tünel · " + upcoming.entryLimit + " km/sa" : "Tünel";
                event.set(tunnelAt, label, true, progress);
                event.detail = event == near ? afterExit(upcoming) : "";
                tunnel++;
                if (Math.abs(tunnelAt - manAt) < STEP) maneuver++;
            } else {
                String label = man.type == RoutePlan.EXIT ? (man.right ? "Sağ çıkış" : "Sol çıkış") : "Kavşak";
                event.set(manAt, label, false, progress);
                event.detail = "";
                maneuver++;
            }
        }
    }

    boolean draw(Canvas canvas, float visibleWidth, float visibleHeight) {
        visible = false;
        if (plan == null || session == null || session.plan != plan || session.arrived) return false;
        // Dönüş kartının altında, zoom düğmelerinin solunda.
        float right = visibleWidth - 78, top = 140;
        float width = Math.min(272, right - 16), height = Math.min(214, visibleHeight - 92 - top);
        if (width < 160 || height < 142) return false;
        card.set(right - width, top, right, top + height);
        visible = true;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFA111D30);
        canvas.drawRoundRect(card, Theme.R_CARD, Theme.R_CARD, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0x668DABD1);
        canvas.drawRoundRect(card, Theme.R_CARD, Theme.R_CARD, paint);
        paint.setStyle(Paint.Style.FILL);
        if (inTunnel()) {
            drawTunnel(canvas);
            return true;
        }
        paint.setTypeface(Theme.bold());
        paint.setColor(Theme.TXT1);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(width >= 210 ? 26 : 20);
        canvas.drawText("Sürüş Radarı", card.centerX(), top + 34, paint);
        float rowsTop = top + 48, rowsBottom = card.bottom - 12;
        if (near.label.isEmpty()) {
            paint.setTypeface(Theme.medium());
            paint.setTextSize(width >= 210 ? 20 : 16);
            canvas.drawText("Yakında olay yok", card.centerX(), (rowsTop + rowsBottom) / 2 + 6, paint);
        } else if (far.label.isEmpty()) {
            drawEvent(canvas, near, (rowsTop + rowsBottom) / 2, rowsBottom - rowsTop);
        } else {
            float rowHeight = (rowsBottom - rowsTop) / 2;
            float middle = rowsTop + rowHeight;
            paint.setColor(0x668DABD1);
            paint.setStrokeWidth(1);
            canvas.drawLine(card.left + 18, middle, card.right - 18, middle, paint);
            drawEvent(canvas, far, middle - rowHeight / 2, rowHeight);
            drawEvent(canvas, near, middle + rowHeight / 2, rowHeight);
        }
        paint.setTextAlign(Paint.Align.LEFT);
        return false;
    }

    private void drawTunnel(Canvas canvas) {
        float x = card.left + 16, y = card.top;
        long ageMs = (SystemClock.elapsedRealtimeNanos() - gpsFixNs) / 1_000_000;
        boolean live = gpsFixNs > 0 && ageMs >= 0 && ageMs < TunnelProgress.GPS_GAP_MS;
        double exit = activeTunnel == null ? Double.NaN : activeTunnel.exit;
        double position = live ? gpsProgress : TunnelProgress.estimate(gpsProgress, exit, gpsSpeed, ageMs);
        boolean known = !Double.isNaN(position) && !Double.isNaN(exit);

        paint.setColor(TUNNEL_COLOR);
        paint.setTypeface(Theme.bold());
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(card.width() >= 210 ? 26 : 20);
        canvas.drawText("Tünel Modu", card.centerX(), y + 34, paint);
        paint.setColor(Theme.TXT1);
        paint.setTextSize(card.width() >= 210 ? 24 : 18);
        String status = known ? (live ? "Çıkış " : "Tahmini ") + RoutePlan.distShort(exit - position)
                : live ? "Tünel içindesin" : "GPS bekleniyor";
        canvas.drawText(status, card.centerX(), y + 66, paint);
        if (known) {
            float width = card.width() - 32;
            float fraction = (float) Math.max(0, Math.min(1,
                    (position - activeTunnel.entry) / (exit - activeTunnel.entry)));
            paint.setColor(Theme.ACC_SOFT);
            canvas.drawRoundRect(x, y + 77, x + width, y + 83, 3, 3, paint);
            paint.setColor(live ? TUNNEL_COLOR : Theme.AMBER);
            canvas.drawRoundRect(x, y + 77, x + width * fraction, y + 83, 3, 3, paint);
        }
        paint.setTypeface(Theme.medium());
        paint.setTextSize(card.width() >= 210 ? 19 : 15);
        paint.setColor(Theme.TXT1);
        if (live && liveTunnelLimit > 0) {
            canvas.drawText("Harita: " + liveTunnelLimit + " km/sa", card.centerX(), y + 105, paint);
        } else if (!live && known) {
            canvas.drawText("GPS sinyali yok", card.centerX(), y + 105, paint);
        }
        if (!exitInstruction.isEmpty()) {
            canvas.drawText(TextUtils.ellipsize(exitInstruction, paint, card.width() - 32,
                    TextUtils.TruncateAt.END).toString(), card.centerX(), y + 128, paint);
        }
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawEvent(Canvas c, Event event, float centerY, float rowHeight) {
        float textWidth = card.width() - 28;
        boolean large = card.width() >= 210 && rowHeight >= 54;
        boolean showDetail = large && !event.detail.isEmpty();
        paint.setTypeface(Theme.bold());
        paint.setTextSize(large ? 24 : 17);
        paint.setColor(event.tunnel ? TUNNEL_COLOR : Theme.TXT1);
        String title = event.distance + "  ·  " + event.label;
        c.drawText(TextUtils.ellipsize(title, paint, textWidth, TextUtils.TruncateAt.END).toString(),
                card.centerX(), centerY + (showDetail ? -1 : 7), paint);
        if (showDetail) {
            paint.setTypeface(Theme.medium());
            paint.setTextSize(17);
            paint.setColor(Theme.TXT1);
            c.drawText(TextUtils.ellipsize(event.detail, paint, textWidth, TextUtils.TruncateAt.END).toString(),
                    card.centerX(), centerY + 21, paint);
        }
    }
}
