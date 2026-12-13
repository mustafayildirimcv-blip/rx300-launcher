package tr.rx300.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Almanya Tankerkönig Creative Commons API üzerinden canlı yakıt fiyatları (E5/E10/Diesel)
 * ve istasyon açık/kapalı durumu. Ücretsiz anahtar: https://creativecommons.tankerkoenig.de
 */
final class Tankerkoenig {
    static final class LiveInfo {
        final boolean isOpen;
        final double e5;
        final double e10;
        final double diesel;

        LiveInfo(boolean isOpen, double e5, double e10, double diesel) {
            this.isOpen = isOpen;
            this.e5 = e5;
            this.e10 = e10;
            this.diesel = diesel;
        }

        String formatPrices() {
            StringBuilder sb = new StringBuilder();
            if (e10 > 0) sb.append(String.format(Locale.GERMANY, "E10 %.3f€", e10));
            if (e5 > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(String.format(Locale.GERMANY, "E5 %.3f€", e5));
            }
            if (diesel > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(String.format(Locale.GERMANY, "D %.3f€", diesel));
            }
            return sb.toString();
        }
    }

    private static long lastFetchMs;
    private static double lastLat, lastLon;
    private static String lastKey = "";
    private static Map<Integer, LiveInfo> lastMap = new HashMap<>();

    private Tankerkoenig() {
    }

    static synchronized Map<Integer, LiveInfo> fetch(double lat, double lon, String apiKey, List<Object[]> stations, boolean force) {
        if (apiKey == null || apiKey.trim().isEmpty() || stations == null || stations.isEmpty()) {
            return new HashMap<>();
        }
        String cleanKey = apiKey.trim();
        long now = System.currentTimeMillis();
        if (!force && now - lastFetchMs < 180_000L && !lastMap.isEmpty()
                && cleanKey.equals(lastKey)
                && ParkData.dist(lastLat, lastLon, lat, lon) < 1.5) {
            return lastMap;
        }

        HashMap<Integer, LiveInfo> out = new HashMap<>();
        HttpURLConnection conn = null;
        try {
            String url = String.format(Locale.US,
                    "https://creativecommons.tankerkoenig.de/json/list.php?lat=%.5f&lng=%.5f&rad=12&sort=dist&type=all&apikey=%s",
                    lat, lon, apiKey.trim());
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(4000);
            conn.setRequestProperty("User-Agent", "rx300-launcher/1.0");
            if (conn.getResponseCode() != 200) return out;

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject root = new JSONObject(sb.toString());
            if (!root.optBoolean("ok", false)) return out;
            JSONArray arr = root.optJSONArray("stations");
            if (arr == null) return out;

            for (int i = 0; i < arr.length(); i++) {
                JSONObject st = arr.optJSONObject(i);
                if (st == null) continue;
                double sLat = st.optDouble("lat", Double.NaN);
                double sLon = st.optDouble("lng", Double.NaN);
                if (Double.isNaN(sLat) || Double.isNaN(sLon)) continue;
                boolean isOpen = st.optBoolean("isOpen", false);
                double e5 = st.optDouble("e5", -1);
                double e10 = st.optDouble("e10", -1);
                double diesel = st.optDouble("diesel", -1);

                // En yakın eşleşen yerel istasyonu bul (< 150 m)
                int bestIdx = -1;
                double bestD = 0.15;
                for (int idx = 0; idx < stations.size(); idx++) {
                    Object[] r = stations.get(idx);
                    double d = ParkData.dist(sLat, sLon, (Double) r[4], (Double) r[5]);
                    if (d < bestD) {
                        bestD = d;
                        bestIdx = idx;
                    }
                }
                if (bestIdx >= 0 && !out.containsKey(bestIdx)) {
                    out.put(bestIdx, new LiveInfo(isOpen, e5, e10, diesel));
                }
            }
            lastFetchMs = now;
            lastLat = lat;
            lastLon = lon;
            lastKey = cleanKey;
            lastMap = out;
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return out;
    }
}
