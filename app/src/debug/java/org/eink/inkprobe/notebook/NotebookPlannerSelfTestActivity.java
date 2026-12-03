package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Exercises the production planner viewport with simulated native commits on Android. */
public final class NotebookPlannerSelfTestActivity extends Activity implements NotebookDesktopPlannerViewport.Host {
    private static final String TAG = "NotebookPlannerTest";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<NotebookEdits> lines = new ArrayList<>();
    private final List<NotebookDesktopPlannerViewport.Paper> papers = new ArrayList<>();
    private NotebookDesktopPlannerViewport viewport;
    private TestInk ink;
    private int edited, presented;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        NotebookDesktopUi ui = new NotebookDesktopUi(this);
        viewport = new NotebookDesktopPlannerViewport(ui, this);
        viewport.setLimits(ui.dp(185), 285, 0);
        viewport.brush(NotebookInkBackend.Tool.PEN, 1.4f, 36);
        for (int i = 0; i < 6; i++) {
            NotebookEdits line = new NotebookEdits(NotebookPage.empty().withSize(800, 215));
            lines.add(line);
            NotebookDesktopPlannerViewport.Paper paper = viewport.new Paper(line, false, false, "Line " + (i + 1));
            paper.setWillNotDraw(true); // The emulator has no Huawei stroke renderer.
            papers.add(paper);
            LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-1, -2);
            position.bottomMargin = ui.dp(3);
            viewport.rows.addView(paper, position);
        }
        viewport.setPapers(papers);
        FrameLayout root = new FrameLayout(this);
        root.addView(viewport, new FrameLayout.LayoutParams(ui.dp(320), -2));
        setContentView(root);
        viewport.setWritable(true);
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        viewport.release();
        super.onDestroy();
    }

    @Override public NotebookInkBackend create(NotebookPage page, NotebookInkBackend.Listener listener) {
        ink = new TestInk(listener);
        return ink;
    }
    @Override public void contact(boolean down) { }
    @Override public void edited(NotebookEdits line) { edited++; }
    @Override public void historyChanged() { presented++; }
    @Override public void rejected() { throw new AssertionError("Stroke rejected"); }
    @Override public void unavailable(String message) { throw new AssertionError(message); }

    private void checkBurst() {
        check(ink.ready && ink.viewPaper && ink.installs == 1, "Initial transparent surface not armed");
        NotebookPage.Point point = center(0);
        long down = SystemClock.uptimeMillis();
        finger(MotionEvent.ACTION_DOWN, down, point.x, point.y);
        check(ink.ready, "Stationary finger contact paused the pen");
        finger(MotionEvent.ACTION_UP, down, point.x, point.y);
        ink.stroke(point);
        later(100, () -> {
            check(ink.ready && ink.installs == 1, "The interval between fast strokes reset the pen");
            ink.stroke(center(1));
            later(100, () -> {
                check(edited == 2 && presented == 0, "Model edits must arrive during the burst, before repaint");
                ink.lift();
                later(375, () -> {
                    check(presented == 0 && ink.installs == 1, "Presentation ran before the pending commit");
                    ink.commit(point);
                    later(100, this::checkClippedStroke);
                });
            });
        });
    }

    private void checkClippedStroke() {
        check(presented == 1 && edited == 3 && ink.ready && ink.installs == 1,
            "An ordinary burst must present once without reinstalling the writer");
        check(lines.get(0).current().strokes.size() == 2 && lines.get(1).current().strokes.size() == 1,
            "Rapid strokes landed in the wrong rows");
        ink.stroke(center(0), center(1));
        check(lines.get(0).current().strokes.size() == 3 && lines.get(1).current().strokes.size() == 1,
            "A crossing stroke must stay in its starting row");
        later(480, () -> {
            check(ink.ready && ink.installs == 2 && presented == 2, "Clipped native trail was not cleaned once when idle");
            checkScroll();
        });
    }

    private void checkScroll() {
        int height = viewport.getHeight();
        float x = viewport.getWidth() / 2f;
        long down = SystemClock.uptimeMillis();
        finger(MotionEvent.ACTION_DOWN, down, x, height * .86f);
        finger(MotionEvent.ACTION_MOVE, down, x, height * .68f);
        finger(MotionEvent.ACTION_MOVE, down, x, height * .31f);
        finger(MotionEvent.ACTION_MOVE, down, x, height * .09f);
        check(!ink.ready && viewport.scrollPosition() > 0, "Scrolling did not pause the native overlay");
        finger(MotionEvent.ACTION_UP, down, x, height * .09f);
        later(100, () -> {
            check(ink.ready && ink.installs == 3, "Writer was not rearmed once after finger lift");
            NotebookPage.Point point = center(2);
            check(point.y >= 0 && point.y < viewport.getHeight(), "Fixture's third row is not visible");
            ink.stroke(point);
            check(lines.get(2).current().strokes.size() == 1, "Ink after a scroll used stale row bounds");
            viewport.brush(NotebookInkBackend.Tool.ERASER, 1.4f, 36);
            later(100, () -> {
                check(ink.ready && ink.installs == 4, "Tool switch did not rearm the writer");
                ink.listener.onEraseGesture(Collections.singletonList(point), 12);
                later(100, () -> {
                    check(ink.ready && ink.installs == 5, "Eraser commit did not rearm the writer");
                    check(lines.get(2).current().strokes.isEmpty(), "Eraser edited the wrong row");
                    Log.i(TAG, "PASS: rapid strokes, deferred commits, row clipping, scrolling, and eraser rearm");
                });
            });
        });
    }

    private NotebookPage.Point center(int index) {
        View paper = papers.get(index);
        int[] where = new int[2], origin = new int[2];
        paper.getLocationOnScreen(where);
        viewport.getLocationOnScreen(origin);
        RectF area = papers.get(index).writingArea();
        return new NotebookPage.Point(where[0] - origin[0] + area.centerX(),
            where[1] - origin[1] + area.centerY(), SystemClock.uptimeMillis(), 1);
    }

    private void finger(int action, long down, float x, float y) {
        MotionEvent.PointerProperties properties = new MotionEvent.PointerProperties();
        properties.id = 0;
        properties.toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords coordinates = new MotionEvent.PointerCoords();
        coordinates.x = x;
        coordinates.y = y;
        coordinates.pressure = 1;
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1,
            new MotionEvent.PointerProperties[]{properties}, new MotionEvent.PointerCoords[]{coordinates},
            0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        try { viewport.dispatchTouchEvent(event); }
        finally { event.recycle(); }
    }

    private void later(long delay, Runnable check) { main.postDelayed(check, delay); }
    private static void check(boolean passed, String message) { if (!passed) throw new AssertionError(message); }

    private final class TestInk implements NotebookInkBackend {
        private final Listener listener;
        private final View view;
        private int installs;
        private boolean ready, pending, viewPaper;

        TestInk(Listener listener) {
            this.listener = listener;
            view = new View(NotebookPlannerSelfTestActivity.this) {
                @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
                    if (w > 0 && h > 0) post(() -> listener.onGeometryReady(w, h));
                }

                @Override public boolean onTouchEvent(MotionEvent event) { listener.onFingerEvent(event); return true; }
            };
        }

        void lift() {
            check(ready, "Simulated DOWN arrived on a paused surface");
            listener.onPenStateChanged(true);
            pending = true;
            listener.onPenStateChanged(false);
        }
        void commit(NotebookPage.Point... points) {
            pending = false;
            listener.onStrokeComplete(new NotebookPage.Stroke(0, 3, Color.BLACK, Arrays.asList(points)));
        }
        void stroke(NotebookPage.Point... points) { lift(); commit(points); }
        public View view() { return view; }
        public void start() {
            ready = true;
            if (installs == 1) later(0, NotebookPlannerSelfTestActivity.this::checkBurst);
        }
        public void stop() { ready = false; }
        public void release() { stop(); }
        public void pauseForEdit() { stop(); }
        public boolean isReady() { return ready; }
        public boolean isPenDown() { return false; }
        public boolean hasPendingInput() { return pending; }
        public void useViewPaper() { viewPaper = true; }
        public boolean usesViewPaper() { return viewPaper; }
        public boolean hasGeometry(int w, int h) { return view.getWidth() == w && view.getHeight() == h; }
        public void setTool(Tool value) { }
        public void setSelectionMode(boolean value) { }
        public void setPenWidth(float value) { }
        public void setEraserWidth(float value) { }
        public void setOverlayBounds(Rect... bounds) { }
        public void redrawAfterOverlayChange() { }
        public void setPage(NotebookPage page) { installs++; }
        public void setPaperRenderer(PaperRenderer renderer) { }
        public boolean updateViewport(NotebookPage page, PaperRenderer renderer) { setPage(page); return true; }
        public boolean showScrollPreview(Bitmap preview) { return true; }
        public List<NotebookPage.Stroke> snapshotNativeStrokes() { return Collections.emptyList(); }
    }
}
