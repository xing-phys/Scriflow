package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.TextUtils;
import android.util.LruCache;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.eink.inkprobe.notebook.NotebookDesktopInkFiles.Lines;

/** Draws stored pressure outlines directly onto the Home stickers. */
final class NotebookDesktopInkPreview extends TextView {
    private static final LruCache<String, Drawing> CACHE = new LruCache<String, Drawing>(180_000) {
        @Override protected int sizeOf(String key, Drawing drawing) { return drawing.cost; }
    };
    private static final ExecutorService PREVIEWS = Executors.newSingleThreadExecutor(
        runnable -> new Thread(runnable, "desktop-ink-preview"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strike = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();
    private final int lineHeight, legacyInset;
    private final float waveHeight, waveLength;
    private String revision;
    private Drawing drawing;
    private Future<?> pending;
    private int request;
    private boolean done;

    NotebookDesktopInkPreview(NotebookDesktopUi ui) {
        super(ui.context);
        lineHeight = ui.dp(NotebookDesktopPlannerLayout.LINE_HEIGHT);
        legacyInset = ui.dp(2);
        waveHeight = ui.dp(2);
        waveLength = ui.dp(10);
        strike.setStyle(Paint.Style.STROKE);
        strike.setStrokeCap(Paint.Cap.ROUND);
        strike.setStrokeWidth(ui.dp(1));
        setTextSize(14);
        setTextColor(Color.BLACK);
        setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        setEllipsize(TextUtils.TruncateAt.END);
    }

    void bind(String label, String inkId, int lines, boolean done) {
        label(label, lines, done);
        if (!Objects.equals(revision, inkId)) {
            revision = inkId;
            load();
        }
    }

    private void label(String label, int lines, boolean done) {
        setText(label);
        this.done = done;
        invalidate();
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
        drawing = key == null ? null : CACHE.get(key);
        invalidate();
        if (!isAttachedToWindow() || drawing != null || key == null) return;
        Context context = getContext().getApplicationContext();
        int ticket = request;
        pending = PREVIEWS.submit(() -> {
            try {
                Drawing result = CACHE.get(key);
                if (result == null) {
                    result = new Drawing(NotebookDesktopInkFiles.read(context, key));
                    CACHE.put(key, result);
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
            Layout layout = getLayout();
            if (done && layout != null) {
                int left = getTotalPaddingLeft(), top = getTotalPaddingTop();
                for (int i = 0; i < layout.getLineCount(); i++) {
                    float center = top + layout.getLineBaseline(i) + getPaint().ascent() * .3f;
                    strike(canvas, left + layout.getLineLeft(i), left + layout.getLineRight(i), center);
                }
            }
            return;
        }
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
            canvas.restoreToCount(saved);
            if (done) {
                float left = x + (Math.max(line.bounds.left, line.inkBounds.left) - line.bounds.left) * scale;
                float right = x + (Math.min(line.bounds.right, line.inkBounds.right) - line.bounds.left) * scale;
                strike(canvas, left, right, top + lineHeight / 2f);
            }
        }
    }

    private void strike(Canvas canvas, float start, float end, float y) {
        if (end <= start) return;
        int waves = Math.max(1, Math.round((end - start) / waveLength));
        float length = (end - start) / waves;
        wave.rewind();
        wave.moveTo(start, y);
        for (int i = 0; i < waves; i++) {
            float left = start + i * length;
            wave.quadTo(left + length / 4f, y - waveHeight, left + length / 2f, y);
            wave.quadTo(left + 3f * length / 4f, y + waveHeight, left + length, y);
        }
        canvas.drawPath(wave, strike);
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
