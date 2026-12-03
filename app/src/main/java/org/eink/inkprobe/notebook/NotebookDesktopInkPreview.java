package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.eink.inkprobe.notebook.NotebookDesktopInkFiles.Lines;

/** Draws pressure outlines directly onto Home and the editor's inactive lines. */
final class NotebookDesktopInkPreview extends TextView {
    private static final LruCache<String, Drawing> CACHE = new LruCache<String, Drawing>(180_000) {
        @Override protected int sizeOf(String key, Drawing drawing) { return drawing.cost; }
    };
    private static final ExecutorService PREVIEWS = Executors.newSingleThreadExecutor(
        runnable -> new Thread(runnable, "desktop-ink-preview"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int lineHeight, legacyInset;
    private String revision;
    private NotebookPage draftLine;
    private boolean legacyDraft;
    private Drawing drawing;
    private Future<?> pending;
    private int request;

    NotebookDesktopInkPreview(NotebookDesktopUi ui) {
        super(ui.context);
        lineHeight = ui.dp(NotebookDesktopPlannerLayout.LINE_HEIGHT);
        legacyInset = ui.dp(2);
        setTextSize(14);
        setTextColor(Color.BLACK);
        setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        setEllipsize(TextUtils.TruncateAt.END);
    }

    void bind(String label, String inkId, int lines, boolean done) {
        label(label, lines, done);
        if (draftLine != null || !Objects.equals(revision, inkId)) {
            revision = inkId;
            draftLine = null;
            load();
        }
    }

    void bindDraft(String label, NotebookPage page, boolean legacy) {
        label(label, 1, false);
        draftLine = page;
        legacyDraft = legacy;
        revision = null;
        load();
    }

    private void label(String label, int lines, boolean done) {
        setText(label);
        setPaintFlags(done ? getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
            : getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
        setMaxLines(lines > 0 ? 1 : 3);
        setMinHeight((int) Math.min(0x00ffffffL, (long) Math.max(1, lines) * lineHeight));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        load();
    }

    @Override protected void onDetachedFromWindow() {
        cancel();
        super.onDetachedFromWindow();
    }

    private void cancel() {
        ++request;
        if (pending != null) pending.cancel(true);
        pending = null;
    }

    private void load() {
        cancel();
        String key = revision;
        NotebookPage draft = draftLine;
        boolean legacy = legacyDraft;
        drawing = key == null ? null : CACHE.get(key);
        invalidate();
        if (!isAttachedToWindow() || drawing != null || (key == null && (draft == null || draft.strokes.isEmpty()))) return;
        Context context = getContext().getApplicationContext();
        int ticket = request;
        pending = PREVIEWS.submit(() -> {
            try {
                Drawing result = key == null ? null : CACHE.get(key);
                if (result == null) {
                    Lines lines = key == null ? new Lines(Collections.singletonList(draft), legacy)
                        : NotebookDesktopInkFiles.read(context, key);
                    result = new Drawing(lines);
                    if (key != null) CACHE.put(key, result);
                }
                Drawing ready = result;
                MAIN.post(() -> {
                    if (ticket != request) return;
                    drawing = ready;
                    invalidate();
                });
            } catch (IOException | RuntimeException unavailable) {
                // Leave the accessible entry label visible if its outlines cannot be replayed.
            }
        });
    }

    @Override protected void onDraw(Canvas canvas) {
        if (drawing == null || getWidth() == 0) {
            super.onDraw(canvas);
            return;
        }
        boolean done = (getPaintFlags() & Paint.STRIKE_THRU_TEXT_FLAG) != 0;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < drawing.lines.size(); i++) {
            Line line = drawing.lines.get(i);
            int inset = line.legacy ? legacyInset : 0;
            float top = i * (float) lineHeight;
            if (line.ink.isEmpty() || canvas.quickReject(0, top, getWidth(), top + lineHeight, Canvas.EdgeType.AA))
                continue;
            float scale = Math.min(getWidth() / line.bounds.width(),
                (lineHeight - 2f * inset) / line.bounds.height());
            float x = rtl ? getWidth() - line.bounds.width() * scale : 0;
            float y = top + (lineHeight - line.bounds.height() * scale) / 2f;
            int saved = canvas.save();
            canvas.translate(x, y);
            canvas.scale(scale, scale);
            canvas.translate(-line.bounds.left, -line.bounds.top);
            canvas.clipRect(line.bounds);
            for (int s = 0; s < line.ink.size(); s++)
                NotebookStrokeRenderer.drawOutline(canvas, line.ink.get(s), paint, line.outlines.get(s));
            if (done) {
                paint.setColor(Color.BLACK);
                paint.setStrokeWidth(0);
                canvas.drawLine(line.inkBounds.left, line.bounds.centerY(), line.inkBounds.right,
                    line.bounds.centerY(), paint);
            }
            canvas.restoreToCount(saved);
        }
    }

    private static final class Drawing {
        final List<Line> lines = new ArrayList<>();
        final int cost;

        Drawing(Lines input) {
            long points = 0;
            for (NotebookPage page : input.pages) {
                lines.add(new Line(page, lines.isEmpty() && input.legacyFirst));
                points += page.pointCount + 256L;
            }
            cost = (int) Math.min(Integer.MAX_VALUE, Math.max(1, points));
        }
    }

    private static final class Line {
        final boolean legacy;
        final RectF bounds, inkBounds = new RectF();
        final List<NotebookPage.Stroke> ink;
        final List<Path> outlines = new ArrayList<>();

        Line(NotebookPage page, boolean legacy) {
            this.legacy = legacy;
            ink = page.strokes;
            for (NotebookPage.Stroke stroke : ink) {
                Path outline = NotebookStrokeRenderer.path(stroke, () -> false);
                outlines.add(outline);
                float padding = 2 * Math.max(stroke.width * stroke.maxPressure, 1 / stroke.captureScale);
                inkBounds.union(stroke.minX - padding, stroke.minY - padding,
                    stroke.maxX + padding, stroke.maxY + padding);
            }
            bounds = new RectF(0, 0, page.width, page.height);
            if (legacy && !inkBounds.isEmpty()) bounds.intersect(inkBounds);
        }
    }
}
