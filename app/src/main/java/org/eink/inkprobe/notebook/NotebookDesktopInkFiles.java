package org.eink.inkprobe.notebook;

import android.content.Context;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** Planner ink uses the same canonical stroke snapshots as notebooks, in an independent store. */
final class NotebookDesktopInkFiles {
    private static final String PAGE = "page.nbk";

    static NotebookPage read(Context context, String inkId) throws IOException {
        File directory = directory(context, inkId);
        if (!new File(directory, PAGE).isFile()) throw new FileNotFoundException("Planner ink is unavailable");
        return new NotebookStore(directory).load();
    }

    /** Publish a new revision before putting its reference into the planner metadata. */
    static String write(Context context, NotebookPage page) throws IOException {
        String inkId = UUID.randomUUID().toString();
        File directory = directory(context, inkId);
        if (!directory.mkdirs()) throw new IOException("Cannot create planner ink revision");
        try {
            try (FileOutputStream output = new FileOutputStream(new File(directory, PAGE))) {
                NotebookStore.writeSnapshot(output, page);
                output.getFD().sync();
            }
            return inkId;
        } catch (IOException | RuntimeException failure) {
            NotebookBackup.deleteTree(directory);
            throw failure;
        }
    }

    static void delete(Context context, String inkId) {
        if (inkId != null) NotebookBackup.deleteTree(directory(context, inkId));
    }

    static NotebookPage readDraft(Context context, String draftId) throws IOException {
        File directory = draftDirectory(context, draftId);
        return new File(directory, PAGE).isFile() ? new NotebookStore(directory).load() : null;
    }

    static void writeDraft(Context context, String draftId, NotebookPage page) throws IOException {
        File directory = draftDirectory(context, draftId);
        Files.createDirectories(directory.toPath());
        File pending = new File(directory, "draft.pending");
        try {
            try (FileOutputStream output = new FileOutputStream(pending)) {
                NotebookStore.writeSnapshot(output, page);
                output.getFD().sync();
            }
            Files.move(pending.toPath(), new File(directory, PAGE).toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if (pending.exists()) pending.delete();
        }
    }

    static void deleteDraft(Context context, String draftId) {
        NotebookBackup.deleteTree(draftDirectory(context, draftId));
    }

    private static File directory(Context context, String inkId) {
        // Reconstruct the name from its parsed UUID before touching the filesystem.
        return new File(new File(context.getFilesDir(), "desktop-planner-ink"), UUID.fromString(inkId).toString());
    }

    private static File draftDirectory(Context context, String draftId) {
        return new File(new File(context.getFilesDir(), "desktop-planner-drafts"), UUID.fromString(draftId).toString());
    }

    private NotebookDesktopInkFiles() { }
}
