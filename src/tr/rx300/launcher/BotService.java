package tr.rx300.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Telegram botu arka planda (uygulama küçültüldüğünde) ağ kesintisine uğramasın diye
 * yalnızca bot token kayıtlıyken çalışan hafif ön-plan servisi.
 */
public class BotService extends Service {
    private static volatile boolean active;

    static void ensure(Context c) {
        if (active) return;
        try {
            Intent i = new Intent(c, BotService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
            active = true;
        } catch (Throwable t) {
            active = false;
            android.util.Log.w("RXTG", "BotService.ensure err: " + t);
        }
    }

    static void stop(Context c) {
        if (!active) return;
        active = false;
        try {
            c.stopService(new Intent(c, BotService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String chId = "rx300_bot";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(chId) == null) {
                nm.createNotificationChannel(new NotificationChannel(chId, "Telegram Bot", NotificationManager.IMPORTANCE_MIN));
            }
            Notification n = new Notification.Builder(this, chId)
                    .setContentTitle("RX300 Telegram Bot")
                    .setContentText("Komutlar dinleniyor")
                    .setSmallIcon(android.R.drawable.ic_menu_send)
                    .build();
            startForeground(89, n);
        }
        String tok = getSharedPreferences("rx", MODE_PRIVATE).getString("tg_bot_token", "").trim();
        if (!tok.isEmpty()) SendToCar.get(this).start();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        active = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
