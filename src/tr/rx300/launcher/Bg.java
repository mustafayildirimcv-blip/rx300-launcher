package tr.rx300.launcher;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Kısa arka plan işleri için ortak, sınırlı iş parçacığı havuzu (her iş için yeni Thread açılmaz).
 * En çok 2 iş parçacığı; boşta 30 sn sonra kapanırlar. Düşük öncelikli.
 */
final class Bg {
    private Bg() {
    }

    private static final ExecutorService EX;

    static {
        ThreadPoolExecutor ex = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), new ThreadFactory() {
            private int n;

            @Override
            public synchronized Thread newThread(final Runnable r) {
                return new Thread(new Runnable() {
                    @Override
                    public void run() {
                        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                        r.run();
                    }
                }, "rx-bg-" + (++n));
            }
        });
        ex.allowCoreThreadTimeOut(true);
        EX = ex;
    }

    static void run(Runnable r) {
        EX.execute(r);
    }
}
