package org.eink.inkprobe.notebook;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class NotebookAiNoteTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static NotebookMarkdown block(String source, int height) {
        byte[] pdf = ("%PDF-1.4\n" + source + "\n%%EOF").getBytes(StandardCharsets.UTF_8);
        return new NotebookMarkdown(source, false, 640, height, pdf, 640, height, pdf, 18, 18);
    }

    public static void main(String[] args) throws Exception {
        String fence = "~~~julia\n## not a heading\n\nx = 2\n~~~";
        String math = "$$\nE = mc^2\n\n$$";
        String source = "## Setup\n\nA state.\n\n" + math + "\n\n## Result\n\n" + fence;
        List<String> parts = NotebookAiNoteLayout.split(source);
        check(parts.size() == 2 && parts.get(0).endsWith(math) && parts.get(1).endsWith(fence),
            "Keep math, code and their headings together");
        check(NotebookAiNoteLayout.split("From $x$.\n\n$$x=1$$\n\nTherefore $y$.").size() == 2,
            "Plain replies group equations with the preceding paragraph");
        check(NotebookAiNoteLayout.split("## Derive\n\n\\begin{align}\na&=b\\\\\n\nc&=d\n\\end{align}").size() == 1,
            "An aligned derivation is one section");
        check(NotebookAiNoteLayout.split("## A\n\n中文\n\n## B\n\n中文").size() == 2, "Unicode headings");

        File root = Files.createTempDirectory("ai-note").toFile();
        try {
            NotebookBook book = new NotebookBook(root);
            book.load();
            book.initializeSize(1000, 1400);
            book.addPage();
            UUID following = book.current().id;
            book.selectPage(1);
            NotebookPage.Stroke ink = new NotebookPage.Stroke(1, 5, 0xff000000,
                Collections.singletonList(new NotebookPage.Point(250, 350, 0, 1)));
            book.appendToPage(1, ink);
            NotebookFigure existing = NotebookFigure.markdown(UUID.randomUUID(), 600, 500, 200, 50, block("old", 120));
            book.setFigures(1, Collections.singletonList(existing));
            NotebookPage before = book.current();
            List<NotebookMarkdown> blocks = Arrays.asList(block("1",120), block("2",140), block("3",130));
            NotebookAiNoteLayout local = NotebookAiNoteLayout.arrange(before, blocks);
            check(!local.insert && local.pages.size() == 1, "Fits on the existing page");
            List<NotebookFigure> figures = local.pages.get(0).figures;
            check(figures.size() == 4 && figures.get(0) == existing, "Keep the original figure");
            check(figures.get(1).top() > existing.bottom() && figures.get(1).top() > 350, "Avoid rotated objects and ink");
            for (int i = 2; i < figures.size(); i++)
                check(figures.get(i).top() > figures.get(i-1).bottom() && figures.get(i).left() == figures.get(1).left(),
                    "Consistent alignment and spacing");
            book.setFigures(1, figures);
            check(book.undo() && NotebookDocument.samePage(before, book.current()), "Undo the entire insertion");
            check(book.redo() && book.current().figures.size() == 4, "Redo the entire insertion");
            check(NotebookAiNoteLayout.arrange(book.current(), blocks).insert, "Never cover a full page");
            check(NotebookAiNoteLayout.arrange(before.withPdfPage(1), blocks).insert, "Never obscure a PDF background");

            NotebookAiNoteLayout more = NotebookAiNoteLayout.arrange(book.current(),
                Arrays.asList(block("A",550), block("B",550), block("C",550)));
            check(more.insert && more.pages.size() == 3, "Flow long notes to new pages");
            File obstruction = new File(root, "book.nbi.tmp");
            Files.createDirectory(obstruction.toPath());
            Files.createFile(new File(obstruction, "busy").toPath());
            try {
                book.insertPagesAfter(1, more.pages);
                throw new AssertionError("Unexpected index publication");
            } catch (java.io.IOException expected) {
                check(book.pageCount() == 2 && new NotebookIndex(root).load().pageCount == 2,
                    "An interrupted insertion exposes no partially inserted pages");
            }
            NotebookBackup.deleteTree(obstruction);
            book.retry();
            check(book.pageNumber() == 2 && book.pageCount() == 5 && book.page(5).id.equals(following),
                "Select the first inserted page and retain later pages");
            for (int i=0; i<3; i++)
                check(NotebookDocument.samePage(book.page(i+2), more.pages.get(i)), "Read ordered sections");
            book.undoPageChange();
            check(book.pageCount() == 2 && book.page(2).id.equals(following), "One page-order undo removes all new pages");
            book.redoPageChange();
            NotebookBook reopened = new NotebookBook(root);
            reopened.load();
            check(reopened.pageCount() == 5 && reopened.page(4).figures.get(0).markdown.source.equals("C"),
                "Page-order redo survives reopening");
            check(reopened.page(1).strokes.size() == 1 && reopened.page(1).figures.size() == 4,
                "Original ink and boxes survived");
        } finally {
            NotebookBackup.deleteTree(root);
        }
        File directory = Files.createTempDirectory("ai-note-stale").toFile();
        try {
            NotebookLibrary library = new NotebookLibrary(directory);
            library.load();
            library.initializeSize(1000, 1400);
            NotebookAiNoteLayout draft = NotebookAiNoteLayout.arrange(library.current(), Collections.singletonList(block("A", 80)));
            library.addAiNote(library.notebookId(), 1, draft);
            check(library.current().figures.size() == 1, "Apply the confirmed layout once");
            try {
                library.addAiNote(library.notebookId(), 1, draft);
                throw new AssertionError("Replayed stale note");
            } catch (NotebookLibrary.NotebookUnavailableException expected) {
                check(library.error() == null && library.current().figures.size() == 1,
                    "Reject changed content without entering save-error mode");
            }
            try {
                library.addAiNote(999, 1, draft);
                throw new AssertionError("Wrong notebook");
            } catch (NotebookLibrary.NotebookUnavailableException expected) {
                check(library.error() == null, "Reject the wrong target");
            }
        } finally {
            NotebookBackup.deleteTree(directory);
        }
        System.out.println("NotebookAiNote: " + checks + " checks passed.");
    }
}
