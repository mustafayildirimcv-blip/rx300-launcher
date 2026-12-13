package tr.rx300.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Çevrimdışı indekste bulunamayan mekan/POI aramaları için ücretsiz Photon (OSM) yedeği
 * ve telefondan gönderilen Google Maps / koordinat linklerini çözümleyici.
 */
final class OnlineSearch {
    private static final Pattern PAT_AT = Pattern.compile("@(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)");
    private static final Pattern PAT_3D4D = Pattern.compile("!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)");
    private static final Pattern PAT_Q = Pattern.compile("[?&](?:q|ll|destination|center)=(-?\\d+\\.\\d+)(?:,|%2C)\\s*(-?\\d+\\.\\d+)");
    private static final Pattern PAT_RAW = Pattern.compile("^\\s*(-?\\d+\\.\\d+)\\s*,\\s*(-?\\d+\\.\\d+)\\s*$");

    private OnlineSearch() {
    }

    static List<AddressIndex.Hit> search(String query, double refLat, double refLon, int limit) {
        ArrayList<AddressIndex.Hit> out = new ArrayList<>();
        if (query == null || query.trim().length() < 3) return out;
        HttpURLConnection conn = null;
        try {
            StringBuilder url = new StringBuilder("https://photon.komoot.io/api/?q=");
            url.append(URLEncoder.encode(query.trim(), "UTF-8"));
            url.append("&limit=").append(limit).append("&lang=de");
            if (!Double.isNaN(refLat) && !Double.isNaN(refLon)) {
                url.append("&lat=").append(refLat).append("&lon=").append(refLon);
            }
            conn = (HttpURLConnection) new URL(url.toString()).openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3500);
            conn.setRequestProperty("User-Agent", "rx300-launcher/1.0");
            if (conn.getResponseCode() != 200) return out;

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONArray feats = new JSONObject(sb.toString()).optJSONArray("features");
            if (feats == null) return out;
            for (int i = 0; i < feats.length(); i++) {
                JSONObject f = feats.optJSONObject(i);
                if (f == null) continue;
                JSONObject geom = f.optJSONObject("geometry");
                JSONObject prop = f.optJSONObject("properties");
                if (geom == null || prop == null) continue;
                JSONArray coords = geom.optJSONArray("coordinates");
                if (coords == null || coords.length() < 2) continue;
                double lon = coords.optDouble(0, Double.NaN);
                double lat = coords.optDouble(1, Double.NaN);
                if (Double.isNaN(lat) || Double.isNaN(lon)) continue;

                String name = prop.optString("name", "").trim();
                String street = prop.optString("street", "").trim();
                String hn = prop.optString("housenumber", "").trim();
                String pc = prop.optString("postcode", "").trim();
                String city = prop.optString("city", prop.optString("town", prop.optString("village", ""))).trim();
                String streetFull = street.isEmpty() ? "" : (hn.isEmpty() ? street : street + " " + hn);

                String title = !name.isEmpty() ? name : (!streetFull.isEmpty() ? streetFull : city);
                if (title.isEmpty()) continue;

                StringBuilder sub = new StringBuilder("Online");
                if (!streetFull.isEmpty() && !streetFull.equals(title)) sub.append(" · ").append(streetFull);
                if (!pc.isEmpty() || !city.isEmpty()) {
                    sub.append(" · ");
                    if (!pc.isEmpty()) sub.append(pc).append(' ');
                    if (!city.isEmpty()) sub.append(city);
                }

                AddressIndex.Hit h = new AddressIndex.Hit(title, sub.toString().trim(), lat, lon, 3);
                if (!Double.isNaN(refLat) && !Double.isNaN(refLon)) {
                    h.km = AddressIndex.dist(refLat, refLon, lat, lon);
                }
                out.add(h);
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return out;
    }

    /** Koordinat, Google Maps linki (kısa link dahil) veya düz metin POI/adresi çözümler. */
    static AddressIndex.Hit resolveDestination(String rawInput, AddressIndex ix, double refLat, double refLon) {
        if (rawInput == null) return null;
        String s = rawInput.trim();
        if (s.isEmpty()) return null;

        String label = stripUrls(s);
        double[] ll = extractLatLon(s);
        if (ll == null && s.contains("http")) {
            ll = resolveUrlLatLon(s);
        }
        if (ll != null) {
            String title = !label.isEmpty() ? label : "Telefondan Konum";
            return new AddressIndex.Hit(title, String.format(java.util.Locale.US, "%.5f, %.5f", ll[0], ll[1]), ll[0], ll[1], 3);
        }

        String textQuery = !label.isEmpty() ? label : s;
        if (ix != null) {
            List<AddressIndex.Hit> local = ix.search(textQuery, refLat, refLon, 1);
            if (!local.isEmpty()) return local.get(0);
        }
        List<AddressIndex.Hit> online = search(textQuery, refLat, refLon, 1);
        return online.isEmpty() ? null : online.get(0);
    }

    private static String stripUrls(String s) {
        return s.replaceAll("https?://\\S+", " ").replaceAll("\\s+", " ").trim();
    }

    private static double[] extractLatLon(String s) {
        return extractLatLon(s, true);
    }

    private static double[] extractLatLon(String s, boolean allowQueryCenter) {
        if (s == null) return null;
        String decoded = s;
        try {
            if (s.contains("%")) decoded = URLDecoder.decode(s, "UTF-8");
        } catch (Throwable ignored) {
        }
        Pattern[] pats = allowQueryCenter
                ? new Pattern[]{PAT_RAW, PAT_3D4D, PAT_AT, PAT_Q}
                : new Pattern[]{PAT_RAW, PAT_3D4D, PAT_AT};
        for (String cand : new String[]{s, decoded}) {
            for (Pattern p : pats) {
                Matcher m = p.matcher(cand);
                if (m.find()) {
                    try {
                        double lat = Double.parseDouble(m.group(1));
                        double lon = Double.parseDouble(m.group(2));
                        if (Math.abs(lat) <= 90 && Math.abs(lon) <= 180) {
                            return new double[]{lat, lon};
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return null;
    }

    private static double[] resolveUrlLatLon(String text) {
        int start = text.indexOf("http");
        if (start < 0) return null;
        String cur = text.substring(start).split("\\s+")[0];
        for (int hop = 0; hop < 4 && cur != null; hop++) {
            double[] direct = extractLatLon(cur);
            if (direct != null) return direct;

            // AB Google Consent yönlendirmesi: ?continue=https%3A%2F%2Fmaps.google.com...
            int ci = cur.indexOf("continue=");
            if (ci >= 0) {
                try {
                    String cont = URLDecoder.decode(cur.substring(ci + 9).split("&")[0], "UTF-8");
                    double[] fromCont = extractLatLon(cont);
                    if (fromCont != null) return fromCont;
                    cur = cont;
                    continue;
                } catch (Throwable ignored) {
                }
            }

            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(cur).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3500);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                int code = conn.getResponseCode();
                String loc = conn.getHeaderField("Location");
                if (code >= 300 && code < 400 && loc != null) {
                    cur = loc;
                    continue;
                }
                // Sayfa gövdesinin ilk 128 KB'ında koordinat ara (yönlendirme URL'sinde /maps/place/<isim>/ varsa metin olarak da kullan)
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                    char[] buf = new char[4096];
                    int n;
                    while (sb.length() < 131072 && (n = br.read(buf)) > 0) sb.append(buf, 0, n);
                }
                double[] bodyLl = extractLatLon(sb.toString(), false);
                if (bodyLl != null) return bodyLl;
                int mp = cur.indexOf("/maps/place/");
                if (mp >= 0) {
                    String rest = cur.substring(mp + 12);
                    int sl = rest.indexOf('/');
                    if (sl > 0) rest = rest.substring(0, sl);
                    String place = URLDecoder.decode(rest.replace('+', ' '), "UTF-8").trim();
                    if (!place.isEmpty()) {
                        String cand = place;
                        while (!cand.isEmpty()) {
                            List<AddressIndex.Hit> hits = search(cand, 48.137, 11.575, 1);
                            if (!hits.isEmpty()) return new double[]{hits.get(0).lat, hits.get(0).lon};
                            int comma = cand.indexOf(',');
                            if (comma < 0) break;
                            cand = cand.substring(comma + 1).trim();
                        }
                    }
                }
                return extractLatLon(sb.toString(), true);
            } catch (Throwable ignored) {
                return null;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }
}
