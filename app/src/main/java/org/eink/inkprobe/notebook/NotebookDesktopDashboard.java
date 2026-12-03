package org.eink.inkprobe.notebook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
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
import android.widget.TextView;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.eink.inkprobe.R;

/** The e-ink Home dashboard. Every card stays on the same screen. */
final class NotebookDesktopDashboard extends LinearLayout {
    private final NotebookDesktopActivity host;
    private final NotebookDesktopUi ui;
    private final NotebookDesktopApps apps;
    private final NotebookDesktopPlanner planner;
    private final NotebookSession session;
    private final NotebookEbookStore ebooks;
    private final LinearLayout noteRows, ebookRows, recentAppRows;
    private final ScrollView recentAppRail;
    private final NotebookDesktopPlannerLayout layout;
    private final boolean landscape, compact;
    private final int recentLimit;
    private final Locale locale;
    private final DateTimeFormatter monthDayFormat;
    private final CharSequence twelveHour, twentyFourHour;
    private TextView clockTime, clockWeekday, clockMonthDay, lunarClockDate, lunarClockOccasions;
    private LocalDate clockDay;
    private List<NotebookCatalog.Entry> shownNotes = Collections.emptyList();
    private List<NotebookDesktopApps.Entry> shownApps = Collections.emptyList();
    private long ebookRevision = -1;
    private boolean showing, notesLoaded;
    private int generation;
    private final BroadcastReceiver dateChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            planner.dateChanged();
            refreshClockDate();
        }
    };

    NotebookDesktopDashboard(NotebookDesktopActivity host, NotebookDesktopApps apps, Bundle saved) {
        super(host);
        this.host = host;
        this.apps = apps;
        ui = new NotebookDesktopUi(host);
        Configuration size = getResources().getConfiguration();
        locale = size.getLocales().get(0);
        monthDayFormat = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale);
        String format = DateFormat.getBestDateTimePattern(locale, "hma");
        SpannableString timeFormat = new SpannableString(format);
        int marker = format.indexOf('a');
        if (marker >= 0) timeFormat.setSpan(new RelativeSizeSpan(.33f), marker, marker + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        twelveHour = timeFormat;
        twentyFourHour = DateFormat.getBestDateTimePattern(locale, "Hm");
        layout = new NotebookDesktopPlannerLayout(size);
        landscape = size.orientation == Configuration.ORIENTATION_LANDSCAPE && size.screenWidthDp >= 640;
        compact = size.screenHeightDp < (landscape ? 630 : 800) || size.screenWidthDp < 500;
        recentLimit = landscape ? (compact ? 5 : 6) : (compact ? 2 : 3);
        planner = new NotebookDesktopPlanner(host, ui, saved, compact);
        session = NotebookSession.get(host);
        ebooks = new NotebookEbookStore(host.getFilesDir());

        setOrientation(VERTICAL);
        setBackgroundColor(NotebookDesktopUi.PAPER);
        int inset = ui.dp(layout.inset);
        setPaddingRelative(inset, ui.dp(2), inset, ui.dp(10));

        LinearLayout notes = titledCard(R.string.desktop_recent_notes);
        noteRows = recentRows(notes);
        empty(noteRows, R.string.desktop_recent_notes_empty);
        LinearLayout books = titledCard(R.string.desktop_recent_ebooks);
        ebookRows = recentRows(books);
        empty(ebookRows, R.string.desktop_recent_ebooks_empty);
        recentAppRail = new ScrollView(host);
        recentAppRail.setBackground(ui.surface(NotebookDesktopUi.PAPER, NotebookDesktopUi.RULE, 13));
        recentAppRail.setPadding(ui.dp(3), ui.dp(4), ui.dp(3), ui.dp(4));
        recentAppRail.setOverScrollMode(OVER_SCROLL_NEVER);
        recentAppRows = ui.column();
        recentAppRail.addView(recentAppRows, new ScrollView.LayoutParams(-1, -2));
        recentAppRail.setAccessibilityPaneTitle(host.getString(R.string.desktop_recent_apps));
        recentAppRail.setVisibility(GONE);

        View clock = clock();
        LinearLayout recents = recentDocuments(notes, books);
        if (layout.plannerColumn || landscape) {
            LinearLayout information = ui.column();
            if (landscape) {
                addTile(information, clockAndCalendar(clock), true, 1.65f);
            } else {
                addTile(information, clock, true, .82f);
                addTile(information, planner.calendar, true, 1.35f);
            }
            addTile(information, recents, true, 1.10f);

            LinearLayout planners = ui.column();
            addTile(planners, planner.agenda, true, 1.1f);
            addTile(planners, planner.tasks, true, 1);
            LinearLayout main = ui.row();
            addTile(main, information, false, 1);
            addFixedTile(main, planners);
            addTile(this, main, true, 1);
        } else {
            addTile(this, clockAndCalendar(clock), true, 1.1f);
            LinearLayout planners = ui.row();
            planners.setGravity(Gravity.CENTER);
            addFixedTile(planners, planner.agenda);
            addFixedTile(planners, planner.tasks);
            addTile(this, planners, true, 1.4f);
            addTile(this, recents, true, .72f);
        }
        LinearLayout.LayoutParams shortcuts = new LinearLayout.LayoutParams(-1, -2);
        shortcuts.topMargin = ui.dp(layout.gap);
        addView(shortcuts(), shortcuts);
        refreshTime();
        refreshClockDate();
    }

    void show() {
        if (showing) return;
        showing = true;
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        host.registerReceiver(dateChanges, filter);
        host.deviceSettingsButton().setClockListener(this::clockChanged);
        planner.show();
        refreshTime();
        refreshClockDate();
        refreshRecentApps();
        refreshRecentNotes();
        refreshRecentEbooks();
    }

    @Override protected void onDetachedFromWindow() {
        hide();
        super.onDetachedFromWindow();
    }

    void save(Bundle state) { planner.save(state); }

    void hide() {
        if (!showing) return;
        showing = false;
        ++generation;
        planner.hide();
        host.deviceSettingsButton().setClockListener(null);
        host.unregisterReceiver(dateChanges);
    }

    void refreshRecentNotes() {
        if (notesLoaded) { renderRecentNotes(); return; }
        int request = generation;
        session.list((page, error) -> {
            if (request != generation || error != null) return;
            notesLoaded = true;
            renderRecentNotes();
        });
    }

    private void renderRecentNotes() {
        List<NotebookCatalog.Entry> recent = session.entries().stream()
            .filter(entry -> entry.status == NotebookCatalog.ACTIVE && session.lastOpened(entry.id) > 0)
            .sorted(Comparator.comparingLong((NotebookCatalog.Entry entry) -> session.lastOpened(entry.id)).reversed())
            .limit(recentLimit).collect(Collectors.toList());
        if (recent.equals(shownNotes)) return;
        shownNotes = recent;
        noteRows.removeAllViews();
        if (recent.isEmpty()) empty(noteRows, R.string.desktop_recent_notes_empty);
        for (NotebookCatalog.Entry entry : recent)
            documentRow(noteRows, entry.name, NotebookIconDrawable.Icon.NOTEBOOK, () -> host.openRecentNote(entry.id));
    }

    private void refreshRecentEbooks() {
        long revision = NotebookEbookStore.libraryRevision();
        if (revision == ebookRevision) return;
        int request = generation;
        NotebookEbookTasks.run(ebooks::list, (books, error) -> {
            if (request != generation || error != null || books == null) return;
            ebookRevision = revision;
            ebookRows.removeAllViews();
            int shown = 0;
            for (NotebookEbookStore.Book book : books) {
                if (book.trashed || book.opened <= 0) continue;
                documentRow(ebookRows, book.title, NotebookIconDrawable.Icon.READING, () ->
                    host.openWorkspace(new Intent(host, NotebookEbookActivity.class).putExtra("book", book.id)));
                if (++shown == recentLimit) break;
            }
            if (shown == 0) empty(ebookRows, R.string.desktop_recent_ebooks_empty);
        });
    }

    private void refreshClockDate() {
        LocalDate date = planner.today();
        if (date.equals(clockDay)) return;
        clockDay = date;
        clockWeekday.setText(date.getDayOfWeek().getDisplayName(TextStyle.FULL, locale));
        clockMonthDay.setText(date.format(monthDayFormat));
        NotebookDesktopLunarCalendar.Day lunar = NotebookDesktopLunarCalendar.forDate(date);
        lunarClockDate.setText(lunar.lunarDate.isEmpty() ? "" : "农历" + lunar.lunarDate);
        lunarClockDate.setVisibility(lunar.lunarDate.isEmpty() ? GONE : VISIBLE);
        String occasions = lunar.occasions();
        lunarClockOccasions.setText(occasions);
        lunarClockOccasions.setVisibility(occasions.isEmpty() ? GONE : VISIBLE);
    }

    private void clockChanged() {
        refreshTime();
        planner.dateChanged();
        refreshClockDate();
    }

    private void refreshTime() {
        CharSequence pattern = DateFormat.is24HourFormat(host) ? twentyFourHour : twelveHour;
        CharSequence now = DateFormat.format(pattern, System.currentTimeMillis());
        if (!TextUtils.equals(now, clockTime.getText())) clockTime.setText(now);
    }

    private LinearLayout recentRows(LinearLayout card) {
        ScrollView scroll = new ScrollView(host);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout rows = ui.column();
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        card.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return rows;
    }

    private LinearLayout titledCard(int title) {
        LinearLayout card = ui.card();
        boolean tight = compact || !landscape;
        if (tight) card.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        card.addView(ui.title(title), new LinearLayout.LayoutParams(-1, ui.dp(tight ? 25 : 28)));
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
        target.addView(row, new LinearLayout.LayoutParams(-1, ui.dp(landscape && !compact ? 28 : 27)));
    }

    void refreshRecentApps() {
        List<NotebookDesktopApps.Entry> recent = apps.recent();
        if (recent.equals(shownApps)) return;
        shownApps = recent;
        recentAppRows.removeAllViews();
        recentAppRail.setVisibility(recent.isEmpty() ? GONE : VISIBLE);
        for (NotebookDesktopApps.Entry app : recent) {
            ImageView icon = new ImageView(host);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int padding = ui.dp(5);
            icon.setPadding(padding, padding, padding, padding);
            apps.bindIcon(icon, app);
            icon.setContentDescription(app.title);
            icon.setFocusable(true);
            icon.setOnClickListener(view -> apps.open(app));
            recentAppRows.addView(icon, new LinearLayout.LayoutParams(-1, ui.dp(compact ? 42 : 46)));
        }
        recentAppRail.scrollTo(0, 0);
    }

    private View clock() {
        LinearLayout card = ui.card();
        card.setGravity(Gravity.CENTER_VERTICAL);
        clockTime = ui.text("", 56);
        clockTime.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clockTime.setMaxLines(1);
        clockTime.setAutoSizeTextTypeUniformWithConfiguration(18, 59, 1, TypedValue.COMPLEX_UNIT_SP);
        card.addView(clockTime, new LinearLayout.LayoutParams(-1, ui.dp(compact ? 62 : 84)));
        View line = ui.rule();
        LinearLayout.LayoutParams underline = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(1));
        underline.topMargin = ui.dp(3);
        underline.bottomMargin = ui.dp(10);
        card.addView(line, underline);
        clockWeekday = ui.text("", 21);
        clockWeekday.setSingleLine(true);
        clockWeekday.setTypeface(Typeface.create("serif", Typeface.BOLD));
        card.addView(clockWeekday, new LinearLayout.LayoutParams(-1, -2));
        clockMonthDay = ui.text("", 14);
        clockMonthDay.setSingleLine(true);
        clockMonthDay.setTextColor(NotebookDesktopUi.MUTED);
        card.addView(clockMonthDay, new LinearLayout.LayoutParams(-1, -2));
        lunarClockDate = ui.text("", 14);
        lunarClockDate.setTextColor(NotebookDesktopUi.MUTED);
        LinearLayout.LayoutParams lunarLine = new LinearLayout.LayoutParams(-1, -2);
        lunarLine.topMargin = ui.dp(8);
        card.addView(lunarClockDate, lunarLine);
        lunarClockOccasions = ui.text("", 14);
        lunarClockOccasions.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        card.addView(lunarClockOccasions, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    private View shortcuts() {
        View library = shortcut(R.string.desktop_bookshelf, R.drawable.desktop_notes,
            () -> host.openTool(NotebookLibraryActivity.class));
        View newNote = shortcut(R.string.desktop_new_note, R.drawable.desktop_new_note, host::newNote);
        View books = shortcut(R.string.desktop_ebooks, R.drawable.desktop_ebooks,
            () -> host.openTool(NotebookEbookLibraryActivity.class));
        View browser = shortcut(R.string.desktop_browser, R.drawable.desktop_browser,
            () -> host.openTool(NotebookBrowserActivity.class));
        View files = shortcut(R.string.desktop_files, R.drawable.desktop_files,
            () -> host.openTool(NotebookDesktopFilesActivity.class));
        View websites = shortcut(R.string.desktop_saved_sites_short, R.drawable.desktop_saved_sites,
            () -> host.openTool(NotebookWebsitesActivity.class));
        websites.setContentDescription(host.getText(R.string.desktop_websites));
        View chats = shortcut(R.string.desktop_ai_chats, R.drawable.desktop_chat, host::openAiChat);
        chats.setOnLongClickListener(view -> { host.openChatChooser(view); return true; });
        View settings = shortcut(R.string.desktop_app_settings, R.drawable.desktop_settings,
            () -> host.openTool(NotebookSettingsActivity.class));
        if (getResources().getConfiguration().screenWidthDp >= 660)
            return rowOfShortcuts(library, newNote, books, browser, files, websites, chats, settings);
        LinearLayout strip = ui.column();
        strip.addView(rowOfShortcuts(library, newNote, books, browser));
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.topMargin = ui.dp(8);
        strip.addView(rowOfShortcuts(files, websites, chats, settings), spacing);
        return strip;
    }

    private View shortcut(int name, int icon, Runnable open) {
        NotebookButton tile = new NotebookButton(host);
        tile.setText(name);
        tile.setTextSize(compact ? 11 : 12);
        tile.setGravity(Gravity.CENTER);
        tile.setIncludeFontPadding(false);
        tile.setSingleLine(true);
        tile.setEllipsize(TextUtils.TruncateAt.END);
        tile.setPaddingRelative(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4));
        Drawable artwork = host.getDrawable(icon);
        int size = ui.dp(compact ? 33 : 38);
        artwork.setBounds(0, 0, size, size);
        tile.setCompoundDrawables(null, artwork, null, null);
        tile.setCompoundDrawablePadding(ui.dp(2));
        tile.setBackground(ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 11));
        tile.setOnClickListener(view -> open.run());
        return tile;
    }

    private View rowOfShortcuts(View... buttons) {
        LinearLayout row = ui.row();
        for (View button : buttons) {
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, ui.dp(compact ? 58 : 66), 1);
            if (row.getChildCount() != 0) cell.setMarginStart(ui.dp(8));
            row.addView(button, cell);
        }
        return row;
    }

    private LinearLayout clockAndCalendar(View clock) {
        LinearLayout row = ui.row();
        addTile(row, clock, false, 1);
        addTile(row, planner.calendar, false, 1.4f);
        return row;
    }

    private LinearLayout recentDocuments(View notes, View books) {
        LinearLayout recents = ui.row();
        boolean stacked = layout.plannerColumn && !landscape;
        LinearLayout documents = stacked ? ui.column() : ui.row();
        addTile(documents, notes, stacked, 1);
        addTile(documents, books, stacked, 1);
        addTile(recents, documents, false, 1);
        LinearLayout.LayoutParams rail = new LinearLayout.LayoutParams(ui.dp(compact ? 48 : 54), -1);
        rail.setMarginStart(ui.dp(layout.gap));
        recents.addView(recentAppRail, rail);
        return recents;
    }

    private void addTile(LinearLayout parent, View view, boolean vertical, float weight) {
        LinearLayout.LayoutParams tile = new LinearLayout.LayoutParams(vertical ? -1 : 0, vertical ? 0 : -1, weight);
        if (parent.getChildCount() != 0) {
            if (vertical) tile.topMargin = ui.dp(layout.gap);
            else tile.setMarginStart(ui.dp(layout.gap));
        }
        parent.addView(view, tile);
    }

    private void addFixedTile(LinearLayout parent, View view) {
        LinearLayout.LayoutParams tile = new LinearLayout.LayoutParams(ui.dp(layout.stickerWidth), -1);
        if (parent.getChildCount() != 0) tile.setMarginStart(ui.dp(layout.gap));
        parent.addView(view, tile);
    }
}
