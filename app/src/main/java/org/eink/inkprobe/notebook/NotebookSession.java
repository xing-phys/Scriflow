package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Collections;
import java.util.ArrayList;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/** One process-wide writer and editing history survive Activity recreation. */
final class NotebookSession {
    interface Callback { void complete(NotebookPage page, IOException error); }
    interface PreviewCallback { void complete(Bitmap bitmap, IOException error); }
    interface LassoCallback { void complete(NotebookLasso.Selection selection, IOException error); }
    interface AiNotebookCallback { void complete(NotebookAiAttachment attachment, IOException error); }
    static final class PreviewRequest {
        private volatile boolean cancelled;
        void cancel() { cancelled = true; }
    }
    private interface Operation { void run() throws IOException; }
    private static NotebookSession instance, downloads;
    static synchronized NotebookSession get(Context context) {
        if (instance == null) instance = new NotebookSession(context.getApplicationContext(), false);
        return instance;
    }

    static synchronized NotebookSession papers(Context context) {
        if (downloads == null) downloads = new NotebookSession(context.getApplicationContext(), true);
        return downloads;
    }

    private final boolean papers;
    private final String namespace;
    private final NotebookTasks tasks = new NotebookTasks();
    private final ExecutorService worker = tasks.writer;
    // Writer-owned generation invalidates an export if its source changes between page reads.
    private long revision;
    // Shared by the notebook and paper readers. Only accessed on the main thread.
    private static NotebookLasso.Clipboard clipboard;
    private static NotebookFigure figureClipboard;
    private static boolean latestIsFigure;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final NotebookLibrary document;
    private final File directory;
    private final Context context;
    private final NotebookShelfPreviews shelfPreviews;
    private final Map<Integer,NotebookReadingSettings> reading = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<Integer,IOException> readingErrors = new java.util.concurrent.ConcurrentHashMap<>();
    private boolean initialPaperChecked, initialPaperRequired;
    private final AtomicInteger pending = new AtomicInteger();
    private volatile NotebookPage page;
    private volatile IOException problem;
    private volatile boolean undoAvailable, redoAvailable;
    private volatile boolean pageUndoAvailable, pageRedoAvailable;
    private volatile int pageNumber = 1, pageCount = 1;
    private volatile int notebookId = 1;
    private volatile String notebookName = "My Notebook";
    private volatile List<NotebookCatalog.Entry> entries = Collections.emptyList();
    private volatile List<NotebookCatalog.Folder> folders = Collections.emptyList();
    private volatile int availableNotebookId;
    private List<Integer> windowIds = Collections.emptyList();
    private volatile Map<Integer, NotebookPage> window = Collections.emptyMap();
    private Map<Integer, NotebookPage> deliveredWindow = Collections.emptyMap();
    private volatile Map<Integer, Boolean> undoWindow = Collections.emptyMap(), redoWindow = Collections.emptyMap();
    private volatile NotebookScrollStore.State position;
    private volatile File pdfSource;
    private volatile List<NotebookOutline.Entry> outline = Collections.emptyList();
    private volatile Map<Integer, UUID> pageIds = Collections.emptyMap();
    private volatile Map<UUID, Integer> pageNumbers = Collections.emptyMap();
    private volatile Map<Integer, Integer> pdfPages = Collections.emptyMap();
    private volatile List<NotebookViewport.Size> pageSizes = Collections.emptyList();
    private int navigationBook, navigationCount;

    private NotebookSession(Context context, boolean papers) {
        this.papers = papers;
        namespace = papers ? "alphaXiv-papers" : "notebook";
        this.context = context;
        NotebookMarkdownRasterizer.configure(context.getCacheDir());
        directory = new File(context.getFilesDir(), namespace);
        document = new NotebookLibrary(directory);
        shelfPreviews = new NotebookShelfPreviews(papers ? new File(context.getCacheDir(), namespace) : context.getCacheDir());
    }

    private android.content.SharedPreferences openedTimes() { return context.getSharedPreferences(namespace + "-opened", Context.MODE_PRIVATE); }
    long notebookGeneration(int id) { return context.getSharedPreferences(namespace + "-generations", Context.MODE_PRIVATE).getLong(Integer.toString(id), 0); }
    private void reserveNotebookGeneration(int id) throws IOException {
        if (id <= 0) return; // The library reports the full or unloaded catalog itself.
        long old = notebookGeneration(id), next = old == Long.MAX_VALUE ? 1 : old + 1;
        if (!context.getSharedPreferences(namespace + "-generations", Context.MODE_PRIVATE).edit().putLong(Integer.toString(id), next).commit())
            throw new IOException("Could not reserve the new notebook's identity.");
    }
    java.util.function.ToLongFunction<NotebookCatalog.Entry> recentTimes() {
        Map<String, ?> opened = openedTimes().getAll();
        return entry -> {
            Object value = opened.get(Integer.toString(entry.id));
            return value instanceof Long ? (Long) value : 0;
        };
    }
    long lastOpened(int id) { return openedTimes().getLong(Integer.toString(id), 0); }
    void markOpened(int id) { if (id > 0) openedTimes().edit().putLong(Integer.toString(id), System.currentTimeMillis()).apply(); }
    private void forgetOpened(List<Integer> ids) {
        android.content.SharedPreferences.Editor edit = openedTimes().edit();
        for (int id : ids) edit.remove(Integer.toString(id));
        edit.apply();
    }

