package tr.rx300.launcher;

/** Ana ekran haritası verisi (harita.bin) ve güneş hesabı. Veri: RX_MAP (varsayılan ~/mapwork/harita.bin). */
final class MapDataTest {
    static void run() throws Exception {
        // Mercator gidiş-dönüş
        double x = MapData.mx(11.5755), y = MapData.my(48.1374);
        Check.ok("harita: mercator boylam", Math.abs(MapData.lon(x) - 11.5755) < 1e-9);
        Check.ok("harita: mercator enlem", Math.abs(MapData.lat(y) - 48.1374) < 1e-9);

        // Güneş: Münih, 4 Aralık 12:00 CET öğlen ~19°, 22:00 gece, 08:30 gündüz
        long noon = 1796382000000L; // 2026-12-04 11:00 UTC
        double e = Sun.elevation(48.14, 11.58, noon);
        Check.ok("güneş: öğlen yüksekliği ~19° (" + Math.round(e) + ")", e > 16 && e < 22);
        Check.ok("güneş: 22:00 gece", Sun.night(48.14, 11.58, noon + 11 * 3600000L));
        Check.ok("güneş: 08:30 gündüz", !Sun.night(48.14, 11.58, noon - (long) (3.5 * 3600000L)));

        // Ekran ölçeği: tasarım 1280×720
        Check.near("ölçek: ünite 1280×720", Dims.scale(1280, 720), 1.0, 1e-6);
        Check.near("ölçek: 7 inç 1024×600", Dims.scale(1024, 600), 0.8, 1e-6);
        Check.near("ölçek: 15 inç 1920×1080", Dims.scale(1920, 1080), 1.5, 1e-6);
        Check.near("ölçek: dikey telefon 1080×2400 (yatay sayılır)", Dims.scale(1080, 2400), 1.5, 1e-6);
        String fp = System.getenv("RX_MAP");
        java.io.File f = new java.io.File(fp != null ? fp : System.getProperty("user.home") + "/mapwork/harita.bin");
        if (!f.isFile()) f = new java.io.File("/home/claude/mapwork/harita.bin");
        MapData md = MapData.open(f);
        if (md == null) {
            Check.skip("harita: harita.bin yok");
            return;
        }
        Check.ok("harita: karo dizini (" + md.tileCount() + ")", md.tileCount() > 2000);

        // Konsept A Faz 2: dik cadde etiketi adayları (Marienplatz çevresi ~1,5 km, kuzeye bakarken)
        double rw = 1500 / (40075016.686 * Math.cos(Math.toRadians(48.137)));
        long tl0 = System.nanoTime();
        UfukLabels.Set ls = UfukLabels.build(md, x, y, rw, x, y - rw * 0.45);
        long lms = (System.nanoTime() - tl0) / 1000000;
        Check.ok("etiket: Marienplatz çevresinde aday var (" + ls.n + ", " + lms + " ms)", ls.n >= 4);
        boolean okCls = true, okPos = true;
        java.util.HashMap<String, Integer> per = new java.util.HashMap<>();
        for (int i = 0; i < ls.n; i++) {
            int c = ls.cls[i] & 0xFF;
            if (c < 10 || c > 14 || ls.name[i] == null || ls.name[i].isEmpty()) okCls = false;
            if (Math.abs(ls.wx[i] - x) > rw || Math.abs(ls.wy[i] - y) > rw) okPos = false;
            per.merge(ls.name[i], 1, Integer::sum);
        }
        Check.ok("etiket: yalnız adlı ana yollar (sınıf 10–14)", okCls);
        Check.ok("etiket: adaylar arama alanının içinde", okPos);
        int maxPer = 0;
        for (int v : per.values()) maxPer = Math.max(maxPer, v);
        Check.ok("etiket: ad başına en fazla 3 nokta (" + maxPer + ")", maxPer <= 3);
        Check.ok("etiket: hızlı (" + lms + " ms < 300)", lms < 300);
        System.out.println("   ilk adaylar: " + (ls.n > 0 ? ls.name[0] : "-") + ", " + (ls.n > 1 ? ls.name[1] : "-") + ", " + (ls.n > 2 ? ls.name[2] : "-"));
        int tx = (int) (x * (1 << 14)), ty = (int) (y * (1 << 14));
        long t0 = System.nanoTime();
        MapData.Tile t = md.get(14, tx, ty);
        long us = (System.nanoTime() - t0) / 1000;
        Check.ok("harita: Marienplatz karosu dolu (" + t.cls.length + " öğe, " + us + " µs)", t.cls.length > 50);
        boolean named = false, bad = false;
        for (int i = 0; i < t.cls.length; i++) {
            if (t.name[i] >= 0) {
                String n = t.names[t.name[i]];
                if (n.contains("Sendlinger") || n.contains("Tal") || n.contains("Maximilian")) named = true;
            }
            for (int[] p : t.pts[i])
                for (int v : p) if (v < -300 || v > 4400) bad = true;
        }
        Check.ok("harita: merkezde bilinen cadde adı var", named);
        boolean bbOk = t.bb.length == t.cls.length * 4;
        for (int i = 0; i < t.cls.length && bbOk; i++)
            for (int[] p : t.pts[i])
                for (int k = 0; k < p.length; k += 2)
                    if (p[k] < t.bb[4 * i] || p[k] > t.bb[4 * i + 2] || p[k + 1] < t.bb[4 * i + 1] || p[k + 1] > t.bb[4 * i + 3]) bbOk = false;
        Check.ok("harita: sınır kutuları bütün noktaları kapsıyor", bbOk);
        Check.ok("harita: koordinatlar karo+tampon içinde", !bad);
        Check.eq("harita: karo önbellekten aynı nesne", md.get(14, tx, ty), t);
        MapData.Tile low = md.get(10, tx >> 4, ty >> 4);
        Check.ok("harita: düşük ayrıntı karosu dolu", low.cls.length > 20);
        Check.eq("harita: bölge dışı karo boş", md.get(14, 1, 1).cls.length, 0);
        // kuzey çevresi kapsanıyor mu (50 km yarıçap)
        Check.ok("harita: kuzey (Freising yönü) kapsanıyor",
                md.get(14, (int) (MapData.mx(11.56) * 16384), (int) (MapData.my(48.25) * 16384)).cls.length > 10);
        Check.ok("güneş+harita: oto yakınlaşma şehir içi 16", MapData.autoZoom(20) == 16f && MapData.autoZoom(120) == 14f);
        md.close();
        Check.eq("harita: kapatıldıktan sonra karo boş döner (hata vermez)", md.get(14, tx + 1, ty + 1).cls.length, 0);
    }
}
