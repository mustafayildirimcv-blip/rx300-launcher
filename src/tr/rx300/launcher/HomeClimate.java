package tr.rx300.launcher;

import android.content.Intent;
import android.view.View;

/** Ana ekranın klima kısmı: CAN bağlantısı, alttaki ince klima çubuğu, buğu/cam makroları. */
final class HomeClimate {
    private final MainActivity a;
    private OemConsole.ModeView activeMode;

    HomeClimate(MainActivity a) {
        this.a = a;
    }

    /** Alttaki klima çubuğu. */
    View buildBar() {
        // eski büyük panel ekranda değil; klima durumu, yön/fan adımları (sesli komutlar) için nesne duruyor
        a.oem = new OemConsole(a);
        a.homeBar = new HomeClimateBar(a, new HomeClimateBar.Actions() {
            @Override
            public void send(int cmd) {
                if (a.climate == null || !a.climate.send(cmd, 0))
                    android.widget.Toast.makeText(a, "Komut gitmedi", android.widget.Toast.LENGTH_SHORT).show();
            }

            @Override
            public void powerOn() {
                a.oem.powerOnFan2();
            }

            @Override
            public void openClimate() {
                a.startActivity(new Intent(a, ClimateActivity.class));
                a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        });
        return a.homeBar;
    }

    /** CAN bağlantısını başlatır (buildBar'dan sonra). */
    void start() {
        a.climate = new Climate(a, new Climate.Listener() {
            @Override
            public void onClimate(Climate.State st) {
                a.oem.update(st);
                if (a.homeBar != null) a.homeBar.update(st);
                if (ClimateActivity.current != null) ClimateActivity.current.onClimate(st);
                if (st != null && st.valid && !st.power && !st.frontDefog && !st.rearDefog && activeMode != null && !a.macro.busy()) {
                    activeMode.setLit(false);
                    activeMode.setStatus(null);
                    activeMode = null;
                }
            }
        });
        a.oem.setClimate(a.climate);
        MainActivity.sharedClimate = a.climate;
        a.oem.roadInfo.setVisibility(View.INVISIBLE);
        a.oem.badge.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                a.alerts.radarDialog();
                return true;
            }
        });
        a.climate.start();
        a.macro = new ClimateMacro(a.climate);
        a.oem.setModeListener(new OemConsole.ModeListener() {
            @Override
            public void onMode(boolean defrost, OemConsole.ModeView v) {
                runMode(defrost ? ClimateMacro.DEFROST : ClimateMacro.DEFOG, v);
            }
        });
    }

    void stop() {
        if (a.climate != null) a.climate.stop();
    }

    /** Buğu / ön cam makrosu; aynı moda tekrar basılırsa her şey kapanır. */
    void runMode(ClimateMacro.Target t, final OemConsole.ModeView k) {
        if (activeMode == k) {
            activeMode = null;
            k.setStatus("kapanıyor…");
            a.macro.run(ClimateMacro.ALL_OFF, new ClimateMacro.Progress() {
                @Override
                public void onStatus(String text, boolean done) {
                    if (done) {
                        k.setLit(false);
                        k.setStatus(null);
                    }
                }
            });
            return;
        }
        if (activeMode != null) {
            activeMode.setLit(false);
            activeMode.setStatus(null);
        }
        activeMode = k;
        k.setLit(true);
        a.macro.run(t, new ClimateMacro.Progress() {
            @Override
            public void onStatus(String text, boolean done) {
                if (activeMode != k) return;
                k.setStatus(done ? null : "ayarlanıyor…");
            }
        });
    }
}
