package tr.rx300.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.UiModeManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** MainActivity'den ayrıldı (davranış aynı). */
final class DriveAlerts {
    final MainActivity a;

    DriveAlerts(MainActivity a) {
        this.a = a;
    }

    // ---------------------------------------------------------------- yol, hız sınırı, radar
    private double lastCamWarned = -1;
    private int camStage;
    android.media.ToneGenerator tone;

    private boolean radarOn() {
        return a.prefs.getBoolean("radar", false);
    }

    final Drive.Listener driveL = new Drive.Listener() {
        @Override
        public void onDrive(Drive d) {
            showRoad(d.road, (int) Math.round(d.kmh));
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

    private void showRoad(RoadIndex.Result r, int kmh) {
        if (a.oem == null || a.oem.badge == null) return;
        if (r == null) {
            a.oem.badge.set(-1, false, false, kmh);
            a.oem.roadInfo.set("", "", OemConsole.DIM);
            return;
        }
        a.oem.badge.set(r.limit, r.estimated, r.conditional, kmh);
        String info = "";
        int col = OemConsole.DIM;
        if (r.camDist >= 0) {
            info = "RADAR " + (int) (Math.round(r.camDist / 10.0) * 10) + " m" + (r.camLimit > 0 && r.camLimit < 255 ? " · " + r.camLimit : "");
            col = RoadViews.AMBER;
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
        } else {
            lastCamWarned = -1;
            if (r.nextLimit > 0) {
                info = (int) (Math.round(r.nextDist / 50.0) * 50) + " m → " + (r.nextLimit == 255 ? "sınırsız" : String.valueOf(r.nextLimit));
                col = r.nextLimit < r.limit || r.limit == 255 ? RoadViews.AMBER : OemConsole.ACC;
            } else if (r.tunnel) {
                info = "TÜNEL";
            } else if (r.conditional) {
                info = "saatli sınır";
                col = RoadViews.AMBER;
            }
        }
        a.oem.roadInfo.set(r.label(), info, col);
    }

    private void beep() {
        try {
            if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 80);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 300);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }

    final Runnable blinkTick = new Runnable() {
        @Override
        public void run() {
            if (a.oem != null && a.oem.badge != null) a.oem.badge.tick();
            a.handler.postDelayed(this, 500);
        }
    };

    void radarDialog() {
        final boolean on = radarOn();
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Radar uyarısı")
                .setMessage("Sabit radarlar OpenStreetMap verisinden gelir ve eksik olabilir.\n\n"
                        + "Almanya'da sürüş sırasında radar uyarısı veren bir uygulamayı çalıştırmak StVO §23 (1c) ile yasaktır; "
                        + "para cezası ve ceza puanı riski sana aittir.\n\nŞu an: " + (on ? "AÇIK" : "KAPALI"))
                .setPositiveButton(on ? "Kapat" : "Aç", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        a.prefs.edit().putBoolean("radar", !on).apply();
                    }
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

}
