package tr.rx300.launcher;

import android.content.Intent;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Tanıtım modu: uygulama kendi kendini gösterir (ekran kaydı için). Araç, CAN ve Bluetooth olmadan da
 * çalışır: konum, klima durumu ve çalan şarkı taklit edilir; komutlar gerçekten gönderilmez.
 * Başlatma: adb shell am start -n tr.rx300.launcher/.MainActivity --ez demo true
 * Akış ≈ 105 sn: açılış · ana ekran · menü · renk paletleri · sesli komut · rota ve sürüş · gece rengi ·
 * klima sayfası (yönler, sıcaklık, fan, kapat/aç) · gösterge · radyo · park · Nereye · son.
 */
final class Demo {
    private final MainActivity a;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Climate.State cs = new Climate.State();
    private boolean driving;
    private double[] lat, lon;
    private int idx;
    private double kmh = 0, posM;
    private double[] cum;

    static boolean running;

    private Demo(MainActivity a) {
        this.a = a;
    }

    // başlangıç ve hedef (varsayılan: Marienplatz → Olympiapark). Adresler komut satırından verilebilir,
    // koda yazılmaz: --es demo_from "Sokak 1, Şehir" --es demo_to "Sokak 2, Şehir"
    private double startLa = 48.13743, startLo = 11.57549, destLa = 48.17310, destLo = 11.54660;
    private String destName = "Olympiapark";

    static void start(MainActivity a) {
        start(a, null, null);
    }

