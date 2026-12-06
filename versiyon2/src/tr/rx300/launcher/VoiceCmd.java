package tr.rx300.launcher;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Konuşulan Türkçe cümleyi komuta çevirir. Android'e bağımlı değil (masaüstünde test edilebilir).
 */
final class VoiceCmd {

    enum Kind {
        CLIMATE_ON, CLIMATE_OFF, AUTO, DEFOG, DEFROST, TEMP_SET, TEMP_UP, TEMP_DOWN,
        FAN_SET, FAN_UP, FAN_DOWN, RECIRC_ON, RECIRC_OFF, AC_ON, AC_OFF,
        GO_HOME, GO_WORK, SPEED_PAGE, MAP_PAGE, RADAR_ON, RADAR_OFF, RADAR_NEAR, CARPLAY,
        MUSIC_PLAY, MUSIC_PAUSE, MUSIC_NEXT, MUSIC_PREV, PARK, FUEL, CLIMATE_PAGE
    }

    final Kind kind;
    final float value;

    VoiceCmd(Kind k, float v) {
        kind = k;
        value = v;
    }

    private static final Locale TR = new Locale("tr", "TR");

    static String norm(String s) {
        s = s.toLowerCase(TR).replace("â", "a").replace("î", "i").replace("û", "u");
        s = s.replaceAll("[^a-zçğıöşü0-9.,/ ]", " ").replaceAll("\\s+", " ").trim();
        return " " + s + " ";
    }

    private static boolean has(String s, String... words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }

