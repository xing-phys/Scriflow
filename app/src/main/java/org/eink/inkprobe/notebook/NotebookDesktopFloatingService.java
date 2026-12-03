package org.eink.inkprobe.notebook;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.eink.inkprobe.R;

/** Tracks Huawei’s own floating windows opened from Scriflow. */
public final class NotebookDesktopFloatingService extends AccessibilityService {
    private static final int ANDROID_FREEFORM = 5;
    private static final String WINDOW_MODE_OPTION = "android.activity.windowingMode";
    private static final String CAPTION_ID = "androidhwext:id/caption";
    private static final long LAUNCH_TIMEOUT_MS = 6_000;
    private static final long ACTION_TIMEOUT_MS = 1_600;
    private static final long CLOSE_GRACE_MS = 400;
    private static final long DISPLAY_SETTLE_MS = 350;
    private static final int WINDOW_EVENTS = AccessibilityEvent.TYPE_WINDOWS_CHANGED | AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;

    private enum State { OPENING, OPEN, MINIMIZED }

    static final class App {
        final Intent intent;
        final String packageName, title;
        private State state;
        private int windowId = -1;
        private boolean seenHidden, launched, fromWorkspace;
        private Rect bounds, initialBounds;
        private long missingSince = -1;

        private App(Intent intent, String title) {
            this.intent = new Intent(intent);
            this.packageName = intent.getComponent().getPackageName();
            this.title = title;
        }
    }

    private static final class FloatingWindow {
        final int id;
        final Rect frame;

        FloatingWindow(int id, Rect frame) {
            this.id = id;
            this.frame = new Rect(frame);
        }
    }

    private static final class WindowState {
        final Map<App, FloatingWindow> floating = new LinkedHashMap<>();
        App focused, fullscreen;
        boolean desktopFocused, otherAppFocused;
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
    private long launchDeadline, displaySettlesAt;
    private NotebookDesktopAppDrawer drawer;
    private WeakReference<Activity> workspace = new WeakReference<>(null);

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
        if (desktop.get() != host) return;
        desktop.clear();
        if (connected != null) connected.drawer.dismiss();
    }

    private static void refreshDesktop() {
        NotebookDesktopActivity host = desktop.get();
        if (host != null && !host.isDestroyed()) host.refreshFloatingBubble();
    }

    @Override protected void onServiceConnected() {
        boolean supported = supported(this);
        updateWindowEvents();
        if (!supported) return;
        Point size = readDisplay();
        display.set(size.x, size.y);
        drawer = new NotebookDesktopAppDrawer(getSystemService(WindowManager.class));
        connected = this;
        refreshDesktop();
    }

    private void updateWindowEvents() {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        boolean trackWindows = !apps.isEmpty();
        int events = trackWindows ? WINDOW_EVENTS : 0;
        int retrieval = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        int flags = trackWindows ? info.flags | retrieval : info.flags & ~retrieval;
        if (info.eventTypes == events && info.flags == flags && info.notificationTimeout == 0) return;
        info.eventTypes = events;
        info.flags = flags;
        // Android can retain the previous service delay across an app update.
        info.notificationTimeout = 0;
        setServiceInfo(info);
    }

    boolean hasFloatingWindows() {
        for (App app : apps.values()) if (app.state == State.OPEN) return true;
        return false;
    }

    void showApps(NotebookDesktopActivity host) {
        if (!apps.isEmpty() && !readWindows().floating.isEmpty()) drawer.show(host, readDisplay());
    }

    boolean open(Intent resolved, String title) {
        ComponentName component = resolved.getComponent();
        if (component == null || getPackageName().equals(component.getPackageName())) return false;
        removeUnavailableApps();
        App app = apps.get(component.getPackageName());
        if (app == null) {
            app = new App(resolved, title);
            apps.put(app.packageName, app);
            if (apps.size() == 1) updateWindowEvents();
        }
        queue(app, false);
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

    private void queue(App app, boolean fromWorkspace) {
        app.fromWorkspace = fromWorkspace;
        app.state = State.OPENING;
        app.seenHidden = false;
        app.missingSince = -1;
        if (launching != app && !waiting.contains(app)) waiting.addLast(app);
    }

    private void launchNext() {
        if (redrawing != null || launching != null || waiting.isEmpty()) return;
        App app = waiting.peekFirst();
        NotebookDesktopActivity host = desktop.get();
        if (!app.fromWorkspace && (host == null || host.isDestroyed())) return;
        waiting.removeFirst();
        launching = app;
        launchDeadline = SystemClock.uptimeMillis() + LAUNCH_TIMEOUT_MS;

        if (!app.fromWorkspace) {
            startQueuedApp(host, app);
            return;
        }
        // Raise the task above the current workspace without launching from Home.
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
        } else if (launching != null && launching.fromWorkspace) startQueuedApp(host, launching);
    }