    static void start(final MainActivity a, final String from, final String to) {
        if (running) return;
        running = true;
        final Demo d = new Demo(a);
        if (from == null && to == null) {
            d.run();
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
                            android.widget.Toast.makeText(a, "Tanıtım: adres bulunamadı, varsayılan rota", android.widget.Toast.LENGTH_LONG).show();
                        d.run();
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
            if (lat == null) {
                NavSession s = a.navCtl != null ? a.navCtl.session : null;
                if (s != null && s.plan != null && s.plan.lat != null && s.plan.lat.length > 1) {
                    lat = s.plan.lat;
                    lon = s.plan.lon;
                    cum = s.plan.cum;
                    idx = 0;
                    posM = 0;
                }
                h.postDelayed(this, 300);
                return;
            }
            // hız: kalkışta artar, 48 km/sa civarında dolaşır
            kmh = Math.min(48 + 6 * Math.sin(SystemClock.uptimeMillis() / 4000.0), kmh + 3.5);
            posM += kmh / 3.6 * 0.4 * 4;     // zaman hızlandırılmış: 30 sn'de ≈1,6 km, birkaç dönüş görünsün
            while (idx < cum.length - 2 && cum[idx + 1] < posM) idx++;
            if (idx >= cum.length - 2) {
                driving = false;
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

    // ---------------------------------------------------------------- akış
    private void run() {
        // başlangıç durumu: klima açık, AUTO, yüz+ayak; şarkı çalıyor; gündüz Buz
        cs.power = true;
        cs.auto = true;
        cs.ac = true;
        cs.modeFace = true;
        cs.modeFeet = true;
        cs.fan = 3;
        cs.tempL = 43;
        cs.tempR = 45;
        // kullanıcının ayarları: tanıtım bitince geri yüklenir
        final int oldMode = Ufuk.mode(a), oldDay = Ufuk.dayIndex(a);
        final Climate.State oldClimate = a.climate != null ? a.climate.last : null;
        Ufuk.setMode(a, Ufuk.DAY_MODE);
        Ufuk.setDay(a, 0);
        at(0.5, new Runnable() {
            public void run() {
                climate();
                loc(startLa, startLo, 0, -1);
                if (a.music != null) a.music.demo("Gülpembe", "Barış Manço", true);
            }
        });
        // menü
        at(8, new Runnable() {
            public void run() {
                if (a.ufukHome != null) a.ufukHome.setPage(UfukHome.PAGE_MENU);
            }
        });
        at(11.5, new Runnable() {
            public void run() {
                if (a.ufukHome != null) a.ufukHome.setPage(UfukHome.PAGE_HOME);
            }
        });
        // renk paletleri
        at(12.5, new Runnable() {
            public void run() {
                if (a.ufukHome != null) a.ufukHome.setPage(UfukHome.PAGE_PALETTE);
            }
        });
        for (int i = 1; i <= 5; i++) {
            final int k = i % 5;
            at(13.5 + i * 1.4, new Runnable() {
                public void run() {
                    Ufuk.setDay(a, k);
                    if (a.ufukHome != null) a.ufukHome.invalidate();
                    if (a.map != null) a.map.invalidate();
                }
            });
        }
        at(21.5, new Runnable() {
            public void run() {
                if (a.ufukHome != null) a.ufukHome.setPage(UfukHome.PAGE_HOME);
            }
        });
        // sesli komut
        at(23, new Runnable() {
            public void run() {
                if (a.voice.mic == null) a.voice.mic = new MicOverlay(a);
                a.voice.mic.show("Dinliyorum…");
                a.voice.mic.demoLevel(true);
            }
        });
        at(25.5, new Runnable() {
            public void run() {
                a.voice.mic.demoLevel(false);
                a.voice.mic.heard(destName + " git");
            }
        });
        at(26.8, new Runnable() {
            public void run() {
                a.voice.mic.result("Rota hesaplanıyor", true);
                a.nav.navigateTo(String.format(java.util.Locale.US, "%.6f,%.6f", destLa, destLo), destName);
            }
        });
        // sürüş
        at(28.5, new Runnable() {
            public void run() {
                driving = true;
                h.post(drive);
            }
        });
        // gece rengi, sonra otomatik
        at(44, new Runnable() {
            public void run() {
                Ufuk.setMode(a, Ufuk.NIGHT_MODE);
                if (a.ufukHome != null) a.ufukHome.invalidate();
            }
        });
        at(54, new Runnable() {
            public void run() {
                Ufuk.setMode(a, Ufuk.DAY_MODE);
                if (a.ufukHome != null) a.ufukHome.invalidate();
            }
        });
        // klima sayfası
        at(58, new Runnable() {
            public void run() {
                open(ClimateActivity.class);
            }
        });
        final boolean[][] modes = {{true, false, false}, {true, true, false}, {false, true, false}, {false, true, true}, {true, true, false}};
        for (int i = 0; i < modes.length; i++) {
            final boolean[] m = modes[i];
            at(60 + i * 1.6, new Runnable() {
                public void run() {
                    cs.modeFace = m[0];
                    cs.modeFeet = m[1];
                    cs.modeUp = m[2];
                    climate();
                }
            });
        }
        for (int i = 0; i < 4; i++) {
            at(68.5 + i * 0.5, new Runnable() {
                public void run() {
                    cs.tempL = Math.min(56, cs.tempL + 1);
                    climate();
                }
            });
        }
        for (int i = 0; i < 2; i++) {
            at(71 + i * 0.7, new Runnable() {
                public void run() {
                    cs.fan = Math.min(5, cs.fan + 1);
                    climate();
                }
            });
        }
        at(73.5, new Runnable() {
            public void run() {
                cs.power = false;
                climate();
            }
        });
        at(76, new Runnable() {
            public void run() {
                cs.power = true;
                cs.fan = 2;
                climate();
            }
        });
        // gösterge
        at(79, new Runnable() {
            public void run() {
                home();
                open(SpeedActivity.class);
            }
        });
        // radyo
        at(86, new Runnable() {
            public void run() {
                home();
                open(RadioActivity.class);
            }
        });
        // park
        at(93, new Runnable() {
            public void run() {
                home();
                open(ParkActivity.class);
            }
        });
        // Nereye
        at(99, new Runnable() {
            public void run() {
                home();
                open(NereyeActivity.class);
            }
        });
        // son: ana ekran
        at(104, new Runnable() {
            public void run() {
                home();
            }
        });
        at(110, new Runnable() {
            public void run() {
                driving = false;
                running = false;
                // tanıtımın izlerini temizle: renk ayarı, taklit rota, şarkı ve klima durumu
                Ufuk.setMode(a, oldMode);
                Ufuk.setDay(a, oldDay);
                if (a.navCtl != null) a.navCtl.stop();
                if (a.music != null) a.music.demo(null, null, false);
                if (a.climate != null) a.climate.last = oldClimate;
                if (a.ufukHome != null) a.ufukHome.invalidate();
                if (a.map != null) a.map.invalidate();
            }
        });
    }
}
