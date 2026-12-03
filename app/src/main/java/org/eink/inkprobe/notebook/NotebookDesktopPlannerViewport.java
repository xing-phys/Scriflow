package org.eink.inkprobe.notebook;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Ordinary scrolling rows beneath a single fixed, transparent Huawei writing surface. */
final class NotebookDesktopPlannerViewport extends FrameLayout implements NotebookInkBackend.Listener {
    interface Host {
        NotebookInkBackend create(NotebookPage page, NotebookInkBackend.Listener listener) throws Exception;
        void contact(boolean down);
        void edited(NotebookEdits line);
        void rejected();
        void unavailable(String message);
    }

    static final int LINE_ACTION_WIDTH = 34;
    private final NotebookDesktopUi ui;
    private final Host host;
    private final ScrollView scroll;
    final LinearLayout rows;
    private final NotebookStrokeRenderer.Cache paths = new NotebookStrokeRenderer.Cache(36_000);
    private final Runnable install = this::installSurface;
    private List<Paper> papers = Collections.emptyList();
    private List<Placement> visible = Collections.emptyList();
    private NotebookInkBackend ink;
    private NotebookInkBackend.Tool tool = NotebookInkBackend.Tool.PEN;
    private float thickness, eraserWidth;
    private int maxHeight, stickerWidth, gutter;
    private int pendingScroll = -1;
    private View pendingReveal;
    private boolean writable, failed, penDown, scrollingTouch, nativeStream, listStream, resetPending;

