package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.LruCache;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Disposable, private previews of visited pages. No URL or image is fetched for a library view. */
final class NotebookBrowserPreviews {
    private static final int WIDTH = 384, HEIGHT = 288, MAX_FILE = 256 * 1024;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private static final Map<NotebookBrowserPreview, String> VIEWS = new WeakHashMap<>();
    private static volatile long revision;
    private static long request, active;
    private static Runnable timeout;
    private static final class Recent {
        final String url; final long at;
        Recent(String url) { this.url = url; at = android.os.SystemClock.uptimeMillis(); }
    }
    private static final Map<NotebookBrowserEngine, Recent> RECENT = new WeakHashMap<>();

    private static String key(String url) {
        if (!NotebookBrowserAddress.isWebUrl(url)) return null;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(NotebookBrowserAddress.withoutFragment(url).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            char[] name = new char[hash.length * 2];
            for (int i = 0; i < hash.length; i++) {
                name[2 * i] = Character.forDigit((hash[i] & 255) >>> 4, 16);
                name[2 * i + 1] = Character.forDigit(hash[i] & 15, 16);
            }
            return new String(name);
        } catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }

    private static File directory(Context context) throws IOException {
        File root = new File(context.getCacheDir().getCanonicalFile(), "browser-previews");
        if (!root.equals(root.getCanonicalFile()) || root.exists() && !root.isDirectory()) throw new IOException("Invalid preview cache");
        return root;
    }

    static void bind(NotebookBrowserPreview view, String url) {
        String key = key(url); VIEWS.put(view, key); view.setImageBitmap(null);
        if (key == null) return;
        Bitmap cached = MEMORY.get(key); if (cached != null) { view.setImageBitmap(cached); return; }
        long expected = revision; Context app = view.getContext().getApplicationContext();
        NotebookWebsiteTasks.run(() -> {
            return decode(new File(directory(app), key + ".jpg"));
        }, (bitmap, error) -> {
            if (bitmap == null || expected != revision) return;
            MEMORY.put(key, bitmap);
            if (key.equals(VIEWS.get(view))) view.setImageBitmap(bitmap);
        });
    }

    static void bindSaved(NotebookBrowserPreview view, NotebookWebsites.Saved entry) {
        String savedKey = "saved:" + entry.id;
        VIEWS.put(view, savedKey);
        Bitmap cached = MEMORY.get(savedKey);
        if (cached != null) { view.setImageBitmap(cached); return; }
        Context app = view.getContext().getApplicationContext();
        NotebookWebsiteTasks.run(() -> {
            Bitmap bitmap = decode(new NotebookWebsites(app.getFilesDir()).preview(entry));
            if (bitmap == null) {
                String visitedKey = key(entry.url);
                if (visitedKey != null) bitmap = decode(new File(directory(app), visitedKey + ".jpg"));
            }
            return bitmap == null ? readingCard(entry.title, entry.url, "") : bitmap;
        }, (bitmap, error) -> {
            if (bitmap == null) return;
            MEMORY.put(savedKey, bitmap);
            if (savedKey.equals(VIEWS.get(view))) view.setImageBitmap(bitmap);
        });
    }

