package tr.rx300.launcher;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ünitenin CAN servisinin dağıttığı paketleri okunabilir değerlere çevirir.
 * Paket biçimi: [0x6E, tip, uzunluk, veri..., kontrol]. Veri 3. bayttan başlar.
 * Tipler: 1 klima, 2 araç bilgisi, 3 kapılar, 4 radar, 6 direksiyon açısı, 7 kamera.
 */
final class CanDecoder {

    static final int HEAD = 0x6E;

    /** Baytları 4'lü gruplar halinde onaltılık yazar: "6e010a00 1f". */
    static String hex(byte[] a, int from, int to) {
        if (a == null) return "null";
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to && i < a.length; i++) {
            int v = a[i] & 0xFF;
            sb.append(Character.forDigit(v >> 4, 16)).append(Character.forDigit(v & 15, 16));
            if (((i - from) & 3) == 3) sb.append(' ');
        }
        return sb.toString();
    }

    /** Paket çözülebiliyorsa "Grup/Alan" -> değer haritası döner, değilse null. */
    static Map<String, String> decode(byte[] p) {
        if (p == null || p.length < 4 || (p[0] & 0xFF) != HEAD) return null;
        int type = p[1] & 0xFF;
        Map<String, String> m = new LinkedHashMap<String, String>();
        switch (type) {
            case 1: air(p, m); break;
            case 2: car(p, m); break;
            case 3: door(p, m); break;
            case 4: radar(p, m); break;
            case 7: camera(p, m); break;
            default:
                m.put("Diğer/tip " + type, hex(p, 0, p.length));
        }
        return m;
    }

    private static int u(byte[] p, int i) {
        return i < p.length ? p[i] & 0xFF : -1;
    }

    private static boolean has(byte[] p, int i) {
        return i < p.length;
    }

    private static String bit(byte[] p, int i, int b) {
        if (!has(p, i)) return null;
        return ((u(p, i) >> b) & 1) == 1 ? "AÇIK" : "kapalı";
    }

    private static String nib(byte[] p, int i, boolean high) {
        if (!has(p, i)) return null;
        int v = u(p, i);
        return String.valueOf(high ? (v >> 4) & 15 : v & 15);
    }

    private static String temp(byte[] p, int i) {
        if (!has(p, i)) return null;
        int v = u(p, i);
        if (v == 0) return "LO";
        if (v == 0xFF) return "HI";
        if (v == 0xFE) return "--";
        float c = v / 2f;
        return (c == (int) c ? String.valueOf((int) c) : String.valueOf(c)) + " °";
    }

    private static int be(byte[] p, int i, int n) {
        int v = 0;
        for (int k = 0; k < n; k++) v = (v << 8) | u(p, i + k);
        return v;
    }

    private static void put(Map<String, String> m, String k, String v) {
        if (v != null) m.put(k, v);
    }

    private static void air(byte[] p, Map<String, String> m) {
        String g = "Klima/";
        put(m, g + "Klima açık", bit(p, 3, 7));
        put(m, g + "A/C", bit(p, 3, 6));
        put(m, g + "A/C otomatik", bit(p, 3, 5));
        put(m, g + "İç hava (resirkülasyon)", bit(p, 3, 4));
        put(m, g + "Otomatik iç/dış hava", bit(p, 3, 3));
        put(m, g + "AUTO", bit(p, 3, 2));
        put(m, g + "SYNC", bit(p, 3, 1));
        put(m, g + "DUAL", bit(p, 3, 0));
        put(m, g + "Ön cam buğu çözme", bit(p, 4, 7));
        put(m, g + "Arka cam ısıtma", bit(p, 4, 6));
        put(m, g + "MAX A/C", bit(p, 4, 5));
        put(m, g + "ECO", bit(p, 4, 4));
        put(m, g + "Arka kilit", bit(p, 4, 3));
        put(m, g + "Fan otomatik", bit(p, 4, 2));
        if (has(p, 4)) put(m, g + "Üfleme gücü", String.valueOf(u(p, 4) & 3));
        put(m, g + "Hava: yukarı", bit(p, 5, 7));
        put(m, g + "Hava: yüz", bit(p, 5, 6));
        put(m, g + "Hava: ayak", bit(p, 5, 5));
        put(m, g + "Hava: tavan", bit(p, 5, 4));
        put(m, g + "Fan seviyesi", nib(p, 5, false));
        put(m, g + "Temizleme", bit(p, 6, 7));
        put(m, g + "Salınım", bit(p, 6, 6));
        put(m, g + "Isıtma (fxp)", bit(p, 6, 5));
        put(m, g + "Sıcak/soğuk kutu", bit(p, 6, 3));
        if (has(p, 6)) put(m, g + "Sıcaklık birimi", ((u(p, 6) >> 2) & 1) == 1 ? "°F" : "°C");
        put(m, g + "PTC ısıtıcı", bit(p, 7, 7));
        put(m, g + "Sunroof", bit(p, 7, 6));
        put(m, g + "Ön cam ısıtma", bit(p, 7, 5));
        put(m, g + "Isıtma", bit(p, 7, 4));
        put(m, g + "Üfleme", bit(p, 7, 3));
        put(m, g + "Sol koltuk soğutma", nib(p, 8, true));
        put(m, g + "Sağ koltuk soğutma", nib(p, 8, false));
        put(m, g + "Sol koltuk ısıtma", nib(p, 9, true));
        put(m, g + "Sağ koltuk ısıtma", nib(p, 9, false));
        put(m, g + "Sıcaklık 1 (sürücü)", temp(p, 10));
        put(m, g + "Sıcaklık 2 (yolcu)", temp(p, 11));
        put(m, g + "Arka klima", bit(p, 12, 7));
        put(m, g + "Arka AUTO", bit(p, 12, 2));
        put(m, g + "Arka fan", nib(p, 14, false));
        put(m, g + "Arka sıcaklık", temp(p, 15));
        put(m, g + "Fan en yüksek seviye", nib(p, 18, true));
    }

    private static void door(byte[] p, Map<String, String> m) {
        String g = "Kapılar/";
        put(m, g + "Sol ön kapı", bit(p, 3, 7));
        put(m, g + "Sağ ön kapı", bit(p, 3, 6));
        put(m, g + "Sol arka kapı", bit(p, 3, 5));
        put(m, g + "Sağ arka kapı", bit(p, 3, 4));
        put(m, g + "Bagaj", bit(p, 3, 3));
        put(m, g + "Kaput", bit(p, 3, 2));
    }

    private static String flag(byte[] p, int i) {
        if (!has(p, i)) return null;
        int v = u(p, i);
        return v == 0 ? "kapalı" : (v == 1 ? "AÇIK" : String.valueOf(v));
    }

    private static void car(byte[] p, Map<String, String> m) {
        String g = "Araç/";
        if (has(p, 4)) put(m, g + "Hız", be(p, 3, 2) + " km/h");
        if (has(p, 6)) put(m, g + "Devir", be(p, 5, 2) + " rpm");
        if (has(p, 9)) put(m, g + "Kilometre", String.valueOf(be(p, 7, 3)));
        if (has(p, 11)) put(m, g + "Menzil", String.valueOf(be(p, 10, 2)));
        put(m, g + "Yolcu kemeri", flag(p, 12));
        put(m, g + "Sürücü kemeri", flag(p, 13));
        put(m, g + "Akü kapasitesi", has(p, 14) ? String.valueOf(u(p, 14)) : null);
        put(m, g + "El freni arızası", flag(p, 15));
        put(m, g + "El freni", flag(p, 16));
        put(m, g + "Kalan yakıt", has(p, 17) ? String.valueOf(u(p, 17)) : null);
        put(m, g + "Akü voltajı (ham)", has(p, 18) ? String.valueOf(u(p, 18)) : null);
        put(m, g + "Kilit sol ön", flag(p, 19));
        put(m, g + "Kilit sağ ön", flag(p, 20));
        put(m, g + "Kilit sol arka", flag(p, 21));
        put(m, g + "Kilit sağ arka", flag(p, 22));
        put(m, g + "Kilit bagaj", flag(p, 23));
        put(m, g + "Uzun far", flag(p, 24));
        put(m, g + "Kısa far", flag(p, 25));
        put(m, g + "Ön sis", flag(p, 26));
        put(m, g + "Arka sis", flag(p, 27));
        put(m, g + "Park lambaları", flag(p, 28));
        put(m, g + "Dörtlüler", flag(p, 29));
        put(m, g + "Sağ sinyal", flag(p, 30));
        put(m, g + "Sol sinyal", flag(p, 31));
        if (has(p, 33)) put(m, g + "Ortalama hız", String.valueOf(be(p, 32, 2)));
        if (has(p, 40)) put(m, g + "Yol 2", String.valueOf(be(p, 38, 3)));
        put(m, g + "Anlık tüketim (ham)", has(p, 44) ? String.valueOf(u(p, 44)) : null);
        put(m, g + "Ortalama tüketim (ham)", has(p, 45) ? String.valueOf(u(p, 45)) : null);
        put(m, g + "Park göstergesi", flag(p, 73));
        put(m, g + "Vites (ham)", has(p, 74) ? String.valueOf(u(p, 74)) : null);
        put(m, g + "ABS göstergesi", flag(p, 79));
        put(m, g + "Sürüş modu", has(p, 80) ? String.valueOf(u(p, 80)) : null);
        if (has(p, 105)) put(m, g + "Trip A (ham)", String.valueOf(be(p, 104, 2)));
        put(m, g + "Soğutma suyu uyarısı", flag(p, 106));
        put(m, g + "Motor yağı", flag(p, 107));
        put(m, g + "Akü voltaj uyarısı", flag(p, 108));
        put(m, g + "Hız sabitleyici 1", flag(p, 110));
        put(m, g + "Hız sabitleyici 2", flag(p, 111));
        put(m, g + "Bakım ışığı", flag(p, 112));
        put(m, g + "Hava yastığı", flag(p, 113));
        put(m, g + "Motor arıza ışığı", flag(p, 115));
    }

    private static void radar(byte[] p, Map<String, String> m) {
        String g = "Radar/";
        String[] n = {"Arka sol", "Arka sol orta", "Arka sağ orta", "Arka sağ", "Ön sol", "Ön sol orta", "Ön sağ orta", "Ön sağ"};
        for (int k = 0; k < 8; k++) {
            if (has(p, 3 + k)) put(m, g + n[k] + " seviye", String.valueOf(u(p, 3 + k)));
            if (has(p, 11 + k)) put(m, g + n[k] + " mesafe", String.valueOf(u(p, 11 + k)));
        }
    }

    private static void camera(byte[] p, Map<String, String> m) {
        String g = "Kamera/";
        put(m, g + "Durum", flag(p, 3));
        put(m, g + "Uyarı", bit(p, 4, 3));
        put(m, g + "Sağ", bit(p, 4, 2));
        put(m, g + "Sol", bit(p, 4, 1));
        put(m, g + "360", bit(p, 4, 0));
    }
}
