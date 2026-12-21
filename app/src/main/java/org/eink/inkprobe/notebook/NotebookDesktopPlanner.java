package org.eink.inkprobe.notebook;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import org.eink.inkprobe.R;

import org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.Item;

/** Calendar selection, daily agenda, and the checklist shown on Home. */
final class NotebookDesktopPlanner {
    private static final int CALENDAR_RULE_PX = 1;
    private final NotebookDesktopActivity host;
    private final NotebookDesktopUi ui;
    private final NotebookDesktopPlannerStore store;
    private final boolean compact;
    private final Locale locale;
    private final DateTimeFormatter shortDate, fullDate;
    private final NumberFormat number;
    private final Typeface chalkDates;
    private final boolean chalkDayNumbers;
    final LinearLayout calendar, agenda, tasks;
    private final LinearLayout days;
    private final ItemList agendaRows, taskRows;
    private final TextView monthTitle, agendaDate;
    private LocalDate today = LocalDate.now(), selected;
    private LocalDate shownDay, shownToday;
    private NotebookSettings.LunarCalligraphy shownLunarStyle;
    private Typeface calendarLunarFont;
    private List<Item> items = Collections.emptyList(), shownItems;
    private Map<LocalDate, Integer> shownCounts = Collections.emptyMap();
    private final Set<String> pendingChecks = new HashSet<>();
    private long revision = -1;
    private boolean visible, loading, shown24Hour;

