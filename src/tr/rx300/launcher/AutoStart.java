package tr.rx300.launcher;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Launcher'dan rota istendikten sonraki 45 sn içinde Organic Maps'te önce "Rota/Route to",
 * sonra "Başlat/Start" düğmesine basar. Başka hiçbir zaman, başka hiçbir uygulamada dokunmaz.
 */
public class AutoStart extends AccessibilityService {

    static volatile long armedUntil;
    private static volatile boolean routed;
    private static long lastDump;

    static void arm() {
        armedUntil = System.currentTimeMillis() + 45000;
        routed = false;
    }

    private static final String[] START = {"başlat", "start", "starten", "los", "go", "navigasyonu başlat", "navigation starten"};
    private static final String[] ROUTE_TO = {"route to", "rota buraya", "buraya git", "to", "buraya", "buraya rota", "rota", "rota oluştur", "hierher", "route hierher", "nach", "ziel", "route"};

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (System.currentTimeMillis() > armedUntil) return;
        AccessibilityNodeInfo root = omRoot();
        if (root == null) return;
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collect(root, all, 0);

        AccessibilityNodeInfo start = find(all, START, new String[]{"start", "btn__start", "routing_start"});
        if (start != null && click(start)) {
            armedUntil = 0;
            android.util.Log.i("RXSES", "navigasyon otomatik başlatıldı");
            return;
        }
        if (!routed) {
            AccessibilityNodeInfo to = find(all, ROUTE_TO, new String[]{"route_to", "btn__route_to", "ll__route_to", "routeTo", "p2p_to_here"});
            if (to != null && click(to)) {
                routed = true;
                android.util.Log.i("RXSES", "rota düğmesine basıldı");
                return;
            }
        }
        // bulunamazsa ne gördüğümüzü kayda yaz (en fazla 3 sn'de bir)
        long now = System.currentTimeMillis();
        if (now - lastDump > 3000) {
            lastDump = now;
            StringBuilder sb = new StringBuilder();
            for (AccessibilityNodeInfo n : all) {
                CharSequence t = n.getText(), d = n.getContentDescription();
                String id = n.getViewIdResourceName();
                if ((t != null && t.length() > 0) || (d != null && d.length() > 0) || n.isClickable())
                    sb.append('[').append(id).append('|').append(t).append('|').append(d).append(n.isClickable() ? "|C" : "").append("] ");
            }
            for (int i = 0; i < sb.length(); i += 2000)
                android.util.Log.i("RXSES", "OM düğmeleri " + (i / 2000) + ": " + sb.substring(i, Math.min(sb.length(), i + 2000)));
        }
    }

    private AccessibilityNodeInfo omRoot() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (isOm(root)) return root;
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (isOm(r)) return r;
            }
        } catch (Throwable ignored) {
            RxLog.w(ignored);
        }
        return null;
    }

    private static boolean isOm(AccessibilityNodeInfo r) {
        return r != null && r.getPackageName() != null && r.getPackageName().toString().startsWith("app.organicmaps");
    }

    private static void collect(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 40 || out.size() > 600) return;
        out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out, depth + 1);
    }

    private static String norm(CharSequence c) {
        return c == null ? "" : c.toString().trim().toLowerCase(new Locale("tr"));
    }

    private static AccessibilityNodeInfo find(List<AccessibilityNodeInfo> all, String[] texts, String[] ids) {
        for (AccessibilityNodeInfo n : all) {
            String id = n.getViewIdResourceName();
            if (id == null || !n.isVisibleToUser()) continue;
            String tail = id.substring(id.indexOf('/') + 1);
            for (String x : ids) if (tail.equals(x)) return n;
        }
        for (String t : texts) {
            for (AccessibilityNodeInfo n : all) {
                String a = norm(n.getText()), b = norm(n.getContentDescription());
                if (a.equals(t) || b.equals(t)) return n;
                if (t.contains(" ") && (a.contains(t) || b.contains(t))) return n;
            }
        }
        return null;
    }

    private static boolean click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        return c != null && c.isEnabled() && c.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    @Override
    public void onInterrupt() {
    }
}
