package org.eink.inkprobe.notebook;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import org.eink.inkprobe.R;

/** The e-ink Home dashboard. Tablet widths use two or three card columns. */
final class NotebookDesktopDashboard extends ScrollView {
    private static final int RECENT_LIMIT = 3;
    private final NotebookDesktopActivity host;
    private final NotebookDesktopUi ui;
    private final NotebookDesktopApps apps;
    private final NotebookDesktopPlanner planner;
    private final NotebookSession session;
    private final NotebookEbookStore ebooks;
    private final SharedPreferences stickers;
    private final LinearLayout body;
    private final LinearLayout noteRows, ebookRows, recentAppRows;
    private final IntConsumer openNote;
    private int generation;

    NotebookDesktopDashboard(NotebookDesktopActivity host, NotebookDesktopApps apps, Runnable bookshelf,
            Consumer<Intent> launch, IntConsumer openNote, Bundle saved) {
        super(host);
        this.host = host;
        this.apps = apps;
        this.openNote = openNote;
        ui = new NotebookDesktopUi(host);
        planner = new NotebookDesktopPlanner(ui, saved);
        session = NotebookSession.get(host);
        ebooks = new NotebookEbookStore(host.getFilesDir());
        stickers = host.getSharedPreferences("desktop-stickers", android.content.Context.MODE_PRIVATE);

        setOverScrollMode(View.OVER_SCROLL_NEVER);
        setBackgroundColor(NotebookDesktopUi.PAPER);
        body = ui.column();
        body.setPadding(ui.dp(22), ui.dp(16), ui.dp(22), ui.dp(16));
        addView(body, new ScrollView.LayoutParams(-1, -2));

        LinearLayout notes = titledCard(R.string.desktop_recent_notes);
        noteRows = ui.column();
        notes.addView(noteRows);
        empty(noteRows, R.string.desktop_recent_notes_empty);
        LinearLayout books = titledCard(R.string.desktop_recent_ebooks);
        ebookRows = ui.column();
        books.addView(ebookRows);
        empty(ebookRows, R.string.desktop_recent_ebooks_empty);
        LinearLayout applications = titledCard(R.string.desktop_recent_apps);
        recentAppRows = ui.column();
        applications.addView(recentAppRows);
        empty(recentAppRows, R.string.desktop_recent_apps_empty);

        View clock = clock();
        View quickLaunch = shortcuts(bookshelf, launch);
        View stickyNotes = stickyNotes();
        int width = getResources().getConfiguration().screenWidthDp;
        if (width >= 810) {
            cardRow(clock, planner.calendar, planner.agenda);
            cardRow(quickLaunch);
            cardRow(notes, books, planner.tasks);
            cardRow(applications, stickyNotes);
        } else if (width >= 500) {
            cardRow(clock, planner.calendar);
            cardRow(quickLaunch);
            cardRow(planner.agenda, planner.tasks);
            cardRow(notes, books);
            cardRow(applications, stickyNotes);
        } else {
            cardRow(clock);
            cardRow(quickLaunch);
            cardRow(planner.calendar);
            cardRow(planner.agenda);
            cardRow(planner.tasks);
            cardRow(notes);
            cardRow(books);
            cardRow(applications);
            cardRow(stickyNotes);
        }
        if (saved != null) post(() -> scrollTo(0, saved.getInt("desktop-scroll")));
    }

    void save(Bundle state) {
        state.putInt("desktop-scroll", getScrollY());
        planner.save(state);
    }

    void hide() { ++generation; }

    void refresh() {
        planner.refresh();
        renderRecentApps();
        int request = ++generation;
        session.list((page, error) -> {
            if (request != generation || error != null) return;
            List<NotebookCatalog.Entry> recent = session.entries().stream()
                .filter(entry -> entry.status == NotebookCatalog.ACTIVE && session.lastOpened(entry.id) > 0)
                .sorted(Comparator.comparingLong((NotebookCatalog.Entry entry) -> session.lastOpened(entry.id)).reversed())
                .limit(RECENT_LIMIT).collect(Collectors.toList());
            noteRows.removeAllViews();
            if (recent.isEmpty()) empty(noteRows, R.string.desktop_recent_notes_empty);
            for (NotebookCatalog.Entry entry : recent)
                documentRow(noteRows, entry.name, NotebookIconDrawable.Icon.NOTEBOOK, () -> openNote.accept(entry.id));
        });
        NotebookEbookTasks.run(ebooks::list, (books, error) -> {
            if (request != generation || error != null || books == null) return;
            ebookRows.removeAllViews();
            int shown = 0;
            for (NotebookEbookStore.Book book : books) {
                if (book.trashed || book.opened <= 0) continue;
                documentRow(ebookRows, book.title, NotebookIconDrawable.Icon.READING, () ->
                    host.openWorkspace(new Intent(host, NotebookEbookActivity.class).putExtra("book", book.id)));
                if (++shown == RECENT_LIMIT) break;
            }
            if (shown == 0) empty(ebookRows, R.string.desktop_recent_ebooks_empty);
        });
    }

