package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Toast;
import org.eink.inkprobe.R;

/** Turns a finger pull on Scriflow's full-screen header into a system shade gesture. */
final class NotebookSystemShade implements View.OnTouchListener {
    enum Panel { NOTIFICATIONS, QUICK_SETTINGS }

    private final Panel panel;
    private final int slop;
    private final float pullDistance;
    private float startX, startY;
    private boolean finger, dragged, multiplePointers;

    static void attach(View handle, Panel panel) {
        handle.setOnTouchListener(new NotebookSystemShade(handle.getContext(), panel));
    }

    private NotebookSystemShade(Context context, Panel panel) {
        this.panel = panel;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        pullDistance = Math.max(2 * slop, 24 * context.getResources().getDisplayMetrics().density);
    }

    @Override public boolean onTouch(View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            int tool = event.getToolType(0);
            finger = tool == MotionEvent.TOOL_TYPE_FINGER
                || tool == MotionEvent.TOOL_TYPE_UNKNOWN && event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN);
            dragged = multiplePointers = false;
            startX = event.getX();
            startY = event.getY();
            if (finger) view.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        }
        if (!finger) return false;
        float dx = Math.abs(event.getX() - startX), dy = event.getY() - startY;
        if (action == MotionEvent.ACTION_POINTER_DOWN) multiplePointers = true;
        if (!dragged && (multiplePointers || dx > slop || Math.abs(dy) > slop)) {
            dragged = true;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            view.onTouchEvent(cancel); // A swipe must never click Home or Back on release.
            cancel.recycle();
        }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            finger = false;
            if (action == MotionEvent.ACTION_UP && !multiplePointers && dy >= pullDistance && dy > dx * 1.25f)
                open(view.getContext());
        }
        return dragged;
    }

    @SuppressLint({"PrivateApi", "WrongConstant"}) // Android's statusbar service has no public SDK entry point.
    private void open(Context context) {
        try {
            Object statusBar = context.getSystemService("statusbar");
            if (statusBar == null) throw new IllegalStateException("Status bar service unavailable");
            // Android authorizes these two operations with the normal EXPAND_STATUS_BAR permission.
            if (panel == Panel.QUICK_SETTINGS)
                statusBar.getClass().getMethod("expandSettingsPanel", String.class).invoke(statusBar, (Object) null);
            else statusBar.getClass().getMethod("expandNotificationsPanel").invoke(statusBar);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            Log.w("ScriflowSystemShade", "Could not open " + panel, unavailable);
            Toast.makeText(context, R.string.desktop_system_shade_unavailable, Toast.LENGTH_SHORT).show();
        }
    }
}
