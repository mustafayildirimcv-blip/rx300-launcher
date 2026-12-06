package tr.rx300.launcher;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Kontrol listesine göre anlık rapor satırları (Performans sayfası ve perf_rapor.txt). */
final class PerfReport {
    static final int OK = 0xFF4ADE80, WARN = 0xFFFBBF24, BAD = 0xFFF87171, INFO = 0xFFCBD5E1, HEAD = 0xFFFFFFFF, DIM = 0xFF6B7280;

    static final class Line {
        final String text;
        final int color;
        final boolean head;

        Line(String t, int c, boolean h) {
            text = t;
            color = c;
            head = h;
        }
    }

    private final List<Line> out = new ArrayList<>();

    private void head(String s) {
        out.add(new Line(s, HEAD, true));
    }

    private void row(String s, int c) {
        out.add(new Line(s, c, false));
    }

    private static String mb(int kb) {
        return String.format(Locale.US, "%.1f MB", kb / 1024f);
    }

    static List<Line> build(PerfMonitor pm, android.content.Context c) {
        PerfReport r = new PerfReport();
        r.make(pm, c);
        return r.out;
    }

    private void make(PerfMonitor pm, android.content.Context c) {
        long up = android.os.SystemClock.uptimeMillis() - pm.processStart;
        row(String.format(Locale.US, "Ölçüm süresi: %d dk %d sn · uygulama v%s", up / 60000, (up / 1000) % 60, version(c)), DIM);

        // ---- 1. CPU
        List<PerfMonitor.Sample> s;
        synchronized (pm.samples) {
            s = new ArrayList<>(pm.samples);
        }
        head("1 · CPU");
        if (s.size() < 2) row("örnek toplanıyor (10 sn'de bir)…", DIM);
        else {
            PerfMonitor.Sample last = s.get(s.size() - 1);
            float avg5 = 0, peak = 0;
            int n5 = 0;
            for (PerfMonitor.Sample x : s) {
                peak = Math.max(peak, x.cpu);
                if (last.t - x.t <= 300000) {
                    avg5 += x.cpu;
                    n5++;
                }
            }
            avg5 /= Math.max(1, n5);
            row(String.format(Locale.US, "son 5 dk ortalama %.0f%% · en yüksek %.0f%% · şimdi %.0f%% (tek çekirdek = %%100)", avg5, peak, last.cpu),
                    avg5 < 15 ? OK : avg5 < 35 ? WARN : BAD);
            row("iş parçacığı sayısı: " + last.threads, last.threads < 60 ? OK : last.threads < 90 ? WARN : BAD);
        }

        // ---- 2. RAM
        head("2 · Bellek");
        if (!s.isEmpty()) {
            PerfMonitor.Sample last = s.get(s.size() - 1);
            int peakPss = 0, peakJava = 0;
            for (PerfMonitor.Sample x : s) {
                peakPss = Math.max(peakPss, x.pssKb);
                peakJava = Math.max(peakJava, x.javaKb);
            }
            row("toplam (PSS) " + mb(last.pssKb) + " · en yüksek " + mb(peakPss), last.pssKb < 180 * 1024 ? OK : last.pssKb < 260 * 1024 ? WARN : BAD);
            row("Java " + mb(last.javaKb) + " (en yüksek " + mb(peakJava) + ") · native " + mb(last.nativeKb) + " (ses modeli, harita)", INFO);
            // uzun süreli artış: ilk 10 dk ile son 10 dk ortalaması (en az 30 dk veri)
            if (last.t - s.get(0).t >= 1800000) {
                long a = 0, b = 0;
                int na = 0, nb = 0;
                for (PerfMonitor.Sample x : s) {
                    if (x.t - s.get(0).t <= 600000) {
                        a += x.pssKb;
                        na++;
                    }
                    if (last.t - x.t <= 600000) {
                        b += x.pssKb;
                        nb++;
                    }
                }
                int grow = (int) (b / Math.max(1, nb) - a / Math.max(1, na));
                row("son 1 saatte bellek değişimi: " + (grow >= 0 ? "+" : "") + mb(grow), grow < 10 * 1024 ? OK : grow < 30 * 1024 ? WARN : BAD);
            } else row("uzun süreli artış: 30 dk ölçümden sonra gösterilir", DIM);
            if (s.size() >= 7) {
                PerfMonitor.Sample m = s.get(s.size() - 7);
                if (m.gc >= 0 && last.gc >= 0) {
                    float perMin = (last.gc - m.gc) * 60000f / Math.max(1, last.t - m.t);
                    row(String.format(Locale.US, "çöp toplama: dakikada %.1f kez", perMin), perMin < 6 ? OK : perMin < 20 ? WARN : BAD);
                }
            }
        }

        // ---- 3. Açılış
        head("3 · Açılış");
        synchronized (pm.marks) {
            if (pm.marks.isEmpty()) row("ölçüm yok", DIM);
            for (java.util.Map.Entry<String, Long> e : pm.marks.entrySet()) {
                long ms = e.getValue();
                boolean cold = e.getKey().startsWith("soğuk");
                int col = cold ? (ms < 2500 ? OK : ms < 5000 ? WARN : BAD) : ms < 300 ? OK : ms < 1500 ? WARN : BAD;
                row(e.getKey() + ": " + ms + " ms", col);
            }
        }

        // ---- 4. Kareler
        head("4 · Ekran akıcılığı (16,7 ms = 60 kare/sn)");
        synchronized (pm.frames) {
            if (pm.frames.isEmpty()) row("ölçüm yok", DIM);
            for (java.util.Map.Entry<String, PerfMonitor.Frames> e : pm.frames.entrySet()) {
                PerfMonitor.Frames f = e.getValue();
                synchronized (f) {
                    if (f.frames == 0) continue;
                    float jank = f.jank * 100f / f.frames;
                    row(String.format(Locale.US, "%s: %d kare · ort %.1f ms · takılan %%%.1f · yavaş %d · donan %d · en kötü %d ms",
                            e.getKey(), f.frames, f.totalNs / 1e6f / f.frames, jank, f.slow, f.frozen, f.worstNs / 1_000_000L),
                            f.frozen == 0 && jank < 5 ? OK : f.frozen == 0 && jank < 15 ? WARN : BAD);
                    if (f.jank > 0) {
                        long[] ph = f.phaseNs;
                        float k = 1e6f * f.jank;
                        row(String.format(Locale.US, "    takılan karede ort: bekleme %.1f · dokunma/anim %.1f · yerleşim %.1f · çizim %.1f · yükleme %.1f · GPU %.1f ms",
                                ph[0] / k, ph[1] / k, ph[2] / k, ph[3] / k, ph[4] / k, ph[5] / k), DIM);
                    }
                }
            }
        }

        // ---- ana iş parçacığı
        head("5 · Ana iş parçacığı ve sızıntılar (StrictMode)");
        boolean strict = c.getSharedPreferences("rx", 0).getBoolean("strict", false);
        if (!strict) row("denetim kapalı · üstteki düğmeyle açılır (uygulamayı biraz yavaşlatır)", DIM);
        else {
            row("ihlal sayısı: " + pm.violations, pm.violations == 0 ? OK : WARN);
            synchronized (pm.violationKinds) {
                for (java.util.Map.Entry<String, Integer> e : pm.violationKinds.entrySet()) row("  " + e.getValue() + " × " + e.getKey(), WARN);
            }
        }

        // ---- kararlılık
        head("6 · Kararlılık");
        String[] cr = pm.crashes();
        row("kayıtlı çökme: " + cr[0], "0".equals(cr[0]) ? OK : BAD);
        if (!cr[1].isEmpty()) for (String l : cr[1].split("\n")) if (!l.isEmpty()) row("  " + l, BAD);

        // ---- çevrimdışı
        head("7 · Çevrimdışı çalışma");
        row("harita, rota, adres, ses tanıma ve klima ağsız çalışır; açılış ağ beklemez", OK);

        // ---- ses çıkışı (konuşma ve kaynak); "Ses testi" düğmesiyle denenir
        head("8 · Ses çıkışı");
        Speech sp = Speech.get(c);
        String eng = sp.engineInfo();
        row("konuşma motoru: " + eng, eng.contains("hazır") ? OK : eng.contains("başla") ? DIM : BAD);
        row("son konuşma: " + sp.last, sp.last.startsWith("söylenemedi") ? BAD : DIM);
        row("şu an: kaynak " + BtSource.setting(c, "mcu_current_source") + " · arm " + BtSource.setting(c, "nwd_arm_volume_type")
                + " · navigasyon uygulaması " + navPkg(c), DIM);
        row("Oynatıcı tamamlandı kaydı hoparlör sesini doğrulamaz.", DIM);
        for (String l : BtSource.history()) row("  " + l, DIM);
    }

    static String text(List<Line> lines) {
        StringBuilder b = new StringBuilder("RX300 Launcher performans raporu · " + new java.util.Date() + "\n");
        for (Line l : lines) {
            String mark = l.head ? "\n## " : l.color == OK ? "[✓] " : l.color == WARN ? "[!] " : l.color == BAD ? "[✗] " : "    ";
            b.append(mark).append(l.text).append('\n');
        }
        return b.toString();
    }

    private static String navPkg(android.content.Context c) {
        try {
            String s = android.provider.Settings.System.getString(c.getContentResolver(), "navigation_packagename");
            return s == null ? "-" : s.equals(c.getPackageName()) ? "bu uygulama" : s;
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String version(android.content.Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "?";
        }
    }
}
