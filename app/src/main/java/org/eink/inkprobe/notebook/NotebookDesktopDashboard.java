package org.eink.inkprobe.notebook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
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
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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

/** The e-ink Home dashboard. */
final class NotebookDesktopDashboard extends LinearLayout {
    private static final float PORTRAIT_CLOCK_WEIGHT = .82f, PORTRAIT_CALENDAR_WEIGHT = 1.35f,
        PORTRAIT_RECENTS_WEIGHT = 1.10f;
    private static final float PORTRAIT_DATE_ROW_WEIGHT = 1.10f, PORTRAIT_PLANNER_ROW_WEIGHT = 1.4f,
        PORTRAIT_RECENT_ROW_WEIGHT = .72f, PORTRAIT_CALENDAR_WIDTH_WEIGHT = 1.4f;
    private static final int SHORTCUT_GAP = 8;
    private static final int SHORTCUT_RAIL_WIDTH = 76;

    private final NotebookDesktopActivity host;
    private final NotebookDesktopUi ui;
    private final NotebookDesktopApps apps;
    private final NotebookDesktopPlanner planner;
    private final NotebookSession session;
    private final NotebookEbookStore ebooks;
    private final LinearLayout noteRows, ebookRows, recentAppIcons;
    private final FrameLayout recentAppStrip;
    private final NotebookDesktopPlannerLayout layout;
    private final boolean landscape, compact, portraitCompact, singlePortraitShortcutRow;
    private final int recentLimit, portraitWidth, portraitHeightDifference;
    private final View clockCard;
    private final ScrollView landscapeDates;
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
        landscape = size.orientation == Configuration.ORIENTATION_LANDSCAPE;
        Point smallest = new Point(), largest = new Point();
        if (landscape) host.getWindowManager().getDefaultDisplay().getCurrentSizeRange(smallest, largest);
        portraitWidth = landscape ? smallest.x : ui.dp(size.screenWidthDp);
        portraitHeightDifference = largest.y - smallest.y;
        int portraitHeight = landscape ? largest.y : ui.dp(size.screenHeightDp);
        portraitCompact = portraitWidth < ui.dp(500) || portraitHeight < ui.dp(800);
        singlePortraitShortcutRow = portraitWidth >= ui.dp(660);
        compact = landscape ? size.screenHeightDp < 630 : portraitCompact;
        recentLimit = landscape ? (compact ? 5 : 6) : (compact ? 2 : 3);
        planner = new NotebookDesktopPlanner(host, ui, saved, portraitCompact);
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
        recentAppStrip = landscape ? new HorizontalScrollView(host) : new ScrollView(host);
        recentAppStrip.setBackground(ui.surface(NotebookDesktopUi.PAPER, NotebookDesktopUi.RULE, 13));
        recentAppStrip.setPadding(ui.dp(3), ui.dp(4), ui.dp(3), ui.dp(4));
        recentAppStrip.setOverScrollMode(OVER_SCROLL_NEVER);
        recentAppIcons = landscape ? ui.row() : ui.column();
        recentAppStrip.addView(recentAppIcons, new FrameLayout.LayoutParams(landscape ? -2 : -1, landscape ? -1 : -2));
        recentAppStrip.setAccessibilityPaneTitle(host.getString(R.string.desktop_recent_apps));
        recentAppStrip.setVisibility(GONE);