    NotebookDesktopPlanner(NotebookDesktopActivity host, NotebookDesktopUi ui, Bundle saved, boolean compact) {
        this.host = host;
        this.ui = ui;
        this.compact = compact;
        store = new NotebookDesktopPlannerStore(ui.context);
        locale = ui.context.getResources().getConfiguration().getLocales().get(0);
        shortDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale);
        fullDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale);
        number = NumberFormat.getIntegerInstance(locale);
        chalkDates = host.getResources().getFont(R.font.scriflow_chalk_dates);
        chalkDayNumbers = number.format(0).equals("0");
        number.setGroupingUsed(false);
        selected = saved == null ? today : LocalDate.ofEpochDay(saved.getLong("desktop-day", today.toEpochDay()));

        calendar = card();
        GradientDrawable calendarBorder = ui.surface(Color.WHITE, Color.TRANSPARENT, 13);
        calendarBorder.setStroke(CALENDAR_RULE_PX, Color.BLACK);
        calendar.setBackground(calendarBorder);
        int calendarInset = ui.dp(compact ? 6 : 8);
        calendar.setPaddingRelative(calendarInset, calendarInset, calendarInset, ui.dp(5));
        LinearLayout calendarHeader = ui.row();
        boolean englishDates = "en".equals(locale.getLanguage());
        monthTitle = ui.text("", englishDates ? 22 : 17);
        monthTitle.setTypeface(englishDates ? chalkDates : Typeface.DEFAULT_BOLD);
        monthTitle.setAccessibilityHeading(true);
        monthTitle.setSingleLine(true);
        monthTitle.setEllipsize(TextUtils.TruncateAt.END);
        int calendarHeaderHeight = ui.dp(compact ? 32 : 36);
        calendarHeader.addView(monthTitle, new LinearLayout.LayoutParams(0, calendarHeaderHeight, 1));
        NotebookButton jumpToday = ui.action(R.string.desktop_calendar_today, null, this::jumpToToday);
        jumpToday.setTypeface(chalkDates);
        jumpToday.setTextSize(18);
        jumpToday.setBackground(null);
        jumpToday.setPaddingRelative(ui.dp(5), 0, ui.dp(5), 0);
        LinearLayout.LayoutParams todayPosition = new LinearLayout.LayoutParams(-2, calendarHeaderHeight);
        todayPosition.setMarginEnd(ui.dp(5));
        calendarHeader.addView(jumpToday, todayPosition);
        addMonthArrow(calendarHeader, NotebookIconDrawable.Icon.PREVIOUS, R.string.desktop_calendar_previous, -1);
        addMonthArrow(calendarHeader, NotebookIconDrawable.Icon.NEXT, R.string.desktop_calendar_next, 1);
        calendar.addView(calendarHeader);
        days = ui.column();
        calendar.addView(days, new LinearLayout.LayoutParams(-1, 0, 1));

        agenda = card();
        addHeading(agenda, R.string.desktop_agenda, R.raw.scriflow_heading_agenda,
            R.string.desktop_add_agenda, () -> edit(null, selected));
        agendaDate = ui.text("", 13);
        agendaDate.setTextColor(NotebookDesktopUi.MUTED);
        agenda.addView(agendaDate, new LinearLayout.LayoutParams(-1, ui.dp(compact ? 18 : 23)));
        agendaRows = new ItemList(agenda, true);

        tasks = card();
        addHeading(tasks, R.string.desktop_todo, R.raw.scriflow_heading_todo,
            R.string.desktop_add_task, () -> edit(null, null));
        taskRows = new ItemList(tasks, false);
        showSelection();
    }

    void save(Bundle state) { state.putLong("desktop-day", selected.toEpochDay()); }

    LocalDate today() { return today; }

    private void jumpToToday() {
        selected = LocalDate.now();
        showSelection();
        agendaRows.revealMarker();
    }

    private void addMonthArrow(LinearLayout header, NotebookIconDrawable.Icon icon, int label, int direction) {
        NotebookIconButton button = ui.iconButton(icon, label, () -> changeMonth(direction));
        button.setCircleVisible(false);
        button.setTooltipText(ui.context.getString(label));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ui.dp(compact ? 22 : 25), ui.dp(compact ? 27 : 30));
        if (direction > 0) size.setMarginStart(ui.dp(4));
        header.addView(button, size);
    }

    void show() {
        visible = true;
        dateChanged();
        agendaRows.revealMarker();
    }

    void hide() { visible = false; }

    void dateChanged() {
        if (!visible) return;
        showSelection();
        revision = -1;
        loadItems();
    }

    private void loadItems() {
        if (!visible || loading || revision == NotebookDesktopPlannerStore.revision()) return;
        loading = true;
        NotebookDesktopPlannerStore.IO.execute(() -> {
            long snapshotRevision = NotebookDesktopPlannerStore.revision();
            List<Item> snapshot = store.items();
            host.runOnUiThread(() -> {
                loading = false;
                if (host.isDestroyed()) return;
                revision = snapshotRevision;
                items = snapshot;
                if (visible) showSelection();
                loadItems();
            });
        });
    }

    private void showSelection() {
        LocalDateTime now = LocalDateTime.now();
        LocalDate currentDay = now.toLocalDate();
        int minute = now.getHour() * 60 + now.getMinute();
        if (selected.equals(today)) selected = currentDay;
        today = currentDay;
        boolean selectedChanged = !selected.equals(shownDay), todayChanged = !today.equals(shownToday);
        NotebookSettings.LunarCalligraphy lunarStyle = NotebookSettings.calendarLunarCalligraphy(ui.context);
        boolean lunarStyleChanged = lunarStyle != shownLunarStyle;
        boolean use24Hour = DateFormat.is24HourFormat(ui.context);
        if (!selectedChanged && !todayChanged && !lunarStyleChanged && items == shownItems && shown24Hour == use24Hour) {
            if (selected.equals(today)) agendaRows.markTime(minute, false);
            return;
        }
        boolean timeFormatChanged = shown24Hour != use24Hour;
        shown24Hour = use24Hour;
        if (lunarStyleChanged) {
            calendarLunarFont = lunarStyle.font == 0 ? null : ui.context.getResources().getFont(lunarStyle.font);
            shownLunarStyle = lunarStyle;
        }
        List<Item> selectedItems = new ArrayList<>(), checklist = new ArrayList<>();
        Map<LocalDate, Integer> agendaDays = new HashMap<>();
        for (Item item : items) {
            if (item.day == null) checklist.add(item);
            else {
                agendaDays.merge(item.day, 1, Integer::sum);
                if (selected.equals(item.day)) selectedItems.add(item);
            }
        }
        selectedItems.sort(NotebookDesktopPlannerStore.displayOrder(true));
        checklist.sort(NotebookDesktopPlannerStore.displayOrder(false));
        if (selectedChanged || todayChanged || lunarStyleChanged || !agendaDays.equals(shownCounts)) drawCalendar(agendaDays);
        if (selectedChanged) agendaDate.setText(shortDate.format(selected));
        agendaRows.update(selectedItems, selectedChanged || todayChanged || timeFormatChanged,
            selected.equals(today) ? minute : -1);
        taskRows.update(checklist, false, -1);
        shownDay = selected;
        shownToday = today;
        shownItems = items;
        shownCounts = agendaDays;
    }

    private void addHeading(LinearLayout target, int title, int artwork, int addLabel, Runnable add) {
        LinearLayout header = ui.row();
        int size = ui.dp(compact ? 30 : 36);
        header.addView(NotebookDesktopArtwork.heading(ui, title, artwork),
            new LinearLayout.LayoutParams(0, ui.dp(compact ? 24 : 28), 1));
        header.addView(ui.iconButton(NotebookIconDrawable.Icon.PLUS, addLabel, add),
            new LinearLayout.LayoutParams(size, size));
        target.addView(header);
    }

    private LinearLayout card() {
        LinearLayout card = ui.card();
        int horizontal = ui.dp(NotebookDesktopPlannerLayout.CARD_PADDING);
        card.setPaddingRelative(horizontal, ui.dp(compact ? 7 : 9), horizontal, ui.dp(6));
        return card;
    }

    private void changeMonth(int by) {
        YearMonth month = YearMonth.from(selected).plusMonths(by);
        selected = month.atDay(Math.min(month.lengthOfMonth(), selected.getDayOfMonth()));
        showSelection();
    }

    private void drawCalendar(Map<LocalDate, Integer> agendaDays) {
        YearMonth month = YearMonth.from(selected);
        String pattern = DateFormat.getBestDateTimePattern(locale, "yMMMM");
        monthTitle.setText(month.format(DateTimeFormatter.ofPattern(pattern, locale)));
        days.removeAllViews();
        DayOfWeek first = WeekFields.of(locale).getFirstDayOfWeek();
        LinearLayout headings = ui.row();
        for (int i = 0; i < 7; i++) {
            TextView label = ui.text(first.plus(i).getDisplayName(TextStyle.NARROW_STANDALONE, locale), 11);
            label.setPaddingRelative(ui.dp(3), 0, 0, 0);
            headings.addView(label, daySize(compact ? 14 : 16, i));
        }
        days.addView(headings);

        LinearLayout grid = ui.column();
        grid.setBackgroundColor(Color.BLACK);
        days.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        int offset = Math.floorMod(month.atDay(1).getDayOfWeek().getValue() - first.getValue(), 7);
        int count = month.lengthOfMonth();
        for (int i = 0; i < offset + count; i += 7) {
            LinearLayout week = ui.row();
            for (int column = 0; column < 7; column++) {
                int day = i + column - offset + 1;
                LocalDate date = day < 1 || day > count ? null : month.atDay(day);
                View cell = date == null ? new View(ui.context) : dayTile(date, agendaDays.getOrDefault(date, 0));
                if (date == null) cell.setBackgroundColor(Color.WHITE);
                week.addView(cell, daySize(-1, column));
            }
            LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, 0, 1);
            if (i != 0) row.topMargin = CALENDAR_RULE_PX;
            grid.addView(week, row);
        }
    }

    private View dayTile(LocalDate date, int agendaCount) {
        boolean chosen = selected.equals(date), current = today.equals(date);
        NotebookDesktopLunarCalendar.Day lunar = NotebookDesktopLunarCalendar.forDate(date);
        LinearLayout tile = ui.row();
        tile.setGravity(Gravity.TOP);
        tile.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tile.setPadding(ui.dp(2), ui.dp(1), ui.dp(2), ui.dp(1));
        tile.setSelected(chosen);
        tile.setFocusable(true);
        if (chosen) {
            GradientDrawable outline = ui.surface(Color.WHITE, Color.TRANSPARENT, 0);
            outline.setStroke(Math.max(CALENDAR_RULE_PX + 1, ui.dp(1.5f)), Color.BLACK);
            tile.setBackground(outline);
        } else tile.setBackgroundColor(Color.WHITE);
        tile.setAccessibilityDelegate(DATE_BUTTON);

        FrameLayout civil = new FrameLayout(ui.context);
        tile.addView(civil, new LinearLayout.LayoutParams(0, -1, 1));
        int daySize = chalkDayNumbers ? (compact ? 18 : 22) : (compact ? 15 : 18);
        TextView day = cellLabel(number.format(date.getDayOfMonth()), daySize, !chalkDayNumbers);
        if (chalkDayNumbers) day.setTypeface(chalkDates);
        if (current) day.setPaintFlags(day.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        civil.addView(day, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.LEFT));
        StringJoiner description = new StringJoiner(", ").add(fullDate.format(date));
        String occasions = lunar.occasions();
        if (!occasions.isEmpty()) description.add(occasions);
        if (!lunar.lunarDate.isEmpty()) description.add("农历" + lunar.lunarDate);
        if (agendaCount > 0) {
            String count = number.format(agendaCount);
            TextView badge = cellLabel(count, 10, true);
            badge.setTextColor(Color.WHITE);
            badge.setGravity(Gravity.CENTER);
            badge.setMinWidth(ui.dp(13));
            badge.setPadding(ui.dp(2), 0, ui.dp(2), 0);
            badge.setBackground(ui.surface(Color.BLACK, Color.TRANSPARENT, 4));
            FrameLayout.LayoutParams countPosition = new FrameLayout.LayoutParams(-2, ui.dp(compact ? 12 : 14),
                Gravity.BOTTOM | Gravity.LEFT);
            countPosition.bottomMargin = ui.dp(1);
            civil.addView(badge, countPosition);
            description.add(ui.context.getResources().getQuantityString(R.plurals.desktop_calendar_agenda_count,
                agendaCount, count));
        }
        if (!occasions.isEmpty() || !lunar.dayLabel.isEmpty()) {
            LinearLayout dates = ui.column();
            addVerticalDate(dates, occasions, true);
            addVerticalDate(dates, lunar.dayLabel, false);
            tile.addView(dates, new LinearLayout.LayoutParams(ui.dp(compact ? 12 : 14), -1));
        }

        tile.setContentDescription(description.toString());
        tile.setOnClickListener(view -> {
            if (selected.equals(date)) return;
            selected = date;
            showSelection();
        });
        return tile;
    }

    private void addVerticalDate(LinearLayout dates, String text, boolean festival) {
        if (text.isEmpty()) return;
        StringBuilder vertical = new StringBuilder();
        int characters = 0;
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (Character.isWhitespace(character) || character == '·') continue;
            if (characters++ > 0) vertical.append('\n');
            vertical.append(character);
        }
        if (characters == 0) return;
        int size = compact ? 10 : 11;
        TextView label = ui.text(vertical, size);
        label.setGravity((festival ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL);
        if (calendarLunarFont != null) label.setTypeface(calendarLunarFont);
        else if (festival) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setIncludeFontPadding(false);
        label.setLineSpacing(0, calendarLunarFont == null ? .86f : .94f);
        label.setAutoSizeTextTypeUniformWithConfiguration(5, size, 1, TypedValue.COMPLEX_UNIT_SP);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        dates.addView(label, new LinearLayout.LayoutParams(-1, 0, characters));
    }

    private TextView cellLabel(CharSequence text, int size, boolean bold) {
        TextView label = ui.text(text, size);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        label.setIncludeFontPadding(false);
        label.setMaxLines(1);
        label.setAutoSizeTextTypeUniformWithConfiguration(6, size, 1, TypedValue.COMPLEX_UNIT_SP);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private static final View.AccessibilityDelegate DATE_BUTTON = new View.AccessibilityDelegate() {
        @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            info.setClassName("android.widget.Button");
        }
    };

    private LinearLayout.LayoutParams daySize(int height, int column) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, height < 0 ? height : ui.dp(height), 1);
        if (column < 6) size.setMarginEnd(CALENDAR_RULE_PX);
        return size;
    }

    private final class ItemList extends BaseAdapter {
        private final ListView view = new ListView(ui.context);
        private final boolean scheduled;
        private List<Item> items = Collections.emptyList();
        private NotebookAgendaMarker marker = NotebookAgendaMarker.NONE;

        ItemList(LinearLayout card, boolean scheduled) {
            this.scheduled = scheduled;
            FrameLayout space = new FrameLayout(ui.context);
            space.addView(view, new FrameLayout.LayoutParams(-1, -1));
            view.setItemsCanFocus(true);
            view.setCacheColorHint(Color.TRANSPARENT);
            view.setDivider(new ColorDrawable(NotebookDesktopUi.RULE));
            view.setDividerHeight(ui.dp(1));
            view.setOverScrollMode(View.OVER_SCROLL_NEVER);
            view.setAdapter(this);
            if (scheduled) view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (b - t != ob - ot && b > t) view.post(this::revealMarker);
            });

            int label = scheduled ? R.string.desktop_agenda_empty : R.string.desktop_todo_empty;
            TextView empty = ui.text(ui.context.getString(label), 13);
            empty.setTextColor(NotebookDesktopUi.MUTED);
            empty.setMinHeight(ui.dp(40));
            space.addView(empty, new FrameLayout.LayoutParams(-1, -2));
            view.setEmptyView(empty);
            card.addView(space, new LinearLayout.LayoutParams(-1, 0, 1));
        }

        void update(List<Item> next, boolean reset, int minute) {
            if (!reset && next.equals(items)) {
                if (scheduled) markTime(minute, false);
                return;
            }
            View firstRow = view.getChildAt(0);
            int first = reset ? 0 : view.getFirstVisiblePosition();
            int top = reset || firstRow == null ? 0 : firstRow.getTop();
            items = next;
            if (scheduled) {
                markTime(minute, true);
                if (marker.anchor() >= 0) return;
            } else notifyDataSetChanged();
            if (!items.isEmpty()) view.setSelectionFromTop(Math.min(first, items.size() - 1), top);
        }

        void markTime(int minute, boolean reset) {
            NotebookAgendaMarker next = NotebookAgendaMarker.at(minute, items, item -> item.minute, item -> item.endMinute);
            if (!reset && marker.sameAs(next)) return;
            marker = next;
            notifyDataSetChanged();
            revealMarker();
        }

        private int rowHeight(int position) {
            View row = getView(position, null, view);
            row.measure(View.MeasureSpec.makeMeasureSpec(view.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            return row.getMeasuredHeight();
        }

        void revealMarker() {
            int anchor = marker.anchor();
            if (anchor < 0 || items.isEmpty() || view.getHeight() == 0) return;
            int top = 0;
            if (anchor == items.size()) {
                // The last handwritten entry can be taller than the sticker.
                anchor--;
                top = view.getHeight() - rowHeight(anchor);
            } else if (anchor > 0) {
                // Include the preceding entry in full whenever both rows fit.
                int previous = rowHeight(anchor - 1) + view.getDividerHeight();
                if (previous + rowHeight(anchor) <= view.getHeight()) top = previous;
                else if (marker.gap >= 0) top = Math.min(previous, view.getHeight() / 4);
            }
            view.setSelectionFromTop(anchor, top);
        }

        @Override public int getCount() { return items.size(); }
        @Override public Item getItem(int position) { return items.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            ItemRow row = convertView instanceof ItemRow ? (ItemRow) convertView : new ItemRow(scheduled);
            row.bind(getItem(position), marker.active(position), marker.gap == position,
                marker.gap == items.size() && position == items.size() - 1);
            return row;
        }
    }

    private final class ItemRow extends LinearLayout {
        private final NotebookDesktopInkPreview title;
        private final CheckBox checked;
        private final TextView when, until;
        private final View rangeRule;
        private Item item;
        private final Paint markerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final FrameLayout contentBox;
        private final GradientDrawable outline;
        private boolean lineAbove, lineBelow;

        ItemRow(boolean scheduled) {
            super(ui.context);
            setPaddingRelative(0, ui.dp(3), 0, ui.dp(3));
            title = new NotebookDesktopInkPreview(ui);
            title.setOnClickListener(view -> edit(item, item.day));
            title.setFocusable(true);
            int checkWidth = ui.dp(NotebookDesktopPlannerLayout.CHECK_COLUMN);
            if (scheduled) {
                int inset = ui.dp(5);
                setPaddingRelative(0, inset, 0, inset);
                markerPaint.setColor(Color.BLACK);
                markerPaint.setStyle(Paint.Style.STROKE);
                markerPaint.setStrokeWidth(ui.dp(3));
                setOrientation(VERTICAL);
                checked = null;
                when = timeLabel();
                addView(when, new LinearLayout.LayoutParams(-1, -2));
                LinearLayout content = ui.row();
                FrameLayout margin = new FrameLayout(ui.context);
                View line = new View(ui.context);
                line.setBackgroundColor(NotebookDesktopUi.MUTED);
                FrameLayout.LayoutParams linePosition = new FrameLayout.LayoutParams(ui.dp(1), -1, Gravity.START);
                linePosition.setMarginStart(ui.dp(4));
                margin.addView(line, linePosition);
                rangeRule = margin;
                rangeRule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                content.addView(rangeRule, new LinearLayout.LayoutParams(ui.dp(15), -1));
                // One preview holds every line. Keep the times and range rule outside
                // its border and reserve the same space when the highlight moves.
                contentBox = new FrameLayout(ui.context);
                contentBox.setPadding(inset, inset, inset, inset);
                contentBox.addView(title, new FrameLayout.LayoutParams(-1, -2));
                outline = new GradientDrawable();
                outline.setColor(Color.TRANSPARENT);
                outline.setStroke(ui.dp(3), Color.BLACK);
                outline.setCornerRadius(ui.dp(7));
                content.addView(contentBox, new LinearLayout.LayoutParams(0, -2, 1));
                addView(content, new LinearLayout.LayoutParams(-1, -2));
                until = timeLabel();
                addView(until, new LinearLayout.LayoutParams(-1, -2));
            } else {
                when = until = null;
                contentBox = null;
                outline = null;
                rangeRule = null;
                setGravity(Gravity.TOP);
                checked = new CheckBox(ui.context);
                checked.setPadding(0, 0, 0, 0);
                checked.setMinimumWidth(0);
                checked.setMinWidth(0);
                checked.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
                checked.setOnClickListener(view -> toggleCheck());
                addView(checked, new LinearLayout.LayoutParams(checkWidth, ui.dp(NotebookDesktopPlannerLayout.LINE_HEIGHT)));
                addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            }
        }

        private TextView timeLabel() {
            TextView time = ui.text("", 12);
            time.setTextColor(NotebookDesktopUi.MUTED);
            time.setMaxLines(2);
            time.setEllipsize(TextUtils.TruncateAt.END);
            time.setOnClickListener(view -> edit(item, item.day));
            return time;
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (lineAbove || lineBelow) {
                float edge = markerPaint.getStrokeWidth() / 2;
                float y = lineAbove ? edge : getHeight() - edge;
                canvas.drawLine(0, y, getWidth(), y, markerPaint);
            }
        }

        void bind(Item next, boolean active, boolean above, boolean below) {
            item = next;
            if (contentBox != null) contentBox.setBackground(active ? outline : null);
            lineAbove = above;
            lineBelow = below;
            invalidate();
            String label = item.title.isEmpty() ? ui.context.getString(R.string.desktop_handwritten_entry) : item.title;
            title.bind(label, item.inkId, item.inkLines, item.done);
            if (when != null) {
                boolean range = item.endMinute != NotebookDesktopPlannerStore.NO_END;
                when.setText(NotebookDesktopAgendaTimePicker.label(ui, item.minute, NotebookDesktopPlannerStore.NO_END));
                rangeRule.setVisibility(range ? View.VISIBLE : View.GONE);
                until.setVisibility(range ? View.VISIBLE : View.GONE);
                if (range) until.setText(NotebookDesktopAgendaTimePicker.label(ui, item.endMinute, NotebookDesktopPlannerStore.NO_END));
            } else {
                checked.setChecked(item.done);
                checked.setEnabled(!pendingChecks.contains(item.id));
                checked.setContentDescription(ui.context.getString(
                    item.done ? R.string.desktop_uncheck_task : R.string.desktop_check_task, label));
            }
        }

        private void toggleCheck() {
            Item target = item;
            boolean done = checked.isChecked();
            pendingChecks.add(target.id);
            checked.setEnabled(false);
            NotebookDesktopPlannerStore.IO.execute(() -> {
                boolean saved = false;
                try { store.check(target, done); saved = true; }
                catch (IOException failure) { /* Restore the check box on the UI thread. */ }
                boolean accepted = saved;
                host.runOnUiThread(() -> {
                    pendingChecks.remove(target.id);
                    if (host.isDestroyed()) return;
                    if (target.id.equals(item.id)) {
                        if (!accepted) checked.setChecked(item.done);
                        checked.setEnabled(true);
                    }
                    if (!accepted) Toast.makeText(ui.context, R.string.desktop_planner_update_failed, Toast.LENGTH_SHORT).show();
                    loadItems();
                });
            });
        }
    }

    private void edit(Item item, LocalDate day) {
        NotebookDesktopInkActivity.edit(host, item, day);
    }
}
