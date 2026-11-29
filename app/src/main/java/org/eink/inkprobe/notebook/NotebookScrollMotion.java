package org.eink.inkprobe.notebook;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

/** Measures release velocity without affecting where the page goes while a finger is down. */
final class NotebookScrollMotion {
    private static final long STATIONARY_MS = 80;
    private final OverScroller scroller;
    private final int minimumVelocity, maximumVelocity;
    private final float motionThreshold;
    private VelocityTracker velocity;
    private float lastX, lastY;
    private long lastMotion;

    NotebookScrollMotion(Context context) {
        scroller = new OverScroller(context);
        ViewConfiguration configuration = ViewConfiguration.get(context);
        minimumVelocity = configuration.getScaledMinimumFlingVelocity();
        maximumVelocity = configuration.getScaledMaximumFlingVelocity();
        motionThreshold = context.getResources().getDisplayMetrics().density;
    }

    void begin(MotionEvent event) {
        cancelDrag();
        velocity = VelocityTracker.obtain();
        lastX = event.getX();
        lastY = event.getY();
        lastMotion = event.getEventTime();
        velocity.addMovement(event);
    }

    void track(MotionEvent event) {
        if (velocity == null) return;
        float x = event.getX(), y = event.getY();
        if (Math.abs(x - lastX) + Math.abs(y - lastY) >= motionThreshold) {
            lastX = x;
            lastY = y;
            lastMotion = event.getEventTime();
        }
        velocity.addMovement(event);
    }

    boolean tracking() { return velocity != null; }

    void cancelDrag() {
        if (velocity == null) return;
        velocity.recycle();
        velocity = null;
    }

    boolean release(MotionEvent event, int pointer, int speed, NotebookViewport view, float scroll) {
        if (velocity == null) return false;
        track(event);
        velocity.computeCurrentVelocity(1000, maximumVelocity);
        float x = -velocity.getXVelocity(pointer), y = -velocity.getYVelocity(pointer);
        cancelDrag();
        if (event.getEventTime() - lastMotion > STATIONARY_MS) return false;
        float scale = speed / 100f;
        int vx = Math.abs(x) >= minimumVelocity ? Math.round(x * scale) : 0;
        int vy = Math.abs(y) >= minimumVelocity ? Math.round(y * scale) : 0;
        int left = Math.round(view.pan), top = Math.round(scroll);
        int right = Math.round(view.maxPan()), bottom = Math.round(view.maxScroll());
        int first = Math.round(view.clampScroll(0));
        if (vx > 0 && left >= right || vx < 0 && left <= 0) vx = 0;
        if (vy > 0 && top >= bottom || vy < 0 && top <= first) vy = 0;
        if (vx == 0 && vy == 0) return false;
        scroller.fling(left, top, vx, vy, 0, right, first, bottom);
        return true;
    }

    boolean advance() { return scroller.computeScrollOffset(); }
    boolean finished() { return scroller.isFinished(); }
    int x() { return scroller.getCurrX(); }
    int y() { return scroller.getCurrY(); }
    void stop() { scroller.forceFinished(true); }
}
