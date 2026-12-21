package org.eink.inkprobe.notebook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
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
    private final NotebookDesktopClock clockCard;
    private final LinearLayout landscapeDates;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable secondTick = this::tickClock;
    private List<NotebookCatalog.Entry> shownNotes = Collections.emptyList();
    private List<NotebookDesktopApps.Entry> shownApps = Collections.emptyList();
    private long ebookRevision = -1;
    private boolean showing, notesLoaded;
    private int generation;
    private final BroadcastReceiver dateChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            planner.dateChanged();
            clockCard.setDate(planner.today());
        }
    };

    NotebookDesktopDashboard(NotebookDesktopActivity host, NotebookDesktopApps apps, Bundle saved) {
        super(host);
        this.host = host;
        this.apps = apps;
        ui = new NotebookDesktopUi(host);
        Configuration size = getResources().getConfiguration();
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

        LinearLayout notes = titledCard(R.string.desktop_recent_notes, R.raw.scriflow_heading_recent_notes);
        noteRows = recentRows(notes);
        empty(noteRows, R.string.desktop_recent_notes_empty);
        LinearLayout books = titledCard(R.string.desktop_recent_ebooks, R.raw.scriflow_heading_recent_ebooks);
        ebookRows = recentRows(books);
        empty(ebookRows, R.string.desktop_recent_ebooks_empty);
        recentAppStrip = landscape ? new HorizontalScrollView(host) : new ScrollView(host);
        recentAppStrip.setPadding(ui.dp(3), ui.dp(4), ui.dp(3), ui.dp(4));
        recentAppStrip.setOverScrollMode(OVER_SCROLL_NEVER);
        recentAppIcons = landscape ? ui.row() : ui.column();
        recentAppStrip.addView(recentAppIcons, new FrameLayout.LayoutParams(landscape ? -2 : -1, landscape ? -1 : -2));
        recentAppStrip.setBackground(ui.surface(NotebookDesktopUi.PAPER, NotebookDesktopUi.RULE, 13));
        recentAppStrip.setAccessibilityPaneTitle(host.getString(R.string.desktop_recent_apps));
        recentAppStrip.setVisibility(GONE);

        clockCard = new NotebookDesktopClock(ui, size.getLocales().get(0), landscape);
        clockCard.setContentDescription(host.getString(R.string.desk_clock_open));
        clockCard.setOnClickListener(v -> host.startActivity(new Intent(host, NotebookDeskClockActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        if (landscape) {
            landscapeDates = addLandscape(notes, books);
        } else {
            landscapeDates = null;
            addPortrait(notes, books);
        }
        clockCard.setTime(System.currentTimeMillis());
        clockCard.setDate(planner.today());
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

    private LinearLayout addLandscape(View notes, View books) {
        int gap = ui.dp(layout.gap);
        LinearLayout dates = ui.row();
        addTile(dates, clockCard, false, 1);
        LinearLayout.LayoutParams calendar = new LinearLayout.LayoutParams(0, -1);
        calendar.setMarginStart(gap);
        dates.addView(planner.calendar, calendar);

        LinearLayout reading = ui.column();
        addTile(reading, books, true, 1);
        LinearLayout.LayoutParams apps = new LinearLayout.LayoutParams(-1, recentAppsHeight());
        apps.topMargin = gap;
        reading.addView(recentAppStrip, apps);
        LinearLayout documents = ui.row();
        addTile(documents, notes, false, 1);
        addTile(documents, reading, false, 1);
        LinearLayout information = ui.column();
        information.addView(dates, new LinearLayout.LayoutParams(-1, 0));
        addTile(information, documents, true, 1);

        LinearLayout main = ui.row();
        addTile(main, information, false, 1);
        addFixedTile(main, plannerColumn());
        LinearLayout.LayoutParams rail = new LinearLayout.LayoutParams(ui.dp(SHORTCUT_RAIL_WIDTH), -1);
        rail.setMarginStart(gap);
        main.addView(shortcuts(), rail);
        addView(main, new LinearLayout.LayoutParams(-1, -1));
        return dates;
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
        int calendarWidth, calendarHeight;
        if (layout.plannerColumn) {
            calendarWidth = Math.max(0, portraitCardWidth - ui.dp(layout.stickerWidth));
            int clockHeight = (int) (portraitCardHeight * PORTRAIT_CLOCK_WEIGHT
                / (PORTRAIT_CLOCK_WEIGHT + PORTRAIT_CALENDAR_WEIGHT + PORTRAIT_RECENTS_WEIGHT));
            calendarHeight = (int) ((portraitCardHeight - clockHeight) * PORTRAIT_CALENDAR_WEIGHT
                / (PORTRAIT_CALENDAR_WEIGHT + PORTRAIT_RECENTS_WEIGHT));
        } else {
            calendarWidth = portraitCardWidth - (int) (portraitCardWidth / (1 + PORTRAIT_CALENDAR_WIDTH_WEIGHT));
            calendarHeight = (int) (portraitCardHeight * PORTRAIT_DATE_ROW_WEIGHT
                / (PORTRAIT_DATE_ROW_WEIGHT + PORTRAIT_PLANNER_ROW_WEIGHT + PORTRAIT_RECENT_ROW_WEIGHT));
        }
        // The clock takes the width left over after the calendar. Only narrow windows shrink the calendar.
        int available = Math.max(0, width - horizontalPadding - 3 * gap
            - ui.dp(layout.stickerWidth) - ui.dp(SHORTCUT_RAIL_WIDTH));
        planner.calendar.getLayoutParams().width = Math.min(calendarWidth, Math.max(available / 2, available - ui.dp(88)));
        int dateHeightLimit = Math.max(0, height - getPaddingTop() - getPaddingBottom()
            - 2 * gap - recentAppsHeight() - ui.dp(86));
        landscapeDates.getLayoutParams().height = Math.min(calendarHeight, dateHeightLimit);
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
        host.deviceStatusButton().setClockListener(this::clockChanged);
        planner.show();
        clockCard.refreshTimePreference();
        clockCard.refreshLunarCalligraphy();
        clockCard.setDate(planner.today());
        tickClock();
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
        main.removeCallbacks(secondTick);
        ++generation;
        planner.hide();
        host.deviceStatusButton().setClockListener(null);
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
        // Take one snapshot instead of looking up preferences for every comparison.
        java.util.function.ToLongFunction<NotebookCatalog.Entry> lastOpened = session.recentTimes();
        List<NotebookCatalog.Entry> recent = session.entries().stream()
            .filter(entry -> entry.status == NotebookCatalog.ACTIVE && lastOpened.applyAsLong(entry) > 0)
            .sorted(Comparator.comparingLong(lastOpened).reversed())
            .limit(landscape ? recentLimit + 2 : recentLimit).collect(Collectors.toList());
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
        NotebookEbookTasks.run(ebooks::shelfBooks, (books, error) -> {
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

    private void clockChanged() {
        clockCard.refreshTimePreference();
        clockCard.setTime(System.currentTimeMillis());
        planner.dateChanged();
        clockCard.setDate(planner.today());
    }

    private void tickClock() {
        if (!showing) return;
        long now = System.currentTimeMillis();
        clockCard.setTime(now);
        main.postDelayed(secondTick, 1000 - Math.floorMod(now, 1000));
    }

    private LinearLayout recentRows(LinearLayout card) {
        ScrollView scroll = new ScrollView(host);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout rows = ui.column();
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        card.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return rows;
    }

    private LinearLayout titledCard(int title, int artwork) {
        LinearLayout card = ui.card();
        boolean tight = compact || !landscape;
        int verticalPadding = ui.dp(tight ? 8 : 12);
        card.setPadding(ui.dp(10), verticalPadding, ui.dp(10), verticalPadding);
        View heading = NotebookDesktopArtwork.heading(ui, title, artwork);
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
        if (landscape) row.setMaxLines(2);
        else row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setTextSize(14);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setCompoundDrawablesRelative(ui.symbol(icon, 20), null, null, null);
        row.setCompoundDrawablePadding(ui.dp(10));
        row.setOnClickListener(view -> open.run());
        row.setMinHeight(ui.dp(landscape && !compact ? 28 : 27));
        target.addView(row, new LinearLayout.LayoutParams(-1, landscape ? -2 : ui.dp(27)));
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

    private int recentAppsHeight() { return recentAppIconSize() + 2 * ui.dp(4); }

    private View shortcuts() {
        View library = shortcut(R.string.desktop_bookshelf, R.drawable.desktop_notes,
            () -> host.openTool(NotebookLibraryActivity.class));
        View papers = shortcut(R.string.desktop_alphaxiv, R.drawable.desktop_alphaxiv,
            () -> host.openTool(NotebookAlphaXivActivity.class));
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
        View[] buttons = {library, papers, books, browser, files, websites, chats, settings};
        if (landscape) return columnOfShortcuts(buttons);
        if (singlePortraitShortcutRow) return rowOfShortcuts(buttons);
        LinearLayout strip = ui.column();
        strip.addView(rowOfShortcuts(library, papers, books, browser));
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
