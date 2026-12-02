package org.eink.inkprobe.notebook;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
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
import android.graphics.Region;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.eink.inkprobe.R;

/** Tracks Huawei’s own floating windows opened from Scriflow. */
public final class NotebookDesktopFloatingService extends AccessibilityService {
    static final int WINDOW_LIMIT = 3;
    private static final int ANDROID_FREEFORM = 5;
    private static final String WINDOW_MODE_OPTION = "android.activity.windowingMode";
    private static final String CAPTION_ID = "androidhwext:id/caption";
    private static final String MAXIMIZE_ID = "androidhwext:id/maximize_window";
    private static final long LAUNCH_TIMEOUT_MS = 6_000;
    private static final long ACTION_TIMEOUT_MS = 1_600;
    private static final long CLOSE_GRACE_MS = 400;
    private static final int[] SLOT_ORDER = {1, 0, 2};

    private enum State { OPENING, OPEN, MINIMIZED }

    static final class App {
        final Intent intent;
        final String packageName, title;
        private State state;
        private int slot = -1, windowId = -1;
        private boolean seenHidden, launched, reflow;
        private Rect launchBounds, expectedBounds;
        private long missingSince = -1;

        App(Intent intent, String title) {
            this.intent = new Intent(intent);
            this.packageName = intent.getComponent().getPackageName();
            this.title = title;
        }
    }

    private static final class FloatingWindow {
        final int id;
        final boolean focused;
        final Rect frame;
        final Region exposed;

        FloatingWindow(int id, boolean focused, Rect frame, Region exposed) {
            this.id = id;
            this.focused = focused;
            this.frame = new Rect(frame);
            this.exposed = exposed;
        }
    }

    private static final class WindowState {
        final Map<App, FloatingWindow> floating = new LinkedHashMap<>();
        App focused, fullscreen;
        boolean desktopFocused, otherAppFocused;
    }

    private static final class Reflow {
        final App app;
        final int windowId;
        final Rect bounds;
        boolean pressed;

        Reflow(App app, int windowId, Rect bounds) {
            this.app = app;
            this.windowId = windowId;
            this.bounds = bounds;
        }
    }

    private static NotebookDesktopFloatingService connected;
    private static WeakReference<NotebookDesktopActivity> desktop = new WeakReference<>(null);

    private final Map<String, App> apps = new LinkedHashMap<>();
    private final ArrayDeque<App> waiting = new ArrayDeque<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private long reconcileAt = Long.MAX_VALUE;
    private final Runnable reconcile = () -> {
        reconcileAt = Long.MAX_VALUE;
        updateWindows();
    };
    private final Point display = new Point();
    private App launching, lastFocused, redrawing;
    private List<App> lastVisible = Collections.emptyList();
    private long launchDeadline, reflowAt;
    private Reflow reflowing;

