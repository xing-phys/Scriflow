package org.eink.inkprobe.notebook;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.eink.inkprobe.R;

/** Window actions are scoped to the native caption of an app opened by Scriflow. */
public final class NotebookDesktopFloatingService extends AccessibilityService {
    private static final int ANDROID_FREEFORM = 5;
    private static final String WINDOW_MODE_OPTION = "android.activity.windowingMode";
    private static final String CAPTION_ID = "androidhwext:id/caption";
    private static final String MAXIMIZE_ID = "androidhwext:id/maximize_window";
    private static final String CLOSE_ID = "androidhwext:id/close_window";
    private static final long LAUNCH_TIMEOUT_MS = 4_000;

    private enum State { OPENING, OPEN, MINIMIZED }

    static final class App {
        final Intent intent;
        final String packageName, title;
        private State state;

        App(Intent intent, String title) {
            this.intent = new Intent(intent);
            this.packageName = intent.getComponent().getPackageName();
            this.title = title;
        }
    }

    private static final class Caption {
        final App app;
        final int windowId;
        final Rect bounds, maximize, close;

        Caption(App app, int windowId, Rect bounds, Rect maximize, Rect close) {
            this.app = app;
            this.windowId = windowId;
            this.bounds = bounds;
            this.maximize = maximize;
            this.close = close;
        }
    }

    private static NotebookDesktopFloatingService connected;
    private static WeakReference<NotebookDesktopActivity> desktop = new WeakReference<>(null);

    private final Map<String, App> apps = new LinkedHashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable reconcile = this::updateCaption;
    private NotebookDesktopFloatingBar bar;
    private App opening;
    private long deadline;
    private Caption current, pendingAction;