    private LinearLayout titledCard(int title) {
        LinearLayout card = ui.card();
        card.addView(ui.title(title), new LinearLayout.LayoutParams(-1, ui.dp(34)));
        return card;
    }

    private void empty(LinearLayout target, int message) {
        TextView label = ui.text(host.getString(message), 13);
        label.setTextColor(NotebookDesktopUi.MUTED);
        label.setPadding(0, ui.dp(6), 0, ui.dp(9));
        target.addView(label, new LinearLayout.LayoutParams(-1, -2));
    }

    private void documentRow(LinearLayout target, String title, NotebookIconDrawable.Icon icon, Runnable open) {
        NotebookButton row = new NotebookButton(host);
        row.setText(title);
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setTextSize(14);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setCompoundDrawablesRelative(ui.symbol(icon, 20), null, null, null);
        row.setCompoundDrawablePadding(ui.dp(10));
        row.setOnClickListener(view -> open.run());
        target.addView(row, new LinearLayout.LayoutParams(-1, ui.dp(39)));
    }

    private void renderRecentApps() {
        recentAppRows.removeAllViews();
        List<NotebookDesktopApps.Entry> recent = apps.recent();
        if (recent.isEmpty()) empty(recentAppRows, R.string.desktop_recent_apps_empty);
        for (int i = 0; i < Math.min(RECENT_LIMIT, recent.size()); i++) {
            NotebookDesktopApps.Entry app = recent.get(i);
            LinearLayout row = ui.row();
            ImageView icon = new ImageView(host);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            apps.bindIcon(icon, app);
            row.addView(icon, new LinearLayout.LayoutParams(ui.dp(27), ui.dp(27)));
            TextView title = ui.text(app.title, 14);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams label = new LinearLayout.LayoutParams(0, -1, 1);
            label.setMarginStart(ui.dp(10));
            row.addView(title, label);
            row.setContentDescription(app.title);
            row.setFocusable(true);
            row.setOnClickListener(view -> apps.open(app));
            recentAppRows.addView(row, new LinearLayout.LayoutParams(-1, ui.dp(42)));
        }
    }

