package tr.rx300.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Typeface;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.HashSet;
import java.util.Set;

/**
 * CAN tanı ekranı: ünitenin CAN servisine bağlanır, gelen tüm paketleri
 * ham (hex) olarak ekranda gösterir ve dosyaya yazar. Araca hiçbir komut göndermez.
 */
public class CanProbeActivity extends Activity {

    static final String FEATURE = "com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature";
    static final String MODEL_CB = "com.nwd.can.sdk.outer.adil.ICanRemoteModelCallback";
    static final String OUTER_CB = "com.nwd.can.sdk.outer.adil.ICanRemote4OuterCallback";

    // add-kodu -> ad (remove-kodu = add + 1)
    static final int[] ADD_CODES = {9, 11, 13, 15, 17, 19, 21, 23, 25, 27};
    static final String[] NAMES = {"KLIMA", "KAPI", "DIREKSIYON", "RADAR", "ARAC", "SES", "KAMERA", "VERI", "AYAR", "CANARAC"};
    static final int OUTER_ADD = 3;

    private IBinder service;
    private final Map<Integer, Binder> callbacks = new LinkedHashMap<Integer, Binder>();
    private Binder outerCb;
    private TextView status, values, log;
    private final Map<String, String> latest = new TreeMap<String, String>();
    private final Map<String, String> first = new LinkedHashMap<String, String>();
    private final Set<String> changed = new HashSet<String>();
    private final StringBuilder shown = new StringBuilder();
    private final Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
    private FileWriter out;
    private final Handler ui = new Handler();
    private final SimpleDateFormat ts = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(MainActivity.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(28), dp(16), dp(28), dp(16));
        TextView title = new TextView(this);
        title.setText("CAN tanı (sadece okuma)");
        title.setTextColor(MainActivity.GOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        col.addView(title);
        status = new TextView(this);
        status.setTextColor(MainActivity.TEXT);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        status.setTypeface(Typeface.MONOSPACE);
        status.setPadding(0, dp(8), 0, dp(8));
        col.addView(status);
        values = new TextView(this);
        values.setTextColor(MainActivity.TEXT);
        values.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        values.setTypeface(Typeface.MONOSPACE);
        values.setPadding(0, 0, 0, dp(12));
        col.addView(values);
        TextView rawTitle = new TextView(this);
        rawTitle.setText("Ham paketler");
        rawTitle.setTextColor(MainActivity.GOLD_DIM);
        rawTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        col.addView(rawTitle);
        log = new TextView(this);
        log.setTextColor(0xFFB8AE96);
        log.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        log.setTypeface(Typeface.MONOSPACE);
        col.addView(log);
        ScrollView sv = new ScrollView(this);
        sv.setBackground(MainActivity.background(this));
        sv.addView(col);
        setContentView(sv);

        try {
            File f = new File(getExternalFilesDir(null), "can_dump.txt");
            out = new FileWriter(f, true);
            write("=== oturum " + new Date() + " -> " + f.getAbsolutePath());
        } catch (Throwable t) {
            setStatus("Dosya açılamadı: " + t);
        }

        Intent i = new Intent("com.nwd.can.service.ACTION_CAN_SERVICE");
        i.setPackage("com.nwd.can.setting");
        boolean ok;
        try {
            ok = bindService(i, conn, Context.BIND_AUTO_CREATE);
        } catch (Throwable t) {
            ok = false;
            write("bind hata: " + t);
        }
        setStatus(ok ? "Servise bağlanılıyor..." : "Servise bağlanılamadı");
    }

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, IBinder b) {
            service = b;
            String desc = "?";
            try {
                desc = b.getInterfaceDescriptor();
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
            write("bağlandı: " + n + " arayüz=" + desc);
            for (int k = 0; k < ADD_CODES.length; k++) {
                Binder cb = new Probe(NAMES[k], MODEL_CB);
                callbacks.put(ADD_CODES[k], cb);
                register(ADD_CODES[k], cb, NAMES[k]);
            }
            outerCb = new Probe("HAM", OUTER_CB);
            register(OUTER_ADD, outerCb, "HAM");
            refresh();
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            service = null;
            write("bağlantı koptu");
            refresh();
        }
    };

    private void register(int code, Binder cb, String name) {
        Parcel d = Parcel.obtain();
        Parcel r = Parcel.obtain();
        try {
            d.writeInterfaceToken(FEATURE);
            d.writeStrongBinder(cb);
            service.transact(code, d, r, 0);
            r.readException();
            write("kayıt OK: " + name + " (kod " + code + ")");
        } catch (Throwable t) {
            write("kayıt HATA: " + name + " (kod " + code + "): " + t);
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    private void unregister(int code, Binder cb) {
        if (service == null) return;
        Parcel d = Parcel.obtain();
        Parcel r = Parcel.obtain();
        try {
            d.writeInterfaceToken(FEATURE);
            d.writeStrongBinder(cb);
            service.transact(code, d, r, 0);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    /** Gelen her çağrıyı ham olarak kaydeden geri çağırma nesnesi. */
    private class Probe extends Binder {
        final String name;
        final String descriptor;

        Probe(String name, String descriptor) {
            this.name = name;
            this.descriptor = descriptor;
            attachInterface(null, descriptor);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) {
                if (reply != null) reply.writeString(descriptor);
                return true;
            }
            String body;
            try {
                data.enforceInterface(descriptor);
                int start = data.dataPosition();
                if (code == 1 || descriptor.equals(OUTER_CB)) {
                    byte[] a = data.createByteArray();
                    body = "bytes[" + (a == null ? 0 : a.length) + "] " + hex(a, 0, a == null ? 0 : a.length);
                    absorb(a);
                } else {
                    int len = data.dataSize() - start;
                    byte[] all = data.marshall();
                    body = "parcel[" + len + "] " + hex(all, start, Math.min(all.length, start + 600));
                }
            } catch (Throwable t) {
                body = "çözülemedi: " + t;
            }
            final String line = name + " k" + code + " " + body;
            Integer c = counts.get(name);
            counts.put(name, c == null ? 1 : c + 1);
            write(line);
            ui.post(new Runnable() {
                @Override
                public void run() {
                    refresh();
                }
            });
            try {
                if (reply != null) reply.writeNoException();
            } catch (Throwable ignored) {
                RxLog.w(ignored);
            }
            return true;
        }
    }

    private void absorb(byte[] a) {
        Map<String, String> m;
        try {
            m = CanDecoder.decode(a);
        } catch (Throwable t) {
            m = null;
        }
        if (m == null) return;
        synchronized (latest) {
            for (Map.Entry<String, String> e : m.entrySet()) {
                String k = e.getKey(), v = e.getValue();
                if (!first.containsKey(k)) first.put(k, v);
                else if (!v.equals(first.get(k))) changed.add(k);
                latest.put(k, v);
            }
        }
        saveValues();
    }

    private String valuesText() {
        StringBuilder sb = new StringBuilder();
        synchronized (latest) {
            if (latest.isEmpty()) return "Çözülmüş değer yok (henüz klima/kapı/araç paketi gelmedi)";
            String group = "";
            for (Map.Entry<String, String> e : latest.entrySet()) {
                String k = e.getKey();
                int slash = k.indexOf('/');
                String g = slash > 0 ? k.substring(0, slash) : "";
                if (!g.equals(group)) {
                    sb.append(sb.length() > 0 ? "\n" : "").append("■ ").append(g.toUpperCase(new Locale("tr"))).append('\n');
                    group = g;
                }
                sb.append(changed.contains(k) ? " * " : "   ").append(slash > 0 ? k.substring(slash + 1) : k)
                        .append(": ").append(e.getValue()).append('\n');
            }
        }
        sb.append("\n* = test sırasında değişti (gerçek veri)");
        return sb.toString();
    }

    private void saveValues() {
        try {
            File f = new File(getExternalFilesDir(null), "can_degerler.txt");
            FileWriter w = new FileWriter(f, false);
            w.write(new Date() + "\n" + valuesText() + "\n");
            w.close();
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }

    static String hex(byte[] a, int from, int to) {
        if (a == null) return "null";
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to && i < a.length; i++) {
            int v = a[i] & 0xFF;
            sb.append(Character.forDigit(v >> 4, 16)).append(Character.forDigit(v & 15, 16));
            if (((i - from) & 3) == 3) sb.append(' ');
        }
        return sb.toString();
    }

    private synchronized void write(String s) {
        String line = ts.format(new Date()) + " " + s;
        try {
            if (out != null) {
                out.write(line + "\n");
                out.flush();
            }
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        shown.insert(0, line + "\n");
        if (shown.length() > 12000) shown.setLength(12000);
    }

    private void setStatus(String s) {
        status.setText(s);
    }

    private void refresh() {
        StringBuilder sb = new StringBuilder();
        sb.append(service != null ? "Servis: BAĞLI\n" : "Servis: bağlı değil\n");
        sb.append("Gelen paketler:");
        if (counts.isEmpty()) sb.append(" henüz yok");
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            sb.append("  ").append(e.getKey()).append('=').append(e.getValue());
        }
        status.setText(sb.toString());
        values.setText(valuesText());
        synchronized (this) {
            log.setText(shown.toString());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        for (Map.Entry<Integer, Binder> e : callbacks.entrySet()) unregister(e.getKey() + 1, e.getValue());
        if (outerCb != null) unregister(OUTER_ADD + 1, outerCb);
        try {
            unbindService(conn);
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        try {
            if (out != null) out.close();
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
    }
}
