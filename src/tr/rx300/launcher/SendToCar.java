package tr.rx300.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.Locale;

/**
 * Telefondan arabaya adres gönderme ("Send to Car") ve hızlı klima kontrolü:
 * 1) IP'den bağımsız Telegram Botu (long-polling)
 * 2) Yerel Wi-Fi / Hotspot HTTP sunucusu (port 8300 + mDNS "rx300")
 */
final class SendToCar {
    static final int PORT = 8300;
    private static SendToCar inst;
    private final Context a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private ServerSocket server;
    private Thread httpThread, tgThread;
    private NsdManager nsd;
    private NsdManager.RegistrationListener nsdL;
    private java.lang.ref.SoftReference<AddressIndex> ixCache;
    private volatile java.util.List<RadioApi.Station> tgStations = java.util.Collections.emptyList();

    static synchronized SendToCar get(Context c) {
        if (inst == null) inst = new SendToCar(c.getApplicationContext());
        return inst;
    }

    private SendToCar(Context c) {
        this.a = c.getApplicationContext();
    }

    void start() {
        if (running) return;
        running = true;
        httpThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    server = new ServerSocket(PORT);
                    registerNsd();
                    while (running) {
                        final Socket s = server.accept();
                        Bg.run(new Runnable() {
                            @Override
                            public void run() {
                                handleClient(s);
                            }
                        });
                    }
                } catch (Throwable ignored) {
                }
            }
        }, "send-to-car-http");
        httpThread.start();

        tgThread = new Thread(new Runnable() {
            @Override
            public void run() {
                pollTelegramLoop();
            }
        }, "send-to-car-tg");
        tgThread.start();
    }

    void stop() {
        running = false;
        if (nsd != null && nsdL != null) {
            try {
                nsd.unregisterService(nsdL);
            } catch (Throwable ignored) {
            }
            nsdL = null;
        }
        if (server != null) {
            try {
                server.close();
            } catch (Throwable ignored) {
            }
            server = null;
        }
        if (tgThread != null) {
            tgThread.interrupt();
            tgThread = null;
        }
        if (httpThread != null) {
            httpThread.interrupt();
            httpThread = null;
        }
        BotService.stop(a);
    }

    private void pollTelegramLoop() {
        while (running) {
            try {
                SharedPreferences sp = a.getSharedPreferences("rx", Context.MODE_PRIVATE);
                String token = sp.getString("tg_bot_token", "").trim();
                if (token.isEmpty()) {
                    Thread.sleep(5000);
                    continue;
                }
                BotService.ensure(a);
                long offset = sp.getLong("tg_offset", 0L);
                String url = "https://api.telegram.org/bot" + token + "/getUpdates?timeout=15&offset=" + offset;
                String resp = null;
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(20000);
                    conn.setRequestProperty("Connection", "close");
                    int code = conn.getResponseCode();
                    if (code != 200) {
                        android.util.Log.w("RXTG", "getUpdates http=" + code);
                        Thread.sleep(5000);
                        continue;
                    }
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                    resp = sb.toString();
                } finally {
                    if (conn != null) conn.disconnect();
                }

                JSONObject root = new JSONObject(resp);
                if (!root.optBoolean("ok", false)) {
                    Thread.sleep(3000);
                    continue;
                }
                JSONArray res = root.optJSONArray("result");
                if (res == null || res.length() == 0) continue;

                long nextOffset = offset;
                for (int i = 0; i < res.length(); i++) {
                    JSONObject upd = res.optJSONObject(i);
                    if (upd == null) continue;
                    long uid = upd.optLong("update_id", 0L);
                    if (uid >= nextOffset) nextOffset = uid + 1;
                    JSONObject cb = upd.optJSONObject("callback_query");
                    if (cb != null) {
                        handleTelegramCallback(token, sp, cb);
                        continue;
                    }
                    JSONObject msg = upd.optJSONObject("message");
                    if (msg == null) continue;
                    handleTelegramMessage(token, sp, msg);
                }
                sp.edit().putLong("tg_offset", nextOffset).apply();
            } catch (Throwable t) {
                android.util.Log.w("RXTG", "poll err: " + t);
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }

    /** Yolcu modu açık mı; 8 saati geçtiyse kendiliğinden kapanır (açık unutulup yabancılara açık kalmasın). */
    private static boolean passengerActive(SharedPreferences sp) {
        if (!sp.getBoolean("tg_passenger", false)) return false;
        if (System.currentTimeMillis() <= sp.getLong("tg_passenger_until", 0L)) return true;
        sp.edit().putBoolean("tg_passenger", false).apply();
        return false;
    }

    private void handleTelegramMessage(String token, SharedPreferences sp, JSONObject msg) {
        JSONObject chat = msg.optJSONObject("chat");
        if (chat == null) return;
        long chatId = chat.optLong("id", 0L);
        if (chatId == 0L) return;

        long allowedChat = sp.getLong("tg_chat_id", 0L);
        boolean passengerMode = passengerActive(sp);
        boolean isOwner = false;
        if (allowedChat == 0L) {
            sp.edit().putLong("tg_chat_id", chatId).apply();
            allowedChat = chatId;
            isOwner = true;
        } else if (allowedChat == chatId) {
            isOwner = true;
        } else if (!passengerMode) {
            return; // Yolcu modu kapalıyken sahip dışındaki mesajları yok say
        }

        // 1. Doğrudan Telegram konum pini
        JSONObject loc = msg.optJSONObject("location");
        if (loc != null) {
            double lat = loc.optDouble("latitude", Double.NaN);
            double lon = loc.optDouble("longitude", Double.NaN);
            if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
                startNav(lat, lon, "Telegram Konumu");
                replyTelegram(token, chatId, "Rota başlatıldı (Telegram konumu).");
                return;
            }
        }

        String text = msg.optString("text", "").trim();
        android.util.Log.i("RXTG", "msg chat=" + chatId + " owner=" + allowedChat + " pass=" + passengerMode + " txt=" + text);
        if (text.isEmpty()) return;
        String lower = text.toLowerCase(Locale.US);

        if ("/start".equals(lower) || "/help".equals(lower) || "/menu".equals(lower) || "menu".equals(lower) || "/menü".equals(lower) || "menü".equals(lower)) {
            sendMenuTelegram(token, chatId, isOwner);
            return;
        }
        if (lower.startsWith("/yolcu")) {
            if (!isOwner) {
                replyTelegram(token, chatId, "Sadece araç sahibi yolcu modunu değiştirebilir.");
                return;
            }
            boolean on = lower.contains("ac") || lower.contains("aç") || lower.contains("on") || lower.equals("/yolcu");
            if (lower.contains("kapat") || lower.contains("off")) on = false;
            sp.edit().putBoolean("tg_passenger", on)
                    .putLong("tg_passenger_until", on ? System.currentTimeMillis() + 8 * 3600_000L : 0L).apply();
            replyTelegram(token, chatId, on ? "Yolcu modu AÇIK (8 saat): araçtaki yolcular da komut gönderebilir. Aracın konumunu yalnız siz görebilirsiniz."
                    : "Yolcu modu KAPALI: sadece size kilitli.");
            return;
        }
        if ("/nerede".equals(lower)) {
            if (!isOwner) {             // canlı konum yalnız araç sahibine (bot adı herkese açık)
                replyTelegram(token, chatId, "Aracın konumunu yalnız araç sahibi görebilir.");
                return;
            }
            android.location.Location cur = Drive.get(a).loc;
            if (cur == null) {
                replyTelegram(token, chatId, "GPS konumu henüz alınmadı.");
            } else {
                sendLocationTelegram(token, chatId, cur.getLatitude(), cur.getLongitude());
            }
            return;
        }
        if ("/durum".equals(lower)) {
            replyTelegram(token, chatId, buildStatusText(sp));
            return;
        }
        if ("klima".equals(lower) || "/klima".equals(lower)) {
            sendClimateMenuTelegram(token, chatId);
            return;
        }
        if ("/klima ac".equals(lower) || "/klima aç".equals(lower) || "/klima kapat".equals(lower)) {
            replyTelegram(token, chatId, handleClimate("power"));
            return;
        }
        if ("/bugu".equals(lower))  { replyTelegram(token, chatId, handleClimate("defog")); return; }
        if ("/auto".equals(lower))  { replyTelegram(token, chatId, handleClimate("auto")); return; }
        if ("/ic".equals(lower))    { replyTelegram(token, chatId, handleClimate("recirc")); return; }

        if (lower.startsWith("/sicaklik ") || lower.startsWith("/isi ")) {
            String num = text.substring(text.indexOf(' ') + 1).replace(',', '.').trim();
            try {
                final float temp = Math.max(16f, Math.min(30f, Float.parseFloat(num)));
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        MainActivity m = MainActivity.current;
                        if (m != null && m.ctl != null) {
                            m.ctl.tempTo(true, temp);
                            m.ctl.tempTo(false, temp);
                        }
                    }
                });
                replyTelegram(token, chatId, String.format(Locale.GERMANY, "Klima hedefi %.1f °C ayarlandı.", temp));
            } catch (NumberFormatException e) {
                replyTelegram(token, chatId, "Örnek kullanım: /sicaklik 22");
            }
            return;
        }
        if (lower.startsWith("/fan ")) {
            String num = text.substring(5).trim();
            try {
                final int fan = Math.max(1, Math.min(5, Integer.parseInt(num)));
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        MainActivity m = MainActivity.current;
                        if (m != null && m.ctl != null) m.ctl.fanTo(fan);
                    }
                });
                replyTelegram(token, chatId, "Fan kademesi " + fan + " olarak ayarlandı.");
            } catch (NumberFormatException e) {
                replyTelegram(token, chatId, "Örnek kullanım: /fan 3");
            }
            return;
        }
        if ("radyo".equals(lower) || lower.startsWith("radyo ") || lower.startsWith("/radyo")) {
            int spIdx = text.indexOf(' ');
            String arg = spIdx > 0 ? text.substring(spIdx + 1).trim() : "";
            if (arg.isEmpty()) {
                sendRadioMenuTelegram(token, chatId);
                return;
            }
            if ("dur".equalsIgnoreCase(arg) || "kapat".equalsIgnoreCase(arg)) {
                ui.post(new Runnable() {
                    @Override public void run() { RadioService.stop(a); }
                });
                replyTelegram(token, chatId, "Radyo durduruldu.");
                return;
            }
            java.util.List<RadioApi.Station> st = RadioApi.search(arg, "", "");
            if (st.isEmpty()) {
                replyTelegram(token, chatId, "Radyo bulunamadı: " + arg);
            } else {
                final RadioApi.Station pick = st.get(0);
                ui.post(new Runnable() {
                    @Override public void run() { RadioService.play(a, pick.name, pick.sub, pick.url); }
                });
                replyTelegram(token, chatId, "📻 Radyo çalıyor: " + pick.name);
            }
            return;
        }

        String res = handleGo(text);
        replyTelegram(token, chatId, res);
    }

    private String buildStatusText(SharedPreferences sp) {
        Drive d = Drive.get(a);
        double dayKm = TripStats.dayKm(a);
        double monKm = TripStats.monthKm(a);
        StringBuilder sb = new StringBuilder();
        sb.append("RX300 Durum:\n");
        sb.append(String.format(Locale.GERMANY, "• Hız: %d km/h\n", Math.round(d.kmh)));
        sb.append(String.format(Locale.GERMANY, "• Bugün: %.1f km | Bu Ay: %.1f km\n", dayKm, monKm));
        MainActivity m = MainActivity.current;
        Climate.State st = m != null && m.climate != null ? m.climate.last : null;
        if (st != null && st.valid) {
            sb.append(String.format(Locale.GERMANY, "• Klima: %s (Sol %.1f° / Sağ %.1f°)\n",
                    st.power ? "Açık" : "Kapalı", st.tempL / 2.0f, st.tempR / 2.0f));
        }
        if (!RadioService.curName.isEmpty() && RadioService.playing) {
            sb.append("• Radyo: ").append(RadioService.curName).append("\n");
        }
        sb.append("• Yolcu Modu: ").append(passengerActive(sp) ? "Açık" : "Kapalı");
        return sb.toString().trim();
    }

    private void handleTelegramCallback(String token, SharedPreferences sp, JSONObject cb) {
        String cbId = cb.optString("id", "");
        String data = cb.optString("data", "");
        JSONObject m = cb.optJSONObject("message");
        JSONObject chat = m != null ? m.optJSONObject("chat") : null;
        if (chat == null) return;
        long chatId = chat.optLong("id", 0L);
        if (chatId == 0L) return;

        long allowedChat = sp.getLong("tg_chat_id", 0L);
        boolean passengerMode = passengerActive(sp);
        if (allowedChat != 0L && allowedChat != chatId && !passengerMode) {
            answerCallback(token, cbId, "Yolcu modu kapalı");
            return;
        }

        android.util.Log.i("RXTG", "cb chat=" + chatId + " data=" + data);
        String feedback = "Tamam";
        if ("cmd:power".equals(data)) feedback = handleClimate("power");
        else if ("cmd:defog".equals(data)) feedback = handleClimate("defog");
        else if ("cmd:auto".equals(data)) feedback = handleClimate("auto");
        else if ("cmd:temp20".equals(data)) feedback = setTemp(20f);
        else if ("cmd:temp22".equals(data)) feedback = setTemp(22f);
        else if ("cmd:temp24".equals(data)) feedback = setTemp(24f);
        else if ("cmd:fan2".equals(data)) feedback = setFan(2);
        else if ("cmd:fan3".equals(data)) feedback = setFan(3);
        else if ("cmd:fan4".equals(data)) feedback = setFan(4);
        else if ("cmd:radio_kral".equals(data)) feedback = playRadioQuery("kral pop");
        else if ("cmd:radio_bayern".equals(data)) feedback = playRadioQuery("bayern 3");
        else if ("cmd:radio_menu".equals(data)) {
            sendRadioMenuTelegram(token, chatId);
            feedback = "Radyo menüsü";
        } else if ("cmd:menu".equals(data)) {
            sendMenuTelegram(token, chatId, allowedChat == chatId);
            feedback = "Ana menü";
        } else if ("cmd:climate_menu".equals(data)) {
            sendClimateMenuTelegram(token, chatId);
            feedback = "Klima menüsü";
        } else if (data.startsWith("rc:")) {
            sendRadioListTelegram(token, chatId, data.substring(3), "");
            feedback = "Kanallar yüklendi";
        } else if (data.startsWith("rt:")) {
            sendRadioListTelegram(token, chatId, "", data.substring(3));
            feedback = "Kanallar yüklendi";
        } else if (data.startsWith("rp:")) {
            try {
                int idx = Integer.parseInt(data.substring(3));
                java.util.List<RadioApi.Station> list = tgStations;
                if (idx >= 0 && idx < list.size()) {
                    final RadioApi.Station pick = list.get(idx);
                    ui.post(new Runnable() {
                        @Override public void run() { RadioService.play(a, pick.name, pick.sub, pick.url); }
                    });
                    feedback = "Çalıyor: " + pick.name;
                    replyTelegram(token, chatId, "📻 Çalıyor: " + pick.name);
                } else {
                    feedback = "Liste güncellendi, tekrar seçin";
                }
            } catch (NumberFormatException ignored) {
                feedback = "Geçersiz seçim";
            }
        } else if ("cmd:radio_stop".equals(data)) {
            ui.post(new Runnable() { @Override public void run() { RadioService.stop(a); } });
            feedback = "Radyo durduruldu";
        } else if ("cmd:loc".equals(data)) {
            android.location.Location cur = Drive.get(a).loc;
            if (cur == null) feedback = "GPS henüz hazır değil";
            else {
                sendLocationTelegram(token, chatId, cur.getLatitude(), cur.getLongitude());
                feedback = "Konum gönderildi";
            }
        } else if ("cmd:status".equals(data)) {
            replyTelegram(token, chatId, buildStatusText(sp));
            feedback = "Durum gönderildi";
        }
        final String cbTok = token, fCbId = cbId, fMsg = feedback;
        Bg.run(new Runnable() {
            @Override public void run() { answerCallback(cbTok, fCbId, fMsg); }
        });
    }

    private String setTemp(final float temp) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                MainActivity m = MainActivity.current;
                if (m != null && m.ctl != null) {
                    m.ctl.tempTo(true, temp);
                    m.ctl.tempTo(false, temp);
                }
            }
        });
        return String.format(Locale.GERMANY, "Klima %.0f °C", temp);
    }

    private String setFan(final int fan) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                MainActivity m = MainActivity.current;
                if (m != null && m.ctl != null) m.ctl.fanTo(fan);
            }
        });
        return "Fan " + fan;
    }

    private String playRadioQuery(String q) {
        java.util.List<RadioApi.Station> st = RadioApi.search(q, "", "");
        if (st.isEmpty()) return "Radyo bulunamadı: " + q;
        final RadioApi.Station pick = st.get(0);
        ui.post(new Runnable() {
            @Override public void run() { RadioService.play(a, pick.name, pick.sub, pick.url); }
        });
        return "Çalıyor: " + pick.name;
    }

    private void sendMenuTelegram(String token, long chatId, boolean isOwner) {
        try {
            JSONArray rows = new JSONArray();
            rows.put(btnRow(new String[][]{
                    {"❄️ Klima Aç/Kapa", "cmd:power"}, {"🌫 Ön Buğu", "cmd:defog"}, {"⚙️ AUTO", "cmd:auto"}
            }));
            rows.put(btnRow(new String[][]{
                    {"🌡 20°C", "cmd:temp20"}, {"🌡 22°C", "cmd:temp22"}, {"🌡 24°C", "cmd:temp24"}
            }));
            rows.put(btnRow(new String[][]{
                    {"💨 Fan 2", "cmd:fan2"}, {"💨 Fan 3", "cmd:fan3"}, {"💨 Fan 4", "cmd:fan4"}
            }));
            rows.put(btnRow(new String[][]{
                    {"📻 Radyo Seç", "cmd:radio_menu"}, {"📻 Kral Pop", "cmd:radio_kral"}, {"⏹ Radyo Dur", "cmd:radio_stop"}
            }));
            rows.put(btnRow(new String[][]{
                    {"📍 Araç Konumu", "cmd:loc"}, {"📊 Araç Durumu", "cmd:status"}
            }));
            JSONObject markup = new JSONObject().put("inline_keyboard", rows);
            String caption = "🚗 RX300 Kokpit Kontrolü\n"
                    + "• Butonlarla klima, radyo ve araç durumunu yönetebilirsiniz.\n"
                    + "• Adres, mekân adı veya Google Maps linki gönderirseniz rota başlar."
                    + (isOwner ? "\n\n👑 Sahip: /yolcu ac | /yolcu kapat" : "");
            String url = "https://api.telegram.org/bot" + token + "/sendMessage";
            JSONObject body = new JSONObject()
                    .put("chat_id", chatId)
                    .put("text", caption)
                    .put("reply_markup", markup);
            telegramPost(url, body);
        } catch (Throwable ignored) {
        }
    }

    private void sendClimateMenuTelegram(String token, long chatId) {
        try {
            JSONArray rows = new JSONArray();
            rows.put(btnRow(new String[][]{
                    {"❄️ Klima Aç/Kapa", "cmd:power"}, {"🌫 Ön Buğu", "cmd:defog"}, {"⚙️ AUTO", "cmd:auto"}
            }));
            rows.put(btnRow(new String[][]{
                    {"🌡 20°C", "cmd:temp20"}, {"🌡 22°C", "cmd:temp22"}, {"🌡 24°C", "cmd:temp24"}
            }));
            rows.put(btnRow(new String[][]{
                    {"💨 Fan 2", "cmd:fan2"}, {"💨 Fan 3", "cmd:fan3"}, {"💨 Fan 4", "cmd:fan4"}
            }));
            rows.put(btnRow(new String[][]{
                    {"📊 Durum", "cmd:status"}, {"⬅️ Ana Menü", "cmd:menu"}
            }));
            JSONObject body = new JSONObject()
                    .put("chat_id", chatId)
                    .put("text", "❄️ Klima Kontrolü\nSıcaklık, fan hızı ve modları aşağıdan seçin:")
                    .put("reply_markup", new JSONObject().put("inline_keyboard", rows));
            telegramPost("https://api.telegram.org/bot" + token + "/sendMessage", body);
        } catch (Throwable ignored) {
        }
    }

    private void sendRadioMenuTelegram(String token, long chatId) {
        try {
            JSONArray rows = new JSONArray();
            rows.put(btnRow(new String[][]{
                    {"🇹🇷 Türkiye", "rc:TR"}, {"🇩🇪 Almanya", "rc:DE"}, {"🇺🇦 Ukrayna", "rc:UA"}
            }));
            rows.put(btnRow(new String[][]{
                    {"🎸 Rock", "rt:rock"}, {"🛣 Chill / Road", "rt:chill"}, {"🎵 Pop", "rt:pop"}
            }));
            rows.put(btnRow(new String[][]{
                    {"🎷 Jazz", "rt:jazz"}, {"📰 Haber", "rt:news"}, {"⬅️ Ana Menü", "cmd:menu"}
            }));
            JSONObject body = new JSONObject()
                    .put("chat_id", chatId)
                    .put("text", "📻 Online Radyo Seçimi\nÜlke veya kategori seçin ya da `/radyo kanal adı` yazın:")
                    .put("reply_markup", new JSONObject().put("inline_keyboard", rows));
            telegramPost("https://api.telegram.org/bot" + token + "/sendMessage", body);
        } catch (Throwable ignored) {
        }
    }

    private void sendRadioListTelegram(String token, long chatId, String countryCode, String tag) {
        try {
            java.util.List<RadioApi.Station> res = RadioApi.search("", countryCode, tag);
            if (res.isEmpty()) {
                replyTelegram(token, chatId, "Bu seçimde istasyon bulunamadı.");
                return;
            }
            int limit = Math.min(8, res.size());
            tgStations = new java.util.ArrayList<>(res.subList(0, limit));
            JSONArray rows = new JSONArray();
            for (int i = 0; i < limit; i += 2) {
                if (i + 1 < limit) {
                    rows.put(btnRow(new String[][]{
                            {shortName(tgStations.get(i).name), "rp:" + i},
                            {shortName(tgStations.get(i + 1).name), "rp:" + (i + 1)}
                    }));
                } else {
                    rows.put(btnRow(new String[][]{
                            {shortName(tgStations.get(i).name), "rp:" + i}
                    }));
                }
            }
            rows.put(btnRow(new String[][]{
                    {"⬅️ Radyo Menüsü", "cmd:radio_menu"}, {"⏹ Durdur", "cmd:radio_stop"}
            }));
            String label = !countryCode.isEmpty() ? countryCode : tag.toUpperCase(Locale.US);
            JSONObject body = new JSONObject()
                    .put("chat_id", chatId)
                    .put("text", "📻 " + label + " Kanalları (dokunup çal):")
                    .put("reply_markup", new JSONObject().put("inline_keyboard", rows));
            telegramPost("https://api.telegram.org/bot" + token + "/sendMessage", body);
        } catch (Throwable ignored) {
        }
    }

    private static String shortName(String s) {
        if (s == null) return "Radyo";
        s = s.trim();
        return s.length() > 20 ? s.substring(0, 19) + "…" : s;
    }

    private static JSONArray btnRow(String[][] pairs) throws Exception {
        JSONArray r = new JSONArray();
        for (String[] p : pairs) {
            r.put(new JSONObject().put("text", p[0]).put("callback_data", p[1]));
        }
        return r;
    }

    private void answerCallback(String token, String cbId, String text) {
        if (cbId == null || cbId.isEmpty()) return;
        try {
            String url = "https://api.telegram.org/bot" + token + "/answerCallbackQuery?callback_query_id="
                    + URLEncoder.encode(cbId, "UTF-8")
                    + "&text=" + URLEncoder.encode(text, "UTF-8");
            telegramGet(url, 3000);
        } catch (Throwable ignored) {
        }
    }

    private void sendLocationTelegram(String token, long chatId, double lat, double lon) {
        String url = String.format(Locale.US,
                "https://api.telegram.org/bot%s/sendLocation?chat_id=%d&latitude=%.6f&longitude=%.6f",
                token, chatId, lat, lon);
        telegramGet(url, 4000);
    }

    private void replyTelegram(String token, long chatId, String text) {
        try {
            String url = "https://api.telegram.org/bot" + token + "/sendMessage";
            JSONObject body = new JSONObject()
                    .put("chat_id", chatId)
                    .put("text", text);
            telegramPost(url, body);
        } catch (Throwable ignored) {
        }
    }

    private static void telegramGet(String url, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("Connection", "close");
            int rc = conn.getResponseCode();
            if (rc != 200) android.util.Log.w("RXTG", "tgGet http=" + rc);
        } catch (Throwable t) {
            android.util.Log.w("RXTG", "tgGet err: " + t);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void telegramPost(String url, JSONObject body) {
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                conn.setRequestProperty("Connection", "close");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
                int rc = conn.getResponseCode();
                if (rc != 200) android.util.Log.w("RXTG", "tgPost http=" + rc);
                return;
            } catch (Throwable t) {
                if (attempt == 1) android.util.Log.w("RXTG", "tgPost err: " + t);
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
    }

    private void startNav(final double lat, final double lon, final String title) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                MainActivity m = MainActivity.current;
                if (m != null && m.nav != null) {
                    m.nav.navigateTo(String.format(Locale.US, "%.6f,%.6f", lat, lon), title);
                }
                UfukToast.makeText(a, "Telefondan rota: " + title, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void registerNsd() {
        try {
            nsd = (NsdManager) a.getSystemService(Context.NSD_SERVICE);
            if (nsd == null) return;
            NsdServiceInfo info = new NsdServiceInfo();
            info.setServiceName("rx300");
            info.setServiceType("_http._tcp.");
            info.setPort(PORT);
            nsdL = new NsdManager.RegistrationListener() {
                @Override public void onServiceRegistered(NsdServiceInfo n) {}
                @Override public void onRegistrationFailed(NsdServiceInfo n, int e) {}
                @Override public void onServiceUnregistered(NsdServiceInfo n) {}
                @Override public void onUnregistrationFailed(NsdServiceInfo n, int e) {}
            };
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, nsdL);
        } catch (Throwable ignored) {
        }
    }

    private void handleClient(Socket s) {
        try {
            s.setSoTimeout(3000);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String reqLine = in.readLine();
            if (reqLine == null) return;
            String line;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
            }

            String[] parts = reqLine.split(" ");
            String path = parts.length >= 2 ? parts[1] : "/";
            String msg = "";

            if (path.startsWith("/go?")) {
                String q = queryParam(path, "q");
                if (q != null && !q.trim().isEmpty()) {
                    msg = handleGo(q);
                } else {
                    msg = "Lütfen bir adres veya koordinat girin.";
                }
                sendRedirect(s.getOutputStream(), "/?msg=" + URLEncoder.encode(msg, "UTF-8"));
                return;
            } else if (path.startsWith("/climate?")) {
                String cmd = queryParam(path, "cmd");
                msg = handleClimate(cmd);
                sendRedirect(s.getOutputStream(), "/?msg=" + URLEncoder.encode(msg, "UTF-8"));
                return;
            } else if (path.startsWith("/?msg=")) {
                msg = queryParam(path, "msg");
            }

            sendHtml(s.getOutputStream(), buildPage(msg));
        } catch (Throwable ignored) {
        } finally {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private String handleGo(String q) {
        android.location.Location loc = Drive.get(a).loc;
        double la = loc != null ? loc.getLatitude() : 48.137;
        double lo = loc != null ? loc.getLongitude() : 11.575;
        AddressIndex ix = ixCache != null ? ixCache.get() : null;
        if (ix == null) {
            try {
                File f = NereyeActivity.findFile(a);
                if (f != null) {
                    ix = new AddressIndex(f);
                    ixCache = new java.lang.ref.SoftReference<>(ix);
                }
            } catch (Throwable ignored) {
            }
        }
        final AddressIndex.Hit hit = OnlineSearch.resolveDestination(q, ix, la, lo);
        if (hit == null) return "Adres bulunamadı: " + q;
        startNav(hit.lat, hit.lon, hit.title);
        return "Rota başlatıldı: " + hit.title;
    }

    private String handleClimate(final String cmd) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                MainActivity m = MainActivity.current;
                if (m == null || m.climate == null) return;
                if ("power".equals(cmd)) {
                    boolean isOff = m.climate.last == null || !m.climate.last.power;
                    m.climate.send(Climate.POWER, 0);
                    if (isOff && m.ctl != null) m.ctl.ensureMinFan(2);
                } else if ("defog".equals(cmd)) {
                    m.climate.send(Climate.FRONT_DEFOG, 0);
                } else if ("auto".equals(cmd)) {
                    if (m.ctl != null) m.ctl.powerOnFan2();
                    else m.climate.send(Climate.AUTO, 0);
                } else if ("recirc".equals(cmd)) {
                    m.climate.send(Climate.RECIRC, 0);
                }
            }
        });
        return "Klima komutu gönderildi (" + cmd + ")";
    }

    private static String queryParam(String path, String key) {
        int q = path.indexOf('?');
        if (q < 0) return null;
        for (String pair : path.substring(q + 1).split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(key)) {
                try {
                    return URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                } catch (Exception e) {
                    return pair.substring(eq + 1);
                }
            }
        }
        return null;
    }

    private static void sendRedirect(OutputStream out, String loc) throws Exception {
        String h = "HTTP/1.1 302 Found\r\nLocation: " + loc + "\r\nConnection: close\r\n\r\n";
        out.write(h.getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private static void sendHtml(OutputStream out, String html) throws Exception {
        byte[] b = html.getBytes(StandardCharsets.UTF_8);
        String h = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                + b.length + "\r\nConnection: close\r\n\r\n";
        out.write(h.getBytes(StandardCharsets.US_ASCII));
        out.write(b);
        out.flush();
    }

    private static String buildPage(String msg) {
        String safeMsg = msg == null ? "" : msg.replace("<", "&lt;").replace(">", "&gt;");
        return "<!doctype html><html><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>RX300 Uzaktan Kumanda</title>"
                + "<style>body{background:#0A0C10;color:#F2F5FA;font-family:sans-serif;padding:18px;max-width:480px;margin:auto}"
                + "h2{color:#8FE9FF;margin-top:0}input{width:100%;box-sizing:border-box;padding:14px;font-size:16px;"
                + "border-radius:12px;border:1px solid #2A313D;background:#161B24;color:#fff;margin-bottom:12px}"
                + "button,a.btn{display:inline-block;width:100%;box-sizing:border-box;padding:14px;font-size:16px;font-weight:bold;"
                + "border:none;border-radius:12px;background:#2563EB;color:#fff;text-align:center;text-decoration:none;margin-bottom:10px}"
                + ".row{display:flex;gap:8px}.row a{flex:1;background:#161B24;border:1px solid #2A313D;color:#E2E8F0;font-size:14px}"
                + ".msg{background:#132A1C;color:#4ADE80;padding:10px 14px;border-radius:10px;margin-bottom:14px}</style></head><body>"
                + "<h2>Lexus RX300 • Kumanda</h2>"
                + (safeMsg.isEmpty() ? "" : "<div class='msg'>" + safeMsg + "</div>")
                + "<form action='/go' method='get'>"
                + "<input name='q' placeholder='Adres, mekan veya Google Maps linki yapıştır' required>"
                + "<button type='submit'>Arabaya Rota Gönder</button></form>"
                + "<div class='row'>"
                + "<a class='btn' href='/climate?cmd=power'>Klima Aç/Kapa</a>"
                + "<a class='btn' href='/climate?cmd=defog'>Ön Buğu</a>"
                + "<a class='btn' href='/climate?cmd=auto'>AUTO</a>"
                + "</div></body></html>";
    }

    static String localUrl() {
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                NetworkInterface nif = ifs.nextElement();
                if (!nif.isUp() || nif.isLoopback()) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return "http://" + addr.getHostAddress() + ":" + PORT;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
