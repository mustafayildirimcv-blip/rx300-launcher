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
    private boolean tunnelAuto;
    private long tunnelLastIn, tunnelSentAt;

    /** Tünele girince iç havaya geçer, çıktıktan 30 sn sonra dış havaya döner (sadece kendisi açtıysa). */
    private void tunnelMode(Drive d) {
        if (a.climate == null || a.macro == null || a.macro.busy()) return;
        Climate.State st = a.climate.last;
        if (st == null || !st.valid || !st.power) {
            tunnelAuto = false;
            return;
        }
        long now = System.currentTimeMillis();
        boolean in = d.road != null && d.road.tunnel && d.kmh > 15;
        if (tunnelAuto && !st.recirc && now - tunnelSentAt > 4000) {
            tunnelAuto = false; // sürücü elle dış havaya aldı
            return;
        }
        if (in) {
            tunnelLastIn = now;
            if (!tunnelAuto && !st.recirc && now - tunnelSentAt > 4000) {
                a.climate.send(Climate.RECIRC, 0);
                tunnelAuto = true;
                tunnelSentAt = now;
                android.util.Log.i("RXYOL", "tünel: iç hava açıldı");
            }
        } else if (tunnelAuto && now - tunnelLastIn > 30000) {
            if (st.recirc) a.climate.send(Climate.RECIRC, 0);
            tunnelAuto = false;
            tunnelSentAt = now;
            android.util.Log.i("RXYOL", "tünel: dış havaya dönüldü");
        }
    }

    /** Radar uyarısı (yalnız sesli; Drive radar verisini sadece uyarı açıkken doldurur). */
    private void radar(RoadIndex.Result r) {
        if (r == null) return;
        if (r.camDist >= 0) {
            if (lastCamWarned < 0 || r.camDist > lastCamWarned + 200) {
                // yeni radar: hemen bip + sesli uyarı
                beep();
                a.voice.say("Radar, " + (int) (Math.round(r.camDist / 50.0) * 50) + " metre" + (r.camLimit > 0 && r.camLimit < 255 ? ", sınır " + r.camLimit : ""));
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
