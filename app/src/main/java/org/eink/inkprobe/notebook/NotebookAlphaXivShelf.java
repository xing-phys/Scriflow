package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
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
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);

    NotebookAlphaXivShelf(NotebookAlphaXivActivity host, NotebookAlphaXivLibrary library, Page page, Folder current) {
        this.host = host;
        this.ui = host.ui;
        this.library = library;
        this.page = page;
        this.current = current;
        grid = new ListView(host);
        for (Folder folder : page.folders) {
            if (icon(folder) == Icon.FOLDER) folders.add(folder);
            else shelves.add(folder);
        }
        selection = new LibraryPapers(current == null ? page.folders : Collections.singletonList(current));
    }

    private static Icon icon(Folder folder) {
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
        bar.addView(ui.action(Icon.SIDEBAR, "Library navigation", () -> {
            if (host.locked()) return;
            if (narrow) {
                List<String> names = new ArrayList<>();
                names.add("Library");
                for (Folder f : page.folders) names.add(page.path(f));
                NotebookUi.show(new AlertDialog.Builder(host).setItems(names.toArray(new String[0]),
                    (dialog, at) -> host.openShelf(at == 0 ? null : page.folders.get(at - 1))).create());
            } else host.toggleShelves();
        }));
        TextView title = host.heading(current == null ? "Library" : page.path(current), 20);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        main.addView(bar);
        LinearLayout actions = bar;
        if (narrow || current != null) {
            actions = row(host);
            actions.setGravity(Gravity.END);
            main.addView(actions);
        }
        if (current != null) actions.addView(ui.action(Icon.PREVIOUS, "Library", () -> host.openShelf(null)));
        library.buttons(actions, current, page);
        actions.addView(ui.action(Icon.OPEN_FILE, "Full library", () -> host.browse(SITE + "/bookmarks")));
        if (current == null) actions.addView(ui.action(Icon.RETRY, "Refresh", () -> host.select(Tab.LIBRARY, true)));
        View rule = new View(host);
        rule.setBackgroundColor(NotebookAlphaXivUi.BORDER);
        main.addView(rule, new LinearLayout.LayoutParams(-1, ui.dp(1)));
        list(grid);
        grid.setDividerHeight(ui.dp(14));
        grid.setPadding(ui.dp(3), ui.dp(14), ui.dp(3), ui.dp(18));
        grid.setClipToPadding(false);
        grid.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {
                if (state == SCROLL_STATE_IDLE && view.isAttachedToWindow())
                    host.shelfPosition(view.getFirstVisiblePosition());
            }
            @Override public void onScroll(android.widget.AbsListView view, int first, int count, int total) {}
        });
        grid.setAdapter(new Rows());
        main.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        grid.setSelection(position);
        String note = "";
        if (current != null && current.truncated)
            note = "Showing " + current.papers.size() + " of " + current.total + " papers.";
        else if (current == null && page.folders.stream().anyMatch(f -> f.truncated))
            note = "Some folders show only their most recent publications.";
        if (page.skipped > 0) note += " " + page.skipped + " unsupported entries";
        host.status(note.trim());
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
        private final int folderRows = current == null && !folders.isEmpty() ? 1 + (folders.size() + 1) / 2 : 0;

        public int getCount() { return folderRows + 1 + (selection.papers.size() + 1) / 2; }
        public Object getItem(int at) { return at; }
        public long getItemId(int at) { return at; }

        public View getView(int at, View recycled, ViewGroup parent) {
            boolean folderRow = at < folderRows;
            int index = folderRow ? at : at - folderRows;
            if (index == 0) {
                if (folderRow) return ui.muted("Folders");
                if (selection.papers.isEmpty()) return ui.muted("No papers here yet.");
                return ui.muted(selection.added ? "Recently added" : "Papers");
            }
            LinearLayout pair = row(host);
            pair.setGravity(Gravity.TOP);
            for (int i = 0; i < 2; i++) {
                int item = (index - 1) * 2 + i;
                if (i == 1) pair.addView(new View(host), new LinearLayout.LayoutParams(ui.dp(16), 1));
                View cell;
                if (folderRow && item < folders.size()) cell = folderCell(folders.get(item));
                else if (!folderRow && item < selection.papers.size()) cell = paperCell(selection.papers.get(item));
                else cell = new View(host);
                pair.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
            }
            return pair;
        }
    }

    private FrameLayout preview(boolean folder) {
        FrameLayout frame = new FrameLayout(host) {
            @Override protected void onMeasure(int width, int height) {
                int h = Math.round(MeasureSpec.getSize(width) * .70f);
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
        for (int i = 0; i < Math.min(3, folder.papers.size()); i++) {
            FrameLayout sheet = preview(false);
            addPreview(sheet, folder.papers.get(i));
            sheet.setRotation((i - 1) * 10);
            FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            size.setMargins(ui.dp(24 + i * 18), 0, ui.dp(60 - i * 18), -ui.dp(8));
            fan.addView(sheet, size);
        }
        ImageView glyph = new ImageView(host);
        glyph.setImageDrawable(ui.symbol(Icon.FOLDER, 22));
        glyph.setBackground(ui.surface(Color.WHITE, Color.BLACK, 8));
        glyph.setScaleType(ImageView.ScaleType.CENTER);
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(ui.dp(36), ui.dp(36));
        badge.setMargins(ui.dp(10), ui.dp(10), 0, 0);
        fan.addView(glyph, badge);
        return cell(fan, page.path(folder), folder.total + (folder.total == 1 ? " paper" : " papers"),
            () -> host.openShelf(folder));
    }

    private View paperCell(Paper paper) {
        FrameLayout frame = preview(false);
        addPreview(frame, paper);
        String value = selection.added ? paper.added.split("T", 2)[0] : paper.date;
        String caption = paper.reference();
        if (!value.isEmpty()) {
            try { value = DATE.format(LocalDate.parse(value)); }
            catch (DateTimeParseException ignored) { /* Keep the supplied date. */ }
            caption = (selection.added ? "Added " : "Published ") + value;
        }
        return cell(frame, paper.label(), caption, () -> host.libraryPaper(paper));
    }

    private View cell(View preview, String name, String caption, Runnable click) {
        LinearLayout cell = column(host);
        cell.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        space(cell, ui.dp(7));
        TextView title = host.heading(name, 15);
        title.setTypeface(NotebookAlphaXivUi.MEDIUM);
        title.setAccessibilityHeading(false);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(title);
        TextView detail = ui.muted(caption);
        detail.setTextSize(13);
        cell.addView(detail);
        cell.setOnClickListener(v -> {
            host.shelfPosition(grid.getFirstVisiblePosition());
            click.run();
        });
        return cell;
    }
}
