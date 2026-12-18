package org.eink.inkprobe.notebook;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;

/** Immutable book originals and recoverable reading state, outside notebook page formats. */
final class NotebookEbookStore {
    private static final AtomicLong LIBRARY_REVISION = new AtomicLong();
    static final long MAX_BOOK_BYTES = 2L * 1024 * 1024 * 1024;
    static final int MAX_STATE_BYTES = 2 * 1024 * 1024;
    private static final int MAGIC = 0x45424b31;
    private final File root, folderFile, legacyLibrary;
    static final class Book {
        final String id, title, documentTitle, label, format, author;
        final int folderId;
        final boolean trashed;
        final long bytes, opened;
        Book(String id, Properties p, long bytes) {
            this.id = id; documentTitle=p.getProperty("title", "Book");label=p.getProperty("label");
            title=label==null?documentTitle:label;format = p.getProperty("format", "");
            int folder;try{folder=Integer.parseInt(p.getProperty("folder","0"));}catch(NumberFormatException ignored){folder=0;}
            folderId=Math.max(0,folder);trashed=Boolean.parseBoolean(p.getProperty("trashed","false"));
            author = p.getProperty("author", ""); this.bytes = bytes;
            long date; try { date = Long.parseLong(p.getProperty("opened", "0")); } catch (NumberFormatException ignored) { date = 0; }
            opened = date;
        }
    }
    interface Progress { void copied(long bytes); }
    NotebookEbookStore(File files) {
        root = new File(files, "ebooks");
        folderFile = new File(root, "folders");
        legacyLibrary = new File(files, "notebook");
    }
    static long libraryRevision() { return LIBRARY_REVISION.get(); }
    static boolean supported(String name) { return !format(name).isEmpty(); }
    static String format(String name) {
        if (name == null) return "";
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".fb2.zip")) return "fbz";
        int dot = lower.lastIndexOf('.'); String type = dot < 0 ? "" : lower.substring(dot + 1);
        if (type.equals("prc") || type.equals("azw")) type = "mobi";
        if (type.equals("djv")) type = "djvu";
        if (type.equals("htm")) type = "html";
        return Arrays.asList("epub", "mobi", "azw3", "fb2", "fbz", "cbz", "txt", "html", "djvu").contains(type) ? type : "";
    }
    private File directory(String id) throws IOException {
        if (id == null || !id.matches("[a-f0-9]{64}")) throw new IOException("Invalid book identity.");
        return new File(root, id);
    }
    File source(String id) throws IOException {
        File file = new File(directory(id), "source");
        if (!file.isFile()) throw new IOException("This book is unavailable. Import the original again.");
        return file;
    }
    File font(String id) throws IOException { return new File(directory(id), "custom-font"); }
    void font(String id, InputStream input) throws IOException {
        source(id);
        writeFont(font(id), input, 16);
    }
    static void writeFont(File file, InputStream input, int maxMiB) throws IOException {
        if (input == null) throw new IOException("The font could not be opened.");
        File next = new File(file + ".next");
        try {
            long bytes = 0; byte[] buffer = new byte[32768]; int count;
            try (FileOutputStream output = new FileOutputStream(next)) {
                while ((count = input.read(buffer)) != -1) {
                    bytes += count;
                    if (bytes > maxMiB * 1024L * 1024) throw new IOException("Choose a TTF/OTF font up to " + maxMiB + " MiB.");
                    output.write(buffer, 0, count);
                }
                output.getFD().sync();
            }
            byte[] magic = new byte[4]; try (DataInputStream in = new DataInputStream(new FileInputStream(next))) { in.readFully(magic); }
            if (!Arrays.equals(magic, new byte[]{0,1,0,0}) && !Arrays.equals(magic, new byte[]{'O','T','T','O'})) throw new IOException("Choose a TrueType (.ttf) or OpenType (.otf) font.");
            java.nio.file.Files.move(next.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally { if (next.exists()) next.delete(); }
    }
    Book book(String id) throws IOException {
        Properties p = properties(new File(directory(id), "metadata"));
        if (!supported("book." + p.getProperty("format", ""))) throw new IOException("Unknown book format.");
        return new Book(id, p, source(id).length());
    }
    // A single immutable shelf snapshot shared by Home and the ebook library.
    // Actual opens and mutations always read the underlying book, never this list.
    private static volatile Shelf shelf;
    static final class Shelf {
        final File root;
        final long revision;
        final List<Book> books;
        final List<NotebookCatalog.Folder> folders;
        final IOException folderError;

        private Shelf(File root, long revision, List<Book> books, List<NotebookCatalog.Folder> folders, IOException error) {
            this.root = root;
            this.revision = revision;
            this.books = books;
            this.folders = folders;
            this.folderError = error;
        }
    }

    private Shelf snapshot() throws IOException {
        long revision = libraryRevision();
        Shelf current = shelf;
        if (current != null && current.revision == revision && root.equals(current.root)) return current;
        Shelf loaded = new Shelf(root, revision, Collections.unmodifiableList(list()), null, null);
        if (revision == libraryRevision()) shelf = loaded;
        return loaded;
    }

    List<Book> shelfBooks() throws IOException { return snapshot().books; }

    Shelf readShelf() throws IOException {
        Shelf current = snapshot();
        if (current.folders != null) return current;
        // Keep legacy folder migration on the library worker and out of Home.
        try {
            List<NotebookCatalog.Folder> folders = Collections.unmodifiableList(folders(current.books));
            Shelf loaded = new Shelf(root, current.revision, current.books, folders, null);
            if (current.revision == libraryRevision()) shelf = loaded;
            return loaded;
        } catch (IOException error) {
            return new Shelf(root, current.revision, current.books, null, error);
        }
    }

    List<Book> list() throws IOException {
        List<Book> books = new ArrayList<>(); File[] entries = root.listFiles();
        if (entries == null) { if (root.exists()) throw new IOException("Cannot read the book library."); return books; }
        for (File entry : entries) if (entry.getName().matches("[a-f0-9]{64}")) books.add(book(entry.getName()));
        books.sort(Comparator.comparingLong((Book b) -> b.opened).reversed().thenComparing(b -> b.title.toLowerCase(Locale.ROOT)));
        return books;
    }

    private static final class FolderState {
        final List<NotebookCatalog.Folder> folders = new ArrayList<>();
        long nextId = 1;

        int index(int id) throws IOException {
            for (int i = 0; i < folders.size(); i++) if (folders.get(i).id == id) return i;
            throw new IOException("This ebook folder is unavailable.");
        }

        String checkedName(String name, int id, int parent) throws IOException {
            String checked = NotebookCatalog.normalizedName(name);
            for (NotebookCatalog.Folder folder : folders)
                if (folder.id != id && folder.parentId == parent && folder.name.equalsIgnoreCase(checked))
                    throw new IOException("A folder with this name already exists.");
            return checked;
        }
    }

    List<NotebookCatalog.Folder> folders(List<Book> books) throws IOException { return readFolders(books).folders; }

    void preserveLegacyFolders() throws IOException {
        if (!hasFolderFile()) readFolders(list());
    }

    private boolean hasFolderFile() {
        return folderFile.exists() || new File(folderFile + ".next").exists() || new File(folderFile + ".bak").exists();
    }

    private FolderState readFolders(List<Book> books) throws IOException {
        FolderState state = new FolderState();
        if (hasFolderFile()) {
            try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(readFrame(folderFile)))) {
                state.nextId = input.readLong();
                int count = input.readInt();
                if (state.nextId < 1 || state.nextId > 1L + Integer.MAX_VALUE || count < 0 || count > NotebookCatalog.MAX_NOTEBOOKS)
                    throw new IOException("Invalid ebook folder catalog.");
                for (int i = 0; i < count; i++) {
                    int id = input.readInt(), parent = input.readInt();
                    if (id >= state.nextId) throw new IOException("Invalid ebook folder ID.");
                    state.folders.add(new NotebookCatalog.Folder(id, input.readUTF(), parent));
                }
                if (input.read() != -1) throw new IOException("Invalid ebook folder catalog.");
                NotebookCatalog.validateFolders(state.folders);
                return state;
            } catch (IllegalArgumentException error) { throw new IOException("Invalid ebook folder catalog.", error); }
        }

        // Keep only the legacy branches that actually contain ebooks, including books in Trash.
        Set<Integer> assigned = new HashSet<>();
        for (Book book : books) if (book.folderId != 0) {
            assigned.add(book.folderId);
            state.nextId = Math.max(state.nextId, 1L + book.folderId);
        }
        if (assigned.isEmpty()) return state;
        List<NotebookCatalog.Folder> legacy;
        try { legacy = new NotebookCatalog(legacyLibrary).load().folders; }
        catch (IOException unavailable) { return state; }
        Set<Integer> used = new HashSet<>();
        for (int id : assigned) {
            NotebookCatalog.Folder folder = NotebookFolders.find(legacy, id);
            while (folder != null && used.add(folder.id)) folder = NotebookFolders.find(legacy, folder.parentId);
        }
        for (NotebookCatalog.Folder folder : legacy) if (used.contains(folder.id)) {
            state.folders.add(folder);
            state.nextId = Math.max(state.nextId, 1L + folder.id);
        }
        saveFolders(state);
        return state;
    }

    private void saveFolders(FolderState state) throws IOException {
        NotebookCatalog.validateFolders(state.folders);
        if (!root.isDirectory() && !root.mkdirs()) throw new IOException("Cannot create the book library.");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeLong(state.nextId);
            output.writeInt(state.folders.size());
            for (NotebookCatalog.Folder folder : state.folders) {
                output.writeInt(folder.id);
                output.writeInt(folder.parentId);
                output.writeUTF(folder.name);
            }
        }
        writeFrame(folderFile, bytes.toByteArray());
        LIBRARY_REVISION.incrementAndGet();
    }

    void createFolder(String name, int parent) throws IOException {
        FolderState state = readFolders(hasFolderFile() ? Collections.emptyList() : list());
        if (state.folders.size() >= NotebookCatalog.MAX_NOTEBOOKS || state.nextId > Integer.MAX_VALUE)
            throw new IOException("The ebook library supports up to 200 folders.");
        if (parent != 0) state.index(parent);
        String checked = state.checkedName(name, 0, parent);
        state.folders.add(new NotebookCatalog.Folder((int) state.nextId++, checked, parent));
        saveFolders(state);
    }

    void renameFolder(int id, String name) throws IOException {
        FolderState state = readFolders(Collections.emptyList());
        int index = state.index(id), parent = state.folders.get(index).parentId;
        state.folders.set(index, new NotebookCatalog.Folder(id, state.checkedName(name, id, parent), parent));
        saveFolders(state);
    }

    void deleteFolder(int id) throws IOException {
        FolderState state = readFolders(Collections.emptyList());
        int parent = state.folders.remove(state.index(id)).parentId;
        for (int i = 0; i < state.folders.size(); i++) {
            NotebookCatalog.Folder child = state.folders.get(i);
            if (child.parentId == id) state.folders.set(i, new NotebookCatalog.Folder(child.id, child.name, parent));
        }
        NotebookCatalog.validateFolders(state.folders);
        // Move books while the old folder still exists so a failed write can be retried safely.
        for (Book book : list()) if (book.folderId == id) move(book.id, parent);
        saveFolders(state);
    }
    String importBook(InputStream input, String filename, Progress progress) throws IOException {
        String type = format(filename);
        if (type.isEmpty()) throw new IOException("Choose an EPUB, MOBI, AZW3, DjVu, FB2, CBZ, HTML or text book.");
        if (input == null) throw new IOException("The selected file could not be opened.");
        if (!root.isDirectory() && !root.mkdirs()) throw new IOException("Cannot create the book library.");
        File stage = new File(root, ".import-" + UUID.randomUUID());
        if (!stage.mkdir()) throw new IOException("Cannot stage the book import.");
        try {
            MessageDigest digest = sha256(); long bytes = 0; byte[] buffer = new byte[128 * 1024]; int count;
            try (FileOutputStream output = new FileOutputStream(new File(stage, "source"))) {
                while ((count = input.read(buffer)) != -1) {
                    if (count == 0) continue;
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Book import cancelled.");
                    bytes += count;
                    if (bytes > MAX_BOOK_BYTES) throw new IOException("Books up to 2 GiB can be imported.");
                    if (root.getUsableSpace() < count) throw new IOException("Not enough free space to import this book.");
                    output.write(buffer, 0, count); digest.update(buffer, 0, count); progress.copied(bytes);
                }
                output.getFD().sync();
            }
            if (bytes == 0) throw new IOException("This file is empty.");
            // Include the format: the same raw text can intentionally be read as HTML or TXT.
            digest.update(type.getBytes(StandardCharsets.UTF_8)); String id = hex(digest.digest());
            File destination = directory(id);
            if (destination.exists()) { if(book(id).trashed)trash(id,false); return id; }
            Properties metadata = new Properties(); metadata.setProperty("title", title(filename)); metadata.setProperty("format", type);
            metadata.setProperty("opened", Long.toString(System.currentTimeMillis())); writeProperties(new File(stage, "metadata"), metadata);
            if (!stage.renameTo(destination)) throw new IOException("Cannot publish the imported book.");
            LIBRARY_REVISION.incrementAndGet();
            return id;
        } finally { if (stage.exists()) deleteTree(stage); }
    }
    synchronized String state(String id) throws IOException {
        File file = new File(directory(id), "state");
        if (!file.exists() && !new File(file + ".next").exists() && !new File(file + ".bak").exists()) return "{}";
        return new String(readFrame(file), StandardCharsets.UTF_8);
    }
    synchronized void state(String id, String json) throws IOException {
        source(id); writeFrame(new File(directory(id), "state"), json.getBytes(StandardCharsets.UTF_8));
    }
    synchronized void metadata(String id, String title, String author) throws IOException {
        File file = new File(directory(id), "metadata"); Properties p = properties(file);
        if (title != null && !title.trim().isEmpty()) p.setProperty("title", clean(title, 240));
        if (author != null) p.setProperty("author", clean(author, 240));
        p.setProperty("opened", Long.toString(System.currentTimeMillis())); saveMetadata(file, p);
    }
    synchronized void rename(String id,String title)throws IOException {
        if(title==null||title.trim().isEmpty())throw new IOException("Enter a book name.");
        Properties p=properties(new File(directory(id),"metadata"));p.setProperty("label",clean(title,240));
        saveMetadata(new File(directory(id),"metadata"),p);
    }
    synchronized void move(String id,int folder)throws IOException {
        if(folder<0)throw new IOException("Invalid book folder.");
        if(folder!=0)readFolders(Collections.emptyList()).index(folder);
        Properties p=properties(new File(directory(id),"metadata"));p.setProperty("folder",Integer.toString(folder));
        saveMetadata(new File(directory(id),"metadata"),p);
    }
    synchronized void trash(String id,boolean value)throws IOException {
        Properties p=properties(new File(directory(id),"metadata"));p.setProperty("trashed",Boolean.toString(value));
        saveMetadata(new File(directory(id),"metadata"),p);
    }
    void remove(String id) throws IOException {
        File dir = directory(id);
        if (!dir.exists()) return;
        deleteTree(dir);
        LIBRARY_REVISION.incrementAndGet();
    }
    synchronized void purge(String id)throws IOException{
        if(!book(id).trashed)throw new IOException("Only ebooks in Trash can be deleted permanently.");
        remove(id);
    }
    static String title(String name) {
        if (name == null) return "Book";
        String value = new File(name).getName(); int dot = value.lastIndexOf('.');
        return clean(dot > 0 ? value.substring(0, dot) : value, 240);
    }
    private static String clean(String value, int limit) {
        String text = value.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim();
        return text.isEmpty() ? "Book" : text.substring(0, Math.min(limit, text.length()));
    }
    private static Properties properties(File file) throws IOException {
        Properties p = new Properties(); p.load(new ByteArrayInputStream(readFrame(file))); return p;
    }
    private static void writeProperties(File file, Properties values) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); values.store(bytes, "Scriflow book"); writeFrame(file, bytes.toByteArray());
    }
    private static void saveMetadata(File file, Properties values) throws IOException {
        writeProperties(file, values);
        LIBRARY_REVISION.incrementAndGet();
    }
    static void writeFrame(File file, byte[] data) throws IOException {
        if (data.length > MAX_STATE_BYTES) throw new IOException("This book's annotations exceed the 2 MiB state limit. Export and trim older notes before adding more.");
        File next = new File(file + ".next"), backup = new File(file + ".bak");
        try (FileOutputStream stream = new FileOutputStream(next); DataOutputStream out = new DataOutputStream(stream)) {
            out.writeInt(MAGIC); out.writeInt(data.length); out.write(data); out.writeInt(crc(data)); out.flush(); stream.getFD().sync();
        }
        if (file.exists()) {
            boolean valid; try { readOne(file); valid = true; } catch (IOException broken) { valid = false; }
            if (valid) {
                if (backup.exists() && !backup.delete()) throw new IOException("Cannot retain the previous book state.");
                if (!file.renameTo(backup)) throw new IOException("Cannot retain the previous book state.");
            } else if (!file.delete()) throw new IOException("Cannot replace damaged book state; recovery files retained.");
        }
        if (!next.renameTo(file)) throw new IOException("Cannot save book state; recovery files retained.");
    }
    static byte[] readFrame(File file) throws IOException {
        IOException problem = null;
        for (File choice : new File[]{file, new File(file + ".next"), new File(file + ".bak")}) if (choice.exists()) {
            try { return readOne(choice); } catch (IOException error) { problem = error; }
        }
        throw new IOException("Cannot read this book's saved data; recovery copies were retained.", problem);
    }
    private static byte[] readOne(File file) throws IOException {
        if (file.length() < 12 || file.length() > MAX_STATE_BYTES + 12) throw new IOException("Invalid book state size.");
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            if (in.readInt() != MAGIC) throw new IOException("Unknown book state format.");
            int count = in.readInt();
            if (count < 0 || count != file.length() - 12) throw new IOException("Truncated book state.");
            byte[] data = new byte[count]; in.readFully(data);
            if (in.readInt() != crc(data) || in.read() != -1) throw new IOException("Book state checksum failed.");
            return data;
        }
    }
    private static int crc(byte[] bytes) { CRC32 crc = new CRC32(); crc.update(bytes); return (int) crc.getValue(); }
    private static MessageDigest sha256() { try { return MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); } }
    private static String hex(byte[] bytes) { StringBuilder result = new StringBuilder(); for (byte value : bytes) result.append(String.format(Locale.ROOT, "%02x", value & 255)); return result.toString(); }
    private static void deleteTree(File file) throws IOException {
        File[] children = file.listFiles(); if (children != null) for (File child : children) deleteTree(child);
        if (!file.delete() && file.exists()) throw new IOException("Cannot remove a private book staging file.");
    }
}