        clockCard = clock();
        if (landscape) {
            landscapeDates = addLandscape(notes, books);
        } else {
            landscapeDates = null;
            addPortrait(notes, books);
        }
        refreshTime();
        refreshClockDate();
    }

    private void addPortrait(View notes, View books) {
        LinearLayout recents = recentDocuments(notes, books);
        if (layout.plannerColumn) {
            LinearLayout information = ui.column();
            addTile(information, clockCard, true, PORTRAIT_CLOCK_WEIGHT);
            addTile(information, planner.calendar, true, PORTRAIT_CALENDAR_WEIGHT);
            addTile(information, recents, true, PORTRAIT_RECENTS_WEIGHT);
            LinearLayout main = ui.row();
            addTile(main, information, false, 1);
            addFixedTile(main, plannerColumn());
            addTile(this, main, true, 1);
        } else {
            LinearLayout dates = ui.row();
            addTile(dates, clockCard, false, 1);
            addTile(dates, planner.calendar, false, PORTRAIT_CALENDAR_WIDTH_WEIGHT);
            addTile(this, dates, true, PORTRAIT_DATE_ROW_WEIGHT);
            LinearLayout planners = ui.row();
            planners.setGravity(Gravity.CENTER);
            addFixedTile(planners, planner.agenda);
            addFixedTile(planners, planner.tasks);
            addTile(this, planners, true, PORTRAIT_PLANNER_ROW_WEIGHT);
            addTile(this, recents, true, PORTRAIT_RECENT_ROW_WEIGHT);
        }
        LinearLayout.LayoutParams shortcuts = new LinearLayout.LayoutParams(-1, -2);
        shortcuts.topMargin = ui.dp(layout.gap);
        addView(shortcuts(), shortcuts);
    }

    private ScrollView addLandscape(View notes, View books) {
        int gap = ui.dp(layout.gap);
        LinearLayout dates = ui.column();
        dates.addView(clockCard, new LinearLayout.LayoutParams(0, 0));
        LinearLayout.LayoutParams calendar = new LinearLayout.LayoutParams(-1, 0);
        calendar.topMargin = gap;
        dates.addView(planner.calendar, calendar);
        LinearLayout.LayoutParams apps = new LinearLayout.LayoutParams(-1, recentAppIconSize() + 2 * ui.dp(4));
        apps.topMargin = gap;
        dates.addView(recentAppStrip, apps);
        ScrollView dateColumn = new ScrollView(host);
        dateColumn.setOverScrollMode(OVER_SCROLL_NEVER);
        dateColumn.addView(dates, new ScrollView.LayoutParams(-1, -2));

        LinearLayout documents = ui.column();
        addTile(documents, notes, true, 1.1f);
        addTile(documents, books, true, 1);
        LinearLayout main = ui.row();
        main.addView(dateColumn, new LinearLayout.LayoutParams(0, -1));
        addTile(main, documents, false, 1);
        addFixedTile(main, plannerColumn());
        LinearLayout.LayoutParams rail = new LinearLayout.LayoutParams(ui.dp(SHORTCUT_RAIL_WIDTH), -1);
        rail.setMarginStart(gap);
        main.addView(shortcuts(), rail);
        addView(main, new LinearLayout.LayoutParams(-1, -1));
        return dateColumn;
    }

    private LinearLayout plannerColumn() {
        LinearLayout planners = ui.column();
        addTile(planners, planner.agenda, true, 1.1f);
        addTile(planners, planner.tasks, true, 1);
        return planners;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        if (landscape) sizeLandscapeDates(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
        super.onMeasure(widthSpec, heightSpec);
    }

    private void sizeLandscapeDates(int width, int height) {
        int gap = ui.dp(layout.gap);
        int horizontalPadding = getPaddingLeft() + getPaddingRight();
        int portraitShortcutHeight = shortcutHeight(portraitCompact);
        if (!singlePortraitShortcutRow) portraitShortcutHeight = 2 * portraitShortcutHeight + ui.dp(SHORTCUT_GAP);
        // Offset the measured dashboard height by the change in usable display height on rotation.
        int portraitCardHeight = Math.max(0, height + portraitHeightDifference - getPaddingTop()
            - getPaddingBottom() - portraitShortcutHeight - 3 * gap);
        int portraitCardWidth = Math.max(0, portraitWidth - horizontalPadding - gap);
        int clockWidth, calendarWidth, clockHeight, calendarHeight;
        if (layout.plannerColumn) {
            clockWidth = calendarWidth = Math.max(0, portraitCardWidth - ui.dp(layout.stickerWidth));
            clockHeight = (int) (portraitCardHeight * PORTRAIT_CLOCK_WEIGHT
                / (PORTRAIT_CLOCK_WEIGHT + PORTRAIT_CALENDAR_WEIGHT + PORTRAIT_RECENTS_WEIGHT));
            calendarHeight = (int) ((portraitCardHeight - clockHeight) * PORTRAIT_CALENDAR_WEIGHT
                / (PORTRAIT_CALENDAR_WEIGHT + PORTRAIT_RECENTS_WEIGHT));
        } else {
            clockWidth = (int) (portraitCardWidth / (1 + PORTRAIT_CALENDAR_WIDTH_WEIGHT));
            calendarWidth = portraitCardWidth - clockWidth;
            clockHeight = calendarHeight = (int) (portraitCardHeight * PORTRAIT_DATE_ROW_WEIGHT
                / (PORTRAIT_DATE_ROW_WEIGHT + PORTRAIT_PLANNER_ROW_WEIGHT + PORTRAIT_RECENT_ROW_WEIGHT));
        }
        // Keep both the date cards and document list usable when the window is too narrow.
        int available = Math.max(0, width - horizontalPadding - 3 * gap
            - ui.dp(layout.stickerWidth) - ui.dp(SHORTCUT_RAIL_WIDTH));
        int dateWidth = Math.min(Math.max(clockWidth, calendarWidth), Math.max(available / 2, available - ui.dp(96)));
        landscapeDates.getLayoutParams().width = dateWidth;
        clockCard.getLayoutParams().width = Math.min(clockWidth, dateWidth);
        clockCard.getLayoutParams().height = clockHeight;
        planner.calendar.getLayoutParams().height = calendarHeight;
    }

    boolean scrollsRecentAppsAt(float x, float y) {
        if (!landscape || !recentAppStrip.isShown()
                || !(recentAppStrip.canScrollHorizontally(-1) || recentAppStrip.canScrollHorizontally(1))) return false;
        Rect bounds = new Rect();
        if (!recentAppStrip.getGlobalVisibleRect(bounds)) return false;
        int[] location = new int[2];
        recentAppStrip.getRootView().getLocationOnScreen(location);
        bounds.offset(location[0], location[1]);
        return bounds.contains((int) x, (int) y);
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
        int verticalPadding = ui.dp(tight ? 8 : 12);
        card.setPadding(ui.dp(10), verticalPadding, ui.dp(10), verticalPadding);
        TextView heading = ui.title(title);
        if (landscape) {
            heading.setMaxLines(2);
            heading.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, TypedValue.COMPLEX_UNIT_SP);
        }
        card.addView(heading, new LinearLayout.LayoutParams(-1, ui.dp(tight ? 25 : 28)));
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
        recentAppIcons.removeAllViews();
        recentAppStrip.setVisibility(recent.isEmpty() ? GONE : VISIBLE);
        int size = recentAppIconSize();
        for (NotebookDesktopApps.Entry app : recent) {
            ImageView icon = new ImageView(host);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int padding = ui.dp(5);
            icon.setPadding(padding, padding, padding, padding);
            apps.bindIcon(icon, app);
            icon.setContentDescription(app.title);
            icon.setFocusable(true);
            icon.setOnClickListener(view -> apps.open(app));
            recentAppIcons.addView(icon, new LinearLayout.LayoutParams(landscape ? size : -1, size));
        }
        recentAppStrip.scrollTo(0, 0);
    }

    private int recentAppIconSize() { return ui.dp(compact ? 42 : 46); }

    private View clock() {
        LinearLayout card = ui.card();
        card.setGravity(Gravity.CENTER_VERTICAL);
        clockTime = ui.text("", 56);
        clockTime.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clockTime.setMaxLines(1);
        clockTime.setAutoSizeTextTypeUniformWithConfiguration(18, 59, 1, TypedValue.COMPLEX_UNIT_SP);
        card.addView(clockTime, new LinearLayout.LayoutParams(-1, ui.dp(portraitCompact ? 62 : 84)));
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
        View[] buttons = {library, newNote, books, browser, files, websites, chats, settings};
        if (landscape) return columnOfShortcuts(buttons);
        if (singlePortraitShortcutRow) return rowOfShortcuts(buttons);
        LinearLayout strip = ui.column();
        strip.addView(rowOfShortcuts(library, newNote, books, browser));
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.topMargin = ui.dp(SHORTCUT_GAP);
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
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, shortcutHeight(compact), 1);
            if (row.getChildCount() != 0) cell.setMarginStart(ui.dp(SHORTCUT_GAP));
            row.addView(button, cell);
        }
        return row;
    }

    private View columnOfShortcuts(View[] buttons) {
        ScrollView rail = new ScrollView(host);
        rail.setFillViewport(true);
        rail.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout strip = ui.column();
        for (View button : buttons) {
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(-1, shortcutHeight(compact), 1);
            if (strip.getChildCount() != 0) cell.topMargin = ui.dp(SHORTCUT_GAP);
            strip.addView(button, cell);
        }
        rail.addView(strip, new ScrollView.LayoutParams(-1, -2));
        return rail;
    }

    private int shortcutHeight(boolean tight) { return ui.dp(tight ? 58 : 66); }

    private LinearLayout recentDocuments(View notes, View books) {
        LinearLayout recents = ui.row();
        boolean stacked = layout.plannerColumn;
        LinearLayout documents = stacked ? ui.column() : ui.row();
        addTile(documents, notes, stacked, 1);
        addTile(documents, books, stacked, 1);
        addTile(recents, documents, false, 1);
        LinearLayout.LayoutParams rail = new LinearLayout.LayoutParams(ui.dp(compact ? 48 : 54), -1);
        rail.setMarginStart(ui.dp(layout.gap));
        recents.addView(recentAppStrip, rail);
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
