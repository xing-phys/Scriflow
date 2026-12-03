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
    private static final long REFLOW_GRACE_MS = 5_000;

    private enum State { OPENING, OPEN, MINIMIZED }

    static final class App {
        final Intent intent;
        final String packageName, title;
        private State state;
        private int windowId = -1;
        private final Point boundsDisplay = new Point();
        private boolean seenHidden, launched, triedCornerResize, triedCaptionMove;
        private Rect bounds, launchBounds, expectedBounds, rotationBounds;
        private long missingSince = -1;

        private App(Intent intent, String title) {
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
        final Map<Integer, Rect> windowFrames = new LinkedHashMap<>();
        App focused, fullscreen;
        boolean desktopFocused, otherAppFocused;
    }

    private static final class Reflow {
        final App app;

        Reflow(App app) {
            this.app = app;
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
    private final Point layoutDisplay = new Point();
    private App launching, lastFocused, redrawing;
    private List<App> lastVisible = Collections.emptyList();
    private long launchDeadline, reflowAt, reflowDeadline;
    private int layoutRotation;
    private Reflow reflowing;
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
        if (!supported(this)) return;
        // Android can retain the previous service delay across an app update.
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null && info.notificationTimeout != 0) {
            info.notificationTimeout = 0;
            setServiceInfo(info);
        }
        Point size = readDisplay();
        display.set(size.x, size.y);
        layoutDisplay.set(size.x, size.y);
        layoutRotation = readRotation();
        drawer = new NotebookDesktopAppDrawer(getSystemService(WindowManager.class));
        connected = this;
        refreshDesktop();
    }

    boolean hasFloatingWindows() {
        for (App app : apps.values()) if (app.state == State.OPEN) return true;
        return false;
    }

    void showApps(NotebookDesktopActivity host) {
        if (!readWindows().floating.isEmpty()) drawer.show(host, readDisplay());
    }

    boolean open(Intent resolved, String title) {
        ComponentName component = resolved.getComponent();
        if (component == null || getPackageName().equals(component.getPackageName())) return false;
        removeUnavailableApps();
        App app = apps.get(component.getPackageName());
        if (app == null) {
            app = new App(resolved, title);
            apps.put(app.packageName, app);
        }
        queue(app, null);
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

    private void queue(App app, Rect bounds) {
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
        if (app.launchBounds != null) app.expectedBounds = app.launchBounds;
        else if (app.rotationBounds != null) app.expectedBounds = app.rotationBounds;
        else if (app.bounds != null && app.boundsDisplay.equals(display)) app.expectedBounds = app.bounds;
        else {
            app.expectedBounds = placeNewWindow(app);
            if (app.bounds != null) {
                // A minimized task can return after the display has turned.
                app.rotationBounds = app.expectedBounds;
                reflowDeadline = SystemClock.uptimeMillis() + REFLOW_GRACE_MS;
            }
        }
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

    private int readRotation() {
        return getSystemService(WindowManager.class).getDefaultDisplay().getRotation();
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
        Point size = opening.bounds == null ? new Point(width, width * 2) : portraitSize(opening.bounds, area);
        List<Rect> occupied = new ArrayList<>();
        for (App app : apps.values()) {
            if (app != opening && app.state == State.OPEN && app.bounds != null) occupied.add(app.bounds);
        }
        return placeWindow(area, size.x, size.y, occupied);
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

    private void planRotation(App fullscreen, long now) {
        Rect area = workArea();
        List<Rect> occupied = new ArrayList<>();
        for (App app : apps.values()) {
            Rect previous = app.bounds != null ? app.bounds : app.expectedBounds;
            if (app == fullscreen || previous == null || app.state == State.MINIMIZED) continue;
            // Android rotates the container’s rectangle along with the display.
            // Use the last upright dimensions, clamped to the new work area.
            Point size = portraitSize(previous, area);
            app.rotationBounds = placeWindow(area, size.x, size.y, occupied);
            app.triedCornerResize = false;
            app.triedCaptionMove = false;
            occupied.add(app.rotationBounds);
        }
        reflowAt = now + 350;
        reflowDeadline = 0;
    }

    private static Point portraitSize(Rect previous, Rect area) {
        int width = Math.min(previous.width(), previous.height());
        int height = Math.max(previous.width(), previous.height());
        if (width == height) height++;
        float scale = Math.min(1f, Math.min((float) area.width() / width, (float) area.height() / height));
        width = Math.max(1, (int) (width * scale));
        height = Math.max(width + 1, (int) (height * scale));
        return new Point(width, height);
    }

    private boolean matches(Rect frame, Rect requested, boolean resizedInPlace) {
        return frame.width() < frame.height()
            && frame.left >= 0 && frame.top >= 0 && frame.right <= display.x && frame.bottom <= display.y
            && (resizedInPlace || Math.abs(frame.left - requested.left) <= 16
                && Math.abs(frame.top - requested.top) <= 16
                && Math.abs(frame.right - requested.right) <= 16
                && Math.abs(frame.bottom - requested.bottom) <= 16);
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
                    queue(app, app.rotationBounds == null ? new Rect(app.bounds) : app.rotationBounds);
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
        if (redrawing == null && reflowing == null && app != null && app.state == State.OPEN) {
            WindowState state = readWindows();
            if (state.fullscreen != app) {
                List<App> peers = new ArrayList<>(lastVisible);
                peers.remove(app);
                app.state = State.MINIMIZED;
                app.rotationBounds = null;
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
            if (apps.get(peer.packageName) != peer || peer.state != State.OPEN || peer.rotationBounds != null) continue;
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
        if (rotated) drawer.dismiss();
        if (reflowing == null && !layoutDisplay.equals(display)) {
            layoutDisplay.set(display.x, display.y);
            layoutRotation = readRotation();
            planRotation(full, now);
        }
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
                else if (app != full && app != redrawing && app.rotationBounds == null && app.state == State.OPEN
                        && (state.desktopFocused || state.focused != null) && !covered(app, state)
                        && now >= reflowAt) {
                    // A new activity in the same task can briefly replace the window.
                    if (app.missingSince < 0) app.missingSince = now;
                    if (now - app.missingSince >= CLOSE_GRACE_MS) forget(app);
                    else schedule(CLOSE_GRACE_MS - (now - app.missingSince));
                } else app.missingSince = -1;
                continue;
            }
            app.windowId = window.id;
            app.missingSince = -1;
            // Accessibility may still report the old portrait frame just after the display turns.
            boolean stableBounds = app.rotationBounds != null && now >= reflowAt && layoutDisplay.equals(display)
                && (reflowing == null || reflowing.app != app)
                && matches(window.frame, app.rotationBounds, app.triedCornerResize);
            if (app.rotationBounds == null || stableBounds) {
                app.bounds = window.frame;
                app.boundsDisplay.set(display.x, display.y);
                app.rotationBounds = null;
            }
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
        if (redrawing != null || reflowing != null || launching != null || !waiting.isEmpty()
                || now < reflowAt || now < reflowDeadline && hasRotationWork()) {
            schedule(90);
        }
    }

    private boolean covered(App app, WindowState state) {
        if (app.bounds == null) return false;
        Region remaining = new Region(app.bounds);
        for (FloatingWindow window : state.floating.values()) remaining.op(window.frame, Region.Op.DIFFERENCE);
        return remaining.isEmpty();
    }

    private boolean hasRotationWork() {
        for (App app : apps.values()) if (app.rotationBounds != null) return true;
        return false;
    }

    private void reflowOne(WindowState state, long now) {
        if (now < reflowAt || !hasRotationWork()) return;
        if (state.floating.isEmpty() && !state.desktopFocused) {
            // The Settings screen or another full-screen task can temporarily
            // hide all floating windows. Resume the plan once they can be seen.
            reflowDeadline = 0;
            return;
        }
        if (reflowDeadline == 0) reflowDeadline = now + REFLOW_GRACE_MS + 900L * apps.size();
        if (now >= reflowDeadline) {
            for (App app : apps.values()) app.rotationBounds = null;
            return;
        }
        for (Map.Entry<App, FloatingWindow> entry : state.floating.entrySet()) {
            App app = entry.getKey();
            if (app.state == State.OPEN && app.rotationBounds != null && !app.triedCornerResize
                    && resizeInPlace(state, app, entry.getValue())) return;
        }

        // Starting a replacement to resize a covered task can close another
        // freeform app. Reflow uses the existing windows and native gestures.
    }

    private boolean resizeInPlace(WindowState state, App app, FloatingWindow window) {
        NotebookDesktopActivity host = desktop.get();
        if (host == null || !host.isDesktopShowing()) return false;
        Rect caption = nativeControl(window.id, CAPTION_ID);
        if (caption == null) return false;

        AccessibilityNodeInfo desktopRoot = host.getWindow().getDecorView().createAccessibilityNodeInfo();
        int desktopId;
        try { desktopId = desktopRoot.getWindowId(); }
        finally { desktopRoot.recycle(); }
        if (desktopId < 0 || readRotation() != layoutRotation) return false;

        NotebookDesktopUi ui = new NotebookDesktopUi(this);
        Rect gesture = resizeGesture(state, window.id, desktopId, window.frame, app.rotationBounds, ui, false);
        boolean moving = false;
        if (gesture == null && !app.triedCaptionMove) {
            gesture = captionMove(state, window, desktopId, caption, app.rotationBounds, ui);
            moving = gesture != null;
            if (moving) app.triedCaptionMove = true;
        }
        // A reachable corner may have room for a smaller upright window.
        if (gesture == null) gesture = resizeGesture(state, window.id, desktopId, window.frame, app.rotationBounds, ui, true);
        if (gesture == null) return false;
        if (!moving) app.triedCornerResize = true;
        Reflow action = new Reflow(app);
        reflowing = action;
        Path path = new Path();
        path.moveTo(gesture.left, gesture.top);
        path.lineTo(gesture.right, gesture.bottom);
        dispatchReflow(action, path, 540);
        main.postDelayed(() -> finishReflow(action), ACTION_TIMEOUT_MS);
        return true;
    }

    private Rect resizeGesture(WindowState state, int windowId, int desktopId, Rect frame,
            Rect desired, NotebookDesktopUi ui, boolean fitCorner) {
        int handleOffset = ui.dp(4);
        int neighborHandle = ui.dp(30);
        Rect gesture = null;
        long best = Long.MAX_VALUE;
        for (boolean left : new boolean[]{false, true}) {
            for (boolean top : new boolean[]{false, true}) {
                int width = desired.width();
                int height = desired.height();
                if (fitCorner) {
                    int margin = ui.dp(24);
                    height = Math.min(height, (top ? frame.bottom : display.y - frame.top) - margin);
                    width = Math.min(Math.min(width, (left ? frame.right : display.x - frame.left) - margin),
                        height - ui.dp(28));
                    if (width < ui.dp(220) || height < ui.dp(280)) continue;
                }
                int x = left ? frame.left - handleOffset : frame.right + handleOffset;
                int y = top ? frame.top - handleOffset : frame.bottom + handleOffset;
                int toX = left ? frame.right - width - handleOffset : frame.left + width + handleOffset;
                int toY = top ? frame.bottom - height - handleOffset : frame.top + height + handleOffset;
                if ((x == toX && y == toY) || !onDisplay(x, y) || !onDisplay(toX, toY)
                        || !cornerAvailable(state, windowId, desktopId, x, y, neighborHandle)) continue;
                long score = Math.abs((left ? toX + handleOffset : frame.left) - desired.left)
                    + Math.abs((top ? toY + handleOffset : frame.top) - desired.top);
                if (score < best) {
                    best = score;
                    gesture = new Rect(x, y, toX, toY);
                }
            }
        }
        return gesture;
    }

    private Rect captionMove(WindowState state, FloatingWindow window, int desktopId, Rect caption,
            Rect desired, NotebookDesktopUi ui) {
        int y = caption.centerY();
        int x = caption.left + ui.dp(14);
        int last = Math.min(caption.right - ui.dp(8), window.frame.right - ui.dp(84));
        while (x < last && (!window.exposed.contains(x, y) || !canTouchCaption(state, window.id, x, y, ui.dp(30)))) {
            x += ui.dp(8);
        }
        if (x >= last) return null;

        Rect frame = window.frame;
        int margin = ui.dp(24);
        int right = display.x - frame.width() - margin;
        int bottom = display.y - frame.height() - margin;
        if (right < margin || bottom < margin) return null;
        for (int left : new int[]{right, margin, (right + margin) / 2}) {
            for (int top : new int[]{Math.max(margin, Math.min(frame.top, bottom)), margin, bottom}) {
                int dx = left - frame.left;
                int dy = top - frame.top;
                if (!onDisplay(x + dx, y + dy) || Math.abs(dx) + Math.abs(dy) < ui.dp(30)) continue;
                Rect moved = new Rect(frame);
                moved.offset(dx, dy);
                if (resizeGesture(state, window.id, desktopId, moved, desired, ui, false) != null) {
                    return new Rect(x, y, x + dx, y + dy);
                }
            }
        }
        return null;
    }

    private static boolean canTouchCaption(WindowState state, int targetId, int x, int y, int handle) {
        for (Map.Entry<Integer, Rect> entry : state.windowFrames.entrySet()) {
            if (entry.getKey() == targetId) return true;
            if (nearWindow(entry.getValue(), x, y, handle)) return false;
        }
        return false;
    }

    private boolean onDisplay(int x, int y) {
        return x >= 0 && x < display.x && y >= 0 && y < display.y;
    }

    private static boolean cornerAvailable(WindowState state, int windowId, int desktopId, int x, int y, int handle) {
        for (Map.Entry<Integer, Rect> entry : state.windowFrames.entrySet()) {
            int id = entry.getKey();
            Rect frame = entry.getValue();
            // The launcher must receive the touch if Android declines to resize.
            if (id == desktopId) return frame.contains(x, y);
            if (id != windowId && nearWindow(frame, x, y, handle)) return false;
        }
        return false;
    }

    private static boolean nearWindow(Rect frame, int x, int y, int padding) {
        return x >= frame.left - padding && x < frame.right + padding
            && y >= frame.top - padding && y < frame.bottom + padding;
    }

    private void dispatchReflow(Reflow action, Path path, int duration) {
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, duration)).build();
        boolean started = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gesture) {
                finishReflow(action);
            }
            @Override public void onCancelled(GestureDescription gesture) { finishReflow(action); }
        }, main);
        if (!started) finishReflow(action);
    }

    private void finishReflow(Reflow action) {
        if (reflowing != action) return;
        reflowing = null;
        reflowAt = SystemClock.uptimeMillis() + 120;
        schedule(120);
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
                if (!frame.isEmpty()) state.windowFrames.put(window.getId(), new Rect(frame));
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
            Rect reference = app.bounds == null ? app.expectedBounds : app.bounds;
            if (id != app.windowId && (frame.width() < reference.width() / 2
                    || frame.height() < reference.height() / 2) && visibleBounds(root, CAPTION_ID) == null) return;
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
        if (drawer != null) drawer.dismiss();
        workspace.clear();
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
