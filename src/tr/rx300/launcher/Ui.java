package tr.rx300.launcher;

import android.content.Context;
import android.util.DisplayMetrics;

/**
 * Ekran boyutuna uyum: arayüz 1280×720 yatay ekrana göre tasarlandı (ölçüler dp).
 * Her ekranda dp'yi "bu ekran 1280×720'nin kaç katı" olacak şekilde ayarlarız; böylece
 * 7 inç 1024×600'de de 15 inç 1920×1080'de de aynı yerleşim aynı oranla görünür.
 * Bütün ekranlar (Activity) ve uygulama bağlamı için onCreate başında Ui.apply çağrılır.
 */
final class Ui {
    private Ui() {
    }

    static void apply(Context c) {
        try {
            DisplayMetrics real = new DisplayMetrics();
            android.view.WindowManager wm = (android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            wm.getDefaultDisplay().getRealMetrics(real);
            float k = Dims.scale(real.widthPixels, real.heightPixels);
            set(c.getResources().getDisplayMetrics(), k);
            set(c.getApplicationContext().getResources().getDisplayMetrics(), k);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    private static void set(DisplayMetrics m, float k) {
        m.density = k;
        m.scaledDensity = k;   // yazı boyutu da aynı oranla (sistem yazı büyütmesi yok sayılır: araçta sabit görünüm)
        m.densityDpi = Math.round(160 * k);
    }
}
