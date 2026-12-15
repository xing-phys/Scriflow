package org.eink.inkprobe.notebook;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Ordinary scrolling rows beneath a single fixed, transparent Huawei writing surface. */
final class NotebookDesktopPlannerViewport extends FrameLayout implements NotebookInkBackend.Listener {
    interface Host {
        NotebookInkBackend create(NotebookPage page, NotebookInkBackend.Listener listener) throws Exception;
        void contact(boolean down);
        void edited(NotebookEdits line);
        void historyChanged();
        void rejected();
        void unavailable(String message);
    }

    static final int LINE_ACTION_WIDTH = 34;
    private static final int LIVE_POINT_BUDGET = 36_000;
    private final NotebookDesktopUi ui;
    private final Host host;
    private final ScrollView scroll;
    final LinearLayout rows;
    private final NotebookStrokeRenderer.Cache paths = new NotebookStrokeRenderer.Cache(36_000);
    private final NotebookDesktopCompletion strike;
    private final Set<Paper> dirtyPapers = new LinkedHashSet<>();
    private final NotebookWritingGate writingGate;
    private final Runnable install = this::installSurface;
    private final Runnable present = this::presentAfterWriting;
    private final Runnable cleanUp = this::cleanUpAfterWriting;
    private final Runnable afterPaperFrame = () -> postOnAnimation(cleanUp);
    private List<Paper> papers = Collections.emptyList();
    private List<Placement> visible = Collections.emptyList();
    private NotebookInkBackend ink;
    private NotebookInkBackend.Tool tool = NotebookInkBackend.Tool.PEN;
    private float thickness, eraserWidth;
    private int maxHeight, stickerWidth, gutter;
    private int pendingScroll = -1;
    private int livePoints;
    private View pendingReveal;
    private boolean writable, failed, penDown, scrollingTouch, nativeStream, listStream;
    private boolean needsInstall = true, needsCleanUp;

