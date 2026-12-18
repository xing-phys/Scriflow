package org.eink.inkprobe.notebook;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.PowerManager;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import java.util.Locale;

/** Passive artwork above the MatePad Paper firmware's Doze window. No input or unlock handling. */
public final class NotebookSleepService extends AccessibilityService implements DisplayManager.DisplayListener {
    private DisplayManager displays;
    private PowerManager power;
    private WindowManager windows;
    private NotebookSleepView paper;
    private int rotation;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            refresh();
        }
    };

    static boolean supported() {
        return Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && "HUAWEI".equalsIgnoreCase(Build.MANUFACTURER)
            && Build.MODEL.toUpperCase(Locale.ROOT).matches("HMW[-_].+");
    }

    @Override protected void onServiceConnected() {
        if (!supported() || displays != null) return;
        power = getSystemService(PowerManager.class);
        windows = getSystemService(WindowManager.class);
        displays = getSystemService(DisplayManager.class);
        displays.registerDisplayListener(this, null);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(changes, filter);
        refresh();
    }

    private void refresh() {
        if (displays == null) return;
        Display panel = displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (panel == null) { hide(); return; }
        int state = panel.getState();
        boolean interactive = power.isInteractive();
        if (interactive && state == Display.STATE_ON) rotation = panel.getRotation();
        if (interactive || (state != Display.STATE_DOZE && state != Display.STATE_DOZE_SUSPEND)) {
            hide();
            return;
        }
        if (paper != null) {
            paper.update();
            return;
        }
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN,
            PixelFormat.OPAQUE);
        layout.setTitle("Scriflow sleep clock");
        NotebookSleepView view = new NotebookSleepView(this, rotation);
        try {
            windows.addView(view, layout);
            paper = view;
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException | SecurityException unavailable) {
            // A disconnected service or unavailable panel leaves the native sleep screen in place.
        }
    }

    private void hide() {
        if (paper == null) return;
        try { windows.removeViewImmediate(paper); }
        catch (IllegalArgumentException detached) { /* Window already removed on disconnect. */ }
        paper = null;
    }

    @Override public void onDisplayChanged(int id) { if (id == Display.DEFAULT_DISPLAY) refresh(); }
    @Override public void onDisplayAdded(int id) { }
    @Override public void onDisplayRemoved(int id) { if (id == Display.DEFAULT_DISPLAY) hide(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { hide(); }

    private void disconnect() {
        hide();
        if (displays == null) return;
        displays.unregisterDisplayListener(this);
        unregisterReceiver(changes);
        displays = null;
    }

    @Override public boolean onUnbind(Intent intent) { disconnect(); return super.onUnbind(intent); }
    @Override public void onDestroy() { disconnect(); super.onDestroy(); }
}
