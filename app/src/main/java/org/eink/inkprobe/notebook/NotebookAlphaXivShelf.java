package org.eink.inkprobe.notebook;

import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** Library navigation stays independent of the scrolling rows of paper previews. */
final class NotebookAlphaXivShelf {
    private final NotebookAlphaXivActivity host;
    private final NotebookAlphaXivUi ui;
    private final NotebookAlphaXivLibrary library;
    private final Page page;
    private final Folder current;
    private final List<Folder> shelves = new ArrayList<>(), folders = new ArrayList<>();
    private final LibraryPapers selection;
    private final ListView grid;
    private final Sort sort;
    private final boolean listView;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);

    NotebookAlphaXivShelf(NotebookAlphaXivActivity host, NotebookAlphaXivLibrary library, Page page, Folder current) {
        this.host = host;
        this.ui = host.ui;
        this.library = library;
        this.page = page;
        this.current = current;
        sort = host.librarySort();
        listView = host.libraryList();
        grid = new ListView(host);
        for (Folder folder : page.folders) {
            if (icon(folder) == Icon.FOLDER) folders.add(folder);
            else shelves.add(folder);
        }
        selection = new LibraryPapers(current == null ? page.folders : Collections.singletonList(current), sort);
    }

    static Icon icon(Folder folder) {
        String type = folder.type.isEmpty() ? folder.name : folder.type;
        switch (type.toLowerCase(Locale.ROOT).replace('_', '-').replace(' ', '-')) {
            case "want-to-read": case "to-read": return Icon.RIBBON;
            case "reading": return Icon.OPEN_EBOOK;
            case "completed": case "read": return Icon.CHECK;
            case "publications": case "my-publications": return Icon.PEN;
            case "private-papers": return Icon.PAPER_BLANK;
            case "liked": return Icon.BOOKMARK;
            default: return Icon.FOLDER;
        }
    }

    void show(LinearLayout body, boolean hidden, boolean expanded, int position) {
        LinearLayout split = row(host);
        body.addView(split, new LinearLayout.LayoutParams(-1, -1));
        boolean narrow = host.getResources().getConfiguration().screenWidthDp < (expanded ? 784 : 660);
        if (!hidden && !narrow) split.addView(sidebar(), new LinearLayout.LayoutParams(ui.dp(178), -1));
        LinearLayout main = column(host);
        main.setBackground(ui.surface(Color.WHITE, NotebookAlphaXivUi.BORDER, 16));
        main.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(1));
        split.addView(main, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout bar = row(host);
        bar.addView(ui.menuButton(Icon.SIDEBAR, "Library navigation", anchor -> {
            if (host.locked()) return;
            if (!narrow) { host.toggleShelves(); return; }
            NotebookAlphaXivMenu menu = new NotebookAlphaXivMenu(ui, anchor, 248);
            menu.option(Icon.LIBRARY, "Library", current == null, () -> host.openShelf(null));
            for (Folder f : page.folders)
                menu.option(icon(f), page.path(f), current == f, () -> host.openShelf(f));
            menu.show();
        }));
        if (current != null) bar.addView(ui.action(Icon.PREVIOUS, "Library", () -> host.openShelf(null)));
        String path = current == null ? "Library" : page.path(current);
        TextView title = host.heading(path, 17);
        title.setSingleLine(true);
        title.setTooltipText(path);
        title.setEllipsize(TextUtils.TruncateAt.START);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(ui.menuButton(Icon.FILTERS, "Sort and display papers", this::options));
        int available = host.getResources().getConfiguration().screenWidthDp
            - (expanded ? 192 : 68) - (hidden || narrow ? 0 : 178) - 64;
        if (available >= (current == null ? 360 : 448)) {
            tools((icon, label, action) -> bar.addView(ui.action(icon, label, action)));
        } else {
            bar.addView(ui.menuButton(Icon.MORE_VERTICAL, "Folder actions", anchor -> {
                NotebookAlphaXivMenu menu = new NotebookAlphaXivMenu(ui, anchor, 212);
                tools((icon, label, action) -> menu.option(icon, label, false, action));
                menu.show();
            }));
        }
        main.addView(bar);
        View rule = new View(host);
        rule.setBackgroundColor(NotebookAlphaXivUi.BORDER);
        main.addView(rule, new LinearLayout.LayoutParams(-1, ui.dp(1)));
        list(grid);
        grid.setDividerHeight(ui.dp(10));
        grid.setPadding(ui.dp(3), ui.dp(9), ui.dp(3), ui.dp(12));
        grid.setClipToPadding(false);
        grid.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {
                if (state == SCROLL_STATE_IDLE && view.isAttachedToWindow())
                    host.shelfPosition(view.getFirstVisiblePosition());
            }
            @Override public void onScroll(android.widget.AbsListView view, int first, int count, int total) {}
        });
        // ListView suppresses layout requests during its own layout pass.
        grid.addOnLayoutChangeListener((view, left, top, right, bottom, oldL, oldT, oldR, oldB) -> grid.post(() -> {
            if (!grid.isAttachedToWindow()) return;
            int width = grid.getWidth() - grid.getPaddingLeft() - grid.getPaddingRight();
            int count = listView ? 1 : columns(Math.round(width / host.getResources().getDisplayMetrics().density));
            Rows rows = (Rows) grid.getAdapter();
            if (rows != null && rows.count == count) return;
            grid.setAdapter(new Rows(count));
            grid.setSelection(position);
        }));
        main.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        String note = "";
        if (current != null && current.truncated)
            note = "Showing " + current.papers.size() + " of " + current.total + " papers.";
        else if (current == null && page.folders.stream().anyMatch(f -> f.truncated))
            note = "Some folders show only their most recent publications.";
        if (page.skipped > 0) note += " " + page.skipped + " unsupported entries";
        host.status(note.trim());
    }

    private void tools(NotebookAlphaXivLibrary.Tools tools) {
        library.buttons(tools, current, page);
        tools.add(Icon.OPEN_FILE, "Full library", () -> host.browse(SITE + "/bookmarks"));
        if (current == null) tools.add(Icon.RETRY, "Refresh", () -> host.select(Tab.LIBRARY, true));
    }

    private void options(View anchor) {
        NotebookAlphaXivMenu menu = new NotebookAlphaXivMenu(ui, anchor, 196);
        menu.heading("Sort by");
        for (Sort value : Sort.values())
            menu.option(null, value.label, sort == value, () -> host.libraryView(value, listView));
        menu.heading("Show as");
        menu.option(Icon.OVERVIEW, "Grid", !listView, () -> host.libraryView(sort, false));
        menu.option(Icon.OUTLINE, "List", listView, () -> host.libraryView(sort, true));
        menu.show();
    }

    private ScrollView sidebar() {
        ScrollView scroll = new ScrollView(host);
        LinearLayout panel = column(host);
        panel.setPadding(0, 0, ui.dp(12), 0);
        scroll.addView(panel);
        panel.addView(ui.navigation(Icon.LIBRARY, "Library", true, current == null, () -> host.openShelf(null)));
        for (List<Folder> group : java.util.Arrays.asList(shelves, folders)) {
            if (group.isEmpty()) continue;
            space(panel, ui.dp(12));
            panel.addView(ui.muted(group == shelves ? "Shelves" : "Folders"));
            space(panel, ui.dp(8));
            for (Folder folder : group) {
                TextView link = (TextView) ui.navigation(icon(folder), page.path(folder), true,
                    current == folder, () -> host.openShelf(folder));
                link.setMaxLines(2);
                link.setEllipsize(TextUtils.TruncateAt.END);
                panel.addView(link);
            }
        }
        return scroll;
    }

    private final class Rows extends BaseAdapter {
        final int count, folderRows;

        Rows(int count) {
            this.count = count;
            folderRows = current == null && !folders.isEmpty() ? 1 + rows(folders.size()) : 0;
        }

        private int rows(int size) { return (size + count - 1) / count; }
        public int getCount() { return folderRows + 1 + rows(selection.papers.size()); }
        public Object getItem(int at) { return at; }
        public long getItemId(int at) { return at; }

        public View getView(int at, View recycled, ViewGroup parent) {
            boolean folderRow = at < folderRows;
            int index = folderRow ? at : at - folderRows;
            if (index == 0) {
                if (folderRow) return ui.muted("Folders");
                if (selection.papers.isEmpty()) return ui.muted("No papers here yet.");
                return ui.muted("Papers  ·  " + sort.label);
            }
            LinearLayout line = row(host);
            line.setGravity(Gravity.TOP);
            for (int i = 0; i < count; i++) {
                int item = (index - 1) * count + i;
                if (i > 0) line.addView(new View(host), new LinearLayout.LayoutParams(ui.dp(12), 1));
                View cell;
                if (folderRow && item < folders.size()) cell = folderCell(folders.get(item));
                else if (!folderRow && item < selection.papers.size()) cell = paperCell(selection.papers.get(item));
                else cell = new View(host);
                line.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
            }
            return line;
        }
    }

    private FrameLayout preview(boolean folder) {
        FrameLayout frame = new FrameLayout(host) {
            @Override protected void onMeasure(int width, int height) {
                int h = Math.min(ui.dp(148), Math.round(MeasureSpec.getSize(width) * .56f));
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }
        };
        frame.setBackground(ui.surface(folder ? NotebookAlphaXivUi.TINT : Color.WHITE, NotebookAlphaXivUi.BORDER, 10));
        frame.setForeground(ui.surface(Color.TRANSPARENT, 0xff888888, 10));
        frame.setClipToOutline(true);
        return frame;
    }

    private void addPreview(FrameLayout frame, Paper paper) {
        ImageView fallback = new ImageView(host);
        fallback.setImageDrawable(ui.symbol(Icon.PAPER_LINED, 32));
        fallback.setScaleType(ImageView.ScaleType.CENTER);
        frame.addView(fallback);
        View cover = host.libraryCover(paper);
        if (cover != null) frame.addView(cover);
    }

    private View folderCell(Folder folder) {
        FrameLayout fan = preview(true);
        for (int i = 0; !listView && i < Math.min(3, folder.papers.size()); i++) {
            FrameLayout sheet = preview(false);
            addPreview(sheet, folder.papers.get(i));
            sheet.setRotation((i - 1) * 10);
            FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            size.setMargins(ui.dp(18 + i * 13), 0, ui.dp(44 - i * 13), -ui.dp(8));
            fan.addView(sheet, size);
        }
        ImageView glyph = new ImageView(host);
        glyph.setImageDrawable(ui.symbol(Icon.FOLDER, 18));
        glyph.setBackground(ui.surface(Color.WHITE, Color.BLACK, 8));
        glyph.setScaleType(ImageView.ScaleType.CENTER);
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(ui.dp(30), ui.dp(30));
        badge.setMargins(ui.dp(10), ui.dp(10), 0, 0);
        fan.addView(glyph, badge);
        return cell(fan, page.path(folder), folder.total + (folder.total == 1 ? " paper" : " papers"),
            () -> host.openShelf(folder));
    }

    private View paperCell(Paper paper) {
        FrameLayout frame = preview(false);
        addPreview(frame, paper);
        boolean added = sort == Sort.ADDED;
        String value = added ? paper.added.split("T", 2)[0] : paper.date;
        String caption = paper.reference();
        if (!value.isEmpty()) {
            try { value = DATE.format(LocalDate.parse(value)); }
            catch (DateTimeParseException ignored) { /* Keep the supplied date. */ }
            caption = (added ? "Added " : "Published ") + value;
        }
        return cell(frame, paper.label(), caption, () -> host.libraryPaper(paper));
    }

    private View cell(View preview, String name, String caption, Runnable click) {
        LinearLayout cell = listView ? row(host) : column(host);
        LinearLayout labels = cell;
        if (listView) {
            cell.addView(preview, new LinearLayout.LayoutParams(ui.dp(92), -2));
            labels = column(host);
            labels.setPaddingRelative(ui.dp(12), 0, 0, 0);
            cell.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        } else {
            cell.addView(preview, new LinearLayout.LayoutParams(-1, -2));
            space(cell, ui.dp(4));
        }
        TextView title = host.heading(name, 14);
        title.setTypeface(NotebookAlphaXivUi.MEDIUM);
        title.setAccessibilityHeading(false);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(title);
        TextView detail = ui.muted(caption);
        detail.setTextSize(12);
        labels.addView(detail);
        cell.setOnClickListener(v -> {
            host.shelfPosition(grid.getFirstVisiblePosition());
            click.run();
        });
        return cell;
    }
}
