package tr.rx300.launcher;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.Window;

/**
 * Uygulama içi ölçüm altyapısı (Performans sayfası ve perf_rapor.txt için):
 * - kare süreleri ve takılma (her ekran için, FrameMetrics; kare başına nesne üretmez)
 * - CPU yüzdesi, Java/native bellek, toplam bellek (PSS), iş parçacığı ve GC sayısı: 10 sn'de bir, son 1 saat
 * - açılış süreleri (Perf.mark), çökmeler (dosyaya), ana iş parçacığı ihlalleri (StrictMode, isteğe bağlı)
 * Ölçüm düşük öncelikli tek bir iş parçacığında yapılır.
 */
final class PerfMonitor {
    private static PerfMonitor inst;

    static synchronized PerfMonitor get(android.content.Context c) {
        if (inst == null) inst = new PerfMonitor(c.getApplicationContext());
        return inst;
    }

    static PerfMonitor peek() {
        return inst;
    }

    private final android.content.Context ctx;
    private final HandlerThread th = new HandlerThread("perf", android.os.Process.THREAD_PRIORITY_BACKGROUND);
    final Handler h;

    // ---- kare süreleri (ekran adı -> sayaçlar)
    static final class Frames {
        long frames, jank, slow, frozen;   // >16,7 ms, >33 ms, >700 ms
        long totalNs, worstNs;
        /**
         * Takılan karelerde zamanın nereye gittiği (toplam ns): 0 bekleme (ana iş parçacığı başka işle meşgul),
         * 1 dokunma+animasyon, 2 ölçü/yerleşim, 3 çizim kaydı, 4 eşitleme (bitmap yükleme), 5 GPU komutları+takas.
         */
        final long[] phaseNs = new long[6];
    }

    final java.util.LinkedHashMap<String, Frames> frames = new java.util.LinkedHashMap<>();

    // ---- örnekler
    static final class Sample {
        long t;            // açılıştan bu yana ms
        float cpu;         // % (tek çekirdek = 100)
        int javaKb, nativeKb, pssKb, threads;
        long gc;
    }

    final java.util.ArrayDeque<Sample> samples = new java.util.ArrayDeque<>();
    private long lastCpuTicks = -1, lastCpuAt;
    final long processStart = android.os.Process.getStartUptimeMillis();

    // ---- açılış süreleri
    final java.util.LinkedHashMap<String, Long> marks = new java.util.LinkedHashMap<>();

    // ---- ana iş parçacığı ihlalleri
    volatile int violations;
    final java.util.LinkedHashMap<String, Integer> violationKinds = new java.util.LinkedHashMap<>();

    private PerfMonitor(android.content.Context c) {
        ctx = c;
        th.start();
        h = new Handler(th.getLooper());
    }

