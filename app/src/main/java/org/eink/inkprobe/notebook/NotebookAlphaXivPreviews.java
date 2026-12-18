package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.LruCache;
import android.view.View;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.eink.inkprobe.notebook.NotebookAlphaXiv.Paper;
import org.eink.inkprobe.notebook.NotebookAlphaXivStore.Copy;

/** Load the visible feed's public thumbnails only. Downloaded papers always use their own original. */
final class NotebookAlphaXivPreviews {
    private final ExecutorService renderer = Executors.newSingleThreadExecutor();
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final NotebookAlphaXivClient client;
    private final LruCache<String, Boolean> unavailable = new LruCache<>(80);
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };

    NotebookAlphaXivPreviews(String version) { client = new NotebookAlphaXivClient(version); }

    void close() {
        network.shutdownNow();
        client.disconnect();
        renderer.shutdownNow();
        cache.evictAll();
    }

    void forget(Copy copy) { cache.remove(key(copy)); unavailable.remove(key(copy)); }

    void retryUnavailable() { unavailable.evictAll(); }

    private static String key(Copy copy) { return copy.book + ":" + copy.generation; }

    private Bitmap load(Paper item, Copy copy) throws IOException {
        if (copy != null) return NotebookPdfEngine.render(copy.pdf, 1, 816, 1056);
        byte[] image = client.thumbnail(item);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(image, 0, image.length, options);
        if (!"image/png".equals(options.outMimeType) || options.outWidth <= 0 || options.outHeight <= 0
                || options.outWidth > 2048 || options.outHeight > 3072) return null;
        options.inJustDecodeBounds = false;
        options.inSampleSize = options.outWidth >= 1600 ? 2 : 1;
        return BitmapFactory.decodeByteArray(image, 0, image.length, options);
    }

    /** Keep the document top aligned while the sidebar changes width. */
    final class Cover extends View {
        private final Paper paper;
        private final Copy copy;
        private final String key;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect bounds = new Rect();
        private Future<?> pending;
        private Bitmap bitmap;

        Cover(Context context, Paper paper, Copy copy) {
            super(context);
            this.paper = paper;
            this.copy = copy;
            key = copy == null ? paper.thumbnailUrl() : key(copy);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (unavailable.get(key) != null) setVisibility(GONE);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            setMeasuredDimension(width, resolveSize(Math.round(width * .60f), heightSpec));
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            bitmap = cache.get(key);
            if (getVisibility() == GONE || bitmap != null || renderer.isShutdown()) return;
            pending = (copy == null ? network : renderer).submit(() -> {
                Bitmap loaded;
                try { loaded = load(paper, copy); }
                catch (IOException | RuntimeException | OutOfMemoryError unavailable) { loaded = null; }
                if (Thread.currentThread().isInterrupted()) return;
                Bitmap result = loaded;
                post(() -> {
                    if (!isAttachedToWindow() || renderer.isShutdown()) return;
                    if (result == null) { unavailable.put(key, true); setVisibility(GONE); return; }
                    cache.put(key, result);
                    bitmap = result;
                    invalidate();
                });
            });
        }

        @Override protected void onDetachedFromWindow() {
            if (pending != null) pending.cancel(true);
            bitmap = null;
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bitmap == null) return;
            int inset = getPaddingLeft();
            int width = getWidth() - 2 * inset;
            bounds.set(inset, inset, getWidth() - inset, inset + Math.round(width * (float) bitmap.getHeight() / bitmap.getWidth()));
            canvas.drawBitmap(bitmap, null, bounds, paint);
        }
    }
}
