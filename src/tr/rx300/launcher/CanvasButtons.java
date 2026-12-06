package tr.rx300.launcher;

import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

/** Canvas ile çizilen düğmeleri erişilebilirlik ağacına ekler. */
abstract class CanvasButtons extends AccessibilityNodeProvider {
    private final View view;
    private final int count;

    CanvasButtons(View view, int count) {
        this.view = view;
        this.count = count;
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    abstract String label(int id);
    abstract Rect bounds(int id);
    abstract void click(int id);

    @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
        if (id == View.NO_ID) {
            AccessibilityNodeInfo host = AccessibilityNodeInfo.obtain(view);
            view.onInitializeAccessibilityNodeInfo(host);
            for (int i = 1; i <= count; i++) {
                if (!bounds(i).isEmpty()) host.addChild(view, i);
            }
            return host;
        }
        if (id < 1 || id > count) return null;
        Rect bounds = bounds(id);
        if (bounds.isEmpty()) return null;
        AccessibilityNodeInfo button = AccessibilityNodeInfo.obtain();
        button.setSource(view, id);
        button.setParent(view);
        button.setPackageName(view.getContext().getPackageName());
        button.setClassName("android.widget.Button");
        button.setContentDescription(label(id));
        button.setClickable(true);
        button.setEnabled(true);
        button.setVisibleToUser(view.isShown());
        button.setBoundsInParent(bounds);
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        bounds.offset(location[0], location[1]);
        button.setBoundsInScreen(bounds);
        button.addAction(AccessibilityNodeInfo.ACTION_CLICK);
        return button;
    }

    @Override public boolean performAction(int id, int action, Bundle args) {
        if (action != AccessibilityNodeInfo.ACTION_CLICK || id < 1 || id > count || bounds(id).isEmpty()) return false;
        click(id);
        return true;
    }
}
