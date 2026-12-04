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
    static List<ResolveInfo> load(Context c) {
        final PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = pm.queryIntentActivities(main, 0);
        List<ResolveInfo> out = new ArrayList<ResolveInfo>();
        for (ResolveInfo r : all) {
            if (!c.getPackageName().equals(r.activityInfo.packageName)) out.add(r);
        }
        final Collator col = Collator.getInstance(MainActivity.TR);
        Collections.sort(out, new Comparator<ResolveInfo>() {
            @Override
            public int compare(ResolveInfo a, ResolveInfo b) {
                return col.compare(a.loadLabel(pm).toString(), b.loadLabel(pm).toString());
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