    NotebookDesktopPlannerViewport(NotebookDesktopUi ui, Host host) {
        super(ui.context);
        this.ui = ui;
        this.host = host;
        strike = new NotebookDesktopCompletion(ui);
        writingGate = new NotebookWritingGate(SystemClock::uptimeMillis, new NotebookWritingGate.Scheduler() {
            @Override public void postDelayed(Runnable task, long delay) {
                NotebookDesktopPlannerViewport.this.postDelayed(task, delay);
            }
            @Override public void removeCallbacks(Runnable task) {
                NotebookDesktopPlannerViewport.this.removeCallbacks(task);
            }
        }, () -> scrollingTouch || ink != null && ink.hasPendingInput());
        // Settle at finger-up so a subsequent pen stroke can start on the newly visible rows.
        scroll = new ScrollView(ui.context) {
            @Override public void fling(int velocityY) { }
            @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
                super.onScrollChanged(x, y, oldX, oldY);
                if (!needsInstall) pauseSurface();
                requestInstall();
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
        requestInstall();
    }

    void brush(NotebookInkBackend.Tool tool, float thickness, float eraser) {
        this.tool = tool;
        this.thickness = thickness;
        eraserWidth = eraser;
        pauseSurface();
        requestInstall();
    }

    float previewScale() {
        return Math.max(1, getWidth() - ui.dp(LINE_ACTION_WIDTH + gutter) - 2) / (float) stickerWidth;
    }

    void setWritable(boolean value) {
        if (writable == value) return;
        writable = value;
        if (value) {
            writingGate.resume();
            requestInstall();
        } else {
            writingGate.suspend();
            pauseSurface();
        }
    }

    boolean gestureActive() {
        return penDown || tool != NotebookInkBackend.Tool.PEN && ink != null && ink.hasPendingInput();
    }

    void afterWriting(Runnable task) { writingGate.defer(task); }

    void pauseSurface() {
        removeCallbacks(install);
        boolean wasInstalled = !needsInstall;
        needsInstall = true;
        if (ink != null && !failed && wasInstalled) {
            // Complete queued pen-ups against the old geometry before replacing the layout.
            ink.pauseForEdit();
            if (!failed && ink.hasGeometry(getWidth(), getHeight())) ink.showScrollPreview(null);
        }
        presentEdits();
        cancelPresentation();
    }

    void refreshInk() {
        preparePaths(visible);
        for (Placement line : visible) line.paper.invalidate();
        requestInstall();
    }

    void release() {
        writingGate.close();
        cancelPresentation();
        removeCallbacks(install);
        if (ink == null) return;
        ink.release();
        removeView(ink.view());
        ink = null;
        visible = Collections.emptyList();
        paths.clear();
        dirtyPapers.clear();
        penDown = scrollingTouch = nativeStream = listStream = false;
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
        if (changed) pauseSurface();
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
        requestInstall();
    }

    private void requestInstall() {
        removeCallbacks(install);
        if (needsInstall && writable && !failed && !scrollingTouch) post(install);
    }

    private void installSurface() {
        if (!needsInstall || !writable || failed || gestureActive() || scrollingTouch || getWidth() == 0 || getHeight() == 0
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
        presentEdits();
        cancelPresentation();
        visible = placements();
        preparePaths(visible);
        ink.setPage(NotebookPage.empty().withSize(getWidth(), getHeight()));
        ink.setTool(tool);
        ink.setPenWidth(Math.min(1024, thickness * previewScale()));
        ink.setEraserWidth(eraserWidth * previewScale() / 4);
        ink.setOverlayBounds(excludedAreas());
        needsInstall = needsCleanUp = false;
        livePoints = 0;
        if (!visible.isEmpty()) ink.start();
    }

    private void presentEdits() {
        if (dirtyPapers.isEmpty()) return;
        preparePaths(visible);
        for (Paper paper : dirtyPapers) paper.invalidate();
        dirtyPapers.clear();
        host.historyChanged();
    }

    private void presentAfterWriting() {
        presentEdits();
        if (needsCleanUp && !needsInstall && !scrollingTouch) {
            // Let the normal View publish the accepted ink before clearing a clipped native trail.
            postOnAnimation(afterPaperFrame);
        }
    }

    private void cleanUpAfterWriting() {
        if (!needsCleanUp || needsInstall || !writable || failed || scrollingTouch) return;
        if (!writingGate.isQuiet()) {
            writingGate.defer(present);
            return;
        }
        needsInstall = true;
        installSurface();
    }

    private void cancelPresentation() {
        writingGate.cancel(present);
        removeCallbacks(afterPaperFrame);
        removeCallbacks(cleanUp);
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

    private void preparePaths(List<Placement> placements) {
        List<NotebookPage> pages = new ArrayList<>();
        for (Placement line : placements) pages.add(line.paper.edits.current());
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
        if (action == MotionEvent.ACTION_DOWN) scrollingTouch = true;
        scroll.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            scrollingTouch = false;
            if (needsInstall) requestInstall();
            else if (needsCleanUp) writingGate.defer(present);
        }
    }

    @Override public void onGeometryReady(int width, int height) {
        needsInstall = true;
        requestInstall();
    }
    @Override public void onReady() { }

    @Override public void onPenStateChanged(boolean down) {
        penDown = down;
        writingGate.contact(down);
        if (!down && needsInstall) requestInstall();
        host.contact(down);
    }

    @Override public void onStrokeComplete(NotebookPage.Stroke stroke) {
        NotebookPage.Point start = stroke.points.get(0);
        Placement line = hit(start.x, start.y);
        boolean intact = false;
        if (line != null) {
            try {
                List<NotebookPage.Stroke> parts = new ArrayList<>();
                RectF box = line.bounds;
                boolean inside = true;
                for (NotebookPage.Point point : stroke.points) {
                    if (!box.contains(point.x, point.y)) { inside = false; break; }
                }
                List<List<NotebookPage.Point>> pieces = inside ? Collections.singletonList(stroke.points)
                    : NotebookViewport.clip(stroke.points, box.left, box.top, box.right, box.bottom);
                for (List<NotebookPage.Point> piece : pieces) {
                    parts.add(new NotebookPage.Stroke(stroke.penType, stroke.width / line.scale, stroke.color,
                        line.local(piece, true), stroke.captureScale * line.scale, stroke.captureWidth));
                }
                if (line.paper.edits.appendAll(parts)) {
                    edited(line);
                    intact = inside && !line.paper.completed;
                }
            } catch (IllegalArgumentException limit) {
                host.rejected();
            }
        }
        livePoints += stroke.points.size();
        needsCleanUp |= !intact || livePoints >= LIVE_POINT_BUDGET;
        // Keep the native pen armed throughout ordinary writing, as in Notes.
        writingGate.defer(present);
    }

    @Override public void onEraseGesture(List<NotebookPage.Point> path, float radius) {
        Placement line = origin(path);
        if (line != null && line.paper.edits.erase(line.local(path, false), radius / line.scale)) edited(line);
        finishEraser();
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
        finishEraser();
    }

    private void finishEraser() {
        // The backend pauses at eraser UP until its temporary track is removed.
        needsInstall = true;
        requestInstall();
    }

    private Placement origin(List<NotebookPage.Point> path) {
        return path.isEmpty() ? null : hit(path.get(0).x, path.get(0).y);
    }

    private void edited(Placement line) {
        dirtyPapers.add(line.paper);
        host.edited(line.paper.edits);
    }

    @Override public void onError(String message) {
        if (failed) return;
        failed = true;
        presentEdits();
        cancelPresentation();
        removeCallbacks(install);
        host.unavailable(message);
        post(this::release);
    }

    class Paper extends View {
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
            setMeasuredDimension(width, resolveSize(Math.min(height, ui.dp(legacy ? 140 : 108)) + 2, heightSpec));
        }

        void setCompleted(boolean completed) {
            this.completed = completed;
            invalidate();
        }

        float pageScale() {
            NotebookPage page = edits.current();
            float width = Math.max(0, getWidth() - getPaddingLeft() - getPaddingRight() - 2f);
            float height = Math.max(0, getHeight() - getPaddingTop() - getPaddingBottom() - 2f);
            return Math.min(width / page.width, height / page.height);
        }

        RectF writingArea() {
            NotebookPage page = edits.current();
            float scale = pageScale();
            float width = scale * page.width, height = scale * page.height;
            float left = getLayoutDirection() == LAYOUT_DIRECTION_RTL
                ? getWidth() - getPaddingRight() - width - 1 : getPaddingLeft() + 1;
            float top = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom() - height) / 2;
            return new RectF(left, top, left + width, top + height);
        }

        boolean showsInk() { return true; }

        @Override protected void onDraw(Canvas canvas) {
            RectF area = writingArea();
            if (getBackground() == null) {
                paint.setColor(NotebookDesktopUi.RULE);
                paint.setStrokeWidth(Math.max(1, ui.dp(1)));
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawRoundRect(area, ui.dp(3), ui.dp(3), paint);
            }
            if (!showsInk()) return;
            int saved = canvas.save();
            NotebookPage page = edits.current();
            float scale = pageScale();
            float left = page.width, right = 0;
            try {
                canvas.clipRect(area);
                canvas.translate(area.left, area.top);
                canvas.scale(scale, scale);
                paint.setColorFilter(completed ? NotebookDesktopCompletion.INK_FILTER : null);
                for (NotebookPage.Stroke stroke : page.strokes) {
                    paths.draw(canvas, stroke, paint);
                    if (completed) {
                        left = Math.min(left, stroke.minX - stroke.width);
                        right = Math.max(right, stroke.maxX + stroke.width);
                    }
                }
            } catch (RuntimeException error) {
                post(() -> onError(error.toString()));
            } finally {
                paint.setColorFilter(null);
                canvas.restoreToCount(saved);
            }
            if (completed) strike.draw(canvas, Math.max(area.left, area.left + left * scale),
                Math.min(area.right, area.left + right * scale), area.centerY());
        }
    }

