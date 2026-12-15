package tr.rx300.launcher;

import android.content.Intent;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Tanıtım modu: uygulama kendi kendini gösterir (ekran kaydı için). Araç, CAN ve Bluetooth olmadan da
 * çalışır: konum, klima durumu, Telegram mesajları ve tünel taklit edilir; araca komut gitmez.
 * Başlatma: adb shell am start -n tr.rx300.launcher/.MainActivity --ez demo true
 *           [--es demo_from "adres"] [--es demo_to "adres"]   (adresler koda yazılmaz)
 * Akış ≈ 130 sn: radyodan kanal seç · klimayı aç · Nereye'de klavyeyle adres yaz · rota ve sürüş (yola oklar,
 * kavşak görünümü, ufukta hedef) · Telegram'dan klima · ileri sar · rehber · tünel ve otomatik iç hava ·
 * sesli "gece modu" · Telegram konum · sesli "park bul" (yalnız ücretli) · gösterge · benzin · park bulucu ·
 * sesli "gündüz modu".
 */
final class Demo {
    private final MainActivity a;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Climate.State cs = new Climate.State();
    private boolean driving;
    private boolean driveOnly;
    private int waitTicks;
    private RoutePlan plan;
    private int idx;
    private double kmh = 0, posM;

    static boolean running;
    /** Tanıtımda tünel taklidi (Drive yol sonucunu tünel sayar). */
    static boolean tunnel;

    private Demo(MainActivity a) {
        this.a = a;
    }

    // başlangıç ve hedef (varsayılan: Marienplatz → Olympiapark). Adresler komut satırından verilebilir,
    // koda yazılmaz: --es demo_from "Sokak 1, Şehir" --es demo_to "Sokak 2, Şehir"
    private double startLa = 48.13743, startLo = 11.57549, destLa = Double.NaN, destLo = Double.NaN;
    private String destName = "Leopoldstrasse 100";

    static void start(MainActivity a) {
        start(a, null, null);
    }

    static void start(final MainActivity a, final String from, final String to) {
        start(a, from, to, false);
    }

    /**
     * driveOnly: yalnız sürüş (radyo/klima/klavye/park adımları yok); hız yolun sınırına göre (otoyolda 120–140),
     * dönüşlerden önce yavaşlar; zaman 3× hızlı. Harita yakınlaşma/uzaklaşma ve rota görsellerini izlemek için.
     * adb: --ez demo true --ez demo_drive true --es demo_from "…" --es demo_to "…"
     */
    /**
     * Gösterge sayfası tanıtımı: sayfa açılır, hız 90 → 130'lara çıkar, 80'lere frenle düşer, tekrar eder (~70 sn).
     * Fren lambaları, hız göstergesi ve sınır tabelası izlenir. adb: --ez demo true --ez demo_gauge true
     */
    static void startGauge(final MainActivity a) {
        if (running) return;
        running = true;
        final Demo d = new Demo(a);
        d.runGauge();
    }

    // hız profili: {hedef km/h, süre sn}; ivme ~6 km/h/s, fren ~9 km/h/s
    private static final double[][] GAUGE = {{92, 6}, {134, 9}, {131, 5}, {84, 7}, {86, 5}, {128, 9}, {136, 5}, {82, 7},
            {90, 5}, {130, 8}, {80, 7}, {0, 0}};
    private int gStep;
    private double gLat = 48.2600, gLon = 11.6060;     // A9, Eching yönü (kuzeye)

    private void runGauge() {
        Lang.en = false;
        kmh = 88;
        gStep = 0;
        at(0.3, new Runnable() {
            public void run() {
                open(SpeedActivity.class);
                h.post(gauge);
            }
        });
    }

