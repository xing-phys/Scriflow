package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.LruCache;
import android.view.Gravity;
import android.widget.TextView;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** A cropped preview of a saved handwriting revision, replayed off the Home UI thread. */
final class NotebookDesktopInkPreview extends TextView {
    private static final int MAX_WIDTH = 512, MAX_HEIGHT = 96;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private static final ExecutorService PREVIEWS = Executors.newSingleThreadExecutor(
        runnable -> new Thread(runnable, "desktop-ink-preview"));

    private final String inkId;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF destination = new RectF();
    private final int inset;
    private Bitmap preview;
    private Future<?> pending;

    NotebookDesktopInkPreview(NotebookDesktopUi ui, String inkId, String label) {
        super(ui.context);
        this.inkId = inkId;
        inset = ui.dp(4);
        setText(label);
        setTextSize(14);
        setTextColor(Color.BLACK);
        setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        preview = CACHE.get(inkId);
        if (preview != null) return;
        Context context = getContext().getApplicationContext();
        pending = PREVIEWS.submit(() -> {
            try {
                Bitmap result = CACHE.get(inkId);
                if (result == null) {
                    result = render(NotebookDesktopInkFiles.read(context, inkId));
                    if (result == null) return;
                    CACHE.put(inkId, result);
                }
                Bitmap ready = result;
                post(() -> {
                    if (!isAttachedToWindow()) return;
                    preview = ready;
                    invalidate();
                });
            } catch (IOException | RuntimeException unavailable) {
                // Keep the accessible row and its title when a preview cannot be replayed.
            }
        });
    }

    @Override protected void onDetachedFromWindow() {
        if (pending != null) pending.cancel(true);
        pending = null;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (preview == null || getHeight() <= 2 * inset || getWidth() == 0) {
            super.onDraw(canvas);
            return;
        }
        float scale = Math.min((float) getWidth() / preview.getWidth(),
            (float) (getHeight() - 2 * inset) / preview.getHeight());
        float width = preview.getWidth() * scale;
        float height = preview.getHeight() * scale;
        float x = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getWidth() - width : 0;
        float y = (getHeight() - height) / 2;
        destination.set(x, y, x + width, y + height);
        canvas.drawBitmap(preview, null, destination, paint);
        if ((getPaintFlags() & Paint.STRIKE_THRU_TEXT_FLAG) != 0)
            canvas.drawLine(x, getHeight() / 2f, x + width, getHeight() / 2f, paint);
    }

    private static Bitmap render(NotebookPage page) {
        if (page == null || page.strokes.isEmpty()) return null;
        RectF bounds = new RectF();
        for (NotebookPage.Stroke stroke : page.strokes) {
            float padding = 2 * Math.max(stroke.width * stroke.maxPressure, 1 / stroke.captureScale);
            bounds.union(stroke.minX - padding, stroke.minY - padding,
                stroke.maxX + padding, stroke.maxY + padding);
        }
        if (!bounds.intersect(0, 0, page.width, page.height)) return null;
        float scale = Math.min(MAX_WIDTH / bounds.width(), MAX_HEIGHT / bounds.height());
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, (int) Math.ceil(bounds.width() * scale)),
            Math.max(1, (int) Math.ceil(bounds.height() * scale)), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale(scale, scale);
        canvas.translate(-bounds.left, -bounds.top);
        canvas.clipRect(bounds);
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (NotebookPage.Stroke stroke : page.strokes) NotebookStrokeRenderer.draw(canvas, stroke, ink);
        return bitmap;
    }
}
