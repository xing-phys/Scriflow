package org.eink.inkprobe.notebook;

import android.accessibilityservice.AccessibilityService;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import androidx.core.content.ContextCompat;
import java.util.Locale;
import org.eink.inkprobe.R;

/** Passive artwork above the MatePad Paper firmware's Doze window. No input or unlock handling. */
public final class NotebookSleepService extends AccessibilityService implements DisplayManager.DisplayListener {
    private DisplayManager displays;
    private PowerManager power;
    private WindowManager windows;
    private NotebookSleepView paper;
    private NotebookSleepWakeups wakeups;
    private PendingIntent minute;
    private NotebookSleepTicker ticker;
    private long started;
    private int deliveries;
    private boolean suspended;
    private static final String REPORTS = "sleep-clock", LAST_SLEEP = "last";
    private int rotation;
    private static final String MINUTE = "org.eink.inkprobe.SLEEP_CLOCK_MINUTE";
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (MINUTE.equals(action)) {
                wakeups.onBroadcast();
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                hide();
            } else {
                refresh(false);
            }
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
        Intent wake = new Intent(MINUTE).setPackage(getPackageName())
            .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY | Intent.FLAG_RECEIVER_FOREGROUND);
        minute = PendingIntent.getBroadcast(this, 0, wake, PendingIntent.FLAG_IMMUTABLE);
        wakeups = new NotebookSleepWakeups(this, minute, this::alarmArrived, () -> {
            if (ticker != null) refresh(false);
        });
        IntentFilter filter = NotebookSleepView.timeChanges();
        filter.addAction(MINUTE);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED);
        ContextCompat.registerReceiver(this, changes, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        refresh(false);
    }

    private void alarmArrived() {
        if (ticker == null) return; // Delivery already in flight at dismissal.
        deliveries++;
        refresh(true);
        // Preserve evidence of a stall across process death without writing to
        // storage every minute all night. Save the final counts on dismissal.
        if (paper != null && deliveries <= 2) saveReport(false);
    }

    private void refresh(boolean reschedule) {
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
        // In DOZE_SUSPEND the CPU cannot drive the display. Preserve the last
        // frame and repaint immediately when the panel returns to DOZE.
        if (state == Display.STATE_DOZE_SUSPEND) {
            if (paper != null && ticker != null) {
                suspended = true;
                pause();
                saveReport(false);
            }
            return;
        }
        if (paper == null) show();
        if (paper == null) return;
        if (ticker == null) {
            paper.setPaused(false);
            ticker = new NotebookSleepTicker(paper::update, wakeups::schedule, wakeups::cancelMinute);
        }
        ticker.refresh(System.currentTimeMillis(), reschedule);
    }

    private void show() {
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN,
            PixelFormat.OPAQUE);
        layout.setTitle("Scriflow sleep clock");
        NotebookSleepView view = new NotebookSleepView(this, rotation, wakeups::prepareFrame);
        try {
            windows.addView(view, layout);
            paper = view;
            started = SystemClock.elapsedRealtime();
            deliveries = 0;
            suspended = false;
            saveReport(false);
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException | SecurityException unavailable) {
            // A disconnected service or unavailable panel leaves the native sleep screen in place.
        }
    }

    private void pause() {
        if (paper == null) return;
        paper.setPaused(true);
        if (ticker != null) ticker.stop();
        ticker = null;
        wakeups.releaseCpu();
    }

    static String lastSleep(Context context) {
        return context.getSharedPreferences(REPORTS, MODE_PRIVATE)
            .getString(LAST_SLEEP, context.getString(R.string.sleep_clock_no_report));
    }

    private void saveReport(boolean complete) {
        String report = getString(R.string.sleep_clock_last, (SystemClock.elapsedRealtime() - started) / 60000,
            deliveries, paper.frames, paper.failures, paper.lastTime == null ? "—" : paper.lastTime);
        if (suspended) report += "\n" + getString(R.string.sleep_clock_suspended);
        if (!complete) report += "\n" + getString(R.string.sleep_clock_incomplete);
        getSharedPreferences(REPORTS, MODE_PRIVATE).edit().putString(LAST_SLEEP, report).apply();
    }

    private void hide() {
        if (paper == null) return;
        pause();
        saveReport(true);
        try { windows.removeViewImmediate(paper); }
        catch (IllegalArgumentException detached) { /* Window already removed on disconnect. */ }
        paper = null;
    }

    @Override public void onDisplayChanged(int id) { if (id == Display.DEFAULT_DISPLAY) refresh(false); }
    @Override public void onDisplayAdded(int id) { if (id == Display.DEFAULT_DISPLAY) refresh(false); }
    @Override public void onDisplayRemoved(int id) { if (id == Display.DEFAULT_DISPLAY) hide(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { hide(); }

    private void disconnect() {
        hide();
        if (displays == null) return;
        displays.unregisterDisplayListener(this);
        unregisterReceiver(changes);
        minute.cancel();
        displays = null;
    }

    @Override public boolean onUnbind(Intent intent) { disconnect(); return super.onUnbind(intent); }
    @Override public void onDestroy() { disconnect(); super.onDestroy(); }
}
