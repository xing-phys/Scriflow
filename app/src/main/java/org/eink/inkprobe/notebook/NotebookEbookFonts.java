package org.eink.inkprobe.notebook;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Lists folder fonts and keeps the two chosen defaults available to the offline reader. */
final class NotebookEbookFonts {
    private static final int MAX_FONT_MIB = 48;
    private static final String FOLDER = "folder";

    static final class Choice {
        final String name;
        final File file;
        final Uri uri;

        Choice(String name, File file, Uri uri) {
            this.name = name;
            this.file = file;
            this.uri = uri;
        }
    }

    static final class Installed {
        final String channel, name;
        final File file;

        Installed(String channel, String name, File file) {
            this.channel = channel;
            this.name = name;
            this.file = file;
        }
    }

    private NotebookEbookFonts() { }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("ebook-folder-fonts", Context.MODE_PRIVATE);
    }

    private static File directory(Context context) {
        return new File(context.getFilesDir(), "ebook-folder-fonts");
    }

    static Uri folder(Context context) {
        String saved = preferences(context).getString(FOLDER, "");
        return saved.isEmpty() ? null : Uri.parse(saved);
    }

    static void folder(Context context, Uri uri) {
        preferences(context).edit().putString(FOLDER, uri.toString()).apply();
    }

    static boolean supported(String filename) {
        if (filename == null) return false;
        String lower = filename.toLowerCase(Locale.ROOT);
        return lower.endsWith(".ttf") || lower.endsWith(".otf");
    }

    static List<Choice> choices(Context context) throws IOException {
        Uri selected = folder(context);
        List<Choice> found = new ArrayList<>();
        if (selected == null) {
            if (!NotebookFileStorage.hasAccess(context)) return found;
            File[] files = new File(Environment.getExternalStorageDirectory(), "Fonts").listFiles();
            if (files != null) for (File file : files) {
                if (file.isFile() && file.canRead() && supported(file.getName()))
                    found.add(new Choice(file.getName(), file, null));
            }
        } else {
            if (!DocumentsContract.isTreeUri(selected)) throw new IOException("Choose the Fonts folder again.");
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(selected, DocumentsContract.getTreeDocumentId(selected));
            String id = DocumentsContract.Document.COLUMN_DOCUMENT_ID, name = DocumentsContract.Document.COLUMN_DISPLAY_NAME;
            String mime = DocumentsContract.Document.COLUMN_MIME_TYPE;
            try (Cursor cursor = context.getContentResolver().query(children, new String[]{id, name, mime}, null, null, null)) {
                if (cursor == null) throw new IOException("The selected Fonts folder is unavailable.");
                while (cursor.moveToNext()) {
                    String filename = cursor.getString(1);
                    if (supported(filename) && !DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2)))
                        found.add(new Choice(filename, null, DocumentsContract.buildDocumentUriUsingTree(selected, cursor.getString(0))));
                }
            } catch (SecurityException denied) {
                throw new IOException("The Fonts folder is unavailable. Choose it again in Settings.", denied);
            }
        }
        found.sort(Comparator.comparing(choice -> choice.name, String.CASE_INSENSITIVE_ORDER));
        return found;
    }

    static Installed installed(Context context, boolean chinese) {
        SharedPreferences values = preferences(context);
        String label = values.getString("name" + chinese, "");
        String id = values.getString("id" + chinese, "");
        if (!id.matches("global-font-[a-f0-9-]{36}") || label.isEmpty()) return null;
        File file = new File(directory(context), id);
        long bytes = file.length();
        return file.isFile() && bytes > 0 && bytes <= MAX_FONT_MIB * 1024L * 1024 ? new Installed(id, label, file) : null;
    }

    static void use(Context context, boolean chinese, Choice choice) throws IOException {
        File folder = directory(context);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create the ebook fonts folder.");
        String id = "global-font-" + UUID.randomUUID();
        File destination = new File(folder, id);
        boolean published = false;
        try {
            ContentResolver resolver = context.getContentResolver();
            try (InputStream input = choice.file == null ? resolver.openInputStream(choice.uri) : new FileInputStream(choice.file)) {
                NotebookEbookStore.writeFont(destination, input, MAX_FONT_MIB);
            }
            // Reject malformed fonts before making one the default for every book.
            android.graphics.Typeface.createFromFile(destination);
            published = preferences(context).edit().putString("id" + chinese, id).putString("name" + chinese, choice.name).commit();
            if (!published) throw new IOException("Could not remember this font selection.");
        } catch (RuntimeException invalid) {
            throw new IOException("Could not open this TrueType or OpenType font.", invalid);
        } finally {
            if (!published) destination.delete();
        }
        clean(context);
    }

    static void useBuiltIn(Context context, boolean chinese, NotebookSettings.EbookFont font) throws IOException {
        NotebookSettings.setEbookFont(context, chinese, font);
        if (!preferences(context).edit().remove("id" + chinese).remove("name" + chinese).commit())
            throw new IOException("Could not remember this font selection.");
        clean(context);
    }

    private static void clean(Context context) {
        SharedPreferences values = preferences(context);
        String english = values.getString("idfalse", ""), chinese = values.getString("idtrue", "");
        File[] files = directory(context).listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith("global-font-") && !name.equals(english) && !name.equals(chinese)) file.delete();
        }
    }
}
