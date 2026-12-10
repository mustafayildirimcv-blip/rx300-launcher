package tr.rx300.launcher;

import android.view.View;

/** Ana ekranın sağ sütunu: Bluetooth müzik kartı (kısayol düğmeleri artık sol sabit çubukta). */
final class HomeTiles {
    private final MainActivity a;

    HomeTiles(MainActivity a) {
        this.a = a;
    }

    View build() {
        a.music = new MusicCard(a);
        return a.music;
    }

    void refreshNow(android.location.Location l) {
    }

    void refresh(android.location.Location l) {
    }
}
