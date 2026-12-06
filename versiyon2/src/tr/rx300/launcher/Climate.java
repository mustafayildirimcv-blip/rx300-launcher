package tr.rx300.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;

/**
 * Ünitenin CAN servisinden klima durumunu dinler (sadece okuma).
 * Klima paketi: [6E, 01, len, b3..]. b3: güç/A-C/iç hava/AUTO/DUAL, b4: camlar,
 * b5: hava yönü + fan, b10/b11: sıcaklıklar (değer/2 °C), b18 üst 4 bit: en yüksek fan.
 */
final class Climate {

    static final class State {
        boolean valid, power, ac, auto, dual, recirc, frontDefog, rearDefog;
        boolean modeUp, modeFace, modeFeet;
        int fan, fanMax = 7;
        int tempL = -1, tempR = -1; // ham değer: 0=LO, 255=HI, 254=yok, diğer: °C*2
    }

    interface Listener {
        void onClimate(State s);
    }

    private static final String FEATURE = "com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature";
    private static final String MODEL_CB = "com.nwd.can.sdk.outer.adil.ICanRemoteModelCallback";
    private static final int ADD_AIR = 9, REMOVE_AIR = 10, WRITE_UART = 5;

    /** Fan kademe sayısı (bu araçta 5). */
    static final int FAN_MAX = 5;

    // Ünitenin klima komut kimlikleri (CAN servisinin dış arayüzü, paket tipi 0x27)
    static final int POWER = 1, AC = 2, AUTO = 4, FRONT_DEFOG = 5, REAR_DEFOG = 6, RECIRC = 7,
            DUAL = 9, MODE = 12, FAN_UP = 21,
            M_FACE = 40, M_FACE_FEET = 41, M_FEET = 42, M_FEET_DEF = 43, FAN_DOWN = 22, L_UP = 24, L_DOWN = 25, R_UP = 27, R_DOWN = 28;

    private final Context ctx;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private IBinder service;
    volatile State last;
    private boolean bound;

