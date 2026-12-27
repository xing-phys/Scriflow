package org.eink.inkprobe.notebook;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Explicit note copies also become ordinary Android text or PNG clipboard items. */
final class NotebookClipboard {
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static long revision;
    // Main-thread, process-local history. Never poll or monitor other apps' clipboards.
    private static final ArrayList<Entry> recent = new ArrayList<>();
    private static final int LIMIT = 12;
    private static long cleared;
    interface ImageTarget {
        boolean pasteImage(NotebookAiAttachment image, Runnable unsupported);
    }

    static final class Entry {
        final String text;
        final NotebookAiAttachment image;
        final Uri uri;
        final Bitmap preview;

        Entry(String text, NotebookAiAttachment image, Uri uri, Bitmap preview) {
            this.text = text;
            this.image = image;
            this.uri = uri;
            this.preview = preview;
        }
    }

    static boolean password(int type) {
        int kind = type & InputType.TYPE_MASK_CLASS;
        int variation = type & InputType.TYPE_MASK_VARIATION;
        return kind == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
            || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
            || kind == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    }

    static boolean allowHistory(View target, int type, int options) {
        if (password(type) || (options & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        android.view.ViewGroup.LayoutParams layout = target.getRootView().getLayoutParams();
        return layout instanceof WindowManager.LayoutParams
            && (((WindowManager.LayoutParams) layout).flags & WindowManager.LayoutParams.FLAG_SECURE) == 0;
    }

    static List<Entry> history() { return new ArrayList<>(recent); }
    static void clearHistory() { recent.clear(); cleared++; }

    static void remember(Entry entry) {
        if (entry.text != null && (entry.text.isEmpty() || entry.text.length() > 128 * 1024)) return;
        recent.removeIf(old -> entry.text != null ? entry.text.equals(old.text) : entry.uri != null && entry.uri.equals(old.uri));
        recent.add(0, entry);
        if (recent.size() > LIMIT) recent.remove(LIMIT);
    }

    static void rememberText(String text) { remember(new Entry(text, null, null, null)); }

    static void text(Context context, String label, String text) {
        revision++;
        manager(context).setPrimaryClip(ClipData.newPlainText(label, text));
        rememberText(text);
    }

    // Open external content only on a direct tap of Paste. Keep no external URI grants.
    static void read(Context source, boolean keep, Consumer<Entry> use, Consumer<String> failure) {
        Context context = source.getApplicationContext();
        ClipData clip;
        try {
            clip = manager(context).getPrimaryClip();
        } catch (SecurityException denied) {
            failure.accept("Clipboard unavailable");
            return;
        }
        if (clip == null || clip.getItemCount() == 0) { failure.accept("Clipboard is empty"); return; }
        ClipDescription description = clip.getDescription();
        boolean save = keep && (description.getExtras() == null
            || !description.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false));
        ClipData.Item item = clip.getItemAt(0);
        Uri uri = item.getUri();
        if (uri != null && "content".equals(uri.getScheme()) && description.hasMimeType("image/*")) {
            for (Entry entry : recent) {
                if (uri.equals(entry.uri)) { use.accept(entry); return; }
            }
            long generation = cleared;
            worker.execute(() -> {
                try {
                    Entry entry = readImage(context, uri);
                    main.post(() -> {
                        if (save && generation == cleared) remember(entry);
                        use.accept(entry);
                    });
                } catch (IOException | RuntimeException | OutOfMemoryError error) {
                    main.post(() -> failure.accept("Cannot paste this image. Try a smaller image or copy it again."));
                }
            });
            return;
        }
        CharSequence chars = item.getText();
        if (chars == null || chars.length() == 0) { failure.accept("Copy text or an image first."); return; }
        Entry entry = new Entry(chars.toString(), null, null, null);
        if (save) remember(entry);
        use.accept(entry);
    }

    private static Entry readImage(Context context, Uri uri) throws IOException {
        byte[] data;
        try (InputStream input = context.getContentResolver().openInputStream(uri);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            if (input == null) throw new IOException("Cannot read clipboard image");
            byte[] buffer = new byte[16384];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (bytes.size() + count > NotebookAiAttachment.MAX_PDF_BYTES) throw new IOException("Image too large");
                bytes.write(buffer, 0, count);
            }
            data = bytes.toByteArray();
        }
        boolean own = (context.getPackageName() + ".noteclipboard").equals(uri.getAuthority());
        NotebookAiAttachment image = own ? new NotebookAiAttachment("Note selection", data)
            : NotebookAiSelection.file("Clipboard.png", data, false);
        if (!image.isImage()) throw new IOException("Not an image");
        return imageEntry(image, own ? uri : null);
    }

