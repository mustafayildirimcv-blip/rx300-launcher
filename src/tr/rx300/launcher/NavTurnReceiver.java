package tr.rx300.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.SystemClock;

/** Navit'in dönüş yayınını dinler ve NavTurn'e verir; saat ve yolculuk sayacını bağlar. */
final class NavTurnReceiver {
    private static boolean registered;

    private NavTurnReceiver() {
    }

    static synchronized void init(Context c) {
        if (registered) return;
        registered = true;
        final Context app = c.getApplicationContext();
        NavTurn.clock = new NavTurn.Clock() {
            @Override
            public long ms() {
                return SystemClock.elapsedRealtime();
            }
        };
        NavTurn.odometer = new NavTurn.Odometer() {
            @Override
            public double meters() {
                return Drive.get(app).tripDist;
            }
        };
        app.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent i) {
                String d = i.getStringExtra("d");
                if (d != null) NavTurn.parse(d);
            }
        }, new IntentFilter(NavTurn.ACTION));
    }
}
