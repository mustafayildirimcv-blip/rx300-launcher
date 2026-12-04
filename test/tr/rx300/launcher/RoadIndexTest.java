package tr.rx300.launcher;

import java.io.File;
import java.util.Calendar;

final class RoadIndexTest {
    static Calendar at(int dow, int h, int m) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 7, h, m, 0);   // 7 Aralık 2026 Pazartesi
        c.add(Calendar.DAY_OF_MONTH, (dow + 6) % 7);    // dow: 1=Pzt ... 7=Paz
        return c;
    }

    static void run() throws Exception {
        Check.section("Koşullu hız sınırı (saat/gün)");
        String school = "30 @ (Mo-Fr 07:00-18:00)";
        Check.eq("Salı 08:00 okul saati", RoadIndex.conditional(school, at(2, 8, 0)), 30);
        Check.eq("Salı 19:00 değil", RoadIndex.conditional(school, at(2, 19, 0)), 0);
        Check.eq("Cumartesi değil", RoadIndex.conditional(school, at(6, 8, 0)), 0);
        Check.eq("18:00 sınırda biter", RoadIndex.conditional(school, at(3, 18, 0)), 0);
        String night = "30 @ (22:00-06:00)";
        Check.eq("gece 23:30", RoadIndex.conditional(night, at(4, 23, 30)), 30);
        Check.eq("gece 05:59", RoadIndex.conditional(night, at(4, 5, 59)), 30);
        Check.eq("gündüz", RoadIndex.conditional(night, at(4, 12, 0)), 0);
        Check.eq("ıslak zemin sayılmaz", RoadIndex.conditional("80 @ wet", at(2, 8, 0)), 0);
        Check.eq("iki koşul, ikincisi", RoadIndex.conditional("30 @ (Sa 10:00-12:00); 50 @ (Mo-Fr 07:00-09:00)", at(1, 8, 0)), 50);
        Check.eq("boş", RoadIndex.conditional("", at(1, 8, 0)), 0);
        Check.eq("bozuk", RoadIndex.conditional("abc @ (Mo", at(1, 8, 0)), 0);
        File f = TestData.file("roads.bin");
        if (f == null) {
            Check.skip("roads.bin yok");
            return;
        }
        RoadIndex r = new RoadIndex(f);
        Check.section("Yol eşleme (roads.bin, gerçek koordinatlar)");
        road(r, "Leopoldstraße 10", 48.153308, 11.583401, "Leopoldstraße", 50);
        road(r, "Bayerstraße 5", 48.139137, 11.563682, "Bayerstraße", 50);
        road(r, "Schleißheimer Str. 100", 48.156461, 11.562158, "Schleißheimer Straße", 30);
        road(r, "Dachauer Str. 50", 48.146390, 11.559364, "Dachauer Straße", 50);
        road(r, "Garmischer Str. 10", 48.132970, 11.532322, "Garmischer Straße", 50);
        RoadIndex.Result t = r.query(48.1773, 11.5700, -1, 50, false);
        Check.ok("Petueltunnel tünel olarak işaretli", t != null && t.tunnel);
        Check.eq("Bavyera dışı → sonuç yok", r.query(52.52, 13.40, -1, 50, false), null);
        long t0 = System.nanoTime();
        for (int i = 0; i < 1000; i++) r.query(48.13 + (i % 50) * 0.001, 11.55 + (i / 50) * 0.001, i % 360, 50, true);
        double per = (System.nanoTime() - t0) / 1e6 / 1000;
        Check.ok(String.format("sorgu başına %.2f ms < 2 ms (masaüstü)", per), per < 2);
    }

    static void road(RoadIndex r, String what, double la, double lo, String name, int lim) {
        RoadIndex.Result x = r.query(la, lo, -1, 50, false);
        Check.eq(what + " yol adı", x == null ? null : x.label(), name);
        Check.eq(what + " sınır", x == null ? null : x.limit, lim);
    }
}