    /** Store the thumbnail alongside the archive before publishing its catalog entry. */
    static void finishArchive(Context context, NotebookBrowserEngine page, NotebookWebsites.Pending pending,
                              String url, String fallbackTitle, BooleanSupplier current,
                              NotebookWebsiteTasks.Result<NotebookWebsites.Saved> done) {
        Context app = context.getApplicationContext();
        String captured = page.captureTitle();
        String title = captured.isEmpty() ? fallbackTitle : captured;
        String excerpt = page.captureExcerpt();
        int missing = page.captureWarnings();
        Consumer<Bitmap> publish = bitmap -> {
            if (!current.getAsBoolean()) { if (bitmap != null) bitmap.recycle(); return; }
            NotebookWebsiteTasks.run(() -> {
                NotebookWebsites store = new NotebookWebsites(app.getFilesDir());
                try {
                    writeSavedPreview(store.preview(pending), bitmap, title, url, excerpt);
                    return store.finish(pending, title, url, missing);
                } catch (IOException | RuntimeException failure) {
                    try { store.abandon(pending); } catch (IOException ignored) { }
                    throw failure;
                } finally {
                    if (bitmap != null) bitmap.recycle();
                }
            }, done);
        };
        class ThumbnailRequest {
            private boolean delivered;
            final Runnable timeout = () -> finish(null);
            void finish(Bitmap bitmap) {
                if (delivered) { if (bitmap != null) bitmap.recycle(); return; }
                delivered = true;
                MAIN.removeCallbacks(timeout);
                publish.accept(bitmap);
            }
        }
        ThumbnailRequest request = new ThumbnailRequest();
        MAIN.postDelayed(request.timeout, 2400);
        try {
            page.capturePreview(bitmap -> {
                if (bitmap != null && !url.equals(page.getUrl())) {
                    bitmap.recycle();
                    request.finish(null);
                } else request.finish(bitmap);
            });
        }
        catch (RuntimeException retired) { request.finish(null); }
    }

    private static Bitmap decode(File file) throws IOException {
        if (!file.isFile() || !file.equals(file.getCanonicalFile()) || file.length() > MAX_FILE) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        return bounds.outWidth == WIDTH && bounds.outHeight == HEIGHT ? BitmapFactory.decodeFile(file.getPath()) : null;
    }

    private static Bitmap scale(Bitmap bitmap) {
        Bitmap small = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(small);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        int height = Math.max(1, Math.min(bitmap.getHeight(), bitmap.getWidth() * 3 / 4));
        canvas.drawBitmap(bitmap, new Rect(0, 0, bitmap.getWidth(), height), new Rect(0, 0, WIDTH, HEIGHT), paint);
        return small;
    }

    private static boolean blank(Bitmap bitmap) {
        int first = bitmap.getPixel(0, 0);
        for (int y = 0; y < HEIGHT; y += 4) for (int x = 0; x < WIDTH; x += 4) {
            int pixel = bitmap.getPixel(x, y);
            if (Math.abs(Color.red(pixel) - Color.red(first)) > 24
                    || Math.abs(Color.green(pixel) - Color.green(first)) > 24
                    || Math.abs(Color.blue(pixel) - Color.blue(first)) > 24) return false;
        }
        return true;
    }

    private static void writeSavedPreview(File file, Bitmap source, String title, String url, String excerpt) {
        Bitmap thumbnail = source == null ? null : scale(source);
        if (thumbnail == null || blank(thumbnail)) {
            if (thumbnail != null) thumbnail.recycle();
            thumbnail = readingCard(title, url, excerpt);
        }
        boolean written = false;
        try (FileOutputStream output = new FileOutputStream(file)) {
            written = thumbnail.compress(Bitmap.CompressFormat.JPEG, 78, output) && file.length() <= MAX_FILE;
            if (written) output.getFD().sync();
        } catch (IOException ignored) { written = false; }
        finally { thumbnail.recycle(); if (!written) file.delete(); }
    }

    private static Bitmap readingCard(String title, String url, String excerpt) {
        Bitmap card = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(card);
        canvas.drawColor(Color.WHITE);
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xff4a4a4a);
        paint.setTextSize(15);
        String host = NotebookBrowserLibrary.host(url);
        drawText(canvas, TextUtils.isEmpty(host) ? url : host, paint, 27, 1);
        paint.setColor(Color.BLACK);
        paint.setTextSize(26);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        String heading = TextUtils.isEmpty(title) || title.equals(url) ? (TextUtils.isEmpty(host) ? url : host) : title;
        int next = drawText(canvas, heading, paint, 64, 3) + 16;
        canvas.drawRect(24, next, WIDTH - 24, next + 1, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(17);
        drawText(canvas, TextUtils.isEmpty(excerpt) ? url : excerpt, paint, next + 16, 4);
        return card;
    }

