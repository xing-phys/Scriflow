package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Base64;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.UUID;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;

/** One private browser typeface, independent of the reader and the original file. */
final class NotebookBrowserFont {
    static final int PICK = 6816;
    static final String KEY = "pageFont";
    private static final String FILE = "pageFontFile", NAME = "pageFontName";
    private static final String SITE = "site", SERIF = "serif", SANS = "sans-serif";
    private static final int MAX_MIB = 32;
    private static final int CHUNK = 192 * 1024;

    static String selection(Context context) {
        SharedPreferences prefs = NotebookBrowserDisplay.preferences(context);
        String selected = prefs.getString(KEY, SITE);
        if (SERIF.equals(selected) || SANS.equals(selected)) return selected;
        return custom(selected) && selected.equals(prefs.getString(FILE, "")) ? selected : SITE;
    }
    static boolean custom(String value) { return value.matches("font-[0-9a-f-]{36}"); }
    private static File directory(Context context) { return new File(context.getFilesDir(), "browser-fonts"); }

    static void controls(NotebookActivity host, AlertDialog dialog, LinearLayout content) {
        SharedPreferences prefs = NotebookBrowserDisplay.preferences(host);
        String selected = selection(host);
        space(content, dp(host, 14));
        content.addView(label(host, "Page font", 14));
        LinearLayout options = row(host);
        choice(host, dialog, options, selected, "Website", SITE);
        choice(host, dialog, options, selected, "Serif", SERIF);
        choice(host, dialog, options, selected, "Sans serif", SANS);
        content.addView(options);
        String id = prefs.getString(FILE, "");
        if (custom(id)) {
            LinearLayout file = row(host);
            choice(host, dialog, file, selected, prefs.getString(NAME, "Custom font"), id);
            file.addView(icon(host, NotebookIconDrawable.Icon.DELETE, "Remove imported browser font", () -> {
                dialog.dismiss();
                NotebookWebsiteTasks.run(() -> {
                    if (id.equals(prefs.getString(FILE, ""))) {
                        SharedPreferences.Editor edit = prefs.edit().remove(FILE).remove(NAME);
                        if (id.equals(selection(host))) edit.remove(KEY);
                        if (!edit.commit()) throw new IOException("Could not clear the browser font.");
                        new File(directory(host), id).delete();
                    }
                    return null;
                }, (ignored, error) -> { if (error != null) notice(host, error.getMessage()); });
            }), new LinearLayout.LayoutParams(dp(host, 44), dp(host, 44)));
            content.addView(file);
        }
        space(content, dp(host, 6));
        content.addView(button(host, custom(id) ? "Replace font file…" : "Choose font file…", () -> {
            dialog.dismiss();
            host.startActivityForResult(NotebookFilePicker.open(host, "font"), PICK);
        }), new LinearLayout.LayoutParams(-1, dp(host, 42)));
        content.addView(label(host, "TTF or OTF, up to 32 MiB. Applies to web page text.", 12));
    }

    private static void choice(NotebookActivity host, AlertDialog dialog, LinearLayout row, String selected, String label, String id) {
        NotebookButton item = button(host, label, () -> {
            NotebookBrowserDisplay.preferences(host).edit().putString(KEY, id).apply();
            dialog.dismiss();
        });
        NotebookUi.choice(item, selected.equals(id));
        item.setSingleLine(true);
        item.setEllipsize(TextUtils.TruncateAt.END);
        item.setPadding(dp(host, 4), 0, dp(host, 4), 0);
        row.addView(item, new LinearLayout.LayoutParams(0, dp(host, 44), 1));
    }

    static void picked(Context context, Uri uri) {
        Context app = context.getApplicationContext();
        if (uri == null || !"content".equals(uri.getScheme()) || !(app.getPackageName() + ".transfers").equals(uri.getAuthority())
                || uri.getLastPathSegment() == null) return;
        String name = new File(uri.getLastPathSegment()).getName();
        NotebookWebsiteTasks.run(() -> {
            File folder = directory(app);
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create the browser font folder.");
            String id = "font-" + UUID.randomUUID();
            File file = new File(folder, id);
            SharedPreferences prefs = NotebookBrowserDisplay.preferences(app);
            boolean saved = false;
            try {
                try (InputStream input = app.getContentResolver().openInputStream(uri)) {
                    NotebookEbookStore.writeFont(file, input, MAX_MIB);
                }
                Typeface.createFromFile(file);
                saved = prefs.edit().putString(FILE, id).putString(NAME, name).putString(KEY, id).commit();
                if (!saved) throw new IOException("Could not save the browser font.");
            } catch (RuntimeException invalid) {
                throw new IOException("Could not load this TrueType or OpenType font.", invalid);
            } finally {
                if (!saved) file.delete();
            }
            File[] files = folder.listFiles();
            if (files != null) for (File old : files)
                if (custom(old.getName()) && !old.equals(file)) old.delete();
            return name;
        }, (value, error) -> notice(app, error == null ? "Browser font · " + value : error.getMessage()));
    }

    private static void notice(Context context, String text) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }

    // Only the current private font can be read. The extension never receives a file path.
    static final class Chunk {
        final int size;
        final String data;
        Chunk(int size, String data) { this.size = size; this.data = data; }
    }
    static Chunk read(Context context, String id, int offset) throws IOException {
        if (!custom(id) || !id.equals(selection(context))) throw new IOException("Browser font changed.");
        try (RandomAccessFile file = new RandomAccessFile(new File(directory(context), id), "r")) {
            long size = file.length();
            if (size > MAX_MIB * 1024L * 1024 || offset < 0 || offset >= size || offset % CHUNK != 0)
                throw new IOException("Invalid browser font data.");
            file.seek(offset);
            byte[] bytes = new byte[Math.min(CHUNK, (int)size - offset)];
            file.readFully(bytes);
            return new Chunk((int)size, Base64.encodeToString(bytes, Base64.NO_WRAP));
        }
    }
    private NotebookBrowserFont() { }
}
