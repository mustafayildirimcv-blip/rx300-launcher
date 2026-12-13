package tr.rx300.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Ücretsiz, anahtarsız Radio-Browser API (40.000+ dünya radyosu) istemcisi.
 */
final class RadioApi {
    static final class Station {
        final String id;
        final String name;
        final String sub;
        final String url;

        Station(String id, String name, String sub, String url) {
            this.id = id;
            this.name = name;
            this.sub = sub;
            this.url = url;
        }
    }

    private RadioApi() {
    }

    static List<Station> search(String query, String countryCode, String tag) {
        ArrayList<Station> out = new ArrayList<>();
        try {
            StringBuilder qs = new StringBuilder("hidebroken=true&order=votes&reverse=true&limit=40");
            if (query != null && !query.trim().isEmpty()) {
                qs.append("&name=").append(URLEncoder.encode(query.trim(), "UTF-8"));
            }
            if (countryCode != null && !countryCode.isEmpty()) {
                qs.append("&countrycode=").append(URLEncoder.encode(countryCode, "UTF-8"));
            }
            if (tag != null && !tag.isEmpty()) {
                qs.append("&tag=").append(URLEncoder.encode(tag, "UTF-8"));
            }

            String body = null;
            for (String host : new String[]{"https://de1.api.radio-browser.info", "https://all.api.radio-browser.info"}) {
                body = get(host + "/json/stations/search?" + qs);
                if (body != null) break;
            }
            if (body == null) return out;

            JSONArray arr = new JSONArray(body);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String url = o.optString("url_resolved", "").trim();
                if (url.isEmpty()) url = o.optString("url", "").trim();
                if (url.isEmpty()) continue;
                if (o.optInt("hls", 0) == 1) continue; // MediaPlayer saf MP3/AAC'de çok daha kararlı

                String id = o.optString("stationuuid", url);
                String name = o.optString("name", "").trim();
                if (name.isEmpty()) continue;
                String country = o.optString("countrycode", "");
                int br = o.optInt("bitrate", 0);
                String tags = o.optString("tags", "");
                if (tags.length() > 36) tags = tags.substring(0, 36);

                StringBuilder sub = new StringBuilder();
                if (!country.isEmpty()) sub.append(country);
                if (br > 0) {
                    if (sub.length() > 0) sub.append(" · ");
                    sub.append(br).append(" kbps");
                }
                if (!tags.isEmpty()) {
                    if (sub.length() > 0) sub.append(" · ");
                    sub.append(tags);
                }
                out.add(new Station(id, name, sub.toString(), url));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String get(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("User-Agent", "rx300-launcher/1.0");
            if (conn.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