    private View clock() {
        LinearLayout card = ui.card();
        card.setBackground(ui.surface(0xffeeeeee, NotebookDesktopUi.RULE, 13));
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(ui.dp(215));
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        String format = DateFormat.getBestDateTimePattern(locale, "hma");
        SpannableString twelveHour = new SpannableString(format);
        int marker = format.indexOf('a');
        if (marker >= 0) twelveHour.setSpan(new RelativeSizeSpan(.33f), marker, marker + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextClock time = clockText(56, twelveHour, DateFormat.getBestDateTimePattern(locale, "Hm"));
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setAutoSizeTextTypeUniformWithConfiguration(28, 59, 1, TypedValue.COMPLEX_UNIT_SP);
        card.addView(time, new LinearLayout.LayoutParams(-1, ui.dp(88)));
        View line = ui.rule();
        LinearLayout.LayoutParams underline = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(1));
        underline.topMargin = ui.dp(3);
        underline.bottomMargin = ui.dp(10);
        card.addView(line, underline);
        TextClock weekday = clockText(21, "EEEE", "EEEE");
        weekday.setTypeface(Typeface.create("serif", Typeface.BOLD));
        card.addView(weekday, new LinearLayout.LayoutParams(-1, -2));
        CharSequence date = DateFormat.getBestDateTimePattern(locale, "MMMMd");
        TextClock monthDay = clockText(14, date, date);
        monthDay.setTextColor(NotebookDesktopUi.MUTED);
        card.addView(monthDay, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    private TextClock clockText(int size, CharSequence twelve, CharSequence twentyFour) {
        TextClock clock = new TextClock(host);
        clock.setFormat12Hour(twelve);
        clock.setFormat24Hour(twentyFour);
        clock.setTextColor(Color.BLACK);
        clock.setTextSize(size);
        clock.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        clock.setSingleLine(true);
        return clock;
    }

    private View shortcuts(Runnable bookshelf, Consumer<Intent> launch) {
        NotebookButton library = shortcut(R.string.desktop_bookshelf, NotebookIconDrawable.Icon.LIBRARY, bookshelf);
        NotebookButton browser = shortcut(R.string.desktop_browser, NotebookIconDrawable.Icon.BROWSER,
            () -> launch.accept(new Intent(host, NotebookBrowserActivity.class)));
        NotebookButton files = shortcut(R.string.desktop_files, NotebookIconDrawable.Icon.FOLDER,
            () -> launch.accept(new Intent(host, NotebookFilesActivity.class)));
        NotebookButton websites = shortcut(R.string.desktop_websites, NotebookIconDrawable.Icon.BOOKMARK,
            () -> launch.accept(new Intent(host, NotebookWebsitesActivity.class)));
        NotebookButton chats = shortcut(R.string.desktop_ai_chats, NotebookIconDrawable.Icon.AI_CHAT, () -> {});
        chats.setOnClickListener(host::openChatChooser);
        NotebookButton settings = shortcut(R.string.desktop_app_settings, NotebookIconDrawable.Icon.SETTINGS,
            () -> launch.accept(new Intent(host, NotebookSettingsActivity.class)));
        if (getResources().getConfiguration().screenWidthDp >= 600)
            return rowOfShortcuts(library, browser, files, websites, chats, settings);
        LinearLayout strip = ui.column();
        strip.addView(rowOfShortcuts(library, browser, files));
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.topMargin = ui.dp(8);
        strip.addView(rowOfShortcuts(websites, chats, settings), spacing);
        return strip;
    }

    private NotebookButton shortcut(int name, NotebookIconDrawable.Icon icon, Runnable open) {
        NotebookButton tile = new NotebookButton(host);
        tile.setText(name);
        tile.setTextSize(13);
        tile.setGravity(Gravity.CENTER);
        tile.setMaxLines(2);
        tile.setEllipsize(TextUtils.TruncateAt.END);
        tile.setPadding(ui.dp(4), ui.dp(7), ui.dp(4), ui.dp(6));
        tile.setBackground(ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 11));
        tile.setCompoundDrawablesRelative(null, ui.symbol(icon, 21), null, null);
        tile.setCompoundDrawablePadding(ui.dp(4));
        tile.setOnClickListener(view -> open.run());
        return tile;
    }

    private View rowOfShortcuts(View... buttons) {
        LinearLayout row = ui.row();
        for (View button : buttons) {
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, ui.dp(66), 1);
            if (row.getChildCount() != 0) cell.setMarginStart(ui.dp(8));
            row.addView(button, cell);
        }
        return row;
    }

    private View stickyNotes() {
        LinearLayout card = titledCard(R.string.desktop_sticky_notes);
        addSticky(card, "today", R.string.desktop_sticky_today);
        addSticky(card, "ideas", R.string.desktop_sticky_ideas);
        return card;
    }

    private void addSticky(LinearLayout card, String key, int name) {
        LinearLayout entry = ui.column();
        entry.setPadding(0, ui.dp(5), 0, ui.dp(6));
        TextView label = ui.text(host.getString(name), 14);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        entry.addView(label);
        TextView preview = ui.text(stickers.getString(key, ""), 13);
        preview.setTextColor(NotebookDesktopUi.MUTED);
        preview.setMaxLines(2);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        entry.addView(preview);
        updateSticky(entry, preview, key, name);
        entry.setFocusable(true);
        entry.setOnClickListener(view -> NotebookDesktopEditor.show(ui, name, 0, stickers.getString(key, ""), true,
            null, text -> {
                SharedPreferences.Editor change = stickers.edit();
                if (text.trim().isEmpty()) change.remove(key);
                else change.putString(key, text);
                change.apply();
                updateSticky(entry, preview, key, name);
            }, null));
        card.addView(entry, new LinearLayout.LayoutParams(-1, -2));
    }

    private void updateSticky(View entry, TextView preview, String key, int name) {
        String saved = stickers.getString(key, "");
        preview.setText(saved.trim().isEmpty() ? host.getString(R.string.desktop_sticky_empty) : saved);
        entry.setContentDescription(host.getString(R.string.desktop_sticky_edit, host.getString(name), preview.getText()));
    }

    private void cardRow(View... cards) {
        LinearLayout row = ui.row();
        row.setGravity(Gravity.TOP);
        for (View card : cards) {
            LinearLayout.LayoutParams tile = new LinearLayout.LayoutParams(0, -1, 1);
            if (row.getChildCount() != 0) tile.setMarginStart(ui.dp(12));
            row.addView(card, tile);
        }
        LinearLayout.LayoutParams lineup = new LinearLayout.LayoutParams(-1, -2);
        if (body.getChildCount() != 0) lineup.topMargin = ui.dp(12);
        body.addView(row, lineup);
    }
}
