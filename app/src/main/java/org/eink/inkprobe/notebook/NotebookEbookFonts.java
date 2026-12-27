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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Lists folder fonts and keeps independent offline copies for each reader and language. */
final class NotebookEbookFonts {
    private static final int MAX_FONT_MIB = 48;
    private static final String FOLDER = "folder";

    enum Target {
        EBOOK("", "ebook"), MARKDOWN("markdown", "Markdown"), CHAT("chat", "AI chat");

        final String prefix, label;
        Target(String prefix, String label) { this.prefix = prefix; this.label = label; }
        // An empty prefix preserves the original ebook preference keys.
        String key(boolean chinese) { return prefix + chinese; }
    }

    static final class Choice {
        final String name;
        final File file;
        final Uri uri;
        final NotebookFontFamily face;

        Choice(String name, File file, Uri uri) {
            this(name, file, uri, null);
        }

        Choice(String name, File file, Uri uri, NotebookFontFamily face) {
            this.name = name;
            this.file = file;
            this.uri = uri;
            this.face = face;
        }

        InputStream open(Context context)throws IOException{
            InputStream input=file==null?context.getContentResolver().openInputStream(uri):new FileInputStream(file);
            if(input==null)throw new IOException("Could not read this font.");
            return input;
        }
    }

    static final class Family {
        final String name;
        final List<Choice> faces = new ArrayList<>();
        private final TreeMap<String,Integer> counts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        Family(String name) { this.name = name; }

        void add(Choice source, NotebookFontFamily font) {
            counts.merge(font.style, 1, Integer::sum);
            faces.add(new Choice(source.name, source.file, source.uri, font));
        }

        String label() { return faces.size() > 1 ? name + "  ·  " + faces.size() + " styles…" : name; }

        String style(Choice choice) {
            String style = choice.face.style;
            return counts.get(style) > 1 ? style + " · " + choice.name : style;
        }

        Choice choice(Choice source) {
            String title = faces.size() == 1 ? name : name + " · " + style(source);
            return new Choice(title, source.file, source.uri);
        }

        int selected(String saved) {
            if (name.equals(saved)) return 0; // Older releases picked the closest upright face.
            if (!saved.startsWith(name + " · ")) return -1;
            for (int i = 0; i < faces.size(); i++)
                if (choice(faces.get(i)).name.equals(saved)) return i;
            return -1;
        }

