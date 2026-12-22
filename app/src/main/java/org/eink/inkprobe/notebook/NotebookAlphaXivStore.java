package org.eink.inkprobe.notebook;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Paper identity travels with the staged PDF through import recovery and permanent deletion. */
final class NotebookAlphaXivStore {
    private static final String METADATA = "alphaxiv.id";
    private static final int VERSION = 1;

    static final class Copy {
        final int book;
        final long generation, opened;
        final NotebookAlphaXiv.Paper paper;
        final File pdf;
        final Map<Integer, String> notes = new LinkedHashMap<>();

        Copy(int book, long generation, long opened, NotebookAlphaXiv.Paper paper, File pdf) {
            this.pdf = pdf;
            this.book = book;
            this.generation = generation;
            this.opened = opened;
            this.paper = paper;
        }
    }

    static void stage(File staging, NotebookAlphaXiv.Paper paper) throws IOException {
        if (!paper.arxiv()) throw new IOException("No public PDF for this paper.");
        try (FileOutputStream file = new FileOutputStream(new File(staging, METADATA))) {
            DataOutputStream out = new DataOutputStream(file);
            out.writeInt(VERSION);
            out.writeUTF(paper.id);
            out.writeUTF(paper.label().substring(0, Math.min(4096, paper.label().length())));
            out.flush();
            file.getFD().sync();
        }
    }

    static Copy read(File directory, int book, long generation, long opened) throws IOException {
        File metadata = new File(directory, METADATA);
        return new Copy(book, generation, Math.max(opened, metadata.lastModified()), readPaper(directory), new File(directory, "source.pdf"));
    }

    static NotebookAlphaXiv.Paper readPaper(File directory) throws IOException {
        File metadata = new File(directory, METADATA);
        try (DataInputStream in = new DataInputStream(new FileInputStream(metadata))) {
            if (in.readInt() != VERSION) throw new IOException("Unknown paper format.");
            NotebookAlphaXiv.Paper paper = new NotebookAlphaXiv.Paper(in.readUTF(), in.readUTF());
            if (!paper.arxiv() || in.read() != -1) throw new IOException("Invalid local paper.");
            return paper;
        }
    }
}
