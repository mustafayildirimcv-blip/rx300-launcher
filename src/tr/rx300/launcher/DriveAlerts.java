package tr.rx300.launcher;

/** MainActivity'den ayrıldı (davranış aynı). */
final class DriveAlerts {
    final MainActivity a;

    DriveAlerts(MainActivity a) {
        this.a = a;
    }

    // ---------------------------------------------------------------- radar
    private double lastCamWarned = -1;
    private long nextBeepAt;
    android.media.ToneGenerator tone;

    final Drive.Listener driveL = new Drive.Listener() {
        @Override
        public void onDrive(Drive d) {
            radar(d.road, d.kmh);
            tunnelMode(d);
            audioTour(d);
        }
    };

    // ---------------------------------------------------------------- tünel modu
    private final TunnelMode tunnel = new TunnelMode();
    private final AudioTour audioTour = new AudioTour();

    /** Göl, şato, manastır ve geçitlerin yakınından geçerken radyoyu kısıp kısa bilgi verir. */
    private void audioTour(Drive d) {
        if (!a.prefs.getBoolean("audio_tour", false)) return;
        if (d.loc == null || Speech.get(a).busy()) return;
        String msg = audioTour.check(
                System.currentTimeMillis(),
                d.loc.getLatitude(),
                d.loc.getLongitude(),
                d.loc.getBearing(),
                d.loc.hasBearing(),
                d.kmh
        );
        if (msg == null) return;
        if (a.ufukHome != null && !Demo.running) a.ufukHome.note("REHBER", msg, 7000);
        RadioService.duck(true);
        final Runnable restore = new Runnable() {
            @Override public void run() { RadioService.duck(false); }
        };
        a.handler.postDelayed(restore, 6000);
        Speech.get(a).say(msg, false, new Speech.Done() {
            @Override public void run(boolean completed) {
                a.handler.removeCallbacks(restore);
                RadioService.duck(false);
            }
        });
    }

    /** Tünele girince iç hava, çıktıktan 30 sn sonra dış hava (karar: TunnelMode). */
    private void tunnelMode(Drive d) {
        if (a.climate == null || a.macro == null || a.macro.busy()) return;
        Climate.State st = a.climate.last;
        if (st == null || !st.valid) return;
        boolean in = d.road != null && d.road.tunnel && d.kmh > 15;
        String before = tunnel.last;
        if (tunnel.step(System.currentTimeMillis(), in, st.power, st.recirc)) {
            a.climate.send(Climate.RECIRC, 0);
            if (a.ufukHome != null && !Demo.running) a.ufukHome.note("TÜNEL", in ? "İç hava açıldı" : "Tünel bitti · dış havaya dönüldü", 4000);
        }
        if (!tunnel.last.equals(before)) android.util.Log.i("RXYOL", "tünel: " + tunnel.last);
    }

    /**
     * Radar uyarısı (yalnız sesli; Drive radar verisini sadece uyarı açıkken doldurur).
     * Kademeli sıklaşan bip aralıkları:
     *  - 350–500 m: 2500 ms
     *  - 200–350 m: 1400 ms
     *  - 100–200 m:  750 ms
     *  - < 100 m  :  350 ms
     */
    private void radar(RoadIndex.Result r, double kmh) {
        if (r == null || r.camDist < 0) {
            lastCamWarned = -1;
            nextBeepAt = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (lastCamWarned < 0 || r.camDist > lastCamWarned + 200) {
            // yeni radar: hemen bip + 350 ms sonra sesli uyarı; kademeli bipler sesli anons sonrası başlar
            beep(android.media.ToneGenerator.TONE_PROP_BEEP2, 240);
            final String msg = "Radar, " + (int) (Math.round(r.camDist / 50.0) * 50) + " metre"
                    + (r.camLimit > 0 && r.camLimit < 255 ? ", sınır " + r.camLimit : "");
            a.handler.postDelayed(new Runnable() {
                @Override public void run() {
                    a.voice.say(msg);
                }
            }, 350);
            nextBeepAt = now + 3500;
        } else if (kmh >= 5 && now >= nextBeepAt && !Speech.get(a).busy()) {
            long interval = radarIntervalMs(r.camDist);
            if (interval > 0) {
                int t = r.camDist < 200 ? android.media.ToneGenerator.TONE_PROP_BEEP2
                        : android.media.ToneGenerator.TONE_PROP_BEEP;
                beep(t, r.camDist < 100 ? 120 : 140);
                nextBeepAt = now + interval;
            }
        }
        lastCamWarned = r.camDist;
    }

    static long radarIntervalMs(double distM) {
        if (distM < 100) return 350;
        if (distM < 200) return 750;
        if (distM < 350) return 1400;
        if (distM <= 500) return 2500;
        return 0;
    }

    private void beep(int toneType, int durationMs) {
        try {
            if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 80);
            tone.startTone(toneType, durationMs);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }



}
