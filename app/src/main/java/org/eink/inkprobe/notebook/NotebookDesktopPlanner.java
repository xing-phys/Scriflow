package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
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
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import org.eink.inkprobe.R;

import org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.Item;

/** Calendar selection, daily agenda, and the checklist shown on Home. */
final class NotebookDesktopPlanner {
    private final NotebookDesktopActivity host;
    private final NotebookDesktopUi ui;
    private final NotebookDesktopPlannerStore store;
    private final boolean compact;
    private final Locale locale;
    private final DateTimeFormatter shortDate, fullDate;
    private final NumberFormat number;
    final LinearLayout calendar, agenda, tasks;
    private final LinearLayout days, agendaRows, taskRows;
    private final TextView monthTitle, agendaDate;
    private LocalDate today = LocalDate.now(), selected;

    NotebookDesktopPlanner(NotebookDesktopActivity host, NotebookDesktopUi ui, Bundle saved, boolean compact) {
        this.host = host;
        this.ui = ui;
        this.compact = compact;
        store = new NotebookDesktopPlannerStore(ui.context);
        locale = ui.context.getResources().getConfiguration().getLocales().get(0);
        shortDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale);
        fullDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale);
        number = NumberFormat.getIntegerInstance(locale);
        number.setGroupingUsed(false);
        selected = saved == null ? today : LocalDate.ofEpochDay(saved.getLong("desktop-day", today.toEpochDay()));

        calendar = card();
        calendar.setPaddingRelative(calendar.getPaddingStart(), ui.dp(compact ? 6 : 8),
            calendar.getPaddingEnd(), ui.dp(compact ? 6 : 8));
        LinearLayout calendarHeader = ui.row();
        monthTitle = ui.text("", 17);
        monthTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        monthTitle.setAccessibilityHeading(true);
        monthTitle.setSingleLine(true);
        monthTitle.setEllipsize(TextUtils.TruncateAt.END);
        int calendarHeaderHeight = ui.dp(compact ? 32 : 36);
        calendarHeader.addView(monthTitle, new LinearLayout.LayoutParams(0, calendarHeaderHeight, 1));
        calendarHeader.addView(ui.iconButton(NotebookIconDrawable.Icon.PREVIOUS, R.string.desktop_calendar_previous,
            () -> changeMonth(-1)), new LinearLayout.LayoutParams(calendarHeaderHeight, calendarHeaderHeight));
        calendarHeader.addView(ui.iconButton(NotebookIconDrawable.Icon.NEXT, R.string.desktop_calendar_next,
            () -> changeMonth(1)), new LinearLayout.LayoutParams(calendarHeaderHeight, calendarHeaderHeight));
        calendar.addView(calendarHeader);
        days = ui.column();
        calendar.addView(days, new LinearLayout.LayoutParams(-1, 0, 1));
        NotebookButton jumpToday = ui.action(R.string.desktop_calendar_today, null, () -> {
            selected = LocalDate.now();
            refresh();
        });
        jumpToday.setTextSize(12);
        LinearLayout.LayoutParams todayPosition = new LinearLayout.LayoutParams(-2, ui.dp(compact ? 27 : 30));
        todayPosition.gravity = Gravity.END;
        todayPosition.topMargin = ui.dp(3);
        calendar.addView(jumpToday, todayPosition);

        agenda = card();
        addHeading(agenda, R.string.desktop_agenda, R.string.desktop_add_agenda, () -> edit(null, selected));
        agendaDate = ui.text("", 13);
        agendaDate.setTextColor(NotebookDesktopUi.MUTED);
        agenda.addView(agendaDate, new LinearLayout.LayoutParams(-1, ui.dp(compact ? 18 : 23)));
        agendaRows = ui.column();
        agenda.addView(agendaRows);

        tasks = card();
        addHeading(tasks, R.string.desktop_todo, R.string.desktop_add_task, () -> edit(null, null));
        taskRows = ui.column();
        tasks.addView(taskRows);
        refresh();
    }

    void save(Bundle state) { state.putLong("desktop-day", selected.toEpochDay()); }

    LocalDate today() { return today; }

    void refresh() {
        LocalDate currentDay = LocalDate.now();
        if (selected.equals(today)) selected = currentDay;
        today = currentDay;
        List<Item> selectedItems = new ArrayList<>(), checklist = new ArrayList<>();
        Map<LocalDate, Integer> agendaDays = new HashMap<>();
        for (Item item : store.items()) {
            if (item.day == null) checklist.add(item);
            else {
                agendaDays.merge(item.day, 1, Integer::sum);
                if (selected.equals(item.day)) selectedItems.add(item);
            }
        }
        selectedItems.sort(Comparator.comparingInt(item -> item.minute));
        checklist.sort(Comparator.comparing(item -> item.done));
        drawCalendar(agendaDays);
        agendaDate.setText(shortDate.format(selected));
        populate(agendaRows, selectedItems, true);
        populate(taskRows, checklist, false);
    }

    private void addHeading(LinearLayout target, int title, int addLabel, Runnable add) {
        LinearLayout header = ui.row();
        int size = ui.dp(compact ? 30 : 36);
        header.addView(ui.title(title), new LinearLayout.LayoutParams(0, size, 1));
        header.addView(ui.iconButton(NotebookIconDrawable.Icon.PLUS, addLabel, add),
            new LinearLayout.LayoutParams(size, size));
        target.addView(header);
    }

    private LinearLayout card() {
        LinearLayout card = ui.card();
        if (compact) card.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        return card;
    }

    private void changeMonth(int by) {
        YearMonth month = YearMonth.from(selected).plusMonths(by);
        selected = month.atDay(Math.min(month.lengthOfMonth(), selected.getDayOfMonth()));
        refresh();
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
            label.setTextColor(NotebookDesktopUi.MUTED);
            headings.addView(label, daySize(compact ? 14 : 16));
        }
        days.addView(headings);

        int offset = Math.floorMod(month.atDay(1).getDayOfWeek().getValue() - first.getValue(), 7);
        int count = month.lengthOfMonth();
        for (int i = 0; i < offset + count; i += 7) {
            LinearLayout week = ui.row();
            for (int column = 0; column < 7; column++) {
                int day = i + column - offset + 1;
                LocalDate date = day < 1 || day > count ? null : month.atDay(day);
                week.addView(date == null ? new View(ui.context) : dayTile(date, agendaDays.getOrDefault(date, 0)),
                    daySize(-1));
            }
            LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, 0, 1);
            row.topMargin = ui.dp(1);
            days.addView(week, row);
        }
    }

    private View dayTile(LocalDate date, int agendaCount) {
        boolean chosen = selected.equals(date), current = today.equals(date);
        NotebookDesktopLunarCalendar.Day lunar = NotebookDesktopLunarCalendar.forDate(date);
        LinearLayout tile = ui.column();
        tile.setPadding(ui.dp(3), ui.dp(1), ui.dp(3), ui.dp(1));
        tile.setSelected(chosen);
        tile.setFocusable(true);
        tile.setBackground(ui.surface(chosen ? 0xffebebeb : Color.WHITE,
            chosen ? Color.BLACK : current ? 0xff888888 : Color.TRANSPARENT, 6));
        tile.setAccessibilityDelegate(DATE_BUTTON);

        LinearLayout heading = ui.row();
        TextView day = cellLabel(number.format(date.getDayOfMonth()), compact ? 16 : 18, true);
        heading.addView(day, new LinearLayout.LayoutParams(0, -1, 1));
        StringJoiner description = new StringJoiner(", ").add(fullDate.format(date));
        if (!lunar.lunarDate.isEmpty()) description.add("农历" + lunar.lunarDate);
        String occasions = lunar.occasions();
        if (!occasions.isEmpty()) description.add(occasions);
        if (agendaCount > 0) {
            String count = number.format(agendaCount);
            TextView badge = cellLabel(count, 10, true);
            badge.setTextColor(Color.WHITE);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(ui.surface(0xff454545, Color.TRANSPARENT, 8));
            heading.addView(badge, new LinearLayout.LayoutParams(ui.dp(9 + 5 * Math.min(3, count.length())), -1));
            description.add(ui.context.getResources().getQuantityString(R.plurals.desktop_calendar_agenda_count,
                agendaCount, count));
        }
        tile.addView(heading, new LinearLayout.LayoutParams(-1, 0, 1.3f));
        TextView lunarDay = cellLabel(lunar.dayLabel, compact ? 10 : 11, false);
        lunarDay.setTextColor(NotebookDesktopUi.MUTED);
        tile.addView(lunarDay, new LinearLayout.LayoutParams(-1, 0, 1));
        String cellOccasions = occasions.contains(" ") ? occasions.replace("节", "").replace(" · ", " ") : occasions;
        tile.addView(cellLabel(cellOccasions, compact ? 10 : 11, true), new LinearLayout.LayoutParams(-1, 0, 1));

        tile.setContentDescription(description.toString());
        tile.setOnClickListener(view -> {
            if (selected.equals(date)) return;
            selected = date;
            refresh();
        });
        return tile;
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

    private LinearLayout.LayoutParams daySize(int height) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, height < 0 ? height : ui.dp(height), 1);
        size.setMarginEnd(ui.dp(2));
        return size;
    }

    private void populate(LinearLayout target, List<Item> items, boolean scheduled) {
        target.removeAllViews();
        if (items.isEmpty()) {
            int label = scheduled ? R.string.desktop_agenda_empty : R.string.desktop_todo_empty;
            TextView empty = ui.text(ui.context.getString(label), 13);
            empty.setTextColor(NotebookDesktopUi.MUTED);
            target.addView(empty, new LinearLayout.LayoutParams(-1, ui.dp(44)));
            return;
        }
        int previewItems = compact ? 1 : 2;
        int rowHeight = ui.dp(compact ? 28 : 34);
        for (int i = 0; i < Math.min(previewItems, items.size()); i++)
            target.addView(itemRow(items.get(i), rowHeight, null, () -> {}));
        if (items.size() > previewItems) {
            NotebookButton more = ui.action(R.string.desktop_show_all, null, () -> showAll(items, scheduled));
            target.addView(more, new LinearLayout.LayoutParams(-2, ui.dp(compact ? 26 : 30)));
        }
    }

    private View itemRow(Item item, int height, Map<String, Boolean> dialogChecks, Runnable beforeEdit) {
        LinearLayout row = ui.row();
        String label = item.title.isEmpty() ? ui.context.getString(R.string.desktop_handwritten_entry) : item.title;
        TextView title = item.hasInk ? new NotebookDesktopInkPreview(ui, item.inkId, label) : ui.text(label, 14);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        View.OnClickListener open = view -> {
            beforeEdit.run();
            edit(item, item.day);
        };
        title.setOnClickListener(open);
        title.setFocusable(true);
        if (item.day == null) {
            CheckBox checked = new CheckBox(ui.context);
            checked.setPadding(0, 0, 0, 0);
            checked.setMinimumWidth(0);
            checked.setMinWidth(0);
            checked.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
            boolean initiallyDone = dialogChecks == null ? item.done : dialogChecks.getOrDefault(item.id, item.done);
            checked.setChecked(initiallyDone);
            markTask(title, checked, label, initiallyDone);
            checked.setOnClickListener(view -> {
                boolean done = checked.isChecked();
                try {
                    store.check(item, done);
                } catch (IOException failure) {
                    checked.setChecked(!done);
                    Toast.makeText(ui.context, R.string.desktop_planner_update_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (dialogChecks != null) dialogChecks.put(item.id, done);
                markTask(title, checked, label, done);
                refresh();
            });
            row.addView(checked, new LinearLayout.LayoutParams(ui.dp(34), height));
        } else {
            TextView when = ui.text(NotebookDesktopAgendaTimePicker.label(ui, item.minute, item.endMinute), 12);
            when.setTextColor(NotebookDesktopUi.MUTED);
            when.setPaddingRelative(0, 0, ui.dp(9), 0);
            when.setMaxWidth(ui.dp(compact ? 112 : 132));
            when.setMaxLines(2);
            when.setOnClickListener(open);
            row.addView(when, new LinearLayout.LayoutParams(-2, height));
        }
        row.addView(title, new LinearLayout.LayoutParams(0, height, 1));
        return row;
    }

    private void markTask(TextView title, CheckBox check, String label, boolean done) {
        title.setPaintFlags(done ? title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
            : title.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
        check.setContentDescription(ui.context.getString(
            done ? R.string.desktop_uncheck_task : R.string.desktop_check_task, label));
    }

    private void showAll(List<Item> items, boolean scheduled) {
        ListView rows = new ListView(ui.context);
        rows.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        AlertDialog dialog = new AlertDialog.Builder(ui.context)
            .setTitle(scheduled ? shortDate.format(selected) : ui.context.getString(R.string.desktop_todo))
            .setView(rows).setNegativeButton(android.R.string.cancel, null).create();
        Map<String, Boolean> dialogChecks = new HashMap<>();
        rows.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Item getItem(int position) { return items.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                return itemRow(getItem(position), ui.dp(52), dialogChecks, dialog::dismiss);
            }
        });
        NotebookUi.show(dialog);
    }

    private void edit(Item item, LocalDate day) {
        NotebookDesktopInkActivity.edit(host, item, day);
    }
}
