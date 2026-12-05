package tr.rx300.launcher;

/**
 * Ana ekran ölçüleri (dp). Ünite: 1280×720, yoğunluk 1,0 (1 dp = 1 piksel), üstte ~48 dp durum çubuğu.
 * Başka bir ekrana geçerken önce burayı ayarla.
 */
final class Dims {
    private Dims() {
    }

    /** Sol ikon şeridi genişliği ve bir ikon hücresi. */
    static final int RAIL_W = 76, RAIL_CELL_W = 60, RAIL_CELL_H = 50;
    /** Alt klima paneli yüksekliği (çizgi hariç). */
    static final int CLIMATE_H = 204;
    /** Ana ekranın altındaki ince klima çubuğu. */
    static final int HOME_BAR_H = 104;
    /** Harita kutusunun kenar boşlukları. */
    static final int MAP_MARGIN = 8;
    /** Haritanın üstündeki düğmelerin kenardan uzaklığı. */


    /** "Nereye?" çubuğu: haritanın sol üstü (durum çubuğu + boşluk). */
    static final int SEARCH_W = 300, SEARCH_H = 56, SEARCH_X = 24, SEARCH_Y = 72;

    /** Tasarım ekranı (yatay). Başka ekranlarda her şey bu oranla büyür/küçülür (Ui.apply). */
    static final float REF_W = 1280f, REF_H = 720f;

    /** Ekranın tasarım ekranına oranı: 1280×720 → 1, 1024×600 → 0,8, 1920×1080 → 1,5. */
    static float scale(int wPx, int hPx) {
        float w = Math.max(wPx, hPx), h = Math.min(wPx, hPx);
        float k = Math.min(w / REF_W, h / REF_H);
        return Math.max(0.5f, Math.min(4f, k));
    }
}
