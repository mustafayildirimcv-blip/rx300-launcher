package tr.rx300.launcher;

import android.content.Intent;
import android.view.View;

/** Ana ekranın klima kısmı: CAN bağlantısı, alttaki ince klima çubuğu, buğu/cam makroları. */
final class HomeClimate {
    private final MainActivity a;
    private ClimateMacro.Target activeMode;   // çalışan buğu/cam makrosu (yoksa null)

    HomeClimate(MainActivity a) {
        this.a = a;
    }

    /** Alttaki klima çubuğu. */
    View buildBar() {
        a.ctl = new ClimateCtl(a);
        a.homeBar = new HomeClimateBar(a, new HomeClimateBar.Actions() {
            @Override
            public void send(int cmd) {
                if (a.climate == null || !a.climate.send(cmd, 0))
                    android.widget.Toast.makeText(a, "Komut gitmedi", android.widget.Toast.LENGTH_SHORT).show();
            }

            @Override
            public void powerOn() {
                a.ctl.powerOnFan2();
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
                a.ctl.update(st);
                if (a.homeBar != null) a.homeBar.update(st);
                a.invalidateExtremeHud();
                if (ClimateActivity.current != null) ClimateActivity.current.onClimate(st);
                if (st != null && st.valid && !st.power && !st.frontDefog && !st.rearDefog && activeMode != null && !a.macro.busy())
                    activeMode = null;
            }
        });
        a.ctl.setClimate(a.climate);
        MainActivity.sharedClimate = a.climate;
        a.climate.start();
        a.macro = new ClimateMacro(a.climate);
    }

    void stop() {
        if (a.climate != null) a.climate.stop();
    }

    /** Buğu / ön cam makrosu; aynı mod tekrar istenirse her şey kapanır. */
    void runMode(ClimateMacro.Target t) {
        if (activeMode == t) {
            activeMode = null;
            a.macro.run(ClimateMacro.ALL_OFF, null);
            return;
        }
        activeMode = t;
        a.macro.run(t, null);
    }
}
