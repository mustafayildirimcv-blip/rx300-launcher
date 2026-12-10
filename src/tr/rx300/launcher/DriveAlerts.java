package tr.rx300.launcher;

/** MainActivity'den ayrıldı (davranış aynı). */
final class DriveAlerts {
    final MainActivity a;

    DriveAlerts(MainActivity a) {
        this.a = a;
    }

    // ---------------------------------------------------------------- radar
    private double lastCamWarned = -1;
    private int camStage;
    android.media.ToneGenerator tone;

    final Drive.Listener driveL = new Drive.Listener() {
        @Override
        public void onDrive(Drive d) {
            radar(d.road);
            tunnelMode(d);
        }
    };

    // ---------------------------------------------------------------- tünel modu
    private final TunnelMode tunnel = new TunnelMode();

    /** Tünele girince iç hava, çıktıktan 30 sn sonra dış hava (karar: TunnelMode). */
    private void tunnelMode(Drive d) {
        if (a.climate == null || a.macro == null || a.macro.busy()) return;
        Climate.State st = a.climate.last;
        if (st == null || !st.valid) return;
        boolean in = d.road != null && d.road.tunnel && d.kmh > 15;
        String before = tunnel.last;
        if (tunnel.step(System.currentTimeMillis(), in, st.power, st.recirc)) a.climate.send(Climate.RECIRC, 0);
        if (!tunnel.last.equals(before)) android.util.Log.i("RXYOL", "tünel: " + tunnel.last);
    }

    /** Radar uyarısı (yalnız sesli; Drive radar verisini sadece uyarı açıkken doldurur). */
    private void radar(RoadIndex.Result r) {
        if (r == null) return;
        if (r.camDist >= 0) {
            if (lastCamWarned < 0 || r.camDist > lastCamWarned + 200) {
                // yeni radar: hemen bip + ardından sesli uyarı (çakışmasın diye 350 ms gecikmeli)
                beep();
                final String msg = "Radar, " + (int) (Math.round(r.camDist / 50.0) * 50) + " metre"
                        + (r.camLimit > 0 && r.camLimit < 255 ? ", sınır " + r.camLimit : "");
                a.handler.postDelayed(new Runnable() {
                    @Override public void run() {
                        a.voice.say(msg);
                    }
                }, 350);
                camStage = 1;
            } else if (camStage == 1 && r.camDist < 300) {
                beep();
                a.handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        beep();
                    }
                }, 400);
                camStage = 2;
            }
            lastCamWarned = r.camDist;
        } else lastCamWarned = -1;
    }

    private void beep() {
        try {
            if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 80);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 300);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }



}
