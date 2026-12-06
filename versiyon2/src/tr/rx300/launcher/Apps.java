package tr.rx300.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class Apps {
    /** Başlatılabilir uygulama: ad bir kez okunur (her karşılaştırmada/çizimde PackageManager'a gidilmez). */
    static final class App {
        final ResolveInfo info;
        final String label;

        App(ResolveInfo info, String label) {
            this.info = info;
            this.label = label;
        }
    }

    static List<App> load(Context c) {
        final PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = pm.queryIntentActivities(main, 0);
        List<App> out = new ArrayList<App>();
        for (ResolveInfo r : all) {
            if (c.getPackageName().equals(r.activityInfo.packageName)) continue;
            CharSequence l = r.loadLabel(pm);
            out.add(new App(r, l == null ? r.activityInfo.packageName : l.toString()));
        }
        final Collator col = Collator.getInstance(MainActivity.TR);
        Collections.sort(out, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                return col.compare(a.label, b.label);
            }
        });
        return out;
    }

    /**
     * Tam ekran açılış seçeneği. Serbest pencere açıkken Android bir uygulamanın son pencere modunu hatırlar;
     * bir kez harita kutusunda açılan uygulama (ZLink gibi) hep kutuda açılmasın.
     */
    static android.os.Bundle fullscreen() {
        try {
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 1);
            return o.toBundle();
        } catch (Throwable t) {
            RxLog.w(t);
            return null;
        }
    }
}