    NotebookPage current() { return page; }
    boolean isSaving() { return pending.get() != 0; }
    IOException error() { return problem; }
    boolean canUndo() { return undoAvailable; }
    boolean canRedo() { return redoAvailable; }
    int pageNumber() { return pageNumber; }
    int pageCount() { return pageCount; }
    boolean canUndoPageChange() { return pageUndoAvailable; }
    boolean canRedoPageChange() { return pageRedoAvailable; }
    int notebookId() { return notebookId; }
    String notebookName() { return notebookName; }
    List<NotebookCatalog.Entry> entries() {
        List<NotebookCatalog.Entry> snapshot = entries;
        if (!papers) return snapshot;
        int owner = paperId();
        List<NotebookCatalog.Entry> visible = new ArrayList<>();
        for (NotebookCatalog.Entry entry : snapshot)
            if (owner > 1 && (entry.id == owner || entry.folderId == owner) && entry.status == NotebookCatalog.ACTIVE)
                visible.add(entry);
        return visible;
    }

    int paperId() {
        List<NotebookCatalog.Entry> snapshot = entries;
        int id = notebookId;
        if (!papers || id <= 1 || id > snapshot.size()) return 0;
        int owner = snapshot.get(id - 1).folderId;
        return owner == 0 ? id : owner;
    }

    void createPaperNote(int id, String name, NotebookPaperSize size, Callback callback) {
        int owner = paperId();
        if (owner <= 1) throw new IllegalStateException();
        long identity = notebookGeneration(owner);
        submit(() -> {
            if (identity != notebookGeneration(owner))
                throw new NotebookLibrary.NotebookUnavailableException("The active paper changed.");
            if (id == 0) throw new NotebookLibrary.NotebookUnavailableException("The paper library is full.");
            if (id != document.availableNotebookId())
                throw new NotebookLibrary.NotebookUnavailableException("The paper library changed. Try again.");
            reserveNotebookGeneration(id);
            document.createPaperNote(owner, name, size);
        }, callback);
    }

    File draftRoot() { return papers ? dataRoot(notebookId) : context.getFilesDir(); }

    private File dataRoot(int book) {
        return papers && book > 1 ? new File(new File(directory, "notebooks"), Integer.toString(book)) : directory;
    }

    interface DownloadsCallback { void complete(List<NotebookAlphaXivStore.Copy> copies, IOException error); }

    void listDownloads(DownloadsCallback callback) {
        if (!papers) throw new IllegalStateException();
        List<NotebookAlphaXivStore.Copy> copies = new ArrayList<>();
        submit(() -> {
            prepareInitialPaper();
            document.loadCatalog();
            if (document.error() != null) document.retry();
            for (NotebookCatalog.Entry entry : document.entries()) {
                // Keep the empty legacy root out of the paper picker and Recent.
                if (entry.id == 1 || entry.folderId != 0 || entry.status != NotebookCatalog.ACTIVE) continue;
                try {
                    copies.add(NotebookAlphaXivStore.read(dataRoot(entry.id), entry.id,
                        notebookGeneration(entry.id), lastOpened(entry.id)));
                } catch (IOException unreadable) {
                    // A damaged identity must not make the other downloads inaccessible.
                    copies.add(new NotebookAlphaXivStore.Copy(entry.id, notebookGeneration(entry.id),
                        lastOpened(entry.id), null, null));
                }
            }
            for (NotebookCatalog.Entry entry : document.entries()) {
                if (entry.folderId == 0 || entry.status != NotebookCatalog.ACTIVE) continue;
                for (NotebookAlphaXivStore.Copy copy : copies)
                    if (entry.folderId == copy.book) copy.notes.put(entry.id, entry.name);
            }
            copies.sort((a, b) -> Long.compare(b.opened, a.opened));
        }, (page, error) -> callback.complete(copies, error), false);
    }

    void deleteDownload(NotebookAlphaXivStore.Copy copy, Callback callback) {
        if (!papers) throw new IllegalStateException();
        submit(() -> {
            int book = copy.book;
            if (notebookGeneration(book) != copy.generation)
                throw new NotebookLibrary.NotebookUnavailableException("This download changed. Refresh Recent.");
            List<Integer> ids = new ArrayList<>();
            ids.add(book);
            for (NotebookCatalog.Entry entry : document.entries())
                if (entry.folderId == book) ids.add(entry.id);
            document.deleteDownload(book);
            forgetOpened(ids);
            for (int id : ids) {
                reading.remove(id);
                readingErrors.remove(id);
            }
            windowIds = Collections.emptyList();
            navigationBook = 0;
        }, callback);
    }
    List<NotebookCatalog.Folder> folders() { return papers ? Collections.emptyList() : folders; }
    int availableNotebookId() { return availableNotebookId; }
    Map<Integer, NotebookPage> window() { return deliveredWindow; }
    boolean canUndo(int id) { return Boolean.TRUE.equals(undoWindow.get(id)); }
    boolean canRedo(int id) { return Boolean.TRUE.equals(redoWindow.get(id)); }
    NotebookScrollStore.State scrollPosition() { return position; }
    File pdfSource() { return pdfSource; }
    List<NotebookViewport.Size> pageSizes() { return pageSizes; }
    NotebookReadingSettings readingSettings(int book){NotebookReadingSettings value=reading.get(book);return value==null?NotebookReadingSettings.DEFAULT:value;}
    IOException readingError(int book){return readingErrors.get(book);}
    private void loadReadingSettings(int book){
        if(reading.containsKey(book))return;
        try{reading.put(book,new NotebookReadingStore(dataRoot(book),book).read());}
        catch(IOException error){reading.put(book,NotebookReadingSettings.DEFAULT);readingErrors.put(book,error);}
    }
    void saveReadingSettings(int book,NotebookReadingSettings settings,TransferCallback callback){
        worker.execute(()->{
            IOException error=null;
            try{new NotebookReadingStore(dataRoot(book),book).write(settings);reading.put(book,settings);readingErrors.remove(book);}
            catch(IOException failure){error=failure;}
            final IOException result=error;main.post(()->callback.complete(result));
        });
    }
    List<NotebookOutline.Entry> outline() { return outline; }
    UUID pageId(int number) { return pageIds.get(number); }
    int pageNumber(UUID id) { Integer number = pageNumbers.get(id); return number == null ? 0 : number; }
    int pageForPdf(int sourcePage) { Integer number = pdfPages.get(sourcePage); return number == null ? 0 : number; }
    void setOutline(List<NotebookOutline.Entry> entries, Callback callback) {
        final List<NotebookOutline.Entry> copy = new ArrayList<>(entries);
        submit(() -> document.setOutline(copy), callback);
    }

