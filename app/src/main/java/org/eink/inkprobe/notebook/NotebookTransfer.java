package org.eink.inkprobe.notebook;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Retained Bookshelf job. Only an explicitly chosen destination receives the prepared backup. */
final class NotebookTransfer {
    enum Phase { PREPARING, READY, SAVING, VALIDATING, PUBLISHING, DONE, FAILED }
    private static final ExecutorService files = Executors.newSingleThreadExecutor(r -> new Thread(r, "notebook-transfer"));
    private static boolean cleaned;
    final int notebookId;
    final String filename;
    private final Context context;
    private final NotebookSession session;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable listener;
    private File prepared;
    private volatile boolean cancelled;
    Phase phase;
    String message = "";

    NotebookTransfer(Context context, int notebookId, String name) {
        this.context = context.getApplicationContext();
        this.notebookId = notebookId;
        filename = NotebookDownloadName.clean(name) + ".inkbook";
        session = NotebookSession.get(context);
    }

    static void cleanAbandonedBackups(Context context) {
        if (cleaned) return;
        cleaned = true;
        File cache = context.getCacheDir();
        files.execute(() -> {
            File[] stale = cache.listFiles((dir, name) -> name.startsWith("notebook-backup-") && name.endsWith(".inkbook"));
            if (stale != null) for (File file : stale) file.delete();
        });
    }

    void observe(Runnable callback) { listener = callback; }
    void detach() { listener = null; }
    private void update(Phase next, String text) {
        phase = next; message = text;
        if (listener != null) listener.run();
    }

    void prepare() {
        update(Phase.PREPARING, "Preparing backup…");
        files.execute(() -> {
            if (cancelled) return;
            final File file;
            try { file = File.createTempFile("notebook-backup-", ".inkbook", context.getCacheDir()); }
            catch (IOException error) { main.post(() -> fail(error)); return; }
            session.writeBackup(notebookId, file, () -> cancelled, error -> {
                if (error != null || cancelled) {
                    files.execute(file::delete);
                    if (!cancelled) fail(error);
                    return;
                }
                prepared = file;
                update(Phase.READY, "Backup ready");
            });
        });
    }

    void save(Uri uri) {
        if (phase != Phase.READY || prepared == null) return;
        File source = prepared;
        prepared = null;
        update(Phase.SAVING, "Saving backup…");
        files.execute(() -> {
            try {
                NotebookTransferProvider.saveBackup(context, uri, source);
                main.post(() -> update(Phase.DONE, "Editable backup saved."));
            } catch (IOException | RuntimeException error) {
                main.post(() -> fail(new IOException("Could not save the backup. Check available storage and try again.", error)));
            } finally { source.delete(); }
        });
    }

    void restore(Uri uri) {
        update(Phase.VALIDATING, "Validating backup…");
        files.execute(() -> {
            File staging = new File(context.getFilesDir(), "restore-stage-" + UUID.randomUUID());
            try {
                InputStream input = context.getContentResolver().openInputStream(uri);
                if (input == null) throw new IOException("Cannot open the selected backup");
                NotebookBackup.Restored backup = NotebookBackup.read(input, staging, () -> cancelled);
                File original = new File(staging, "source.pdf");
                if (original.isFile() && !cancelled) {
                    NotebookPdfAsset asset = NotebookPdfEngine.inspect(context, original);
                    for (int number = 1; number <= backup.pageCount && !cancelled; number++) {
                        NotebookPage page = new NotebookStore(NotebookBackup.pageDirectory(staging, number)).load();
                        if (page.pdfPage > asset.pages.size()) throw new IOException("Backup refers to an unavailable PDF page");
                    }
                }
                main.post(() -> publish(backup));
            } catch (IOException | RuntimeException error) {
                NotebookBackup.deleteTree(staging);
                main.post(() -> fail(error));
            }
        });
    }

    private void publish(NotebookBackup.Restored backup) {
        if (cancelled) { files.execute(() -> NotebookBackup.deleteTree(backup.directory)); return; }
        update(Phase.PUBLISHING, "Restoring notebook…");
        session.importBackup(backup, error -> {
            files.execute(() -> NotebookBackup.deleteTree(backup.directory));
            if (error != null) fail(error);
            else update(Phase.DONE, "Restored as a new notebook.");
        });
    }

    boolean canCancel() {
        return phase == Phase.PREPARING || phase == Phase.READY || phase == Phase.VALIDATING;
    }

    void cancel() {
        cancelled = true;
        File unused = prepared;
        prepared = null;
        if (unused != null) files.execute(unused::delete);
    }

    private void fail(Throwable error) {
        if (!cancelled) update(Phase.FAILED, error.getMessage() == null ? "Could not finish the transfer." : error.getMessage());
    }
}