    static boolean supported(Context context) {
        // The standard freeform mode supplies native controls on the e-ink MatePad.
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
        // Android can retain the previous service delay across an app update.
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null && info.notificationTimeout != 0) {
            info.notificationTimeout = 0;
            setServiceInfo(info);
        }
        Point size = readDisplay();
        display.set(size.x, size.y);
        connected = this;
        refreshDesktop();
    }

    boolean open(Intent resolved, String title) {
        ComponentName component = resolved.getComponent();
        if (component == null || getPackageName().equals(component.getPackageName())) return false;
        return openTogether(Collections.singletonList(new App(resolved, title)));
    }

    boolean openTogether(List<App> selected) {
        removeUnavailableApps();
        int occupied = 0;
        for (App app : apps.values()) if (app.state != State.MINIMIZED) occupied++;
        for (App app : selected) {
            App existing = apps.get(app.packageName);
            if (existing == null || existing.state == State.MINIMIZED) occupied++;
        }
        if (occupied > WINDOW_LIMIT) {
            report(R.string.desktop_float_window_limit);
            return false;
        }
        for (App choice : selected) {
            App app = apps.get(choice.packageName);
            if (app == null) {
                app = choice;
                apps.put(app.packageName, app);
            }
            app.slot = assignSlot(app);
            queue(app, null);
        }
        refreshDesktop();
        schedule(0);
        return true;
    }

    private void removeUnavailableApps() {
        for (App app : new ArrayList<>(apps.values())) {
            try { getPackageManager().getActivityInfo(app.intent.getComponent(), 0); }
            catch (PackageManager.NameNotFoundException unavailable) { forget(app); }
        }
    }

    private int assignSlot(App target) {
        boolean[] used = new boolean[WINDOW_LIMIT];
        for (App app : apps.values()) {
            if (app != target && app.state != State.MINIMIZED && app.slot >= 0) used[app.slot] = true;
        }
        if (target.slot >= 0 && !used[target.slot]) return target.slot;
        for (int slot : SLOT_ORDER) if (!used[slot]) return slot;
        throw new IllegalStateException("No floating window slot");
    }

    private void queue(App app, Rect bounds) {
        app.reflow = false;
        app.launchBounds = bounds;
        app.state = State.OPENING;
        app.seenHidden = false;
        app.missingSince = -1;
        if (launching != app && !waiting.contains(app)) waiting.addLast(app);
    }

    private void launchNext() {
        if (redrawing != null || reflowing != null || launching != null || waiting.isEmpty()) return;
        App app = waiting.peekFirst();
        NotebookDesktopActivity host = desktop.get();
        if (app.launchBounds == null && (host == null || host.isDestroyed())) return;
        waiting.removeFirst();
        launching = app;
        launchDeadline = SystemClock.uptimeMillis() + LAUNCH_TIMEOUT_MS;

        if (app.launchBounds == null) {
            startQueuedApp(host, app);
            return;
        }
        // New bounds on the same task take effect when a different activity launches it.
        try { openLaunchActivity(); }
        catch (ActivityNotFoundException | SecurityException | IllegalArgumentException unavailable) {
            failLaunch(app);
        }
    }

    private void openLaunchActivity() {
        startActivity(new Intent(this, NotebookDesktopFloatingLaunchActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    void launchFromWindowHost(Activity host) {
        if (redrawing != null) {
            // Finishing the invisible activity returns to the existing window and
            // clears Huawei’s frozen transition without sending a new app intent.
            forget(redrawing);
            schedule(0);
        } else if (launching != null && launching.launchBounds != null) startQueuedApp(host, launching);
    }

    private void startQueuedApp(Activity host, App app) {
        Intent intent = new Intent(app.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!app.launched) intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        ActivityOptions options = ActivityOptions.makeBasic();
        app.expectedBounds = app.launchBounds == null ? phoneBounds(app.slot) : app.launchBounds;
        options.setLaunchBounds(app.expectedBounds);
        Bundle args = options.toBundle();
        args.putInt(WINDOW_MODE_OPTION, ANDROID_FREEFORM);
        try {
            host.startActivity(intent, args);
            host.overridePendingTransition(0, 0);
            app.launched = true;
            app.launchBounds = null;
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException unavailable) {
            failLaunch(app);
        }
    }

    private void failLaunch(App app) {
        forget(app);
        report(R.string.desktop_float_unavailable);
    }

    private Point readDisplay() {
        Point size = new Point();
        getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(size);
        return size;
    }

    private Rect phoneBounds(int slot) {
        NotebookDesktopUi ui = new NotebookDesktopUi(this);
        int padding = ui.dp(24);
        int gutter = ui.dp(12);
        boolean landscape = display.x > display.y;
        int available = display.x - 2 * padding;
        int width = Math.max(1, Math.min(ui.dp(360), Math.min((display.y - 2 * padding) / 2,
            landscape ? (available - 2 * gutter) / WINDOW_LIMIT : available)));
        int left = landscape
            ? (display.x - (WINDOW_LIMIT * width + 2 * gutter)) / 2 + slot * (width + gutter)
            : padding + slot * Math.max(0, (available - width) / 2);
        int height = width * 2;
        int top = (display.y - height) / 2;
        return new Rect(left, top, left + width, top + height);
    }

    List<App> minimizedApps() {
        List<App> minimized = new ArrayList<>();
        for (App app : apps.values()) if (app.state == State.MINIMIZED) minimized.add(app);
        return minimized;
    }

    void homeShown() {
        // Huawei’s caption has no Minimize button. Home backgrounds the focused
        // floating app so Scriflow can offer to restore it from the desktop.
        App app = lastFocused;
        if (redrawing == null && reflowing == null && app != null && app.state == State.OPEN) {
            WindowState state = readWindows();
            if (state.fullscreen != app) {
                List<App> peers = new ArrayList<>(lastVisible);
                peers.remove(app);
                app.state = State.MINIMIZED;
                app.reflow = false;
                app.missingSince = -1;
                app.seenHidden = !state.floating.containsKey(app);
                lastFocused = null;
                refreshDesktop();
                main.postDelayed(() -> resumePeers(peers), 220);
            }
        }
        schedule(0);
    }

    private void resumePeers(List<App> peers) {
        WindowState snapshot = readWindows();
        for (App peer : peers) {
            if (apps.get(peer.packageName) != peer || peer.state != State.OPEN || peer.reflow) continue;
            // Huawei can leave a peer drawn above Home while its window drops
            // out of the interactive list. Bring its existing task forward.
            if (!snapshot.floating.containsKey(peer)) queue(peer, null);
        }
        schedule(0);
    }

    private void requestFullscreenRedraw(App app) {
        // Huawei can report fullscreen while it still shows the frozen image
        // of the old window. An invisible activity makes Android finish drawing.
        redrawing = app;
        try { openLaunchActivity(); }
        catch (ActivityNotFoundException | SecurityException | IllegalArgumentException unavailable) {
            forget(app);
            report(R.string.desktop_float_action_unavailable);
            return;
        }
        main.postDelayed(() -> {
            if (redrawing != app) return;
            forget(app);
            report(R.string.desktop_float_action_unavailable);
            schedule(0);
        }, ACTION_TIMEOUT_MS);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (connected != this || apps.isEmpty()) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            int changes = AccessibilityEvent.WINDOWS_CHANGE_BOUNDS | AccessibilityEvent.WINDOWS_CHANGE_FOCUSED
                | AccessibilityEvent.WINDOWS_CHANGE_ACTIVE | AccessibilityEvent.WINDOWS_CHANGE_ADDED
                | AccessibilityEvent.WINDOWS_CHANGE_REMOVED;
            if ((event.getWindowChanges() & changes) != 0) schedule(0);
        } else schedule(0);
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (connected == this && !apps.isEmpty()) schedule(0);
    }

    private void schedule(long delay) {
        long due = SystemClock.uptimeMillis() + delay;
        if (due >= reconcileAt) return;
        main.removeCallbacks(reconcile);
        reconcileAt = due;
        main.postAtTime(reconcile, due);
    }

    private void updateWindows() {
        if (apps.isEmpty()) return;
        Point size = readDisplay();
        boolean rotated = !display.equals(size);
        if (rotated) display.set(size.x, size.y);
        long now = SystemClock.uptimeMillis();
        WindowState state = readWindows();
        App full = state.fullscreen;
        if (rotated && reflowing == null) {
            for (App app : apps.values()) app.reflow = app.state == State.OPEN && app != full;
            reflowAt = now + 350;
        }
        if (full != null && full != redrawing) {
            if (reflowing != null && reflowing.app == full && reflowing.pressed) {
                Rect bounds = reflowing.bounds;
                reflowing = null;
                queue(full, bounds);
            } else if (redrawing == null) requestFullscreenRedraw(full);
        }

        if (state.focused != null && state.focused.state != State.MINIMIZED) {
            lastFocused = state.focused;
            lastVisible = new ArrayList<>(state.floating.keySet());
        } else if (state.otherAppFocused || full != null) {
            lastFocused = null;
            lastVisible = Collections.emptyList();
        }

        boolean changed = false;
        for (App app : new ArrayList<>(apps.values())) {
            FloatingWindow window = state.floating.get(app);
            if (window == null) {
                if (app.state == State.MINIMIZED) app.seenHidden = true;
                else if (app != full && app != redrawing && !app.reflow && app.state == State.OPEN
                        && (state.desktopFocused || state.focused != null) && now >= reflowAt) {
                    // A new activity in the same task can briefly replace the window.
                    if (app.missingSince < 0) app.missingSince = now;
                    if (now - app.missingSince >= CLOSE_GRACE_MS) forget(app);
                    else schedule(CLOSE_GRACE_MS - (now - app.missingSince));
                } else app.missingSince = -1;
                continue;
            }
            app.windowId = window.id;
            app.missingSince = -1;
            if (app.state == State.MINIMIZED && app.seenHidden) {
                app.state = State.OPEN;
                changed = true;
            }
        }
        if (changed) refreshDesktop();

        if (launching != null) {
            FloatingWindow window = state.floating.get(launching);
            if (window != null) {
                launching.state = State.OPEN;
                launching = null;
            } else if (now >= launchDeadline) failLaunch(launching);
        }
        if (redrawing == null && reflowing == null && launching == null && waiting.isEmpty()) reflowOne(state, now);
        launchNext();
        if (redrawing != null || reflowing != null || launching != null || !waiting.isEmpty() || now < reflowAt) {
            schedule(90);
        }
    }

    private void reflowOne(WindowState state, long now) {
        if (now < reflowAt) return;
        for (App app : apps.values()) {
            if (!app.reflow) continue;
            FloatingWindow window = state.floating.get(app);
            if (window == null) {
                if (state.desktopFocused) {
                    queue(app, null);
                    return;
                }
                continue;
            }
            app.reflow = false;
            Rect bounds = phoneBounds(app.slot);
            Rect frame = window.frame;
            if (Math.abs(frame.width() - bounds.width()) <= 16 && Math.abs(frame.height() - bounds.height()) <= 16
                    && Math.abs(frame.centerX() - bounds.centerX()) <= 32) continue;
            Reflow action = new Reflow(app, window.id, bounds);
            reflowing = action;
            if (window.focused) pressMaximize(action, window);
            else {
                Rect caption = nativeControl(window.id, CAPTION_ID);
                if (caption == null) finishReflow(action);
                else tap(action, window, caption.centerX(), caption.centerY(), () -> {
                    FloatingWindow front = readWindows().floating.get(app);
                    if (front == null || !front.focused || front.id != action.windowId) finishReflow(action);
                    else pressMaximize(action, front);
                });
            }
            main.postDelayed(() -> finishReflow(action), ACTION_TIMEOUT_MS);
            return;
        }
    }

    private void pressMaximize(Reflow action, FloatingWindow window) {
        Rect maximize = nativeControl(window.id, MAXIMIZE_ID);
        if (maximize == null) {
            finishReflow(action);
            return;
        }
        action.pressed = true;
        tap(action, window, maximize.centerX(), maximize.centerY(), () -> schedule(0));
    }

    private void tap(Reflow action, FloatingWindow window, int x, int y, Runnable completed) {
        if (!window.exposed.contains(x, y)) {
            finishReflow(action);
            return;
        }
        Path point = new Path();
        point.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(point, 0, 45)).build();
        boolean started = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gesture) {
                if (reflowing == action) completed.run();
            }
            @Override public void onCancelled(GestureDescription gesture) { finishReflow(action); }
        }, main);
        if (!started) finishReflow(action);
    }

    private void finishReflow(Reflow action) {
        if (reflowing != action) return;
        reflowing = null;
        schedule(0);
    }

    private WindowState readWindows() {
        WindowState state = new WindowState();
        List<AccessibilityWindowInfo> windows = getWindows();
        Set<Integer> ids = new HashSet<>();
        for (AccessibilityWindowInfo window : windows) ids.add(window.getId());
        Region available = new Region(0, 0, display.x, display.y);
        Rect frame = new Rect();
        try {
            for (AccessibilityWindowInfo window : windows) {
                window.getBoundsInScreen(frame);
                if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                    readApplication(state, window, frame, available, ids);
                }
                available.op(frame, Region.Op.DIFFERENCE);
            }
            return state;
        } finally { for (AccessibilityWindowInfo window : windows) window.recycle(); }
    }

    private void readApplication(WindowState state, AccessibilityWindowInfo window, Rect frame,
            Region available, Set<Integer> visibleIds) {
        AccessibilityNodeInfo root = window.getRoot();
        if (root == null) return;
        try {
            CharSequence name = root.getPackageName();
            if (name == null) return;
            boolean focused = window.isFocused();
            String packageName = name.toString();
            App app = apps.get(packageName);
            if (app == null) {
                if (focused && packageName.equals(getPackageName())) {
                    NotebookDesktopActivity host = desktop.get();
                    state.desktopFocused = host != null && host.hasWindowFocus();
                }
                if (focused && !state.desktopFocused) state.otherAppFocused = true;
                return;
            }
            if (!app.launched || app.expectedBounds == null || frame.isEmpty() || state.floating.containsKey(app)) return;
            int id = window.getId();
            if (app.windowId >= 0 && app.windowId != id && visibleIds.contains(app.windowId)) return;
            // A portrait-only app can be fullscreen with side margins in landscape.
            boolean letterboxed = focused && display.x > display.y
                && Math.abs(frame.centerX() - display.x / 2) <= 32;
            boolean fullscreen = frame.height() >= display.y - 80
                && (frame.width() >= display.x - 32 || letterboxed && visibleBounds(root, CAPTION_ID) == null);
            if (fullscreen) {
                if (focused) {
                    if (app.windowId >= 0 && app.state == State.OPEN) state.fullscreen = app;
                    else state.otherAppFocused = true;
                }
                return;
            }
            // Match the launched window, even when an app omits Huawei’s title
            // buttons from its accessibility tree. Ignore small app dialogs.
            if (id != app.windowId && (frame.width() < app.expectedBounds.width() / 2
                    || frame.height() < app.expectedBounds.height() / 2)) return;
            Region exposed = new Region(available);
            exposed.op(frame, Region.Op.INTERSECT);
            state.floating.put(app, new FloatingWindow(id, focused, frame, exposed));
            if (focused) state.focused = app;
        } finally { root.recycle(); }
    }

    private Rect nativeControl(int windowId, String viewId) {
        List<AccessibilityWindowInfo> windows = getWindows();
        try {
            for (AccessibilityWindowInfo window : windows) {
                if (window.getId() != windowId) continue;
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null) return null;
                try { return visibleBounds(root, viewId); }
                finally { root.recycle(); }
            }
            return null;
        } finally { for (AccessibilityWindowInfo window : windows) window.recycle(); }
    }

    private static Rect visibleBounds(AccessibilityNodeInfo root, String viewId) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(viewId);
        try {
            for (AccessibilityNodeInfo node : matches) {
                if (!node.isVisibleToUser()) continue;
                Rect bounds = new Rect();
                node.getBoundsInScreen(bounds);
                if (!bounds.isEmpty()) return bounds;
            }
            return null;
        } finally { for (AccessibilityNodeInfo node : matches) node.recycle(); }
    }

    private void forget(App app) {
        apps.remove(app.packageName, app);
        waiting.remove(app);
        if (launching == app) launching = null;
        if (lastFocused == app) lastFocused = null;
        if (redrawing == app) redrawing = null;
        if (reflowing != null && reflowing.app == app) reflowing = null;
        refreshDesktop();
    }

    private void report(int message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }

    @Override public void onInterrupt() {
        // Window visibility remains authoritative if Android interrupts feedback.
        schedule(0);
    }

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
        reconcileAt = Long.MAX_VALUE;
        apps.clear();
        waiting.clear();
        launching = null;
        lastFocused = null;
        lastVisible = Collections.emptyList();
        redrawing = null;
        reflowing = null;
        if (connected == this) {
            connected = null;
            refreshDesktop();
        }
    }
}