    private final Binder callback = new Binder() {
        {
            attachInterface(null, MODEL_CB);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) {
                if (reply != null) reply.writeString(MODEL_CB);
                return true;
            }
            try {
                data.enforceInterface(MODEL_CB);
                if (code == 1) {
                    final State s = parse(data.createByteArray());
                    if (s != null) {
                        last = s;
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                listener.onClimate(s);
                            }
                        });
                    }
                }
                if (reply != null) reply.writeNoException();
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
            return true;
        }
    };

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, IBinder b) {
            service = b;
            call(ADD_AIR);
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            service = null;
        }
    };

    Climate(Context c, Listener l) {
        ctx = c.getApplicationContext();
        listener = l;
    }

    void start() {
        if (bound) return;
        try {
            Intent i = new Intent("com.nwd.can.service.ACTION_CAN_SERVICE");
            i.setPackage("com.nwd.can.setting");
            bound = ctx.bindService(i, conn, Context.BIND_AUTO_CREATE);
        } catch (Throwable t) {
            bound = false;
        }
    }

    void stop() {
        if (service != null) call(REMOVE_AIR);
        if (bound) {
            try {
                ctx.unbindService(conn);
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
        }
        bound = false;
        service = null;
    }

    /** Ünitenin kendi klima düğmeleriyle aynı UART çerçevesi: 2E 71 02 tuş 01 → 100 ms → 2E 71 02 tuş 00. */
    static int keyFor(int cmd) {
        switch (cmd) {
            case POWER: return 0x0A;
            case AC: return 0x08;
            case AUTO: return 0x01;
            case FRONT_DEFOG: return 0x21;
            case REAR_DEFOG: return 0x05;
            case RECIRC: return 0x03;
            case DUAL: return 0x02;
            case MODE: return 0x09;
            // doğrudan hava yönü (CanAllInOne toyota_crown_12/xinchi: PARALLEL_WIND, PARALLEL_DOWN_WIND, DOWN_WIND, UP_DOWN_WIND)
            case M_FACE: return 0x22;
            case M_FACE_FEET: return 0x12;
            case M_FEET: return 0x23;
            case M_FEET_DEF: return 0x13;
            case FAN_UP: return 0x06;
            case FAN_DOWN: return 0x07;
            case L_UP: return 0x0C;
            case L_DOWN: return 0x0D;
            case R_UP: return 0x0E;
            case R_DOWN: return 0x0F;
        }
        return -1;
    }

    String lastError = "";

    private boolean write(int key, int val) {
        IBinder b = service;
        if (b == null) { lastError = "CAN servisine bağlı değil"; return false; }
        byte[] f = {(byte) 0x2E, (byte) 0x71, 2, (byte) key, (byte) val,
                (byte) (0xFF - ((0x71 + 2 + key + val) & 0xFF))};
        Parcel d = Parcel.obtain();
        Parcel r = Parcel.obtain();
        try {
            d.writeInterfaceToken(FEATURE);
            d.writeByteArray(f);
            b.transact(WRITE_UART, d, r, 0);
            r.readException();
            android.util.Log.i("RXCLIMA", "gönderildi tuş=" + key + " değer=" + val);
            return true;
        } catch (Throwable t) {
            lastError = String.valueOf(t);
            android.util.Log.e("RXCLIMA", "hata", t);
            return false;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    /** Arka planda bas-bırak gönderir. */
    boolean send(int cmd, int ignored) {
        final int key = keyFor(cmd);
        if (key < 0) return false;
        if (service == null) { lastError = "CAN servisine bağlı değil"; return false; }
        CAN_Q.execute(new Runnable() {
            @Override
            public void run() {
                if (write(key, 1)) {
                    try { Thread.sleep(100); } catch (InterruptedException ignored2) { RxLog.w(ignored2); }
                    write(key, 0);
                }
            }
        });
        return true;
    }

    /** Klima komutları tek, sıralı bir iş parçacığında: her tuş basışı için yeni Thread açılmaz, bas-bırak çiftleri karışmaz. */
    private static final java.util.concurrent.ExecutorService CAN_Q = java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            return new Thread(r, "rx-klima");
        }
    });

    private void call(int code) {
        if (service == null) return;
        Parcel d = Parcel.obtain();
        Parcel r = Parcel.obtain();
        try {
            d.writeInterfaceToken(FEATURE);
            d.writeStrongBinder(callback);
            service.transact(code, d, r, 0);
            r.readException();
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    static State parse(byte[] p) {
        if (p == null || p.length < 12 || (p[0] & 0xFF) != 0x6E || p[1] != 1) return null;
        State s = new State();
        int b3 = p[3] & 0xFF, b4 = p[4] & 0xFF, b5 = p[5] & 0xFF;
        s.valid = true;
        s.power = (b3 & 0x80) != 0;
        s.ac = (b3 & 0x40) != 0;
        s.recirc = (b3 & 0x10) != 0;
        s.auto = (b3 & 0x04) != 0;
        s.dual = (b3 & 0x01) != 0;
        s.frontDefog = (b4 & 0x80) != 0;
        s.rearDefog = (b4 & 0x40) != 0;
        s.modeUp = (b5 & 0x80) != 0;
        s.modeFace = (b5 & 0x40) != 0;
        s.modeFeet = (b5 & 0x20) != 0;
        s.fan = b5 & 0x0F;
        s.tempL = p[10] & 0xFF;
        s.tempR = p[11] & 0xFF;
        if (p.length > 18) {
            int mx = (p[18] & 0xFF) >> 4;
            if (mx > 0) s.fanMax = mx;
        }
        return s;
    }

    static String temp(int raw) {
        if (raw < 0 || raw == 0xFE) return "--";
        if (raw == 0) return "LO";
        if (raw == 0xFF) return "HI";
        int whole = raw / 2;
        return (raw % 2 == 0) ? whole + "°" : whole + ",5°";
    }

}
