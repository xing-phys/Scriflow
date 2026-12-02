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
import android.graphics.Region;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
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

/** Tracks the native windows opened from Scriflow and keeps their controls attached. */
public final class NotebookDesktopFloatingService extends AccessibilityService {
    static final int WINDOW_LIMIT = 3;
    private static final int ANDROID_FULLSCREEN = 1;
    private static final int ANDROID_FREEFORM = 5;
    private static final String WINDOW_MODE_OPTION = "android.activity.windowingMode";
    private static final String CAPTION_ID = "androidhwext:id/caption";
    private static final String MAXIMIZE_ID = "androidhwext:id/maximize_window";
    private static final String CLOSE_ID = "androidhwext:id/close_window";
    private static final long LAUNCH_TIMEOUT_MS = 4_000;
    private static final long ACTION_TIMEOUT_MS = 1_600;
    private static final int[] SLOT_ORDER = {1, 0, 2};

    private enum State { OPENING, OPEN, MINIMIZED }
    private enum Control { FULL_SCREEN, MINIMIZE, CLOSE, REFLOW }

    static final class App {
        final Intent intent;
        final String packageName, title;
        private State state;
        private NotebookDesktopFloatingBar bar;
        private int slot = -1, windowId = -1;
        private boolean seenHidden, launched, reflow;
        private Rect launchBounds;
        private long keepCaptionUntil;

        App(Intent intent, String title) {
            this.intent = new Intent(intent);
            this.packageName = intent.getComponent().getPackageName();
            this.title = title;
        }
    }

    private static final class Caption {
        final int id;
        final boolean focused;
        final Rect frame, strip, maximize, close;
        final Region exposed;

        Caption(int id, boolean focused, Rect frame, Rect strip, Rect maximize, Rect close, Region exposed) {
            this.id = id;
            this.focused = focused;
            this.frame = frame;
            this.strip = strip;
            this.maximize = maximize;
            this.close = close;
            this.exposed = exposed;
        }
    }

    private static final class WindowState {
        final Map<App, Caption> captions = new LinkedHashMap<>();
        final Set<App> fullscreen = new HashSet<>();
        App focused;
    }

    private static final class Action {
        final App app;
        final Control control;
        final int windowId;
        final Rect reflowBounds;
        List<App> peers = Collections.emptyList();
        boolean redrawRequested, redrawStarted;

        Action(App app, Control control, int windowId, Rect reflowBounds) {
            this.app = app;
            this.control = control;
            this.windowId = windowId;
            this.reflowBounds = reflowBounds;
        }
    }

    private static NotebookDesktopFloatingService connected;
    private static WeakReference<NotebookDesktopActivity> desktop = new WeakReference<>(null);