    private void startQueuedApp(Activity host, App app) {
        Intent intent = new Intent(app.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ActivityOptions options = ActivityOptions.makeBasic();
        if (!app.launched) {
            intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            // Give new windows a phone-sized starting frame. Huawei owns an existing task’s bounds.
            app.initialBounds = placeNewWindow(app);
            options.setLaunchBounds(app.initialBounds);
        }
        Bundle args = options.toBundle();
        args.putInt(WINDOW_MODE_OPTION, ANDROID_FREEFORM);
        try {
            host.startActivity(intent, args);
            host.overridePendingTransition(0, 0);
            app.launched = true;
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

    private Rect workArea() {
        NotebookDesktopUi ui = new NotebookDesktopUi(this);
        return new Rect(ui.dp(24), ui.dp(60), display.x - ui.dp(24), display.y - ui.dp(64));
    }

    private Rect placeNewWindow(App opening) {
        Rect area = workArea();
        NotebookDesktopUi ui = new NotebookDesktopUi(this);
        int width = Math.min(ui.dp(360), area.height() / 2);
        if (display.x < display.y) width = Math.min(width, (area.width() - ui.dp(12)) / 2);
        List<Rect> occupied = new ArrayList<>();
        for (App app : apps.values()) {
            if (app != opening && app.state == State.OPEN && app.bounds != null) occupied.add(app.bounds);
        }
        return placeWindow(area, width, width * 2, occupied);
    }

    private Rect placeWindow(Rect area, int width, int height, List<Rect> occupied) {
        NotebookDesktopUi ui = new NotebookDesktopUi(this);
        int step = ui.dp(76);
        Set<Integer> xs = new LinkedHashSet<>();
        Set<Integer> ys = new LinkedHashSet<>();
        // Keep the center of the launcher reachable when opening the first app.
        xs.add(area.right - width);
        xs.add(area.left);
        xs.add(area.centerX() - width / 2);
        ys.add(area.centerY() - height / 2);
        ys.add(area.top);
        ys.add(area.bottom - height);
        for (Rect window : occupied) {
            xs.add(window.right + ui.dp(12));
            xs.add(window.left - width - ui.dp(12));
            xs.add(window.left + step);
            xs.add(window.left - step);
            ys.add(window.top + step);
            ys.add(window.top - step);
        }
        Rect candidate = new Rect();
        Rect best = new Rect();
        long lowest = Long.MAX_VALUE;
        for (int rawX : xs) {
            int x = Math.max(area.left, Math.min(rawX, area.right - width));
            for (int rawY : ys) {
                int y = Math.max(area.top, Math.min(rawY, area.bottom - height));
                candidate.set(x, y, x + width, y + height);
                long overlap = 0;
                for (Rect window : occupied) {
                    int left = Math.max(candidate.left, window.left);
                    int right = Math.min(candidate.right, window.right);
                    int top = Math.max(candidate.top, window.top);
                    int bottom = Math.min(candidate.bottom, window.bottom);
                    if (right <= left || bottom <= top) continue;
                    overlap += (long) (right - left) * (bottom - top);
                    // Keep an exposed strip wide enough to tap past the neighboring resize edge.
                    int exposedWidth = Math.max(left - window.left, window.right - right);
                    int exposedHeight = Math.max(top - window.top, window.bottom - bottom);
                    if (exposedWidth < step && exposedHeight < step) {
                        overlap += (long) window.width() * window.height();
                    }
                }
                if (overlap == 0) return new Rect(candidate);
                if (overlap < lowest) {
                    lowest = overlap;
                    best.set(candidate);
                }
            }
        }
        return best;
    }

    List<App> minimizedApps() {
        List<App> minimized = new ArrayList<>();
        for (App app : apps.values()) if (app.state == State.MINIMIZED) minimized.add(app);
        return minimized;
    }

    void workspaceFocused(Activity host) {
        if (workspace.get() == host || apps.isEmpty()) return;
        workspace = new WeakReference<>(host);
        main.postDelayed(() -> {
            if (workspace.get() != host || host.isFinishing() || host.isDestroyed() || !host.hasWindowFocus()) return;
            WindowState visible = readWindows();
            // A newly opened Scriflow workspace can cover the freeform stacks.
            // Android keeps them visible once they are raised above that workspace.
            for (App app : apps.values()) {
                if (app.state == State.OPEN && app.bounds != null
                        && !visible.floating.containsKey(app) && !covered(app, visible)) {
                    queue(app, true);
                }
            }
            schedule(0);
        }, 200);
    }

    void homeShown() {
        workspace.clear();
        drawer.dismiss();
        // Huawei’s caption has no Minimize button. Home backgrounds the focused
        // floating app so Scriflow can offer to restore it from the desktop.
        App app = lastFocused;
        if (redrawing == null && app != null && app.state == State.OPEN) {
            WindowState state = readWindows();
            if (state.fullscreen != app) {
                List<App> peers = new ArrayList<>(lastVisible);
                peers.remove(app);
                app.state = State.MINIMIZED;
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
        if (peers.isEmpty() || apps.isEmpty()) return;
        WindowState snapshot = readWindows();
        for (App peer : peers) {
            if (apps.get(peer.packageName) != peer || peer.state != State.OPEN) continue;
            // Huawei can leave a peer drawn above Home while its window drops
            // out of the interactive list. Bring its existing task forward.
            if (!snapshot.floating.containsKey(peer)) queue(peer, false);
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
        if (apps.isEmpty()) return;
        long due = SystemClock.uptimeMillis() + delay;
        if (due >= reconcileAt) return;
        main.removeCallbacks(reconcile);
        reconcileAt = due;
        main.postAtTime(reconcile, due);
    }

    private void updateWindows() {
        if (apps.isEmpty()) return;
        Point size = readDisplay();
        long now = SystemClock.uptimeMillis();
        if (!display.equals(size)) {
            display.set(size.x, size.y);
            drawer.dismiss();
            // Window reports can lag the display. Let Huawei finish rotating the native tasks.
            displaySettlesAt = now + DISPLAY_SETTLE_MS;
        }
        if (now < displaySettlesAt) {
            schedule(displaySettlesAt - now);
            return;
        }
        WindowState state = readWindows();
        App full = state.fullscreen;
        if (full != null && redrawing == null) requestFullscreenRedraw(full);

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
                else if (app != full && app != redrawing && app.state == State.OPEN
                        && (state.desktopFocused || state.focused != null) && !covered(app, state)) {
                    // A new activity in the same task can briefly replace the window.
                    if (app.missingSince < 0) app.missingSince = now;
                    if (now - app.missingSince >= CLOSE_GRACE_MS) forget(app);
                    else schedule(CLOSE_GRACE_MS - (now - app.missingSince));
                } else app.missingSince = -1;
                continue;
            }
            app.windowId = window.id;
            app.missingSince = -1;
            app.bounds = window.frame;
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
        launchNext();
        if (redrawing != null || launching != null || !waiting.isEmpty()) schedule(90);
    }

    private boolean covered(App app, WindowState state) {
        if (app.bounds == null) return false;
        Region remaining = new Region(app.bounds);
        for (FloatingWindow window : state.floating.values()) remaining.op(window.frame, Region.Op.DIFFERENCE);
        return remaining.isEmpty();
    }

    private WindowState readWindows() {
        WindowState state = new WindowState();
        List<AccessibilityWindowInfo> windows = getWindows();
        Set<Integer> ids = new HashSet<>();
        for (AccessibilityWindowInfo window : windows) ids.add(window.getId());
        Rect frame = new Rect();
        try {
            for (AccessibilityWindowInfo window : windows) {
                window.getBoundsInScreen(frame);
                if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                    readApplication(state, window, frame, ids);
                }
            }
            return state;
        } finally { for (AccessibilityWindowInfo window : windows) window.recycle(); }
    }

    private void readApplication(WindowState state, AccessibilityWindowInfo window, Rect frame,
            Set<Integer> visibleIds) {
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
            if (!app.launched || frame.isEmpty() || state.floating.containsKey(app)) return;
            int id = window.getId();
            if (app.windowId >= 0 && app.windowId != id && visibleIds.contains(app.windowId)) return;
            // A portrait-only app can be fullscreen with side margins in landscape.
            boolean letterboxed = focused && display.x > display.y
                && Math.abs(frame.centerX() - display.x / 2) <= 32;
            boolean fullscreen = frame.height() >= display.y - 80
                && (frame.width() >= display.x - 32 || letterboxed) && visibleBounds(root, CAPTION_ID) == null;
            if (fullscreen) {
                if (focused) {
                    if (app.windowId >= 0 && app.state == State.OPEN) state.fullscreen = app;
                    else state.otherAppFocused = true;
                }
                return;
            }
            // Match the launched window, even when an app omits Huawei’s title
            // buttons from its accessibility tree. Ignore small app dialogs.
            Rect reference = app.bounds == null ? app.initialBounds : app.bounds;
            if (id != app.windowId && (frame.width() < reference.width() / 2
                    || frame.height() < reference.height() / 2) && visibleBounds(root, CAPTION_ID) == null) return;
            state.floating.put(app, new FloatingWindow(id, frame));
            if (focused) state.focused = app;
        } finally { root.recycle(); }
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
        if (apps.isEmpty()) {
            main.removeCallbacks(reconcile);
            reconcileAt = Long.MAX_VALUE;
            updateWindowEvents();
        }
        waiting.remove(app);
        if (launching == app) launching = null;
        if (lastFocused == app) lastFocused = null;
        if (redrawing == app) redrawing = null;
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
        displaySettlesAt = 0;
        if (drawer != null) drawer.dismiss();
        workspace.clear();
        apps.clear();
        waiting.clear();
        launching = null;
        lastFocused = null;
        lastVisible = Collections.emptyList();
        redrawing = null;
        if (connected == this) {
            connected = null;
            refreshDesktop();
        }
    }
}
