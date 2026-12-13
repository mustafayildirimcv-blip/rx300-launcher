package tr.rx300.launcher;

import java.util.HashMap;

/**
 * Gizli Rehber (Audio Tour): Münih, Oberbayern ve Alp güzergahlarındaki
 * göl, manastır, şato ve geçitlerin 500–900 m yakınından geçerken
 * aracın gidiş yönüne göre ("Sağınızda...", "Solunuzda...", "Önünüzde...")
 * kısa bilgi anonsu üretir.
 */
final class AudioTour {

    static final class Landmark {
        final String id;
        final double lat, lon;
        final int radiusM;
        final String fact;

        Landmark(String id, double lat, double lon, int radiusM, String fact) {
            this.id = id;
            this.lat = lat;
            this.lon = lon;
            this.radiusM = radiusM;
            this.fact = fact;
        }
    }

    static final Landmark[] LANDMARKS = {
            new Landmark("andechs", 47.9744, 11.1822, 650, "12. yüzyıldan kalma Andechs Manastırı"),
            new Landmark("starnberg", 47.9970, 11.3440, 900, "Bavyera'nın en büyük ikinci gölü Starnberger See"),
            new Landmark("nymphenburg", 48.1583, 11.5033, 600, "Bavyera krallarının yazlık sarayı Schloss Nymphenburg"),
            new Landmark("olympia", 48.1746, 11.5536, 650, "1972 Olimpiyatları için yapılan Olympiapark ve kulesi"),
            new Landmark("allianz", 48.2188, 11.6247, 750, "Bayern Münih'in stadyumu Allianz Arena"),
            new Landmark("deutsches_museum", 48.1299, 11.5835, 500, "dünyanın en büyük teknoloji müzelerinden Deutsches Museum"),
            new Landmark("englischer_garten", 48.1642, 11.6056, 700, "Central Park'tan büyük şehir parkı Englischer Garten"),
            new Landmark("bavaria_film", 48.0650, 11.5510, 600, "ünlü sinema stüdyoları Bavaria Filmstadt"),
            new Landmark("dachau", 48.2700, 11.4680, 700, "tarihi Dachau Anıt Alanı"),
            new Landmark("muc_airport", 48.3538, 11.7861, 1200, "Münih Franz Josef Strauss Havalimanı"),
            new Landmark("tegernsee", 47.7100, 11.7370, 900, "Alpler'in eteğindeki berrak Tegernsee gölü"),
            new Landmark("schliersee", 47.7340, 11.8600, 800, "Alpler'in sakin tatil gölü Schliersee"),
            new Landmark("spitzingsee", 47.6650, 11.8860, 700, "1084 metre rakımlı Spitzingsee dağ geçidi"),
            new Landmark("sylvenstein", 47.5790, 11.5380, 700, "Alpler arasındaki Sylvenstein Barajı ve köprüsü"),
            new Landmark("walchensee", 47.5940, 11.3450, 900, "Almanya'nın en derin dağ göllerinden Walchensee"),
            new Landmark("kochelsee", 47.6480, 11.3720, 750, "Kochelsee ve ünlü virajlı Kesselberg geçidi"),
            new Landmark("zugspitze_eibsee", 47.4565, 10.9730, 900, "Almanya'nın en yüksek zirvesi Zugspitze ve Eibsee gölü"),
            new Landmark("neuschwanstein", 47.5576, 10.7498, 800, "masalsı Neuschwanstein Şatosu"),
            new Landmark("hohenschwangau", 47.5556, 10.7362, 650, "kraliyet sarayı Schloss Hohenschwangau"),
            new Landmark("ettal", 47.5695, 11.0942, 650, "1330 yılında kurulan Barok Ettal Manastırı"),
            new Landmark("linderhof", 47.5707, 10.9607, 700, "Kral İkinci Ludwig'in sarayı Schloss Linderhof"),
            new Landmark("partnachklamm", 47.4690, 11.1190, 750, "buzul sularının oyduğu Partnachklamm kanyonu"),
            new Landmark("mittenwald", 47.4410, 11.2620, 750, "keman yapımcılığıyla ünlü Alp kasabası Mittenwald"),
            new Landmark("benediktbeuern", 47.7070, 11.3980, 650, "Carmina Burana el yazmalarının bulunduğu Benediktbeuern Manastırı"),
            new Landmark("bad_toelz", 47.7600, 11.5560, 650, "tarihi kaplıca kenti Bad Tölz ve Isar Nehri köprüsü"),
            new Landmark("ammersee", 48.0330, 11.1250, 900, "yelken ve doğa gölü Ammersee"),
            new Landmark("staffelsee", 47.6900, 11.1580, 850, "yedi adalı ılık dağ gölü Staffelsee"),
            new Landmark("chiemsee", 47.8720, 12.3980, 900, "Bavyera Denizi olarak bilinen Chiemsee"),
            new Landmark("wasserburg", 48.0610, 12.2320, 700, "Inn Nehri kıvrımındaki tarihi Wasserburg kenti"),
            new Landmark("achenpass", 47.5960, 11.6410, 700, "941 metre rakımlı Achenpass dağ geçidi")
    };

    private static final long LANDMARK_COOLDOWN_MS = 30L * 60L * 1000L;
    private static final long GLOBAL_COOLDOWN_MS = 45L * 1000L;

    private final HashMap<String, Long> seenAt = new HashMap<>();
    private long lastSpokenAt = 0L;

    /**
     * Mevcut konum, yön ve hıza göre yakında yeni bir nokta varsa anons metnini döndürür.
     * Uygun nokta yoksa veya bekleme süresi dolmadıysa null döner.
     */
    String check(long nowMs, double lat, double lon, float carBearingDeg, boolean hasBearing, double kmh) {
        if (kmh < 8.0) return null;
        if (lastSpokenAt > 0 && nowMs - lastSpokenAt < GLOBAL_COOLDOWN_MS) return null;

        Landmark best = null;
        double bestDist = Double.MAX_VALUE;
        for (Landmark lm : LANDMARKS) {
            Long prev = seenAt.get(lm.id);
            if (prev != null && nowMs - prev < LANDMARK_COOLDOWN_MS) continue;
            double d = distanceM(lat, lon, lm.lat, lm.lon);
            if (d <= lm.radiusM && d < bestDist) {
                bestDist = d;
                best = lm;
            }
        }
        if (best == null) return null;

        String dir = directionPhrase(lat, lon, best.lat, best.lon, carBearingDeg, hasBearing);
        if (dir == null) return null; // Arkamızda kalan noktayı duyurma

        seenAt.put(best.id, nowMs);
        lastSpokenAt = nowMs;
        return dir + " " + best.fact + " var.";
    }

    static String directionPhrase(double lat1, double lon1, double lat2, double lon2, float carBearingDeg, boolean hasBearing) {
        if (!hasBearing || Float.isNaN(carBearingDeg)) return "Yakınınızda";
        double target = bearingDeg(lat1, lon1, lat2, lon2);
        double diff = ((target - carBearingDeg + 540.0) % 360.0) - 180.0;
        if (Math.abs(diff) <= 35.0) return "Önünüzde";
        if (diff > 35.0 && diff <= 140.0) return "Sağınızda";
        if (diff < -35.0 && diff >= -140.0) return "Solunuzda";
        return null;
    }

    static double bearingDeg(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dl = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }

    static double distanceM(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2.0 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }
}
