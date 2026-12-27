package org.eink.inkprobe.notebook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Split at Markdown boundaries, then use measured vector sizes in logical page coordinates. */
final class NotebookAiNoteLayout {
    private static final Pattern HEADING = Pattern.compile("#{1,6}\\s+.*");
    private static final Pattern ENVIRONMENT = Pattern.compile("\\\\begin\\{([a-zA-Z*]+)\\}");
    private static final Pattern FENCE = Pattern.compile("(`{3,}|~{3,}).*");
    final NotebookPage original;
    final List<NotebookPage> pages;
    final boolean insert;
    final int boxes;

    private NotebookAiNoteLayout(NotebookPage original, List<NotebookPage> pages, boolean insert, int boxes) {
        this.original = original;
        this.pages = Collections.unmodifiableList(pages);
        this.insert = insert;
        this.boxes = boxes;
    }

    static List<String> split(String reply) {
        List<String> paragraphs = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        String end = null;
        boolean fence = false, headings = false;
        for (String line : reply.replace("\r\n", "\n").split("\n", -1)) {
            String text = line.trim();
            if (end == null) {
                boolean heading = HEADING.matcher(text).matches();
                headings |= heading;
                if (heading || text.isEmpty()) flush(paragraphs, part);
                if (text.isEmpty()) continue;
                Matcher code = FENCE.matcher(text), environment = ENVIRONMENT.matcher(text);
                if (code.matches()) {
                    end = code.group(1);
                    fence = true;
                } else if (text.startsWith("$$") && !text.substring(2).contains("$$")) {
                    end = "$$";
                } else if (text.startsWith("\\[") && !text.contains("\\]")) {
                    end = "\\]";
                } else if (environment.lookingAt()) {
                    String close = "\\end{" + environment.group(1) + "}";
                    if (!text.contains(close)) end = close;
                }
            } else if (fence ? text.startsWith(end) : text.contains(end)) {
                end = null;
                fence = false;
            }
            if (part.length() > 0) part.append('\n');
            part.append(line);
        }
        flush(paragraphs, part);

        // Keep short sections together, including a heading and its first paragraph.
        List<String> sections = new ArrayList<>();
        boolean titleOnly = false;
        for (String paragraph : paragraphs) {
            boolean heading = HEADING.matcher(firstLine(paragraph)).matches();
            boolean formula = paragraph.startsWith("$$") || paragraph.startsWith("\\[")
                || paragraph.startsWith("\\begin{");
            if (!titleOnly && (heading || !headings && !formula || part.length() + paragraph.length() > 1000))
                flush(sections, part);
            if (part.length() > 0) part.append("\n\n");
            part.append(paragraph);
            titleOnly = heading && paragraph.indexOf('\n') == -1;
        }
        flush(sections, part);
        if (sections.isEmpty()) throw new IllegalArgumentException("This reply has no text to add.");
        if (sections.size() > NotebookFigure.MAX_COUNT)
            throw new IllegalArgumentException("Too many sections. Ask for a shorter derivation.");
        return sections;
    }

    private static String firstLine(String value) {
        int newline = value.indexOf('\n');
        return newline < 0 ? value : value.substring(0, newline);
    }

    private static void flush(List<String> parts, StringBuilder current) {
        if (current.length() > 0) {
            parts.add(current.toString());
            current.setLength(0);
        }
    }

    static int layoutWidth(NotebookPage page) {
        return Math.max(640, Math.min(1200, Math.round(640f * page.width / page.height)));
    }

    static NotebookAiNoteLayout arrange(NotebookPage page, List<NotebookMarkdown> blocks) {
        if (!page.isInitialized() || blocks.isEmpty()) throw new IllegalArgumentException("No page or content available.");
        float margin = Math.min(page.width, page.height) * .06f;
        float gap = margin * .30f;
        float width = page.width * .84f;
        float left = (page.width - width) / 2;
        if (page.template.pattern == NotebookPage.Template.RULED) {
            left = page.width / 9f + gap;
            width = page.width - left - margin;
        }
        float top = margin;
        long bytes = 0;
        for (NotebookPage.Stroke stroke : page.strokes) {
            float pad = stroke.width * Math.max(1, stroke.maxPressure);
            if (stroke.maxX + pad >= left && stroke.minX - pad <= left + width)
                top = Math.max(top, stroke.maxY + pad + gap);
        }
        for (NotebookFigure figure : page.figures) {
            bytes += figure.storedBytes();
            if (figure.right() >= left && figure.left() <= left + width)
                top = Math.max(top, figure.bottom() + gap);
        }
        float height = -gap;
        for (NotebookMarkdown block : blocks) {
            height += gap + width * block.height() / block.width();
            bytes += block.byteCount() + 1024; // Includes the placeholder PNG with room to spare.
        }
        // A single edit on the current page, or a single page-order transaction for the whole
        // derivation. Never hide PDF text or partially write a result that needs more paper.
        boolean insert = page.pdfPage > 0 || top + height > page.height - margin
            || page.figures.size() + blocks.size() > NotebookFigure.MAX_COUNT || bytes > NotebookFigure.MAX_PAGE_BYTES;
        List<NotebookPage> result = new ArrayList<>();
        NotebookPage target = insert ? paper(page) : page;
        List<NotebookFigure> figures = new ArrayList<>(target.figures);
        if (insert) top = margin;
        long pageBytes = 0;
        for (NotebookMarkdown block : blocks) {
            float w = Math.min(width, (page.height - 2 * margin) * block.width() / block.height());
            float h = w * block.height() / block.width();
            NotebookFigure figure = NotebookFigure.markdown(UUID.randomUUID(), left + w / 2, top + h / 2, w, 0, block);
            if (insert && !figures.isEmpty() && (top + h > page.height - margin
                    || pageBytes + figure.storedBytes() > NotebookFigure.MAX_PAGE_BYTES)) {
                result.add(target.withFigures(figures));
                target = paper(page);
                figures.clear();
                pageBytes = 0;
                top = margin;
                figure = figure.placed(left, top, w, h);
            }
            figures.add(figure);
            pageBytes += figure.storedBytes();
            top += h + gap;
        }
        result.add(target.withFigures(figures));
        return new NotebookAiNoteLayout(page, result, insert, blocks.size());
    }

    private static NotebookPage paper(NotebookPage source) {
        return NotebookPage.empty().withSize(source.width, source.height)
            .withPaperSize(source.paperSize).withTemplate(source.template);
    }
}