    private final Map<String, App> apps = new LinkedHashMap<>();
    private final ArrayDeque<App> waiting = new ArrayDeque<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable reconcile = this::updateWindows;
    private final Point display = new Point();
    private App launching, lastFocused;
    private long launchDeadline, reflowAt;
    private Action pending;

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
                final App target = app;
                app.bar = new NotebookDesktopFloatingBar(this,
                    () -> startAction(target, Control.FULL_SCREEN), () -> startAction(target, Control.MINIMIZE),
                    () -> startAction(target, Control.CLOSE));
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
            catch (PackageManager.NameNotFoundException unavailable) {
                if (launching == app) launching = null;
                forget(app);
            }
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
        if (launching != app && !waiting.contains(app)) waiting.addLast(app);
    }

    private void launchNext() {
        if (pending != null || launching != null || waiting.isEmpty()) return;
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
        // Huawei only applies new bounds to the foreground task when another
        // Activity launches it. This host finishes before drawing a window.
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
        Action action = pending;
        if (action != null && action.redrawRequested && !action.redrawStarted) {
            resumeFullscreen(host, action);
        } else if (launching != null && launching.launchBounds != null) startQueuedApp(host, launching);
    }

    private void startQueuedApp(Activity host, App app) {
        Intent intent = new Intent(app.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!app.launched) intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchBounds(app.launchBounds == null ? phoneBounds(app.slot) : app.launchBounds);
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
        launching = null;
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
        // Home backgrounds the focused freeform stack on MatePad. Other visible
        // windows keep their bars and remain available.
        if (pending == null && lastFocused != null) {
            List<App> peers = holdPeerCaptions(lastFocused);
            markMinimized(lastFocused);
            main.postDelayed(() -> resumePeers(peers), 220);
        }
        schedule(0);
    }

    private List<App> holdPeerCaptions(App selected) {
        List<App> peers = new ArrayList<>();
        long until = SystemClock.uptimeMillis() + ACTION_TIMEOUT_MS;
        for (App peer : readWindows().captions.keySet()) {
            if (peer == selected || peer.state != State.OPEN) continue;
            peer.keepCaptionUntil = until;
            peers.add(peer);
        }
        return peers;
    }

    private void resumePeers(List<App> peers) {
        WindowState snapshot = readWindows();
        for (App peer : peers) {
            if (apps.get(peer.packageName) != peer || peer.state != State.OPEN || peer.reflow) continue;
            // Huawei can leave a peer drawn above Home while its window drops
            // out of the interactive list. Bring its existing task forward.
            if (!snapshot.captions.containsKey(peer)) queue(peer, null);
        }
        schedule(0);
    }

    private void markMinimized(App app) {
        app.state = State.MINIMIZED;
        app.reflow = false;
        app.seenHidden = false;
        app.keepCaptionUntil = 0;
        refreshDesktop();
    }

    private void startAction(App app, Control control) {
        if (pending != null || app.state != State.OPEN) return;
        Caption caption = readWindows().captions.get(app);
        if (caption == null) return;
        Action action = new Action(app, control, caption.id, control == Control.REFLOW ? phoneBounds(app.slot) : null);
        pending = action;
        if (caption.focused) {
            useControl(action);
            return;
        }
        // The cover is touch-transparent at the native drag handle. Focus the
        // exact window before invoking any window-management action.
        if (!tap(action, caption, caption.strip.centerX(), caption.strip.centerY(),
                () -> main.postDelayed(() -> useControl(action), 125))) finishAction(action, false);
    }

    private Caption activeCaption(Action action) {
        Caption caption = readWindows().captions.get(action.app);
        return caption != null && caption.id == action.windowId && caption.focused ? caption : null;
    }

    private void useControl(Action action) {
        if (pending != action) return;
        Caption caption = activeCaption(action);
        if (caption == null) {
            finishAction(action, false);
            return;
        }
        if (action.control == Control.MINIMIZE) {
            action.peers = holdPeerCaptions(action.app);
            if (!performGlobalAction(GLOBAL_ACTION_HOME)) finishAction(action, false);
            else verifyAction(action, SystemClock.uptimeMillis() + ACTION_TIMEOUT_MS);
            return;
        }
        action.app.bar.makeNativeButtonsTouchable(true);
        main.postDelayed(() -> tapNativeButton(action), 90);
    }

    private void tapNativeButton(Action action) {
        if (pending != action) return;
        Caption caption = activeCaption(action);
        if (caption == null) {
            finishAction(action, false);
            return;
        }
        Rect button = action.control == Control.CLOSE ? caption.close : caption.maximize;
        if (!caption.strip.contains(button)
                || !tap(action, caption, button.centerX(), button.centerY(), () -> {
                    action.app.bar.makeNativeButtonsTouchable(false);
                    main.postDelayed(() -> verifyAction(action, SystemClock.uptimeMillis() + ACTION_TIMEOUT_MS), 120);
                })) {
            finishAction(action, false);
        }
    }

    private boolean tap(Action action, Caption caption, int x, int y, Runnable completed) {
        if (!caption.exposed.contains(x, y)) return false;
        Path point = new Path();
        point.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(point, 0, 45)).build();
        return dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gesture) {
                if (pending == action) completed.run();
            }
            @Override public void onCancelled(GestureDescription gesture) { finishAction(action, false); }
        }, main);
    }

    private void verifyAction(Action action, long deadline) {
        if (pending != action) return;
        WindowState snapshot = readWindows();
        Caption caption = snapshot.captions.get(action.app);
        boolean done;
        switch (action.control) {
            case MINIMIZE:
            case CLOSE:
                done = caption == null;
                break;
            default:
                done = snapshot.fullscreen.contains(action.app);
                break;
        }
        if (done && action.control == Control.FULL_SCREEN && !action.redrawRequested) {
            requestFullscreenRedraw(action);
        } else if (done || SystemClock.uptimeMillis() >= deadline) finishAction(action, done);
        else main.postDelayed(() -> verifyAction(action, deadline), 115);
    }

    private void requestFullscreenRedraw(Action action) {
        // MatePad can finish the resize but keep displaying the frozen thumbnail
        // of the old window. Bringing the same fullscreen task to the front
        // from an invisible activity makes the system replace that surface.
        action.redrawRequested = true;
        try { openLaunchActivity(); }
        catch (ActivityNotFoundException | SecurityException | IllegalArgumentException unavailable) {
            finishAction(action, false);
            return;
        }
        main.postDelayed(() -> {
            if (pending == action && !action.redrawStarted) finishAction(action, false);
        }, ACTION_TIMEOUT_MS);
    }

    private void resumeFullscreen(Activity host, Action action) {
        action.redrawStarted = true;
        Intent intent = new Intent(action.app.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Bundle options = ActivityOptions.makeBasic().toBundle();
        options.putInt(WINDOW_MODE_OPTION, ANDROID_FULLSCREEN);
        try { host.startActivity(intent, options); }
        catch (ActivityNotFoundException | SecurityException | IllegalArgumentException unavailable) {
            finishAction(action, false);
            return;
        }
        long deadline = SystemClock.uptimeMillis() + ACTION_TIMEOUT_MS;
        main.postDelayed(() -> verifyAction(action, deadline), 120);
    }

    private void finishAction(Action action, boolean done) {
        if (pending != action) return;
        pending = null;
        action.app.bar.makeNativeButtonsTouchable(false);
        if (!done) report(R.string.desktop_float_action_unavailable);
        else if (action.control == Control.MINIMIZE) {
            markMinimized(action.app);
            action.app.seenHidden = true;
            main.postDelayed(() -> resumePeers(action.peers), 220);
        } else if (action.control == Control.REFLOW) queue(action.app, action.reflowBounds);
        else forget(action.app);
        schedule(0);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (connected == this && !apps.isEmpty()) schedule(18);
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (connected == this && !apps.isEmpty()) schedule(0);
    }

    private void schedule(long delay) {
        if (delay == 0) main.removeCallbacks(reconcile);
        if (!main.hasCallbacks(reconcile)) main.postDelayed(reconcile, delay);
    }

    private void updateWindows() {
        if (apps.isEmpty()) return;
        Point size = readDisplay();
        if (!display.equals(size)) {
            display.set(size.x, size.y);
            for (App app : apps.values()) app.keepCaptionUntil = 0;
            // A native fullscreen transition can itself rotate the display briefly.
            if (pending == null || pending.control != Control.REFLOW) {
                for (App app : apps.values()) {
                    boolean expanding = pending != null && pending.control == Control.FULL_SCREEN && pending.app == app;
                    app.reflow = app.state == State.OPEN && !expanding;
                }
                reflowAt = SystemClock.uptimeMillis() + 350;
            }
        }

        WindowState state = readWindows();
        lastFocused = state.focused;
        boolean changed = false;
        long now = SystemClock.uptimeMillis();
        for (App app : apps.values()) {
            Caption caption = state.captions.get(app);
            if (caption == null) {
                if (now >= app.keepCaptionUntil) app.bar.hide();
                else schedule(95);
                if (app.state == State.MINIMIZED) app.seenHidden = true;
                continue;
            }
            app.windowId = caption.id;
            if (now >= app.keepCaptionUntil || app.state == State.OPENING) app.keepCaptionUntil = 0;
            app.bar.show(caption.strip, caption.maximize, caption.close, caption.exposed);
            if (app.state == State.MINIMIZED && app.seenHidden) {
                app.state = State.OPEN;
                changed = true;
            }
        }
        if (changed) refreshDesktop();

        if (launching != null) {
            Caption caption = state.captions.get(launching);
            if (caption != null) {
                App ready = launching;
                launching = null;
                ready.state = State.OPEN;
            } else if (SystemClock.uptimeMillis() >= launchDeadline) {
                failLaunch(launching);
            }
        }
        if (pending == null && launching == null && waiting.isEmpty()) reflowOne(state);
        launchNext();
        if (pending != null || launching != null || !waiting.isEmpty()
                || SystemClock.uptimeMillis() < reflowAt) schedule(95);
    }

    private void reflowOne(WindowState state) {
        if (SystemClock.uptimeMillis() < reflowAt) return;
        NotebookDesktopActivity host = desktop.get();
        for (App app : apps.values()) {
            if (!app.reflow) continue;
            Caption caption = state.captions.get(app);
            if (caption == null) {
                if (host != null && host.hasWindowFocus()) {
                    queue(app, null);
                    return;
                }
                continue;
            }
            app.reflow = false;
            Rect bounds = phoneBounds(app.slot);
            if (Math.abs(caption.frame.width() - bounds.width()) > 16
                    || Math.abs(caption.frame.height() - bounds.height()) > 16
                    || Math.abs(caption.frame.centerX() - bounds.centerX()) > 32) {
                startAction(app, Control.REFLOW);
                return;
            }
        }
    }

    private WindowState readWindows() {
        WindowState state = new WindowState();
        List<AccessibilityWindowInfo> windows = getWindows();
        Set<Integer> ids = new HashSet<>();
        for (AccessibilityWindowInfo window : windows) ids.add(window.getId());
        Region available = new Region(0, 0, display.x, display.y);
        String overlayTitle = getString(R.string.desktop_float_service_title);
        Rect frame = new Rect();
        try {
            // Layers are returned from top to bottom. Clip our drawing and hit
            // targets wherever an app or system window covers this caption.
            for (AccessibilityWindowInfo window : windows) {
                if (window.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
                        && TextUtils.equals(overlayTitle, window.getTitle())) continue;
                window.getBoundsInScreen(frame);
                if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                    readApplication(state, window, frame, available, ids);
                }
                available.op(frame, Region.Op.DIFFERENCE);
                if (available.isEmpty()) break;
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
            App app = name == null ? null : apps.get(name.toString());
            if (app == null || state.captions.containsKey(app)) return;
            Rect strip = visibleBounds(root, CAPTION_ID);
            boolean focused = window.isFocused() || window.isActive();
            if (strip == null) {
                if (focused && frame.width() >= display.x - 32 && frame.height() >= display.y - 80)
                    state.fullscreen.add(app);
                return;
            }
            if (app.windowId >= 0 && app.windowId != window.getId() && visibleIds.contains(app.windowId)) return;
            Rect maximize = visibleBounds(root, MAXIMIZE_ID);
            Rect close = visibleBounds(root, CLOSE_ID);
            if (maximize == null || close == null) return;
            Region exposed = new Region(available);
            if (!exposed.op(strip, Region.Op.INTERSECT)) return;
            Rect appFrame = new Rect();
            root.getBoundsInScreen(appFrame);
            if (appFrame.isEmpty()) appFrame.set(frame);
            state.captions.put(app, new Caption(window.getId(), focused, appFrame, strip, maximize, close, exposed));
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
        waiting.remove(app);
        app.bar.hide();
        if (lastFocused == app) lastFocused = null;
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
        for (App app : apps.values()) app.bar.hide();
        apps.clear();
        waiting.clear();
        launching = null;
        lastFocused = null;
        pending = null;
        if (connected == this) {
            connected = null;
            refreshDesktop();
        }
    }
}
