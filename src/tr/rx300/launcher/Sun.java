package tr.rx300.launcher;

/** Güneşin ufka göre yüksekliği (yaklaşık, ±1°). Harita gündüz/gece renkleri için; sistem karanlık moduna dokunmaz. */
final class Sun {
    private Sun() {
    }

    static double elevation(double lat, double lon, long ms) {
        double d = ms / 86400000.0 - 10957.5;               // J2000'den beri gün
        double g = Math.toRadians(357.529 + 0.98560028 * d);
        double q = 280.459 + 0.98564736 * d;
        double L = Math.toRadians(q + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g));
        double e = Math.toRadians(23.439 - 0.00000036 * d);
        double ra = Math.atan2(Math.cos(e) * Math.sin(L), Math.cos(L));
        double dec = Math.asin(Math.sin(e) * Math.sin(L));
        double gmst = 18.697374558 + 24.06570982441908 * d;
        double ha = Math.toRadians(((gmst * 15 + lon) % 360 + 360) % 360) - ra;
        double la = Math.toRadians(lat);
        return Math.toDegrees(Math.asin(Math.sin(la) * Math.sin(dec) + Math.cos(la) * Math.cos(dec) * Math.cos(ha)));
    }

    /** Güneş ufkun 2° altından aşağıdaysa gece. */
    static boolean night(double lat, double lon, long ms) {
        return elevation(lat, lon, ms) < -2;
    }
}