    // Finishing a chat tap waits on this writer barrier while an attachment may be reading pages.
    // Loading, selecting and displaying pages do not change the snapshot being exported.
    void load(Callback callback) { submit(() -> { prepareInitialPaper(); document.load(); }, callback, false); }
    NotebookLasso.Clipboard clipboard() { return clipboard; }
    NotebookFigure figureClipboard() { return figureClipboard; }
    boolean latestIsFigure() { return latestIsFigure; }
    void copyFigure(NotebookFigure figure) { latestIsFigure = true; figureClipboard = figure; NotebookClipboard.figure(context, figure); }
    void copy(NotebookLasso.Selection selection) { latestIsFigure = false; clipboard = new NotebookLasso.Clipboard(selection); NotebookClipboard.ink(context, selection.strokes); }

    void selectLasso(int id, List<NotebookPage.Point> path, LassoCallback callback) {
        final List<NotebookPage.Point> outline = new ArrayList<>(path);
        final NotebookLasso.Selection[] selected = {null};
        submit(() -> selected[0] = NotebookLasso.select(document.page(id), outline),
            (page, error) -> callback.complete(selected[0], error), false);
    }
    void editSelection(int id, NotebookLasso.Selection selection, NotebookLasso.Action action,
            float dx, float dy, LassoCallback callback) {
        final NotebookLasso.Selection[] selected = {null};
        submit(() -> selected[0] = document.editSelectionOnPage(id, selection, action, dx, dy),
            (page, error) -> callback.complete(selected[0], error));
    }
    void moveSelection(int source, int destination, NotebookLasso.Selection selection, float centerX, float centerY,
            LassoCallback callback) {
        final NotebookLasso.Selection[] selected = {null};
        submit(() -> selected[0] = document.moveSelection(source, destination, selection, centerX, centerY),
            (page, error) -> callback.complete(selected[0], error));
    }
    void paste(int id, NotebookLasso.Clipboard source, float x, float y, LassoCallback callback) {
        final NotebookLasso.Selection[] selected = {null};
        submit(() -> selected[0] = document.pasteOnPage(id, source, x, y),
            (page, error) -> callback.complete(selected[0], error));
    }
    void list(Callback callback) { submit(() -> { prepareInitialPaper(); document.loadCatalog(); }, callback, false); }
    void openNotebook(int id, Callback callback) { openNotebook(id, 0, callback); }
    void openNotebook(int id, long expectedGeneration, Callback callback) {
        submit(() -> {
            if (expectedGeneration != 0 && notebookGeneration(id) != expectedGeneration)
                throw new NotebookLibrary.NotebookUnavailableException("That copy is no longer on the bookshelf.");
            // Preserve the disk consistency barrier even when the same book reopens.
            document.openNotebook(id);
            markOpened(id);
            if (navigationBook != id) {
                windowIds = Collections.emptyList();
                navigationBook = 0;
            }
        }, callback);
    }
    void createNotebook(String name, Callback callback) {
        createNotebook(name, NotebookPaperSize.A5, callback);
    }
    void createNotebook(String name, NotebookPaperSize paperSize, Callback callback) {
        createNotebook(name, paperSize, 0, callback);
    }
    void createNotebook(String name, NotebookPaperSize paperSize, int folderId, Callback callback) {
        submit(() -> { document.loadCatalog(); reserveNotebookGeneration(document.availableNotebookId()); document.createNotebook(name, paperSize, folderId); markOpened(document.notebookId()); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void renameNotebook(int id, String name, Callback callback) {
        submit(() -> document.renameNotebook(id, name), callback);
    }
    void createFolder(String name, Callback callback) { createFolder(name, 0, callback); }
    void createFolder(String name, int parent, Callback callback) { submit(() -> document.createFolder(name, parent), callback); }
    void renameFolder(int id, String name, Callback callback) { submit(() -> document.renameFolder(id, name), callback); }
    void deleteFolder(int id, Callback callback) { submit(() -> document.deleteFolder(id), callback); }
    void moveNotebook(int id, int folder, Callback callback) { submit(() -> document.moveNotebook(id, folder), callback); }
    void trashNotebook(int id, Callback callback) {
        submit(() -> { document.trashNotebook(id); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void restoreNotebook(int id, Callback callback) { submit(() -> document.restoreNotebook(id), callback); }
    void manageNotebooks(List<Integer> ids, NotebookLibrary.BulkAction action, int folder, Callback callback) {
        final List<Integer> selected = new ArrayList<>(ids);
        submit(() -> { document.manageNotebooks(selected, action, folder); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void permanentlyDeleteNotebook(int id, Callback callback) {
        submit(() -> { document.permanentlyDeleteNotebook(id); forgetOpened(Collections.singletonList(id)); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void permanentlyDeleteNotebooks(List<Integer> ids, Callback callback) {
        final List<Integer> selected = new ArrayList<>(ids);
        submit(() -> { document.permanentlyDeleteNotebooks(selected); forgetOpened(selected); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void initializeSize(int width, int height, Callback callback) {
        submit(() -> { document.initializeSize(width, height); navigationBook = 0; }, callback);
    }
    void append(NotebookPage.Stroke stroke, Callback callback) {
        submit(() -> document.append(stroke), callback);
    }
    void erase(List<NotebookPage.Point> path, float radius, Callback callback) {
        submit(() -> document.erase(path, radius), callback);
    }
    void undo(Callback callback) { submit(document::undo, callback); }
    void redo(Callback callback) { submit(document::redo, callback); }
    void setTemplate(NotebookPage.Template template, Callback callback) {
        submit(() -> document.setTemplate(template), callback);
    }
    void retry(Callback callback) { submit(() -> { prepareInitialPaper(); document.retry(); navigationBook = 0; }, callback); }
    void selectPage(int number, Callback callback) {
        submit(() -> document.selectPage(number), callback, false);
    }
    void addPage(Callback callback) {
        submit(() -> { document.addPage(); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void managePages(NotebookBook.PageAction action, int source, int destination, Callback callback) {
        submit(() -> { document.managePages(action, source, destination); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void undoPageChange(Callback callback) {
        submit(() -> { document.undoPageChange(); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void redoPageChange(Callback callback) {
        submit(() -> { document.redoPageChange(); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void addPage(int sourcePage, Callback callback) {
        submit(() -> { document.selectPage(sourcePage); document.addPage(); windowIds = Collections.emptyList(); navigationBook = 0; }, callback);
    }
    void window(List<Integer> ids, Callback callback) {
        final List<Integer> requested = new ArrayList<>(ids);
        submit(() -> {
            windowIds = requested;
            for (int id : requested) document.page(id);
        }, callback, false);
    }
    void appendViewport(Map<Integer, List<NotebookPage.Stroke>> strokes, Callback callback) {
        submit(() -> {
            int before = document.pageCount();
            document.appendViewport(strokes);
            if (document.pageCount() > before) {
                document.page(before + 1);
                windowIds = new ArrayList<>(windowIds);
                windowIds.add(before + 1);
            }
        }, callback);
    }
    void eraseViewport(List<NotebookViewport.EraseGesture> gestures, Callback callback) {
        submit(() -> {
            IOException first = null;
            for (NotebookViewport.EraseGesture gesture : gestures) {
                try { document.eraseOnPagePaths(gesture.pageId, gesture.paths, gesture.radius); }
                catch (IOException error) { if (first == null) first = error; }
            }
            if (first != null) throw first;
        }, callback);
    }
    void eraseRegionViewport(Map<Integer,List<NotebookPage.Point>> regions,Callback callback){
        submit(()->{
            IOException first=null;
            for(Map.Entry<Integer,List<NotebookPage.Point>> entry:regions.entrySet()){
                try{document.eraseRegionOnPage(entry.getKey(),entry.getValue());}
                catch(IOException error){if(first==null)first=error;}
            }
            if(first!=null)throw first;
        },callback);
    }
    void undo(int id, Callback callback) { submit(() -> document.undoOnPage(id), callback); }
    void redo(int id, Callback callback) { submit(() -> document.redoOnPage(id), callback); }
    void insertFigure(int expectedBook, int number, String pageId, NotebookImages.Imported image, Callback callback) {
        // Reject invalid input before the edit transaction so a capacity/target error never pauses writing.
        worker.execute(() -> {
            try {
                if (document.error() != null) throw new IOException("Return to the note and retry saving before inserting another figure", document.error());
                if (document.notebookId() != expectedBook) throw new IOException("The notebook changed; insert the figure again");
                NotebookPage target = document.previewPage(number);
                if (!target.id.toString().equals(pageId)) throw new IOException("The page changed; insert the figure again");
                NotebookReadingSettings settings=readingSettings(expectedBook);
                NotebookCropBox roi=settings.crop==NotebookReadingSettings.Crop.AUTO?NotebookCropBox.FULL:settings.manual(number,target.id);
                NotebookCropBox detected=pdfSource==null?null:NotebookPdfReading.cached(pdfSource,target.pdfPage,roi);
                NotebookCropBox area=target.pdfPage==0?NotebookCropBox.FULL:settings.area(number,target.id,detected);
                List<NotebookFigure> figures = new ArrayList<>(target.figures); figures.add(image.place(target,area));
                target.withFigures(figures);
                submit(() -> {
                    if (document.notebookId() != expectedBook || !document.previewPage(number).id.toString().equals(pageId))
                        throw new IOException("The page changed; insert the figure again");
                    document.setFigures(number, figures);
                }, callback);
            } catch (IOException | IllegalArgumentException error) {
                main.post(() -> callback.complete(null, new IOException(error.getMessage(), error)));
            }
        });
    }
    void previewFigurePlacement(NotebookPage page, PreviewCallback callback) {
        final File source = pdfSource;
        try { tasks.render.execute(() -> {
            Bitmap bitmap = null; IOException error = null;
            float scale = Math.min(1, 1024f / Math.max(page.width, page.height));
            try { bitmap = NotebookPageThumbnail.render(page, source, Math.max(1, Math.round(page.width * scale)),
                Math.max(1, Math.round(page.height * scale)), () -> false); }
            catch (IOException | RuntimeException failure) { error = new IOException("Cannot prepare figure placement", failure); }
            final Bitmap result = bitmap; final IOException failure = error;
            main.post(() -> callback.complete(result, failure));
        }); } catch (RejectedExecutionException error) {
            main.post(() -> callback.complete(null, new IOException("Preview queue is busy. Try again.", error)));
        }
    }
    void prepareSelection(Context context, NotebookPage source, TransferFileCallback callback) {
        tasks.exports.execute(() -> {
            File directory = null;
            try {
                directory = new File(context.getCacheDir(), "selection-source-" + UUID.randomUUID());
                if (!directory.mkdir()) throw new IOException("Cannot prepare selection export");
                try (java.io.FileOutputStream output = new java.io.FileOutputStream(new File(directory, "page.nbk"))) {
                    NotebookStore.writeSnapshot(output, source); output.getFD().sync();
                }
                final File result = directory; main.post(() -> callback.complete(result, null));
            } catch (IOException error) {
                if (directory != null) { new File(directory, "page.nbk").delete(); directory.delete(); }
                main.post(() -> callback.complete(null, error));
            }
        });
    }
    interface TransferFileCallback { void complete(File file, IOException error); }

    void addAiNote(int expectedBook, int number, NotebookAiNoteLayout layout, Callback callback) {
        submit(() -> {
            document.addAiNote(expectedBook, number, layout);
            if (layout.insert) {
                windowIds = Collections.emptyList();
                navigationBook = 0;
            }
        }, callback);
    }

    void setFigures(int id, List<NotebookFigure> figures, Callback callback) {
        final List<NotebookFigure> copy = new ArrayList<>(figures);
        submit(() -> document.setFigures(id, copy), callback);
    }
    void editFigure(int source, int destination, java.util.UUID page, NotebookFigure expected,
            NotebookFigure replacement, boolean copy, Callback callback) {
        worker.execute(() -> {
            try {
                if (document.error() != null) throw new IOException("Retry saving before editing the figure", document.error());
                NotebookPage before = document.previewPage(source), target = document.previewPage(destination);
                if (!before.id.equals(page) || expected != null && !before.figures.contains(expected))
                    throw new IOException("The figure changed; select it again");
                List<NotebookFigure> kept = new ArrayList<>(before.figures);
                if (!copy) kept.remove(expected);
                List<NotebookFigure> added = source == destination ? kept : new ArrayList<>(target.figures);
                if (replacement != null) added.add(replacement);
                before.withFigures(kept); target.withFigures(added);
                submit(() -> document.editFigure(source, destination, page, expected, replacement, copy), callback);
            } catch (IOException | IllegalArgumentException error) {
                main.post(() -> callback.complete(null, new IOException(error.getMessage(), error)));
            }
        });
    }
    void setTemplate(int id, NotebookPage.Template template, Callback callback) {
        submit(() -> document.setPageTemplate(id, template), callback);
    }
    void saveScroll(int id, double fraction, Callback callback) {
        submit(() -> document.saveScrollPosition(id, fraction), callback, false);
    }

    /** Read-only whole-book export; failures never enter the notebook save-error state. */
    NotebookPdfExport exportPdf(Context context, int expectedNotebook, String name, int count) {
        NotebookPdfExport job = new NotebookPdfExport(context, expectedNotebook, name, count);
        worker.execute(() -> {
            final long expectedRevision = revision;
            final File source = document.sourcePdf();
            final List<NotebookOutline.Entry> headings;
            try { headings = document.outline(); }
            catch (IOException error) { job.fail(error); return; }
            tasks.exports.execute(() -> job.prepare(number -> readExportPage(
                expectedNotebook, count, expectedRevision, number), source, headings));
        });
        return job;
    }

    /** Export the selected book on the export worker, with page reads serialized through the writer. */
    void attachNotebook(Context context,int id,String name,AiNotebookCallback callback) {
        final Context app=context.getApplicationContext();
        worker.execute(()->{
            try {
                if(document.error()!=null)throw new IOException("Save the notebook before attaching it",document.error());
                final long expectedRevision=revision;
                final int count=document.companionCount(id);
                final File source=document.companionSourcePdf(id);
                final List<NotebookOutline.Entry> outline=document.companionOutline(id);
                tasks.exports.execute(()->{
                    NotebookAiAttachment attachment=null;IOException problem=null;
                    try {
                        NotebookPdfEngine.initialize(app);
                        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
                        java.io.OutputStream bounded=new java.io.FilterOutputStream(bytes) {
                            private int size;
                            private void reserve(int length)throws IOException {
                                if(length<0||length>NotebookAiAttachment.MAX_PDF_BYTES-size)throw new IOException("Notebook PDF exceeds the 8 MiB attachment limit");
                                size+=length;
                            }
                            @Override public void write(int value)throws IOException {reserve(1);out.write(value);}
                            @Override public void write(byte[] value,int offset,int length)throws IOException {reserve(length);out.write(value,offset,length);}
                        };
                        NotebookPdfEngine.write(bounded,source,name,count,number->readAiNotebookPage(id,count,expectedRevision,number),null,
                            NotebookStrokeRenderer::outline,outline);
                        bounded.flush();
                        String label="Notebook: "+name;
                        while(label.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>120)
                            label=label.substring(0,label.offsetByCodePoints(label.length(),-1));
                        attachment=new NotebookAiAttachment(label,bytes.toByteArray());
                    } catch(IOException|RuntimeException|OutOfMemoryError error) {
                        problem=new IOException(error.getMessage()==null?"Could not prepare the notebook attachment":error.getMessage(),error);
                    }
                    final NotebookAiAttachment result=attachment;final IOException failure=problem;
                    main.post(()->callback.complete(result,failure));
                });
            } catch(IOException|RuntimeException error) {
                IOException problem=new IOException(error.getMessage()==null?"Could not open the notebook":error.getMessage(),error);
                main.post(()->callback.complete(null,problem));
            }
        });
    }
    private NotebookPage readAiNotebookPage(int id,int count,long expectedRevision,int number)throws IOException {
        try {
            return worker.submit(()->{
                if(revision!=expectedRevision||document.companionCount(id)!=count)
                    throw new IOException("The notebook changed while preparing its attachment. Try again.");
                if(document.error()!=null)throw new IOException("Save the notebook before attaching it",document.error());
                return document.companionPage(id,number);
            }).get();
        } catch(InterruptedException error) {Thread.currentThread().interrupt();throw new IOException("Notebook attachment interrupted",error);}
        catch(ExecutionException error) {if(error.getCause() instanceof IOException)throw (IOException)error.getCause();throw new IOException("Could not read the notebook",error.getCause());}
    }

    interface TransferCallback { void complete(IOException error); }

    void writeBackup(int id, File destination, java.util.function.BooleanSupplier cancelled, TransferCallback callback) {
        worker.execute(() -> {
            final long version = revision;
            final int count;
            final String name;
            final File sourcePdf;
            final List<NotebookOutline.Entry> headings;
            try {
                if (cancelled.getAsBoolean()) throw new IOException("Backup canceled");
                count = document.companionCount(id);
                name = document.entries().get(id - 1).name;
                sourcePdf = document.companionSourcePdf(id);
                headings = document.companionOutline(id);
            }
            catch (IOException error) { main.post(() -> callback.complete(error)); return; }
            tasks.exports.execute(() -> {
                IOException failure = null;
                try (java.io.FileOutputStream output = new java.io.FileOutputStream(destination)) {
                    NotebookBackup.write(output, name, count,
                        number -> readAiNotebookPage(id, count, version, number), sourcePdf, headings, cancelled);
                    output.getFD().sync();
                } catch (IOException | RuntimeException error) { failure = new IOException("Could not back up notebook", error); }
                final IOException result = failure;
                main.post(() -> callback.complete(result));
            });
        });
    }

    void importBackup(NotebookBackup.Restored restored, TransferCallback callback) {
        importBackup(restored, (id, identity, error) -> callback.complete(error));
    }

    interface ImportedCallback { void complete(int id, long identity, IOException error); }

    void importBackup(NotebookBackup.Restored restored, ImportedCallback callback) {
        // Snapshot the imported book on the writer. Another task can change the current book
        // or reuse a deleted slot before the completion runs on the UI thread.
        int[] imported = new int[1];
        long[] identity = new long[1];
        submit(() -> {
            try {
                document.loadCatalog(); reserveNotebookGeneration(document.availableNotebookId()); document.importNotebook(restored); document.load();
                imported[0] = document.notebookId();
                identity[0] = notebookGeneration(imported[0]);
                windowIds = Collections.emptyList(); navigationBook = 0;
            } catch (OutOfMemoryError error) {
                // A restore intent/directory may already have been published. Preserve it for normal library recovery.
                throw new IOException("Import ran out of memory. Check the library before trying the file again.", error);
            }
        }, (page, error) -> callback.complete(imported[0], identity[0], error));
    }

    /** Immutable source handoff; neither native replay nor PDF compression holds the writer. */
    private NotebookPage readExportPage(int expectedNotebook, int count, long expectedRevision,
                                        int number) throws IOException {
        try {
            return worker.submit(() -> {
                if (number == 1) document.load();
                if (revision != expectedRevision || document.notebookId() != expectedNotebook
                        || document.pageCount() != count)
                    throw new IOException("The notebook changed. Export again when editing has finished.");
                if (document.error() != null) throw new IOException("Save the notebook before exporting", document.error());
                return document.previewPage(number);
            }).get();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt(); throw new IOException("Export interrupted", error);
        } catch (ExecutionException error) {
            if (error.getCause() instanceof IOException) throw (IOException) error.getCause();
            throw new IOException("Could not read export source", error.getCause());
        }
    }

    /** Load immutable samples on the writer, then replay on a bounded render queue. */
    PreviewRequest previewPage(int expectedNotebook, int number, PreviewCallback callback) {
        PreviewRequest request = new PreviewRequest();
        worker.execute(() -> {
            if (request.cancelled) return;
            try {
                if (document.notebookId() != expectedNotebook) throw new IOException("The notebook has changed");
                NotebookPage preview = document.previewPage(number);
                renderPreview(request, preview, document.sourcePdf(), 320, 384, callback);
            } catch (IOException | RejectedExecutionException error) {
                deliverPreview(request, callback, null, new IOException("Could not load preview. Try again.", error));
            }
        });
        return request;
    }

    PreviewRequest previewAiNote(NotebookPage page, PreviewCallback callback) {
        PreviewRequest request = new PreviewRequest();
        float scale = 1024f / Math.max(page.width, page.height);
        try {
            renderPreview(request, page, null, Math.max(1, Math.round(page.width * scale)),
                Math.max(1, Math.round(page.height * scale)), callback);
        } catch (RejectedExecutionException busy) {
            deliverPreview(request, callback, null, new IOException("Preview queue is busy", busy));
        }
        return request;
    }

    private void renderPreview(PreviewRequest request, NotebookPage page, File pdf, int width, int height,
                               PreviewCallback callback) {
        tasks.render.execute(() -> {
            if (request.cancelled) return;
            Bitmap bitmap = null;
            IOException failure = null;
            try { bitmap = NotebookPageThumbnail.render(page, pdf, width, height, () -> request.cancelled); }
            catch (IOException | RuntimeException error) { failure = new IOException("Could not preview this page", error); }
            deliverPreview(request, callback, bitmap, failure);
        });
    }

    private void deliverPreview(PreviewRequest request, PreviewCallback callback, Bitmap result, IOException error) {
        main.post(() -> {
            if (request.cancelled) { if (result != null) result.recycle(); return; }
            callback.complete(result, error);
        });
    }

    interface CompanionMetadataCallback { void complete(List<NotebookViewport.Size> sizes, File source, IOException error); }
    interface CompanionPageCallback { void complete(NotebookPage page, IOException error); }
    PreviewRequest companionMetadata(int id, CompanionMetadataCallback callback) {
        PreviewRequest request = new PreviewRequest();
        worker.execute(() -> {
            if (request.cancelled) return;
            loadReadingSettings(id);
            List<NotebookViewport.Size> sizes = new ArrayList<>(); File source = document.notebookPdf(id); IOException failure = null;
            try {
                List<NotebookPageCatalog.Entry> metadata = document.companionMetadata(id);
                NotebookViewport.Size fallback = new NotebookViewport.Size(1404, 1688);
                for (NotebookPageCatalog.Entry entry : metadata) if (entry != null && entry.width > 0) {
                    fallback = new NotebookViewport.Size(entry.width, entry.height); break;
                }
                // A damaged offscreen page remains a local error, just as in the editor.
                for (NotebookPageCatalog.Entry entry : metadata)
                    sizes.add(entry == null || entry.width == 0 ? fallback : new NotebookViewport.Size(entry.width, entry.height,entry.id,entry.pdfPage));
            } catch (IOException | RuntimeException error) { failure = new IOException("Cannot open this note", error); }
            final List<NotebookViewport.Size> result = Collections.unmodifiableList(sizes); final IOException error = failure;
            main.post(() -> { if (!request.cancelled) callback.complete(result, source, error); });
        });
        return request;
    }
    /** Immutable visible-page reads use the writer without selecting the other notebook. */
    PreviewRequest companionPage(int id, int number, CompanionPageCallback callback) {
        PreviewRequest request = new PreviewRequest();
        worker.execute(() -> {
            if (request.cancelled) return;
            NotebookPage page = null; IOException failure = null;
            try { page = document.companionPage(id, number); }
            catch (IOException | RuntimeException error) { failure = new IOException("Cannot load this page", error); }
            final NotebookPage result = page; final IOException error = failure;
            main.post(() -> { if (!request.cancelled) callback.complete(result, error); });
        });
        return request;
    }

    Bitmap shelfPreview(int id) { return shelfPreviews.peek(id, notebookGeneration(id)); }

    PreviewRequest previewNotebook(int id, PreviewCallback callback) {
        PreviewRequest request = new PreviewRequest();
        worker.execute(() -> {
            if (request.cancelled) return;
            try {
                long identity = notebookGeneration(id);
                File first = document.previewDirectory(id);
                File source = document.notebookPdf(id);
                String stamp = NotebookShelfPreviews.stamp(identity, first, source);
                Bitmap cached = shelfPreviews.get(id, stamp);
                if (cached != null) { deliverShelfPreview(request, callback, cached, null); return; }
                tasks.render.execute(() -> {
                    if (request.cancelled) return;
                    Bitmap bitmap = shelfPreviews.load(id, identity, stamp);
                    IOException failure = null;
                    if (bitmap == null && !request.cancelled) {
                        try {
                            NotebookPage preview = worker.submit(() -> {
                                File current = document.previewDirectory(id);
                                if (!stamp.equals(NotebookShelfPreviews.stamp(notebookGeneration(id), current, source)))
                                    throw new IOException("The notebook preview changed");
                                return document.previewNotebook(id);
                            }).get();
                            bitmap = NotebookPageThumbnail.render(preview, source, 240, 288, () -> request.cancelled);
                            if (bitmap != null) shelfPreviews.remember(id, identity, stamp, bitmap);
                        } catch (InterruptedException stopped) {
                            Thread.currentThread().interrupt();
                        } catch (IOException | ExecutionException | RuntimeException error) {
                            failure = new IOException("Could not preview notebook", error);
                        }
                    }
                    deliverShelfPreview(request, callback, bitmap, failure);
                });
            } catch (IOException | RejectedExecutionException error) {
                deliverShelfPreview(request, callback, null, new IOException("Could not load notebook preview", error));
            }
        });
        return request;
    }

    private void deliverShelfPreview(PreviewRequest request, PreviewCallback callback, Bitmap image, IOException error) {
        main.post(() -> { if (!request.cancelled) callback.complete(image, error); });
    }

    private void publishWindow() {
        Map<Integer, NotebookPage> pages = new LinkedHashMap<>();
        Map<Integer, Boolean> undo = new LinkedHashMap<>(), redo = new LinkedHashMap<>();
        for (int id : windowIds) {
            try {
                pages.put(id, document.cachedPage(id));
                undo.put(id, document.canUndoOnPage(id)); redo.put(id, document.canRedoOnPage(id));
            } catch (IOException ignored) { /* A failed window load is reported by its operation. */ }
        }
        window = Collections.unmodifiableMap(pages);
        undoWindow = Collections.unmodifiableMap(undo); redoWindow = Collections.unmodifiableMap(redo);
    }

    /** Publish small identity maps once per page-order change; UI navigation never reads files. */
    private void publishNavigation() {
        pdfSource = document.sourcePdf();
        if(document.current()!=null)loadReadingSettings(document.notebookId());
        if (document.current() == null) {
            outline = Collections.emptyList(); pageIds = Collections.emptyMap(); pageNumbers = Collections.emptyMap();
            pdfPages = Collections.emptyMap(); pageSizes = Collections.emptyList(); navigationBook = 0; return;
        }
        try { outline = document.current() == null ? Collections.emptyList() : document.outline(); }
        catch (IOException error) { problem = error; }
        if (document.current() == null || navigationBook == document.notebookId()
                && navigationCount == document.pageCount()) return;
        Map<Integer, UUID> ids = new LinkedHashMap<>();
        Map<UUID, Integer> numbers = new LinkedHashMap<>();
        Map<Integer, Integer> sources = new LinkedHashMap<>();
        List<NotebookViewport.Size> sizes = new ArrayList<>();
        boolean complete = true;
        List<NotebookPageCatalog.Entry> metadata;
        try { metadata = document.navigationMetadata(); }
        catch (IOException failure) { metadata = Collections.emptyList(); complete = false; }
        for (int number = 1; number <= document.pageCount(); number++) {
            try {
                if (metadata.size() != document.pageCount()) throw new IOException("Navigation metadata unavailable");
                NotebookPageCatalog.Entry item = metadata.get(number - 1);
                if (item == null) throw new IOException("Page navigation metadata unavailable");
                ids.put(number, item.id); numbers.put(item.id, number);
                sizes.add(new NotebookViewport.Size(Math.max(1, item.width), Math.max(1, item.height),item.id,item.pdfPage));
                if (item.pdfPage > 0 && !sources.containsKey(item.pdfPage)) sources.put(item.pdfPage, number);
            } catch (IOException ignored) {
                complete = false;
                NotebookPage fallback = document.current();
                sizes.add(new NotebookViewport.Size(Math.max(1, fallback.width), Math.max(1, fallback.height)));
            }
        }
        pageIds = Collections.unmodifiableMap(ids); pageNumbers = Collections.unmodifiableMap(numbers);
        pdfPages = Collections.unmodifiableMap(sources);
        pageSizes = Collections.unmodifiableList(sizes);
        navigationBook = complete ? document.notebookId() : 0; navigationCount = document.pageCount();
    }

    /** Only a truly new library receives default paper. Missing legacy files are never replaced. */
    private void prepareInitialPaper() throws IOException {
        if (!initialPaperChecked) {
            String[] contents = directory.list();
            initialPaperRequired = !directory.exists() || contents != null && contents.length == 0;
            initialPaperChecked = true;
        }
        if (!initialPaperRequired) return;
        NotebookStore bootstrap = new NotebookStore(directory);
        bootstrap.load(); bootstrap.initializePage(NotebookPaperSize.A5, NotebookPage.Template.BLANK); bootstrap.sync();
        initialPaperRequired = false;
    }

    private void submit(Operation operation, Callback callback) {
        submit(operation, callback, true);
    }

    private void submit(Operation operation, Callback callback, boolean changesDocument) {
        pending.incrementAndGet();
        worker.execute(() -> {
            IOException failure = null;
            try { if (changesDocument) ++revision; operation.run(); }
            catch (IOException error) { failure = error; }
            catch (RuntimeException error) { failure = new IOException("Could not save the page", error); }
            page = document.current();
            undoAvailable = document.canUndo();
            redoAvailable = document.canRedo();
            pageNumber = document.pageNumber();
            pageCount = document.pageCount();
            pageUndoAvailable = document.canUndoPageChange();
            pageRedoAvailable = document.canRedoPageChange();
            notebookId = document.notebookId();
            notebookName = document.notebookName();
            entries = document.entries();
            folders = document.folders(); availableNotebookId = document.availableNotebookId();
            position = document.scrollPosition();
            publishWindow();
            // Keep the action's availability error out of the session's save state.
            problem = failure == null || failure instanceof NotebookLibrary.NotebookUnavailableException
                ? document.error() : failure;
            publishNavigation();
            pending.decrementAndGet();
            final NotebookPage snapshot = page;
            final IOException error = problem == null ? failure : problem;
            final Map<Integer, NotebookPage> savedWindow = window;
            main.post(() -> {
                deliveredWindow = savedWindow;
                callback.complete(snapshot, error);
            });
        });
    }
}
