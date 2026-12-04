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
    /** Harita kutusunun kenar boşlukları. */
    static final int MAP_MARGIN = 8;
    /** Haritanın üstündeki düğmelerin kenardan uzaklığı. */
    static final int FLOAT_GAP = 18;

    /** "Nereye?" çubuğu: haritanın sol üstü (durum çubuğu + boşluk). */
    static final int SEARCH_W = 300, SEARCH_H = 56, SEARCH_X = 24, SEARCH_Y = 72;
}