    /** A finger opens the picker. The shared native pen treats this as a separate writing row. */
    final class TimePaper extends Paper {
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final NotebookIconDrawable clock;
        private final String prompt;
        private String label = "";

        TimePaper(NotebookEdits edits, String prompt, Runnable picker) {
            super(edits, false, false, prompt);
            this.prompt = prompt;
            clock = ui.symbol(NotebookIconDrawable.Icon.HISTORY, NotebookDesktopPlannerLayout.TIME_ICON_SIZE);
            int inset = ui.dp(NotebookDesktopPlannerLayout.TIME_INSET);
            int vertical = ui.dp(NotebookDesktopPlannerLayout.TIME_VERTICAL_INSET);
            setBackground(ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 9));
            setPaddingRelative(inset + clock.getBounds().width() + ui.dp(NotebookDesktopPlannerLayout.TIME_ICON_GAP),
                vertical, ui.dp(NotebookDesktopPlannerLayout.TIME_ACTION_WIDTH + NotebookDesktopPlannerLayout.TIME_ICON_GAP), vertical);
            text.setColor(Color.BLACK);
            text.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
            text.setFontFeatureSettings("tnum");
            setFocusable(true);
            setOnClickListener(view -> picker.run());
        }

        void showTime(String value) {
            if (label.equals(value)) return;
            label = value;
            setContentDescription(label.isEmpty() ? prompt : prompt + ", " + label);
            invalidate();
        }

        @Override boolean showsInk() { return label.isEmpty(); }

        @Override public boolean onTouchEvent(MotionEvent event) {
            return stylus(event) || super.onTouchEvent(event);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int inset = ui.dp(NotebookDesktopPlannerLayout.TIME_INSET);
            int size = clock.getBounds().width();
            int left = rtl ? getWidth() - inset - size : inset;
            int top = (getHeight() - size) / 2;
            clock.setBounds(left, top, left + size, top + size);
            clock.draw(canvas);
            if (label.isEmpty()) return;
            RectF area = writingArea();
            CharSequence value = TextUtils.ellipsize(label, text, area.width(), TextUtils.TruncateAt.END);
            float x = rtl ? area.right - text.measureText(value, 0, value.length()) : area.left;
            canvas.drawText(value, 0, value.length(), x, area.centerY() - (text.ascent() + text.descent()) / 2f, text);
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
