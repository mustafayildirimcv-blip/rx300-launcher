package tr.rx300.launcher;

final class VoiceCmdTest {
    static void k(String say, String kind) {
        VoiceCmd c = VoiceCmd.parse(say);
        Check.eq("\"" + say + "\"", c == null ? null : c.kind, kind);
    }

    static void kv(String say, String kind, float v) {
        VoiceCmd c = VoiceCmd.parse(say);
        Check.eq("\"" + say + "\"", c == null ? null : c.kind + " " + c.value, kind + " " + v);
    }

    static void run() {
        Check.section("Sesli komut: klima");
        k("klimayı aç", "CLIMATE_ON");
        k("klimayı kapat", "CLIMATE_OFF");
        k("havalandırmayı çalıştır", "CLIMATE_ON");
        k("hepsini kapat", "CLIMATE_OFF");
        k("kapat", "CLIMATE_OFF");
        k("Kapat", "CLIMATE_OFF");
        k("otomatik", "AUTO");
        k("buğu", "DEFOG");
        k("cam buğulandı terledi", "DEFOG");
        k("camı çöz", "DEFROST");
        k("ön cam dondu", "DEFROST");
        k("iç havaya geç", "RECIRC_ON");
        k("iç havayı kapat", "RECIRC_OFF");
        k("dış hava", "RECIRC_OFF");
        k("ac aç", "AC_ON");
        k("kompresörü kapat", "AC_OFF");
        Check.section("Sesli komut: sıcaklık ve fan");
        kv("yirmi iki derece", "TEMP_SET", 22f);
        kv("yirmi bir buçuk derece", "TEMP_SET", 21.5f);
        kv("sıcaklığı on sekiz yap", "TEMP_SET", 18f);
        kv("klima 24", "TEMP_SET", 24f);
        k("üşüdüm", "TEMP_UP");
        k("çok sıcak", "TEMP_DOWN");
        k("bunaldım", "TEMP_DOWN");
        kv("fan üç", "FAN_SET", 3f);
        kv("fanı beşe al", "FAN_SET", 5f);
        kv("fanı ikiye getir", "FAN_SET", 2f);
        kv("fanı üçe al", "FAN_SET", 3f);
        kv("on dokuz buçuk derece", "TEMP_SET", 19.5f);
        kv("yirmi ikiye ayarla", "TEMP_SET", 22f);
        k("fanı azalt", "FAN_DOWN");
        k("fanı artır", "FAN_UP");
        Check.section("Sesli komut: gezinme, sayfa, radar, telefon");
        k("eve git", "GO_HOME");
        k("evime götür", "GO_HOME");
        k("işe git", "GO_WORK");
        k("ofise git", "GO_WORK");
        k("seyir", "SPEED_PAGE");
        k("göstergeyi aç", "SPEED_PAGE");
        k("harita", "MAP_PAGE");
        k("ana ekran", "MAP_PAGE");
        k("radar aç", "RADAR_ON");
        k("radarı kapat", "RADAR_OFF");
        k("radar en yakın", "RADAR_NEAR");
        k("radar kilometre", "RADAR_NEAR");
        k("park", "PARK");
        k("Park", "PARK");
        k("park yeri", "PARK");
        k("en yakın park", "PARK");
        k("en yakın otopark", "PARK");
        k("radar kaç kilometre", "RADAR_NEAR");
        k("yakında radar var mı", "RADAR_NEAR");
        k("bağlan", "CARPLAY");
        k("telefona bağla", "CARPLAY");
        Check.section("Sesli komut: müzik");
        k("müzik çal", "MUSIC_PLAY");
        k("devam et", "MUSIC_PLAY");
        k("sonraki", "MUSIC_NEXT");
        k("şarkıyı geç", "MUSIC_NEXT");
        k("önceki", "MUSIC_PREV");
        k("durdur", "MUSIC_PAUSE");
        k("müziği kapat", "MUSIC_PAUSE");
        k("duraklat", "MUSIC_PAUSE");
        Check.section("Sesli komut: çakışmalar ve boş girdiler");
        k("klimayı durdur", "CLIMATE_OFF");   // müzik sanılmamalı
        k("iç havaya geç", "RECIRC_ON");      // "geç" müzik değil
        k("", null);
        k("merhaba", null);
        Check.eq("null girdi", VoiceCmd.parse(null), null);
        Check.eq("ses: benzin", VoiceCmd.parse("benzin").kind, VoiceCmd.Kind.FUEL);
        Check.eq("ses: en yakın benzinlik", VoiceCmd.parse("en yakın benzinlik").kind, VoiceCmd.Kind.FUEL);
        Check.eq("ses: yakıt", VoiceCmd.parse("yakıt").kind, VoiceCmd.Kind.FUEL);
        Check.eq("ses: park hâlâ park", VoiceCmd.parse("park").kind, VoiceCmd.Kind.PARK);
        Check.eq("ses: ekran → klima sayfası", VoiceCmd.parse("ekran").kind, VoiceCmd.Kind.CLIMATE_PAGE);
        Check.eq("ses: klima ekranı", VoiceCmd.parse("klima ekranı").kind, VoiceCmd.Kind.CLIMATE_PAGE);
        Check.eq("ses: klima sayfası aç", VoiceCmd.parse("klima sayfası aç").kind, VoiceCmd.Kind.CLIMATE_PAGE);
        Check.eq("ses: ana ekran hâlâ harita", VoiceCmd.parse("ana ekran").kind, VoiceCmd.Kind.MAP_PAGE);
        Check.eq("ses: hız ekranı hâlâ gösterge", VoiceCmd.parse("hız ekranı").kind, VoiceCmd.Kind.SPEED_PAGE);
        Check.eq("ses: klimayı aç hâlâ klima", VoiceCmd.parse("klimayı aç").kind, VoiceCmd.Kind.CLIMATE_ON);
    }
}