    private long gStepAt;
    private final Runnable gauge = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            long now = SystemClock.uptimeMillis();
            if (gStepAt == 0) gStepAt = now;
            double[] st = GAUGE[gStep];
            if (st[1] <= 0) {                       // bitti
                running = false;
                home();
                return;
            }
            if (now - gStepAt > st[1] * 1000) {
                gStep++;
                gStepAt = now;
            }
            double target = GAUGE[gStep][0];
            if (target <= 0) target = kmh;
            double dt = 0.25;
            kmh = kmh < target ? Math.min(target, kmh + 6 * dt) : Math.max(target, kmh - 9 * dt);
            kmh += Math.sin(now / 900.0) * 0.15;     // gerçek hız gibi hafif dalgalanma
            gLat += kmh / 3.6 * dt / 111320.0;       // kuzeye ilerle
            loc(gLat, gLon, kmh, 2);
            h.postDelayed(this, 250);
        }
    };

    static void start(final MainActivity a, final String from, final String to, final boolean driveOnly) {
        if (running) return;
        running = true;
        final Demo d = new Demo(a);
        d.driveOnly = driveOnly;
        if (from == null && to == null) {
            if (driveOnly) d.runDrive();
            else d.run();
            return;
        }
        // adresleri arka planda çevrimdışı adres dizininden (yoksa çevrimiçi) bul, sonra başla
        Bg.run(new Runnable() {
            @Override
            public void run() {
                AddressIndex ix = null;
                try {
                    java.io.File f = NereyeActivity.findFile(a);
                    if (f != null) ix = new AddressIndex(f);
                } catch (Throwable t) {
                    RxLog.w(t);
                }
                final AddressIndex.Hit hf = from == null ? null : OnlineSearch.resolveDestination(from, ix, 48.137, 11.575);
                final AddressIndex.Hit ht = to == null ? null : OnlineSearch.resolveDestination(to, ix, 48.137, 11.575);
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        if (hf != null) {
                            d.startLa = hf.lat;
                            d.startLo = hf.lon;
                        }
                        if (ht != null) {
                            d.destLa = ht.lat;
                            d.destLo = ht.lon;
                            d.destName = to.trim();
                        }
                        if ((from != null && hf == null) || (to != null && ht == null))
                            UfukToast.makeText(a, "Tanıtım: adres bulunamadı, varsayılan rota", android.widget.Toast.LENGTH_LONG).show();
                        if (driveOnly) d.runDrive();
                        else d.run();
                    }
                });
            }
        });
    }

    // ---------------------------------------------------------------- yardımcılar
    private void at(double sec, Runnable r) {
        h.postDelayed(r, Math.round(sec * 1000));
    }

    private void climate() {
        cs.valid = true;
        Climate c = a.climate;
        if (c != null) c.last = cs;
        if (a.ctl != null) a.ctl.update(cs);
        if (ClimateActivity.current != null) ClimateActivity.current.onClimate(cs);
        if (a.ufukHome != null) a.ufukHome.invalidate();
    }

    private void open(Class<?> k) {
        Intent i = new Intent(a, k);
        a.startActivity(i);
    }

    private void home() {
        Intent i = new Intent(a, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        a.startActivity(i);
    }

    private void loc(double la, double lo, double speedKmh, float bearing) {
        Location l = new Location("gps");
        l.setLatitude(la);
        l.setLongitude(lo);
        l.setTime(System.currentTimeMillis());
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        l.setAccuracy(4);
        l.setSpeed((float) (speedKmh / 3.6));
        if (bearing >= 0) l.setBearing(bearing);
        Drive.get(a).demoFeed(l);
    }

    // ---------------------------------------------------------------- sürüş
    private final Runnable drive = new Runnable() {
        @Override
        public void run() {
            if (!driving) return;
            NavSession s = a.navCtl != null ? a.navCtl.session : null;
            RoutePlan pl = s != null ? s.plan : null;
            if (pl == null || pl.lat == null || pl.lat.length < 2) {
                // rota hiç gelmezse tanıtım sonsuza dek "çalışıyor" kalmasın (gerçek GPS yok sayılıyor)
                if (driveOnly && ++waitTicks > 100) {
                    UfukToast.makeText(a, "Tanıtım: rota hesaplanamadı", android.widget.Toast.LENGTH_LONG).show();
                    h.post(endDrive);
                    return;
                }
                h.postDelayed(this, 300);
                return;
            }
            if (pl != plan) {                       // ilk rota ya da yeniden hesaplanan rota
                plan = pl;
                idx = 0;
                posM = s.progress;
            }
            double[] lat = pl.lat, lon = pl.lon, cum = pl.cum;
            if (driveOnly) {
                // yolun sınırına göre hız; dönüşten önce yavaşla (yakınlaşma animasyonu görünsün)
                RoadIndex.Result rd = Drive.get(a).road;
                int lim = rd != null ? rd.limit : 0;
                double target = lim >= 5 && lim < 255 ? lim : lim == 255 ? 140 : 50;
                double dn = s.distToNext();
                if (dn >= 0 && dn < 220) target = Math.min(target, 30 + dn * 0.2);
                kmh = kmh < target ? Math.min(target, kmh + 4) : Math.max(target, kmh - 8);
                posM += kmh / 3.6 * 0.4 * 3;        // zaman hızlandırılmış (3×)
            } else {
                kmh = Math.min(48 + 6 * Math.sin(SystemClock.uptimeMillis() / 4000.0), kmh + 3.5);
                if (tunnel) kmh = Math.max(kmh, 60);
                posM += kmh / 3.6 * 0.4 * 4;            // zaman hızlandırılmış (4×)
            }
            while (idx < cum.length - 2 && cum[idx + 1] < posM) idx++;
            if (idx >= cum.length - 2) {
                driving = false;
                if (driveOnly) h.postDelayed(endDrive, 6000);
                return;
            }
            double seg = Math.max(0.1, cum[idx + 1] - cum[idx]), t = Math.max(0, Math.min(1, (posM - cum[idx]) / seg));
            double la = lat[idx] + (lat[idx + 1] - lat[idx]) * t, lo = lon[idx] + (lon[idx + 1] - lon[idx]) * t;
            float[] br = new float[2];
            Location.distanceBetween(lat[idx], lon[idx], lat[idx + 1], lon[idx + 1], br);
            loc(la, lo, kmh, (br[1] + 360) % 360);
            h.postDelayed(this, 400);
        }
    };

    /** Rotada bir yere en yakın noktanın biraz öncesine atla ("ileri sar"). */
    private boolean skipNear(double la, double lo, double beforeM) {
        RoutePlan pl = plan;
        if (pl == null) return false;
        double best = 1e18;
        int bi = -1;
        for (int i = 0; i < pl.lat.length; i++) {
            float[] d = new float[1];
            Location.distanceBetween(la, lo, pl.lat[i], pl.lon[i], d);
            if (d[0] < best && pl.cum[i] > posM) {
                best = d[0];
                bi = i;
            }
        }
        if (bi < 0 || best > 900) return false;
        posM = Math.max(posM, pl.cum[bi] - beforeM);
        idx = 0;
        return true;
    }

    private void note(String tag, String text, long ms) {
        if (a.ufukHome != null) a.ufukHome.note(tag, text, ms);
    }

    private void say(final String heard, final String result, double at, final Runnable then) {
        at(at, new Runnable() {
            public void run() {
                if (a.voice.mic == null) a.voice.mic = new MicOverlay(a);
                a.voice.mic.show("Listening…");
                a.voice.mic.demoLevel(true);
            }
        });
        at(at + 1.8, new Runnable() {
            public void run() {
                a.voice.mic.demoLevel(false);
                a.voice.mic.heard(heard);
            }
        });
        at(at + 2.8, new Runnable() {
            public void run() {
                a.voice.mic.result(result, true);
                if (then != null) then.run();
            }
        });
    }

    private void temps(final int toL, final int toR, double at) {
        for (int i = 0; i < 6; i++) {
            at(at + i * 0.35, new Runnable() {
                public void run() {
                    cs.tempL += Integer.signum(toL - cs.tempL);
                    cs.tempR += Integer.signum(toR - cs.tempR);
                    climate();
                }
            });
        }
    }

    // ---------------------------------------------------------------- akış
    /** Yalnız sürüş: başlangıçta dur, rotayı doğrudan başlat, sür; varınca temizle. */
    private void runDrive() {
        Lang.en = false;
        at(0.3, new Runnable() {
            public void run() {
                loc(startLa, startLo, 0, -1);
            }
        });
        at(1.5, new Runnable() {
            public void run() {
                if (a.navCtl == null || Double.isNaN(destLa)) {          // hedef yok: hemen bitir
                    UfukToast.makeText(a, "Tanıtım: hedef bulunamadı", android.widget.Toast.LENGTH_LONG).show();
                    h.post(endDrive);
                    return;
                }
                a.navCtl.start(destLa, destLo, destName);
            }
        });
        at(3.5, new Runnable() {
            public void run() {
                if (!running) return;                     // hedef bulunamadıysa çoktan bitti
                driving = true;
                h.post(drive);
            }
        });
    }

    private final Runnable endDrive = new Runnable() {
        @Override
        public void run() {
            running = false;
            driving = false;
            if (a.navCtl != null) a.navCtl.stop();
            if (a.ufukHome != null) a.ufukHome.invalidate();
            if (a.map != null) a.map.invalidate();
        }
    };

    private void run() {
        // başlangıç: klima kapalı, müzik yok, gündüz
        cs.power = false;
        cs.auto = false;
        cs.ac = false;
        cs.modeFace = true;
        cs.fan = 0;
        cs.tempL = 41;
        cs.tempR = 42;
        final int oldMode = Ufuk.mode(a), oldDay = Ufuk.dayIndex(a);
        final boolean oldTour = a.prefs.getBoolean("audio_tour", false);
        final Climate.State oldClimate = a.climate != null ? a.climate.last : null;
        Ufuk.setMode(a, Ufuk.DAY_MODE);
        a.prefs.edit().putBoolean("audio_tour", true).apply();       // rehber açık
        Lang.en = true;                                               // İngilizce çekim: yönergeler ve bildirimler
        at(0.3, new Runnable() {
            public void run() {
                climate();
                loc(startLa, startLo, 0, -1);
            }
        });
        // 1) radyo: menüden Radyo, Türkiye sekmesi, bir kanal
        at(2, new Runnable() {
            public void run() {
                if (a.ufukHome != null) a.ufukHome.setPage(UfukHome.PAGE_MENU);
            }
        });
        at(4, new Runnable() {
            public void run() {
                if (a.ufukHome != null) a.ufukHome.setPage(UfukHome.PAGE_HOME);
                open(RadioActivity.class);
            }
        });
        at(6, new Runnable() {
            public void run() {
                if (RadioActivity.current != null) RadioActivity.current.demoPick(2, 0);     // Almanya
            }
        });
        at(13, new Runnable() {
            public void run() {
                home();
            }
        });
        // 2) klima: sayfayı aç, aç, AUTO, yönler, sıcaklık, fan
        at(15, new Runnable() {
            public void run() {
                open(ClimateActivity.class);
            }
        });
        at(17, new Runnable() {
            public void run() {
                cs.power = true;
                cs.fan = 2;
                climate();
            }
        });
        at(18.5, new Runnable() {
            public void run() {
                cs.auto = true;
                cs.ac = true;
                climate();
            }
        });
        final boolean[][] modes = {{true, true, false}, {false, true, false}, {false, true, true}, {true, true, false}};
        for (int i = 0; i < modes.length; i++) {
            final boolean[] m = modes[i];
            at(19.5 + i * 1.3, new Runnable() {
                public void run() {
                    cs.modeFace = m[0];
                    cs.modeFeet = m[1];
                    cs.modeUp = m[2];
                    climate();
                }
            });
        }
        temps(44, 45, 24.5);
        at(26.8, new Runnable() {
            public void run() {
                cs.fan = 3;
                climate();
            }
        });
        // 3) navigasyon: Nereye'de klavyeyle yaz, ilk sonucu seç
        at(28.5, new Runnable() {
            public void run() {
                home();
                open(NereyeActivity.class);
            }
        });
        final String typed = destName.toLowerCase(java.util.Locale.ROOT);
        at(30.5, new Runnable() {
            public void run() {
                if (NereyeActivity.current != null) NereyeActivity.current.demoType(typed, 380);
            }
        });
        final double drv = 30.5 + typed.length() * 0.38 + 3.2;
        at(drv, new Runnable() {
            public void run() {
                driving = true;
                h.post(drive);
            }
        });
        // sürüşte Telegram'dan klima
        at(drv + 9, new Runnable() {
            public void run() {
                note("TELEGRAM", "/sicaklik 22  →  climate set to 22 °C", 4500);
            }
        });
        temps(44, 44, drv + 9.5);
        at(drv + 15, new Runnable() {
            public void run() {
                note("TELEGRAM", "/fan 4  →  fan speed 4", 3500);
                cs.fan = 4;
                climate();
            }
        });
        // ileri sar: rehber noktasına (Olympiapark) yaklaş
        at(drv + 20, new Runnable() {
            public void run() {
                if (skipNear(48.1746, 11.5536, 900)) note("⏩", "Fast forward", 2000);
            }
        });
        at(drv + 27, new Runnable() {
            public void run() {
                // rehber gerçekte konuma göre kendisi konuşur; kayıtta görünmesi için altyazı garanti edilir
                note("GUIDE", "Nearby: the Olympic Park and Tower, built for the 1972 Summer Olympics", 6500);
            }
        });
        // tünel: gökyüzü kararır, iç hava otomatik açılır; çıkışta dış hava
        at(drv + 35, new Runnable() {
            public void run() {
                tunnel = true;
            }
        });
        at(drv + 36.5, new Runnable() {
            public void run() {
                cs.recirc = true;
                climate();
                note("TUNNEL", "Recirculation switched on automatically", 4000);
            }
        });
        at(drv + 42, new Runnable() {
            public void run() {
                tunnel = false;
            }
        });
        at(drv + 45, new Runnable() {
            public void run() {
                cs.recirc = false;
                climate();
                note("TUNNEL", "Tunnel exit: back to fresh air", 4000);
            }
        });
        // sesli: gece modu
        say("night mode", "Night colors", drv + 50, new Runnable() {
            public void run() {
                Ufuk.setMode(a, Ufuk.NIGHT_MODE);
                if (a.ufukHome != null) a.ufukHome.invalidate();
                if (a.map != null) a.map.invalidate();
            }
        });
        at(drv + 57, new Runnable() {
            public void run() {
                note("TELEGRAM", "/nerede  →  car location sent to the phone", 4000);
            }
        });
        // sesli: park bul (yalnız ücretli)
        say("find parking", "Nearest car parks", drv + 62, new Runnable() {
            public void run() {
                open(ParkPopup.class);
            }
        });
        at(drv + 66, new Runnable() {
            public void run() {
                if (ParkActivity.current != null) ParkActivity.current.demoFilter(ParkData.PAID);
            }
        });
        // sayfalar: gösterge, benzin, park bulucu (ücretli)
        at(drv + 71, new Runnable() {
            public void run() {
                home();
                open(SpeedActivity.class);
            }
        });
        at(drv + 77, new Runnable() {
            public void run() {
                home();
                open(FuelActivity.class);
            }
        });
        at(drv + 85, new Runnable() {
            public void run() {
                home();
                open(ParkActivity.class);
            }
        });
        at(drv + 87, new Runnable() {
            public void run() {
                if (ParkActivity.current != null) ParkActivity.current.demoFilter(ParkData.PAID);
            }
        });
        at(drv + 93, new Runnable() {
            public void run() {
                home();
            }
        });
        say("day mode", "Day colors", drv + 95, new Runnable() {
            public void run() {
                Ufuk.setMode(a, Ufuk.DAY_MODE);
                if (a.ufukHome != null) a.ufukHome.invalidate();
                if (a.map != null) a.map.invalidate();
            }
        });
        at(drv + 103, new Runnable() {
            public void run() {
                driving = false;
                running = false;
                tunnel = false;
                Lang.en = false;
                // tanıtımın izlerini temizle
                Ufuk.setMode(a, oldMode);
                Ufuk.setDay(a, oldDay);
                a.prefs.edit().putBoolean("audio_tour", oldTour).apply();
                if (a.navCtl != null) a.navCtl.stop();
                if (a.music != null) a.music.demo(null, null, false);
                RadioService.stop(a);
                if (a.climate != null) a.climate.last = oldClimate;
                if (a.ufukHome != null) a.ufukHome.invalidate();
                if (a.map != null) a.map.invalidate();
            }
        });
    }
}