        void choose(Context context, String saved, Consumer<Choice> use) {
            if (faces.size() == 1) { use.accept(choice(faces.get(0))); return; }
            String[] styles = new String[faces.size()];
            for (int i = 0; i < styles.length; i++) styles[i] = style(faces.get(i));
            NotebookUi.show(new android.app.AlertDialog.Builder(context).setTitle(name + " · Style")
                .setSingleChoiceItems(styles, selected(saved), (dialog, index) -> {
                    dialog.dismiss();
                    use.accept(choice(faces.get(index)));
                }).setNegativeButton("Cancel", null).create());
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

    static List<Family> choices(Context context) throws IOException {
        Uri selected = folder(context);
        List<Choice> found = new ArrayList<>();
        if (selected == null) {
            if (!NotebookFileStorage.hasAccess(context)) return java.util.Collections.emptyList();
            scanFiles(new File(Environment.getExternalStorageDirectory(), "Fonts").getCanonicalFile(), found);
        } else {
            if (!DocumentsContract.isTreeUri(selected)) throw new IOException("Choose the Fonts folder again.");
            scanTree(context.getContentResolver(), selected, found);
        }
        found.sort(Comparator.comparing(choice -> choice.name, String.CASE_INSENSITIVE_ORDER));
        TreeMap<String,Family> families=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(Choice source:found){
            NotebookFontFamily font;
            try(InputStream stream=source.open(context)){
                font=stream instanceof FileInputStream
                    ? NotebookFontFamily.read(((FileInputStream)stream).getChannel(),source.name)
                    : NotebookFontFamily.fallback(source.name);
            }catch(IOException|RuntimeException unreadable){
                font=NotebookFontFamily.fallback(source.name);
            }
            families.computeIfAbsent(font.name, Family::new).add(source, font);
        }
        for (Family family : families.values()) family.faces.sort(Comparator.comparingInt(c -> c.face.rank));
        return new ArrayList<>(families.values());
    }

    private static void scanFiles(File root, List<Choice> found) throws IOException {
        ArrayDeque<File> directories = new ArrayDeque<>();
        directories.add(root);
        while (!directories.isEmpty()) {
            File[] children = directories.removeFirst().listFiles();
            if (children == null) continue;
            for (File child : children) {
                // Follow the visible directory tree without walking a symbolic link out of it or revisiting a parent.
                if (!child.equals(child.getCanonicalFile())) continue;
                if (child.isDirectory()) directories.addLast(child);
                else if (child.isFile() && child.canRead() && supported(child.getName()))
                    found.add(new Choice(root.toPath().relativize(child.toPath()).toString(), child, null));
            }
        }
    }

    private static void scanTree(ContentResolver resolver, Uri tree, List<Choice> found) throws IOException {
        ArrayDeque<String[]> directories = new ArrayDeque<>();
        HashSet<String> visited = new HashSet<>();
        directories.add(new String[]{DocumentsContract.getTreeDocumentId(tree), ""});
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE};
        while (!directories.isEmpty()) {
            String[] directory = directories.removeFirst();
            if (!visited.add(directory[0])) continue;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory[0]);
            try (Cursor cursor = resolver.query(children, columns, null, null, null)) {
                if (cursor == null) {
                    if (directory[1].isEmpty()) throw new IOException("The selected Fonts folder is unavailable.");
                    continue;
                }
                while (cursor.moveToNext()) {
                    String id = cursor.getString(0), name = cursor.getString(1);
                    if (id == null || name == null || name.isEmpty()) continue;
                    String path = directory[1] + name;
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2)))
                        directories.addLast(new String[]{id, path + "/"});
                    else if (supported(name))
                        found.add(new Choice(path, null, DocumentsContract.buildDocumentUriUsingTree(tree, id)));
                }
            } catch (SecurityException denied) {
                if (directory[1].isEmpty()) throw new IOException("The Fonts folder is unavailable. Choose it again in Settings.", denied);
            }
        }
    }

    static Installed installed(Context context, boolean chinese) {
        return installed(context, Target.EBOOK, chinese);
    }

    static Installed installed(Context context, Target target, boolean chinese) {
        String key = target.key(chinese);
        SharedPreferences values = preferences(context);
        String label = values.getString("name" + key, "");
        String id = values.getString("id" + key, "");
        if (!id.matches("global-font-[a-f0-9-]{36}") || label.isEmpty()) return null;
        File file = new File(directory(context), id);
        long bytes = file.length();
        return file.isFile() && bytes > 0 && bytes <= MAX_FONT_MIB * 1024L * 1024 ? new Installed(id, label, file) : null;
    }

    static void use(Context context, Target target, boolean chinese, Choice choice) throws IOException {
        String key = target.key(chinese);
        File folder = directory(context);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create the fonts folder.");
        String id = "global-font-" + UUID.randomUUID();
        File destination = new File(folder, id);
        boolean published = false;
        try {
            try (InputStream input = choice.open(context)) {
                NotebookEbookStore.writeFont(destination, input, MAX_FONT_MIB);
            }
            android.graphics.Typeface face = android.graphics.Typeface.createFromFile(destination);
            if (target != Target.EBOOK) {
                android.graphics.Paint probe = new android.graphics.Paint();
                probe.setTypeface(face);
                if (!probe.hasGlyph(chinese ? "中" : "A"))
                    throw new IOException("The font does not support the selected language.");
            }
            published = preferences(context).edit().putString("id" + key, id).putString("name" + key, choice.name).commit();
            if (!published) throw new IOException("Could not remember this font selection.");
        } catch (RuntimeException invalid) {
            throw new IOException("Could not open this TrueType or OpenType font.", invalid);
        } finally {
            if (!published) destination.delete();
        }
        clean(context);
    }

    static void useBuiltIn(Context context, Target target, boolean chinese, NotebookSettings.EbookFont font) throws IOException {
        String key = target.key(chinese);
        if (target == Target.EBOOK) NotebookSettings.setEbookFont(context, chinese, font);
        if (!preferences(context).edit().remove("id" + key).remove("name" + key).commit())
            throw new IOException("Could not remember this font selection.");
        clean(context);
    }

    private static void clean(Context context) {
        SharedPreferences values = preferences(context);
        HashSet<String> retained = new HashSet<>();
        for (Target target : Target.values()) {
            retained.add(values.getString("id" + target.key(false), ""));
            retained.add(values.getString("id" + target.key(true), ""));
        }
        File[] files = directory(context).listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith("global-font-") && !retained.contains(name)) file.delete();
        }
    }
}