    /** MainActivity.onCreate'te bir kez. */
    void start(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity a, Bundle b) {
                watch(a);
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityResumed(Activity a) {
            }

            @Override
            public void onActivityPaused(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        });
        h.post(sampler);
        if (ctx.getSharedPreferences("rx", 0).getBoolean("strict", false)) strictOn();
        installCrashLog();
    }

    /** Ekranın kare sürelerini say (ölçüm iş parçacığında). */
    void watch(Activity a) {
        final String name = a.getClass().getSimpleName().replace("Activity", "");
        final Frames f;
        synchronized (frames) {
            Frames x = frames.get(name);
            if (x == null) {
                x = new Frames();
                frames.put(name, x);
            }
            f = x;
        }
        try {
            a.getWindow().addOnFrameMetricsAvailableListener(new Window.OnFrameMetricsAvailableListener() {
                @Override
                public void onFrameMetricsAvailable(Window w, FrameMetrics m, int dropped) {
                    if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1) return;
                    long ns = m.getMetric(FrameMetrics.TOTAL_DURATION);
                    synchronized (f) {
                        f.frames += 1 + dropped;
                        f.totalNs += ns;
                        if (ns > f.worstNs) f.worstNs = ns;
                        if (ns > 16_700_000L) {
                            f.jank++;
                            long[] ph = f.phaseNs;
                            ph[0] += m.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION);
                            ph[1] += m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) + m.getMetric(FrameMetrics.ANIMATION_DURATION);
                            ph[2] += m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION);
                            ph[3] += m.getMetric(FrameMetrics.DRAW_DURATION);
                            ph[4] += m.getMetric(FrameMetrics.SYNC_DURATION);
                            ph[5] += m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) + m.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION);
                        }
                        if (ns > 33_400_000L) f.slow++;
                        if (ns > 700_000_000L) f.frozen++;
                    }
                }
            }, h);
        } catch (Throwable t) {
            RxLog.w(t);
        }
    }

    void mark(String what, long ms) {
        synchronized (marks) {
            if (!marks.containsKey(what) || what.startsWith("rota")) marks.put(what, ms);
        }
    }

    private int tick;

    private final Runnable sampler = new Runnable() {
        @Override
        public void run() {
            try {
                Sample s = new Sample();
                s.t = SystemClock.uptimeMillis() - processStart;
                long ticks = cpuTicks();
                long now = SystemClock.elapsedRealtime();
                if (lastCpuTicks >= 0 && ticks >= 0) {
                    // saat tıkı genelde 100 Hz (10 ms)
                    s.cpu = (ticks - lastCpuTicks) * 10f * 100f / Math.max(1, now - lastCpuAt);
                }
                lastCpuTicks = ticks;
                lastCpuAt = now;
                Runtime rt = Runtime.getRuntime();
                s.javaKb = (int) ((rt.totalMemory() - rt.freeMemory()) / 1024);
                s.nativeKb = (int) (Debug.getNativeHeapAllocatedSize() / 1024);
                s.threads = threads();
                try {
                    s.gc = Long.parseLong(Debug.getRuntimeStat("art.gc.gc-count"));
                } catch (Throwable ignored) {
                    s.gc = -1;
                }
                // PSS pahalı (birkaç ms): dakikada bir
                if (tick++ % 6 == 0) {
                    Debug.MemoryInfo mi = new Debug.MemoryInfo();
                    Debug.getMemoryInfo(mi);
                    s.pssKb = mi.getTotalPss();
                } else {
                    Sample prev = samples.peekLast();
                    s.pssKb = prev == null ? 0 : prev.pssKb;
                }
                synchronized (samples) {
                    samples.addLast(s);
                    while (samples.size() > 360) samples.removeFirst();   // son 1 saat
                }
            } catch (Throwable t) {
                RxLog.w(t);
            }
            h.postDelayed(this, 10000);
        }
    };

    /** Performans sayfası açıkken anında bir örnek daha. */
    void sampleNow() {
        h.removeCallbacks(sampler);
        h.post(sampler);
    }

    private static long cpuTicks() {
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/self/stat"))) {
            String l = r.readLine();
            String[] f = l.substring(l.lastIndexOf(')') + 2).split(" ");
            return Long.parseLong(f[11]) + Long.parseLong(f[12]);   // utime + stime
        } catch (Throwable t) {
            return -1;
        }
    }

    private static int threads() {
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/self/status"))) {
            String l;
            while ((l = r.readLine()) != null) if (l.startsWith("Threads:")) return Integer.parseInt(l.substring(8).trim());
        } catch (Throwable ignored) {
            // yok
        }
        return -1;
    }

    // ---------------------------------------------------------------- StrictMode (isteğe bağlı)
    void strictOn() {
        if (android.os.Build.VERSION.SDK_INT < 28) return;
        final java.util.concurrent.Executor ex = new java.util.concurrent.Executor() {
            @Override
            public void execute(Runnable r) {
                h.post(r);
            }
        };
        android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder()
                .detectDiskReads().detectDiskWrites().detectNetwork().detectCustomSlowCalls()
                .penaltyListener(ex, new android.os.StrictMode.OnThreadViolationListener() {
                    @Override
                    public void onThreadViolation(android.os.strictmode.Violation v) {
                        record("ana iş parçacığı", v);
                    }
                }).build());
        android.os.StrictMode.setVmPolicy(new android.os.StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects().detectActivityLeaks().detectLeakedRegistrationObjects()
                .penaltyListener(ex, new android.os.StrictMode.OnVmViolationListener() {
                    @Override
                    public void onVmViolation(android.os.strictmode.Violation v) {
                        record("sızıntı", v);
                    }
                }).build());
    }

    void strictOff() {
        android.os.StrictMode.setThreadPolicy(android.os.StrictMode.ThreadPolicy.LAX);
        android.os.StrictMode.setVmPolicy(android.os.StrictMode.VmPolicy.LAX);
    }

    private void record(String kind, Throwable v) {
        violations++;
        String where = "?";
        for (StackTraceElement e : v.getStackTrace()) {
            if (e.getClassName().startsWith("tr.rx300")) {
                where = e.getClassName().substring(e.getClassName().lastIndexOf('.') + 1) + "." + e.getMethodName() + ":" + e.getLineNumber();
                break;
            }
        }
        String key = kind + " · " + v.getClass().getSimpleName().replace("Violation", "") + " · " + where;
        synchronized (violationKinds) {
            Integer n = violationKinds.get(key);
            violationKinds.put(key, n == null ? 1 : n + 1);
        }
    }

    // ---------------------------------------------------------------- çökmeler
    private java.io.File crashFile() {
        return new java.io.File(ctx.getFilesDir(), "cokmeler.txt");
    }

    private void installCrashLog() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                try (java.io.FileWriter w = new java.io.FileWriter(crashFile(), true)) {
                    java.io.StringWriter sw = new java.io.StringWriter();
                    e.printStackTrace(new java.io.PrintWriter(sw));
                    String st = sw.toString();
                    w.write("=== " + new java.util.Date() + " · " + t.getName() + "\n" + (st.length() > 4000 ? st.substring(0, 4000) : st) + "\n");
                } catch (Throwable ignored) {
                    // çökerken yazılamadı
                }
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    /** Kayıtlı çökme sayısı ve sonuncusunun ilk satırları. */
    String[] crashes() {
        java.io.File f = crashFile();
        if (!f.isFile()) return new String[]{"0", ""};
        int n = 0;
        String last = "";
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f))) {
            String l;
            StringBuilder cur = null;
            while ((l = r.readLine()) != null) {
                if (l.startsWith("=== ")) {
                    n++;
                    cur = new StringBuilder(l.substring(4)).append('\n');
                } else if (cur != null && cur.length() < 300) cur.append(l.trim()).append('\n');
                if (cur != null) last = cur.toString();
            }
        } catch (Throwable ignored) {
            // okunamadı
        }
        return new String[]{String.valueOf(n), last};
    }

    void clearCrashes() {
        crashFile().delete();
    }
}