    NotebookDesktopPlannerViewport(NotebookDesktopUi ui, Host host) {
        super(ui.context);
        this.ui = ui;
        this.host = host;
        // Settle at finger-up so a subsequent pen stroke can start on the newly visible rows.
        scroll = new ScrollView(ui.context) {
            @Override public void fling(int velocityY) { }
            @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
                super.onScrollChanged(x, y, oldX, oldY);
                pauseSurface();
                prepareVisiblePaths();
                requestInstall(0);
            }
        };
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setSmoothScrollingEnabled(false);
        rows = ui.column();
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    }

    void setLimits(int maxHeight, int stickerWidth, int gutter) {
        this.maxHeight = maxHeight;
        this.stickerWidth = stickerWidth;
        this.gutter = gutter;
        pauseSurface();
        requestLayout();
    }

    void setPapers(List<Paper> papers) {
        this.papers = papers;
        requestInstall(0);
    }

    void brush(NotebookInkBackend.Tool tool, float thickness, float eraser) {
        this.tool = tool;
        this.thickness = thickness;
        eraserWidth = eraser;
        pauseSurface();
        requestInstall(0);
    }

    float previewScale() {
        return Math.max(1, getWidth() - ui.dp(LINE_ACTION_WIDTH + gutter) - 2) / (float) stickerWidth;
    }

    void setWritable(boolean value) {
        if (writable == value) return;
        writable = value;
        if (value) requestInstall(0);
        else pauseSurface();
    }

    boolean gestureActive() {
        return penDown || tool != NotebookInkBackend.Tool.PEN && ink != null && ink.hasPendingInput();
    }

    void pauseSurface() {
        removeCallbacks(install);
        if (ink == null || failed) return;
        // Complete queued pen-ups against the old geometry before replacing the layout.
        ink.pauseForEdit();
        if (!failed && ink.hasGeometry(getWidth(), getHeight())) ink.showScrollPreview(null);
    }

    void refreshInk() {
        prepareVisiblePaths();
        for (Placement line : visible) line.paper.invalidate();
        requestInstall(0);
    }

    void release() {
        removeCallbacks(install);
        if (ink == null) return;
        ink.release();
        removeView(ink.view());
        ink = null;
        visible = Collections.emptyList();
        paths.clear();
        resetPending = penDown = scrollingTouch = nativeStream = listStream = false;
        removeCallbacks(install);
    }

    int scrollPosition() { return scroll.getScrollY(); }

    void restoreScroll(int y) {
        pendingScroll = y;
        requestLayout();
    }

    void reveal(View row) {
        pendingReveal = row;
        requestLayout();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? maxHeight
            : Math.min(maxHeight, MeasureSpec.getSize(heightSpec));
        scroll.measure(widthSpec, MeasureSpec.makeMeasureSpec(Math.max(0, height), MeasureSpec.AT_MOST));
        int width = scroll.getMeasuredWidth();
        height = scroll.getMeasuredHeight();
        if (ink != null) ink.view().measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        setMeasuredDimension(width, height);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        scroll.layout(0, 0, getWidth(), getHeight());
        if (ink != null) ink.view().layout(0, 0, getWidth(), getHeight());
        if (pendingScroll >= 0) {
            scroll.scrollTo(0, pendingScroll);
            pendingScroll = -1;
        }
        if (pendingReveal != null && pendingReveal.isAttachedToWindow()) {
            Rect area = new Rect(0, 0, pendingReveal.getWidth(), pendingReveal.getHeight());
            rows.offsetDescendantRectToMyCoords(pendingReveal, area);
            scroll.requestChildRectangleOnScreen(rows, area, true);
        }
        pendingReveal = null;
        if (changed) pauseSurface();
        requestInstall(0);
    }

    private void requestInstall(int delay) {
        resetPending = true;
        removeCallbacks(install);
        if (writable && !failed) postDelayed(install, delay);
    }

    private void installSurface() {
        if (!writable || failed || gestureActive() || scrollingTouch || getWidth() == 0 || getHeight() == 0
                || !isAttachedToWindow()) return;
        if (ink == null) {
            if (papers.isEmpty()) return;
            try {
                // A sized seed receives the holder geometry callback without arming the native pen.
                ink = host.create(NotebookPage.empty().withSize(1, 1), this);
                ink.useViewPaper();
                ink.view().setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                addView(ink.view(), new FrameLayout.LayoutParams(-1, -1));
            } catch (Exception error) {
                onError(error.toString());
            }
            return;
        }
        if (!ink.hasGeometry(getWidth(), getHeight())) return;
        ink.pauseForEdit();
        if (failed) return;
        visible = placements();
        prepareVisiblePaths();
        ink.setPage(NotebookPage.empty().withSize(getWidth(), getHeight()));
        ink.setTool(tool);
        ink.setPenWidth(Math.min(1024, thickness * previewScale()));
        ink.setEraserWidth(eraserWidth * previewScale() / 4);
        ink.setOverlayBounds(excludedAreas());
        resetPending = false;
        if (!visible.isEmpty()) ink.start();
    }

    private List<Placement> placements() {
        List<Placement> result = new ArrayList<>();
        int[] origin = new int[2], position = new int[2];
        getLocationOnScreen(origin);
        for (Paper paper : papers) {
            if (paper.getWidth() <= 2 || paper.getHeight() <= 2) continue;
            paper.getLocationOnScreen(position);
            RectF area = paper.writingArea();
            float scale = paper.pageScale();
            area.offset(position[0] - origin[0], position[1] - origin[1]);
            float left = area.left, top = area.top;
            if (area.intersect(0, 0, getWidth(), getHeight()))
                result.add(new Placement(paper, area, left, top, scale));
        }
        return result;
    }

    private Rect[] excludedAreas() {
        int[] origin = new int[2];
        getLocationOnScreen(origin);
        List<Rect> exclusions = new ArrayList<>();
        int below = 0;
        for (Placement line : visible) {
            RectF box = line.bounds;
            int left = (int) Math.ceil(box.left), top = (int) Math.ceil(box.top);
            int right = (int) Math.floor(box.right), bottom = (int) Math.floor(box.bottom);
            if (left >= right || top >= bottom) continue;
            exclude(exclusions, origin, 0, below, getWidth(), top);
            exclude(exclusions, origin, 0, top, left, bottom);
            exclude(exclusions, origin, right, top, getWidth(), bottom);
            below = bottom;
        }
        exclude(exclusions, origin, 0, below, getWidth(), getHeight());
        return exclusions.toArray(new Rect[0]);
    }

    private static void exclude(List<Rect> areas, int[] origin, int left, int top, int right, int bottom) {
        if (left < right && top < bottom)
            areas.add(new Rect(left + origin[0], top + origin[1], right + origin[0], bottom + origin[1]));
    }

    private void prepareVisiblePaths() {
        List<NotebookPage> pages = new ArrayList<>();
        for (Placement line : placements()) pages.add(line.paper.edits.current());
        paths.prepare(pages);
    }

    private Placement hit(float x, float y) {
        for (Placement line : visible) if (line.bounds.contains(x, y)) return line;
        return null;
    }

    private static boolean stylus(MotionEvent event) {
        int type = event.getToolType(0);
        return type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER
            || type == MotionEvent.TOOL_TYPE_UNKNOWN && event.isFromSource(InputDevice.SOURCE_STYLUS);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            boolean pen = stylus(event);
            nativeStream = ink != null && !failed && (event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                || pen && hit(event.getX(), event.getY()) != null);
            listStream = !nativeStream && !gestureActive();
        }
        if (nativeStream && ink != null) ink.view().dispatchTouchEvent(event);
        else if (listStream) sendToList(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) nativeStream = listStream = false;
        return true;
    }

    @Override public void onFingerEvent(MotionEvent event) { sendToList(event); }

    private void sendToList(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            scrollingTouch = true;
            pauseSurface();
        }
        scroll.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            scrollingTouch = false;
            requestInstall(0);
        }
    }

    @Override public void onGeometryReady(int width, int height) { requestInstall(0); }
    @Override public void onReady() { }

    @Override public void onPenStateChanged(boolean down) {
        penDown = down;
        if (!down && resetPending) requestInstall(45);
        host.contact(down);
    }

    @Override public void onStrokeComplete(NotebookPage.Stroke stroke) {
        NotebookPage.Point start = stroke.points.get(0);
        Placement line = hit(start.x, start.y);
        if (line != null) {
            try {
                List<NotebookPage.Stroke> parts = new ArrayList<>();
                RectF box = line.bounds;
                for (List<NotebookPage.Point> piece : NotebookViewport.clip(stroke.points,
                        box.left, box.top, box.right, box.bottom)) {
                    parts.add(new NotebookPage.Stroke(stroke.penType, stroke.width / line.scale, stroke.color,
                        line.local(piece, true), stroke.captureScale * line.scale, stroke.captureWidth));
                }
                if (line.paper.edits.appendAll(parts)) edited(line);
            } catch (IllegalArgumentException limit) {
                host.rejected();
            }
        }
        // Leave the live track until the ordinary View has drawn the accepted stroke.
        requestInstall(45);
    }

    @Override public void onEraseGesture(List<NotebookPage.Point> path, float radius) {
        Placement line = origin(path);
        if (line != null && line.paper.edits.erase(line.local(path, false), radius / line.scale)) edited(line);
        requestInstall(0);
    }

    @Override public void onLassoGesture(List<NotebookPage.Point> path) {
        Placement line = origin(path);
        if (line != null) {
            NotebookPage page = line.paper.edits.current();
            RectF box = line.bounds;
            List<NotebookPage.Point> clipped = NotebookRegionEraser.clip(path,
                box.left, box.top, box.right, box.bottom);
            NotebookLasso.Selection selection = NotebookLasso.select(page, line.local(clipped, true));
            if (!selection.isEmpty()) {
                line.paper.edits.editSelection(selection, NotebookLasso.Action.DELETE, 0, 0);
                edited(line);
            }
        }
        requestInstall(0);
    }

    private Placement origin(List<NotebookPage.Point> path) {
        return path.isEmpty() ? null : hit(path.get(0).x, path.get(0).y);
    }

    private void edited(Placement line) {
        prepareVisiblePaths();
        line.paper.invalidate();
        host.edited(line.paper.edits);
    }

    @Override public void onError(String message) {
        if (failed) return;
        failed = true;
        removeCallbacks(install);
        host.unavailable(message);
        post(this::release);
    }

    final class Paper extends View {
        private final NotebookEdits edits;
        private final boolean legacy;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean completed;

        Paper(NotebookEdits edits, boolean legacy, boolean completed, String description) {
            super(ui.context);
            this.edits = edits;
            this.legacy = legacy;
            this.completed = completed;
            setContentDescription(description);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            NotebookPage page = edits.current();
            int height = Math.max(1, Math.round((width - 2f) * page.height / page.width));
            setMeasuredDimension(width, Math.min(height, ui.dp(legacy ? 140 : 108)) + 2);
        }

        void setCompleted(boolean completed) {
            this.completed = completed;
            invalidate();
        }

        float pageScale() {
            NotebookPage page = edits.current();
            return Math.min((getWidth() - 2f) / page.width, (getHeight() - 2f) / page.height);
        }

        RectF writingArea() {
            NotebookPage page = edits.current();
            float scale = pageScale();
            float width = scale * page.width, height = scale * page.height;
            float left = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getWidth() - width - 1 : 1;
            float top = (getHeight() - height) / 2;
            return new RectF(left, top, left + width, top + height);
        }

        @Override protected void onDraw(Canvas canvas) {
            RectF area = writingArea();
            paint.setColor(NotebookDesktopUi.RULE);
            paint.setStrokeWidth(Math.max(1, ui.dp(1)));
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawRoundRect(area, ui.dp(3), ui.dp(3), paint);
            int saved = canvas.save();
            try {
                canvas.clipRect(area);
                canvas.translate(area.left, area.top);
                canvas.scale(pageScale(), pageScale());
                NotebookPage page = edits.current();
                for (NotebookPage.Stroke stroke : page.strokes) paths.draw(canvas, stroke, paint);
                if (completed && !page.strokes.isEmpty()) {
                    paint.setColor(Color.BLACK);
                    paint.setStrokeWidth(0);
                    canvas.drawLine(0, page.height / 2f, page.width, page.height / 2f, paint);
                }
            } catch (RuntimeException error) {
                post(() -> onError(error.toString()));
            } finally { canvas.restoreToCount(saved); }
        }
    }

    private static final class Placement {
        final Paper paper;
        final RectF bounds;
        final float left, top, scale;

        Placement(Paper paper, RectF bounds, float left, float top, float scale) {
            this.paper = paper;
            this.bounds = bounds;
            this.left = left;
            this.top = top;
            this.scale = scale;
        }

        List<NotebookPage.Point> local(List<NotebookPage.Point> input, boolean clamp) {
            NotebookPage page = paper.edits.current();
            List<NotebookPage.Point> points = new ArrayList<>(input.size());
            for (NotebookPage.Point p : input) {
                float x = (p.x - left) / scale, y = (p.y - top) / scale;
                if (clamp) {
                    x = Math.max(0, Math.min(page.width, x));
                    y = Math.max(0, Math.min(page.height, y));
                }
                points.add(new NotebookPage.Point(x, y, p.time, p.pressure));
            }
            return points;
        }
    }
}
