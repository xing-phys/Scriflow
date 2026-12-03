package org.eink.inkprobe.notebook;

import android.content.Context;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Planner ink uses the same canonical stroke snapshots as notebooks, in an independent store. */
final class NotebookDesktopInkFiles {
    private static final int INK_MAGIC = 0x504c4e31; // PLN1
    private static final String LINES = "lines.dat";

    static final class Lines {
        static final Lines EMPTY = new Lines(Collections.emptyList(), false);
        final List<NotebookPage> pages;
        final boolean legacyFirst;

        Lines(List<NotebookPage> pages, boolean legacyFirst) {
            this.pages = Collections.unmodifiableList(new ArrayList<>(pages));
            this.legacyFirst = legacyFirst && !pages.isEmpty();
        }

        Lines withoutEmptyPages() {
            List<NotebookPage> written = new ArrayList<>();
            for (NotebookPage page : pages) {
                if (!page.strokes.isEmpty()) written.add(page);
            }
            return new Lines(written, legacyFirst && !pages.get(0).strokes.isEmpty());
        }

        boolean sameStrokes(Lines other) {
            if (legacyFirst != other.legacyFirst || pages.size() != other.pages.size()) return false;
            for (int i = 0; i < pages.size(); i++) {
                if (!pages.get(i).strokes.equals(other.pages.get(i).strokes)) return false;
            }
            return true;
        }
    }

    static Lines read(Context context, String inkId) throws IOException {
        File directory = directory(context, inkId);
        File file = new File(directory, LINES);
        if (file.isFile()) {
            try (DataInputStream input = open(file)) {
                Lines lines = readLines(input);
                if (input.read() != -1 || lines.pages.isEmpty()) throw new IOException("Invalid planner ink revision");
                return lines;
            }
        }
        if (!new File(directory, "page.nbk").isFile()) throw new FileNotFoundException("Planner ink is unavailable");
        return new Lines(Collections.singletonList(new NotebookStore(directory).load()), true);
    }

    /** Publish a new revision before putting its reference into the planner metadata. */
    static String write(Context context, Lines lines) throws IOException {
        String inkId = UUID.randomUUID().toString();
        File directory = directory(context, inkId);
        if (!directory.mkdirs()) throw new IOException("Cannot create planner ink revision");
        try {
            try (FileOutputStream file = new FileOutputStream(new File(directory, LINES));
                 DataOutputStream output = new DataOutputStream(new BufferedOutputStream(file))) {
                writeLines(output, lines);
                output.flush();
                file.getFD().sync();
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

    static List<Lines> readDraft(Context context, String draftId, String snapshotId, int count) throws IOException {
        File file = new File(draftDirectory(context, draftId), "draft.dat");
        if (!file.isFile()) return Collections.emptyList();
        try (DataInputStream input = open(file)) {
            if (!snapshotId.equals(input.readUTF()) || input.readInt() != count)
                return Collections.emptyList();
            List<Lines> entries = new ArrayList<>();
            for (int i = 0; i < count; i++) entries.add(readLines(input));
            if (input.read() != -1) throw new IOException("Invalid planner draft data");
            return entries;
        }
    }

    static void writeDraft(Context context, String draftId, String snapshotId, List<Lines> entries) throws IOException {
        File directory = draftDirectory(context, draftId);
        Files.createDirectories(directory.toPath());
        File pending = new File(directory, "draft.pending");
        try {
            try (FileOutputStream file = new FileOutputStream(pending);
                 DataOutputStream output = new DataOutputStream(new BufferedOutputStream(file))) {
                output.writeUTF(snapshotId);
                output.writeInt(entries.size());
                for (Lines lines : entries) writeLines(output, lines);
                output.flush();
                file.getFD().sync();
            }
            Files.move(pending.toPath(), new File(directory, "draft.dat").toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if (pending.exists()) pending.delete();
        }
    }

    static void deleteDraft(Context context, String draftId) {
        NotebookBackup.deleteTree(draftDirectory(context, draftId));
    }

    private static DataInputStream open(File file) throws IOException {
        return new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
    }

    private static Lines readLines(DataInputStream input) throws IOException {
        if (input.readInt() != INK_MAGIC) throw new IOException("Invalid planner ink header");
        boolean legacyFirst = input.readBoolean();
        int count = input.readInt();
        if (count < 0 || count > input.available() / 20) throw new IOException("Invalid planner ink line count");
        List<NotebookPage> pages = new ArrayList<>();
        for (int i = 0; i < count; i++) pages.add(NotebookStore.readSnapshot(input));
        return new Lines(pages, legacyFirst);
    }

    private static void writeLines(DataOutputStream output, Lines lines) throws IOException {
        output.writeInt(INK_MAGIC);
        output.writeBoolean(lines.legacyFirst);
        output.writeInt(lines.pages.size());
        for (NotebookPage page : lines.pages) NotebookStore.writeSnapshot(output, page);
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
