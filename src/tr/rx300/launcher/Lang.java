package tr.rx300.launcher;

/**
 * Ekran dili: Türkçe (varsayılan) ya da İngilizce. Şimdilik navigasyon yönergeleri, ana ekranın temel
 * yazıları ve bildirimler; tanıtım modu İngilizce çekim için açar, bitince geri alır.
 */
final class Lang {
    static volatile boolean en;

    private Lang() { }

    static String t(String tr, String english) {
        return en ? english : tr;
    }
}