    static boolean supported(Context context) {
        // This firmware exposes the standard freeform caption with stable, actionable
        // Huawei IDs. Its e-ink Huawei-specific freeform mode omits the caption.
        return Build.VERSION.SDK_INT == Build.VERSION_CODES.Q
            && "HUAWEI".equalsIgnoreCase(Build.MANUFACTURER)
            && Build.MODEL.toUpperCase(Locale.ROOT).matches("HMW[-_].+")
            && context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT);
    }

    static NotebookDesktopFloatingService connected() { return connected; }

    static void attachDesktop(NotebookDesktopActivity host) {
        desktop = new WeakReference<>(host);
        host.refreshFloatingBubble();
    }

    static void detachDesktop(NotebookDesktopActivity host) {
        if (desktop.get() == host) desktop.clear();
    }

    private static void refreshDesktop() {
        NotebookDesktopActivity host = desktop.get();
        if (host != null && !host.isDestroyed()) host.refreshFloatingBubble();
    }

    @Override protected void onServiceConnected() {
        if (!supported(this)) return;
        bar = new NotebookDesktopFloatingBar(this, () -> invokeCaptionAction(true),
            this::minimize, () -> invokeCaptionAction(false));
        connected = this;
        refreshDesktop();
    }

    boolean open(Activity host, Intent resolved, String title) {
        ComponentName component = resolved.getComponent();
        if (component == null || getPackageName().equals(component.getPackageName())) return false;
        App previous = apps.get(component.getPackageName());
        boolean fresh = previous == null || !previous.intent.filterEquals(resolved);
        App next = fresh ? new App(resolved, title) : previous;
        Intent intent = new Intent(next.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (fresh) intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        try {
            host.startActivity(intent, phoneWindowOptions(host));
            host.overridePendingTransition(0, 0);
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException unavailable) {
            if (!fresh && unavailable instanceof ActivityNotFoundException) apps.remove(next.packageName);
            refreshDesktop();
            report(R.string.desktop_float_unavailable);
            return false;
        }

        // A second choice supersedes a launch that never furnished a caption.
        if (opening != null && opening != next) apps.remove(opening.packageName, opening);
        apps.put(next.packageName, next);
        opening = next;
        next.state = State.OPENING;
        deadline = SystemClock.uptimeMillis() + LAUNCH_TIMEOUT_MS;
        refreshDesktop();
        schedule(80);
        return true;
    }

    private static Bundle phoneWindowOptions(Activity host) {
        Point display = new Point();
        host.getWindowManager().getDefaultDisplay().getRealSize(display);
        NotebookDesktopUi ui = new NotebookDesktopUi(host);
        int gap = ui.dp(32);
        int width = Math.max(1, Math.min(ui.dp(360),
            Math.min(display.x - 2 * gap, (display.y - 2 * gap) / 2)));
        int height = width * 2;
        int left = (display.x - width) / 2;
        int top = (display.y - height) / 2;
        ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchBounds(new Rect(left, top, left + width, top + height));
        Bundle bundle = options.toBundle();
        // Android 10's launch options carry this mode separately from the bounds.
        bundle.putInt(WINDOW_MODE_OPTION, ANDROID_FREEFORM);
        return bundle;
    }

    List<App> minimizedApps() {
        List<App> minimized = new ArrayList<>();
        for (App app : apps.values()) if (app.state == State.MINIMIZED) minimized.add(app);
        return minimized;
    }

    void homeShown() {
        boolean changed = false;
        for (App app : apps.values()) {
            if (app.state == State.OPEN) {
                app.state = State.MINIMIZED;
                changed = true;
            }
        }
        hideCaption();
        if (changed) refreshDesktop();
    }

    private void minimize() {
        if (current == null || activeCaption(current) == null || !performGlobalAction(GLOBAL_ACTION_HOME)) {
            report(R.string.desktop_float_action_unavailable);
            return;
        }
        // On this firmware Home sends the freeform workspace to the background as a
        // group. Remember each managed window so its existing task can be reopened.
        homeShown();
    }

    private static boolean ready(AccessibilityWindowInfo window) {
        return window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION
            && (window.isActive() || window.isFocused());
    }

    private void invokeCaptionAction(boolean maximize) {
        if (pendingAction != null) return;
        Caption target = current;
        if (target == null) {
            report(R.string.desktop_float_action_unavailable);
            return;
        }
        pendingAction = target;
        hideCaption();
        // Huawei handles these buttons in the caption's touch listener. Wait
        // for the overlay to detach and disappear from the window list.
        main.postDelayed(() -> tapCaptionButton(target, maximize), 180);
    }

    private Caption activeCaption(Caption target) {
        Caption active = focusedCaption();
        return active != null && active.windowId == target.windowId && active.app == target.app ? active : null;
    }

    private void tapCaptionButton(Caption target, boolean maximize) {
        if (pendingAction != target) return;
        Caption active = activeCaption(target);
        if (active == null) {
            finishCaptionAction(target, false);
            return;
        }
        Rect button = maximize ? active.maximize : active.close;
        if (!active.bounds.contains(button) || !unobstructed(active.windowId, button.centerX(), button.centerY())) {
            finishCaptionAction(target, false);
            return;
        }
        Path point = new Path();
        point.moveTo(button.exactCenterX(), button.exactCenterY());
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(point, 0, 45))
            .build();
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gesture) {
                main.postDelayed(() -> finishCaptionAction(target, true), 300);
            }
            @Override public void onCancelled(GestureDescription gesture) {
                finishCaptionAction(target, false);
            }
        }, main);
        if (!accepted) finishCaptionAction(target, false);
    }

    private boolean unobstructed(int windowId, int x, int y) {
        List<AccessibilityWindowInfo> windows = getWindows();
        Rect bounds = new Rect();
        try {
            // Accessibility lists higher layers first. A floating overlay from
            // another app can cover a point without hiding the underlying node.
            for (AccessibilityWindowInfo window : windows) {
                if (window.getId() == windowId) return ready(window);
                window.getBoundsInScreen(bounds);
                if (bounds.contains(x, y)) return false;
            }
            return false;
        } finally { for (AccessibilityWindowInfo window : windows) window.recycle(); }
    }

    private void finishCaptionAction(Caption target, boolean delivered) {
        if (pendingAction != target) return;
        pendingAction = null;
        if (delivered && activeCaption(target) == null) apps.remove(target.app.packageName, target.app);
        else report(R.string.desktop_float_action_unavailable);
        refreshDesktop();
        schedule(0);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (bar != null && hasActiveApps()) schedule(35);
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (bar != null && hasActiveApps()) schedule(35);
    }

    private boolean hasActiveApps() {
        for (App app : apps.values()) if (app.state != State.MINIMIZED) return true;
        return false;
    }

    private void schedule(long delay) {
        main.removeCallbacks(reconcile);
        main.postDelayed(reconcile, delay);
    }

    private void updateCaption() {
        if (pendingAction != null) return;
        if (bar == null || !hasActiveApps()) {
            hideCaption();
            return;
        }
        current = focusedCaption();
        if (current != null) {
            current.app.state = State.OPEN;
            if (opening == current.app) opening = null;
            bar.show(current.bounds, current.maximize, current.close);
        } else bar.hide();

        if (opening == null) return;
        if (SystemClock.uptimeMillis() < deadline) {
            schedule(200);
        } else {
            apps.remove(opening.packageName, opening);
            opening = null;
            refreshDesktop();
            report(R.string.desktop_float_unavailable);
        }
    }

    private Caption focusedCaption() {
        List<AccessibilityWindowInfo> windows = getWindows();
        try {
            for (AccessibilityWindowInfo window : windows) {
                if (!ready(window)) continue;
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null) continue;
                try {
                    CharSequence name = root.getPackageName();
                    App app = name == null ? null : apps.get(name.toString());
                    if (app == null || app.state == State.MINIMIZED) continue;
                    Rect caption = visibleBounds(root, CAPTION_ID, false);
                    if (caption == null) continue;
                    Rect maximize = visibleBounds(root, MAXIMIZE_ID, true);
                    Rect close = visibleBounds(root, CLOSE_ID, true);
                    if (maximize != null && close != null)
                        return new Caption(app, window.getId(), caption, maximize, close);
                } finally { root.recycle(); }
            }
            return null;
        } finally { for (AccessibilityWindowInfo window : windows) window.recycle(); }
    }

    private static Rect visibleBounds(AccessibilityNodeInfo root, String viewId, boolean button) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(viewId);
        try {
            for (AccessibilityNodeInfo node : matches) {
                if (!node.isVisibleToUser() || (button && !node.isClickable())) continue;
                Rect bounds = new Rect();
                node.getBoundsInScreen(bounds);
                if (!bounds.isEmpty()) return bounds;
            }
            return null;
        } finally { for (AccessibilityNodeInfo node : matches) node.recycle(); }
    }

    private void report(int message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }

    private void hideCaption() {
        current = null;
        if (bar != null) bar.hide();
    }

    @Override public void onInterrupt() { hideCaption(); }

    @Override public boolean onUnbind(Intent intent) {
        release();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        release();
        super.onDestroy();
    }

    private void release() {
        main.removeCallbacksAndMessages(null);
        hideCaption();
        bar = null;
        apps.clear();
        opening = null;
        pendingAction = null;
        if (connected == this) {
            connected = null;
            refreshDesktop();
        }
    }
}