    private static int drawText(Canvas canvas, String text, TextPaint paint, int top, int maxLines) {
        StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, WIDTH - 48)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).build();
        canvas.save();
        canvas.translate(24, top);
        layout.draw(canvas);
        canvas.restore();
        return top + layout.getHeight();
    }

    static void remember(Context context, NotebookBrowserEngine page) {
        String url = page.getUrl(), key = key(url);
        if (key == null || active != 0 || NotebookBrowserData.clearing()) return;
        Recent recent = RECENT.get(page);
        if (recent != null && recent.url.equals(url) && android.os.SystemClock.uptimeMillis() - recent.at < 5000) return;
        long ticket = active = ++request, expected = revision;
        Context app = context.getApplicationContext();
        Runnable expiry = () -> { if (active == ticket) active = 0; };
        timeout = expiry; MAIN.postDelayed(expiry, 8000);
        page.capturePreview(bitmap -> {
            MAIN.removeCallbacks(expiry); if (timeout == expiry) timeout = null;
            if (active != ticket || expected != revision || !url.equals(page.getUrl())) { if (active == ticket) active = 0; if (bitmap != null) bitmap.recycle(); return; }
            if (bitmap == null) { active = 0; return; }
            Recent captured = new Recent(url); RECENT.put(page, captured);
            NotebookWebsiteTasks.run(() -> {
                try {
                    Bitmap small = scale(bitmap);
                    if (expected != revision) return null;
                    File root = directory(app); if (!root.isDirectory() && !root.mkdirs()) return null;
                    File temporary = new File(root, key + ".tmp"), destination = new File(root, key + ".jpg");
                    try {
                        try (FileOutputStream output = new FileOutputStream(temporary)) { small.compress(Bitmap.CompressFormat.JPEG, 72, output); }
                        if (expected != revision || temporary.length() > MAX_FILE) return null;
                        Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                        File[] files = root.listFiles(file -> file.getName().matches("[a-f0-9]{64}\\.jpg"));
                        if (files != null) {
                            Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed()); long bytes = 0;
                            for (int i = 0; i < files.length; i++) { bytes += files[i].length(); if (i >= 160 || bytes > 16L * 1024 * 1024) Files.deleteIfExists(files[i].toPath()); }
                        }
                        return small;
                    } finally { Files.deleteIfExists(temporary.toPath()); }
                } finally { bitmap.recycle(); }
            }, (small, error) -> {
                if (active == ticket) active = 0;
                if (small == null || expected != revision) { if (RECENT.get(page) == captured) RECENT.remove(page); return; }
                MEMORY.put(key, small);
                for (Map.Entry<NotebookBrowserPreview, String> entry : new ArrayList<>(VIEWS.entrySet())) { NotebookBrowserPreview view = entry.getKey(); if (view != null && key.equals(entry.getValue())) view.setImageBitmap(small); }
            });
        });
    }

    static void documentStarted(NotebookBrowserEngine page) { RECENT.remove(page); }

    /** Called synchronously before browser owners and in-flight captures are retired. */
    static void invalidate() { revision++; active = 0; RECENT.clear(); if (timeout != null) MAIN.removeCallbacks(timeout); timeout = null; MEMORY.evictAll(); for (NotebookBrowserPreview view : new ArrayList<>(VIEWS.keySet())) view.setImageBitmap(null); }

    /** Run on website-storage, after invalidation. Only the disposable preview directory is touched. */
    static void clear(Context context) throws IOException {
        File root = directory(context); File[] files = root.listFiles();
        if (files != null) for (File file : files) if (file.getName().matches("[a-f0-9]{64}\\.(jpg|tmp)")) Files.deleteIfExists(file.toPath());
    }

    private NotebookBrowserPreviews() { }
}