    private static Entry imageEntry(NotebookAiAttachment image, Uri existing) throws IOException {
        byte[] png = image.bytes();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(png, 0, png.length, options);
        if (options.outWidth < 1 || options.outHeight < 1) throw new IOException("Invalid image");
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 128) options.inSampleSize *= 2;
        Bitmap preview = BitmapFactory.decodeByteArray(png, 0, png.length, options);
        if (preview == null) throw new IOException("Invalid preview");
        return new Entry(null, image, existing, preview);
    }

    interface Image { NotebookAiAttachment render() throws IOException; }

    static void ink(Context context, List<NotebookPage.Stroke> strokes) {
        List<NotebookPage.Stroke> snapshot = new ArrayList<>(strokes);
        image(context, () -> NotebookAiSelection.ink(snapshot));
    }
    static void figure(Context context, NotebookFigure figure) {
        if (figure.markdown != null) {
            text(context, "Markdown selection", figure.markdown.source);
        } else image(context, () -> NotebookAiSelection.figure(figure));
    }
    private static ClipboardManager manager(Context context) {
        return (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
    }
    private static long timestamp(ClipboardManager clipboard) {
        ClipDescription description = clipboard.getPrimaryClipDescription();
        return description == null ? -1 : description.getTimestamp();
    }
    private static void image(Context source, Image image) {
        Context context = source.getApplicationContext();
        ClipboardManager clipboard = manager(context);
        long request = ++revision, previous = timestamp(clipboard), generation = cleared;
        worker.execute(() -> {
            File file = null;
            try {
                NotebookAiAttachment attachment = image.render();
                byte[] png = attachment.bytes();
                File directory = new File(context.getCacheDir(), "note-clipboard");
                if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create clipboard image");
                // Keep a bounded set of recent clipboard URIs across process restarts.
                File[] files = directory.listFiles();
                if (files != null) {
                    java.util.Arrays.sort(files, java.util.Comparator.comparingLong(File::lastModified).reversed());
                    for (int i = 15; i < files.length; i++) files[i].delete();
                }
                file = new File(directory, UUID.randomUUID() + ".png");
                try (FileOutputStream output = new FileOutputStream(file)) { output.write(png); }
                Uri uri = new Uri.Builder().scheme("content").authority(context.getPackageName() + ".noteclipboard")
                    .appendPath(file.getName()).build();
                Entry entry = imageEntry(attachment, uri);
                File result = file;
                main.post(() -> {
                    // A later note copy or copy in another app must win over this worker.
                    if (request != revision || timestamp(clipboard) != previous) {
                        result.delete();
                        if (generation == cleared) remember(new Entry(null, attachment, null, entry.preview));
                        return;
                    }
                    if (generation == cleared) remember(entry);
                    clipboard.setPrimaryClip(ClipData.newUri(context.getContentResolver(), "Note selection", uri));
                    Toast.makeText(context, "Copied as image", Toast.LENGTH_SHORT).show();
                });
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                if (file != null) file.delete();
                main.post(() -> { if (request == revision) Toast.makeText(context,
                    "Copied in notes. Could not create a clipboard image; try a smaller selection.", Toast.LENGTH_LONG).show(); });
            }
        });
    }
    private NotebookClipboard() { }
}