    private static final String[] ONES = {"sıfır", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz"};
    private static final String[] TENS = {"", "on", "yirmi", "otuz"};

    /** Cümledeki ilk sayıyı (rakam ya da Türkçe kelime, "buçuk" dahil) döner; yoksa NaN. */
    static float number(String s) {
        Matcher m = Pattern.compile("(\\d{1,2})(?:[.,](5))?").matcher(s);
        if (m.find()) {
            float v = Integer.parseInt(m.group(1));
            if (m.group(2) != null || s.substring(m.end()).startsWith(" buçuk")) v += 0.5f;
            return v;
        }
        String[] t = s.trim().split(" ");
        for (int i = 0; i < t.length; i++) {
            int tens = -1;
            for (int k = 1; k < TENS.length; k++) if (t[i].equals(TENS[k]) || t[i].equals(TENS_DAT[k])) tens = k * 10;
            int ones = -1;
            if (tens >= 0 && i + 1 < t.length) ones = idx(t[i + 1]);
            if (tens >= 0) {
                float v = tens + Math.max(0, ones);
                int next = i + (ones > 0 ? 2 : 1);
                if (next < t.length && t[next].equals("buçuk")) v += 0.5f;
                return v;
            }
            int o = idx(t[i]);
            if (o > 0) {
                float v = o;
                if (i + 1 < t.length && t[i + 1].equals("buçuk")) v += 0.5f;
                return v;
            }
        }
        return Float.NaN;
    }

    /** Yönelme ekli halleri de tanır: "beşe", "ikiye", "üçe", "dörde", "altıya". */
    private static final String[] ONES_DAT = {"sıfıra", "bire", "ikiye", "üçe", "dörde", "beşe", "altıya", "yediye", "sekize", "dokuza"};
    private static final String[] TENS_DAT = {"", "ona", "yirmiye", "otuza"};

    private static int idx(String w) {
        for (int k = 0; k < ONES.length; k++) if (ONES[k].equals(w) || ONES_DAT[k].equals(w)) return k;
        return -1;
    }

    static VoiceCmd parse(String raw) {
        if (raw == null) return null;
        String s = norm(raw);
        boolean on = has(s, " aç", "çalıştır", "başlat");
        boolean off = has(s, "kapat", " kapa ", "durdur", "sustur");

        // Telefona bağlan (ZLink / CarPlay)
        if (has(s, "bağlan", "bağla"))
            return new VoiceCmd(Kind.CARPLAY, 0);

        // radar
        if (has(s, "radar")) {
            if (has(s, "en yakın", "yakın", "nerede", "var mı", " var ", "kilometre", " km", "kaç", "mesafe", "uzak"))
                return new VoiceCmd(Kind.RADAR_NEAR, 0);
            if (off) return new VoiceCmd(Kind.RADAR_OFF, 0);
            return new VoiceCmd(Kind.RADAR_ON, 0);
        }

        // müzik
        boolean music = has(s, "müzi", "şarkı", "parça");
        if (has(s, "sonraki", "sıradaki") || (music && has(s, " geç", "atla", "değiştir"))) return new VoiceCmd(Kind.MUSIC_NEXT, 0);
        if (has(s, "önceki") || (music && has(s, " geri"))) return new VoiceCmd(Kind.MUSIC_PREV, 0);
        if (has(s, "duraklat") || (music && off) || s.trim().equals("durdur")) return new VoiceCmd(Kind.MUSIC_PAUSE, 0);
        if (music || has(s, " çal ", "devam et")) return new VoiceCmd(Kind.MUSIC_PLAY, 0);

        // gezinme
        if (has(s, " eve ", " ev ", "evime", "eve git", "eve götür")) return new VoiceCmd(Kind.GO_HOME, 0);
        if (has(s, " işe ", " iş ", "işyeri", "ofis")) return new VoiceCmd(Kind.GO_WORK, 0);
        if (has(s, "benzin", "benzinlik", "yakıt", "akaryakıt", "mazot", "dizel", "tankstelle")) return new VoiceCmd(Kind.FUEL, 0);
        if (has(s, "park", "otopark", "park yeri")) return new VoiceCmd(Kind.PARK, 0);
        if (has(s, "seyir", "sürüş", "hız ekran", "hız sayfa", "hızı göster", "gösterge", "spor")) return new VoiceCmd(Kind.SPEED_PAGE, 0);
        if (has(s, "harita", "ana ekran", "ana sayfa")) return new VoiceCmd(Kind.MAP_PAGE, 0);
        // "ekran" (ya da "klima ekranı / sayfası"): hareketli klima sayfası
        if (has(s, "ekran", "sayfa")) return new VoiceCmd(Kind.CLIMATE_PAGE, 0);

        // cam modları
        if (has(s, "buz", "cam çöz", "camı çöz", "çözücü", "dondu", "donmuş")) return new VoiceCmd(Kind.DEFROST, 0);
        if (has(s, "buğu", "buhar", "terledi", " nem", " sis ")) return new VoiceCmd(Kind.DEFOG, 0);

        // hava
        if (has(s, "iç hava", "içhava", "resirk", "dış havayı kes", "egzoz", "koku")) return new VoiceCmd(off ? Kind.RECIRC_OFF : Kind.RECIRC_ON, 0);
        if (has(s, "dış hava", "temiz hava", "taze hava")) return new VoiceCmd(off ? Kind.RECIRC_ON : Kind.RECIRC_OFF, 0);

        // fan
        if (has(s, "fan", "üfle", "rüzgar", "kademe")) {
            float n = number(s);
            if (!Float.isNaN(n) && n >= 1 && n <= 5) return new VoiceCmd(Kind.FAN_SET, n);
            if (has(s, "azalt", "kıs", "düşür", "yavaş", "az ")) return new VoiceCmd(Kind.FAN_DOWN, 0);
            return new VoiceCmd(Kind.FAN_UP, 0);
        }

        // sıcaklık
        float n = number(s);
        if (!Float.isNaN(n) && n >= 16 && n <= 32 && (has(s, "derece", "sıcaklık", "ayarla", "yap", "klima") || n >= 17)) {
            return new VoiceCmd(Kind.TEMP_SET, n);
        }
        if (has(s, "üşüdüm", "üşüyorum", "soğuk", "ısıt", "sıcaklığı artır", "sıcaklığı yükselt", "sıcak yap", "biraz ısıt"))
            return new VoiceCmd(Kind.TEMP_UP, 0);
        if (has(s, "sıcak", "bunaldım", "serin", "sıcaklığı düşür", "sıcaklığı azalt", "soğut"))
            return new VoiceCmd(Kind.TEMP_DOWN, 0);

        // a/c kompresör
        if (has(s, " ac ", " a c ", " a/c ", "eysi", " ase ", "kompresör")) return new VoiceCmd(off ? Kind.AC_OFF : Kind.AC_ON, 0);

        if (has(s, "otomatik", " auto ", " oto ")) return new VoiceCmd(Kind.AUTO, 0);

        // genel klima aç / kapat
        if (has(s, "klima", "havalandırma", "kalorifer")) {
            if (off) return new VoiceCmd(Kind.CLIMATE_OFF, 0);
            return new VoiceCmd(Kind.CLIMATE_ON, 0);
        }
        if (off && has(s, "hepsini", "her şeyi")) return new VoiceCmd(Kind.CLIMATE_OFF, 0);
        // tek başına "kapat" = klimayı kapat
        String t = s.trim();
        if (t.equals("kapat") || t.equals("kapa") || t.equals("kapat kapat")) return new VoiceCmd(Kind.CLIMATE_OFF, 0);
        if (on && has(s, "hepsini")) return new VoiceCmd(Kind.CLIMATE_ON, 0);
        return null;
    }
}
