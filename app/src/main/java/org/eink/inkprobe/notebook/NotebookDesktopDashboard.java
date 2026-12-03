package org.eink.inkprobe.notebook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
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
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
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
    private final IntConsumer openNote;
    private final NotebookDesktopPlannerLayout layout;
    private final boolean landscape, compact;
    private final int recentLimit;
    private TextView lunarClockDate, lunarClockOccasions;
    private LocalDate clockDay;
    private int generation;
    private final BroadcastReceiver dateChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (isShown() && !LocalDate.now().equals(clockDay)) refreshPlanner();
        }
    };

    NotebookDesktopDashboard(NotebookDesktopActivity host, NotebookDesktopApps apps, Runnable bookshelf,
            Consumer<Intent> launch, IntConsumer openNote, Bundle saved) {
        super(host);
        this.host = host;
        this.apps = apps;
        this.openNote = openNote;
        ui = new NotebookDesktopUi(host);
        Configuration size = getResources().getConfiguration();
        layout = new NotebookDesktopPlannerLayout(size);
        landscape = size.orientation == Configuration.ORIENTATION_LANDSCAPE && size.screenWidthDp >= 640;
        compact = size.screenHeightDp < (landscape ? 630 : 800) || size.screenWidthDp < 500;
        recentLimit = compact ? 2 : 3;
        planner = new NotebookDesktopPlanner(host, ui, saved, compact);
        session = NotebookSession.get(host);
        ebooks = new NotebookEbookStore(host.getFilesDir());

        setOrientation(VERTICAL);
        setBackgroundColor(NotebookDesktopUi.PAPER);
        int inset = ui.dp(layout.inset);
        setPaddingRelative(inset, ui.dp(2), inset, ui.dp(10));

        LinearLayout notes = titledCard(R.string.desktop_recent_notes);
        noteRows = ui.column();
        notes.addView(noteRows);
        empty(noteRows, R.string.desktop_recent_notes_empty);
        LinearLayout books = titledCard(R.string.desktop_recent_ebooks);
        ebookRows = ui.column();
        books.addView(ebookRows);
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
        addView(shortcuts(bookshelf, launch), shortcuts);
        refreshLunarClock();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_TICK);
        host.registerReceiver(dateChanges, filter);
    }

    @Override protected void onDetachedFromWindow() {
        host.unregisterReceiver(dateChanges);
        super.onDetachedFromWindow();
    }

    void save(Bundle state) { planner.save(state); }

    void hide() { ++generation; }

    void refresh() {
        refreshPlanner();
        renderRecentApps();
        int request = ++generation;
        session.list((page, error) -> {
            if (request != generation || error != null) return;
            List<NotebookCatalog.Entry> recent = session.entries().stream()
                .filter(entry -> entry.status == NotebookCatalog.ACTIVE && session.lastOpened(entry.id) > 0)
                .sorted(Comparator.comparingLong((NotebookCatalog.Entry entry) -> session.lastOpened(entry.id)).reversed())
                .limit(recentLimit).collect(Collectors.toList());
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
                if (++shown == recentLimit) break;
            }
            if (shown == 0) empty(ebookRows, R.string.desktop_recent_ebooks_empty);
        });
    }

    private void refreshPlanner() {
        planner.refresh();
        refreshLunarClock();
    }

    private void refreshLunarClock() {
        LocalDate date = planner.today();
        if (date.equals(clockDay)) return;
        clockDay = date;
        NotebookDesktopLunarCalendar.Day lunar = NotebookDesktopLunarCalendar.forDate(date);
        lunarClockDate.setText(lunar.lunarDate.isEmpty() ? "" : "农历" + lunar.lunarDate);
        lunarClockDate.setVisibility(lunar.lunarDate.isEmpty() ? GONE : VISIBLE);
        String occasions = lunar.occasions();
        lunarClockOccasions.setText(occasions);
        lunarClockOccasions.setVisibility(occasions.isEmpty() ? GONE : VISIBLE);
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
        target.addView(row, new LinearLayout.LayoutParams(-1, ui.dp(compact || !landscape ? 27 : 34)));
    }

    private void renderRecentApps() {
        recentAppRows.removeAllViews();
        List<NotebookDesktopApps.Entry> recent = apps.recent();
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
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        String format = DateFormat.getBestDateTimePattern(locale, "hma");
        SpannableString twelveHour = new SpannableString(format);
        int marker = format.indexOf('a');
        if (marker >= 0) twelveHour.setSpan(new RelativeSizeSpan(.33f), marker, marker + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextClock time = clockText(56, twelveHour, DateFormat.getBestDateTimePattern(locale, "Hm"));
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setHorizontallyScrolling(false);
        time.setAutoSizeTextTypeUniformWithConfiguration(18, 59, 1, TypedValue.COMPLEX_UNIT_SP);
        card.addView(time, new LinearLayout.LayoutParams(-1, ui.dp(compact ? 62 : 84)));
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
        tile.setGravity(Gravity.CENTER);
        tile.setMaxLines(2);
        tile.setEllipsize(TextUtils.TruncateAt.END);
        tile.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(3));
        tile.setBackground(ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 11));
        tile.setCompoundDrawablesRelative(null, ui.symbol(icon, 20), null, null);
        tile.setCompoundDrawablePadding(ui.dp(3));
        tile.setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, TypedValue.COMPLEX_UNIT_SP);
        tile.setOnClickListener(view -> open.run());
        return tile;
    }

    private View rowOfShortcuts(View... buttons) {
        LinearLayout row = ui.row();
        for (View button : buttons) {
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, ui.dp(compact ? 52 : 62), 1);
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
