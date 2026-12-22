package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.icu.text.DateIntervalFormat;
import android.icu.util.DateInterval;
import android.icu.util.TimeZone;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.DateFormatSymbols;
import java.text.FieldPosition;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DecimalStyle;
import java.util.Locale;
import org.eink.inkprobe.R;

import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.ALL_DAY;
import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.NO_END;

/** A compact paper dialog for an all-day entry, a start time, or a same-day range. */
final class NotebookDesktopAgendaTimePicker {
    private static final int LAST_MINUTE = 24 * 60 - 1;

    interface OnTimeSelected {
        void onTimeSelected(int startMinute, int endMinute);
    }

    static String label(NotebookDesktopUi ui, int start, int end) {
        if (start == ALL_DAY) return ui.context.getString(R.string.desktop_agenda_all_day);
        Locale locale = ui.context.getResources().getConfiguration().getLocales().get(0);
        String skeleton = DateFormat.is24HourFormat(ui.context) ? "Hm" : "hm";
        if (end != NO_END) {
            DateIntervalFormat format = DateIntervalFormat.getInstance(skeleton, locale);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            return format.format(new DateInterval(start * 60_000L, end * 60_000L),
                new StringBuffer(), new FieldPosition(0)).toString();
        }
        return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            .withDecimalStyle(DecimalStyle.of(locale)).format(LocalTime.of(start / 60, start % 60));
    }

    static AlertDialog show(NotebookDesktopUi ui, int startMinute, int endMinute, OnTimeSelected callback) {
        return new Editor(ui, startMinute, endMinute).show(callback);
    }

    private static final class Editor {
        private final NotebookDesktopUi ui;
        private final LinearLayout form;
        private final NotebookButton start, end, mode;
        private final CheckBox hasEnd;
        private final NotebookDesktopClockFace clock;
        private final TimeWheels wheels;
        private final TextView error;
        private int from, to;
        private boolean editingEnd, usingClock = true;

        Editor(NotebookDesktopUi ui, int startMinute, int endMinute) {
            this.ui = ui;
            from = startMinute == ALL_DAY ? LocalTime.now().toSecondOfDay() / 60 : startMinute;
            to = endMinute;
            boolean is24Hour = DateFormat.is24HourFormat(ui.context);
            form = ui.column();
            form.setPadding(ui.dp(10), 0, ui.dp(10), 0);
            LinearLayout fields = ui.row(), startField = ui.column(), endField = ui.column();
            fields.addView(startField, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams endSpace = new LinearLayout.LayoutParams(0, -2, 1);
            endSpace.setMarginStart(ui.dp(8));
            fields.addView(endField, endSpace);
            form.addView(fields, new LinearLayout.LayoutParams(-1, -2));

            TextView heading = ui.text(ui.context.getString(R.string.desktop_agenda_time_start), 14);
            heading.setPaddingRelative(ui.dp(8), 0, 0, 0);
            startField.addView(heading, new LinearLayout.LayoutParams(-1, ui.dp(36)));
            hasEnd = new CheckBox(ui.context);
            NotebookUi.buttonFrame(hasEnd);
            hasEnd.setText(R.string.desktop_agenda_time_end);
            hasEnd.setTextSize(14);
            hasEnd.setTextColor(Color.BLACK);
            hasEnd.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
            hasEnd.setChecked(to != NO_END);
            endField.addView(hasEnd, new LinearLayout.LayoutParams(-1, ui.dp(36)));
            start = ui.action(R.string.desktop_agenda_time_start, null, () -> selectField(false));
            end = ui.action(R.string.desktop_agenda_time_end, null, () -> selectField(true));
            startField.addView(start, new LinearLayout.LayoutParams(-1, ui.dp(38)));
            endField.addView(end, new LinearLayout.LayoutParams(-1, ui.dp(38)));

            clock = new NotebookDesktopClockFace(ui, is24Hour, this::changed);
            form.addView(clock, new LinearLayout.LayoutParams(-1, -2));
            wheels = new TimeWheels(ui, is24Hour);
            int wheelsWidth = ui.dp(Math.min(is24Hour ? 205 : 265,
                ui.context.getResources().getConfiguration().screenWidthDp - 52));
            LinearLayout.LayoutParams wheelBox = new LinearLayout.LayoutParams(wheelsWidth, -2);
            wheelBox.gravity = Gravity.CENTER_HORIZONTAL;
            form.addView(wheels.row, wheelBox);
            wheels.row.setVisibility(View.GONE);
            mode = ui.action(R.string.desktop_agenda_use_wheels, null, this::switchMode);
            LinearLayout.LayoutParams modeBox = new LinearLayout.LayoutParams(-2, ui.dp(34));
            modeBox.gravity = Gravity.CENTER_HORIZONTAL;
            form.addView(mode, modeBox);

            error = ui.text(ui.context.getString(R.string.desktop_agenda_time_order), 13);
            error.setPaddingRelative(ui.dp(8), ui.dp(4), ui.dp(8), 0);
            error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            error.setVisibility(View.GONE);
            form.addView(error, new LinearLayout.LayoutParams(-1, -2));
            hasEnd.setOnCheckedChangeListener((button, checked) -> {
                finishWheelInput();
                if (checked && to == NO_END) to = Math.min(LAST_MINUTE, from + 30);
                editingEnd = checked;
                syncPicker();
            });
            wheels.onChange(() -> changed(wheels.minutes()));
            syncPicker();
        }

        AlertDialog show(OnTimeSelected callback) {
            ScrollView scroll = new ScrollView(ui.context);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scroll.addView(form, new ScrollView.LayoutParams(-1, -2));
            AlertDialog dialog = new AlertDialog.Builder(ui.context)
                .setTitle(R.string.desktop_agenda_set_time)
                .setView(scroll)
                .setNeutralButton(R.string.desktop_agenda_all_day,
                    (value, which) -> callback.onTimeSelected(ALL_DAY, NO_END))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
            Window window = dialog.getWindow();
            if (window != null) {
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                if (ui.context instanceof Activity) {
                    Window owner = ((Activity) ui.context).getWindow();
                    window.addFlags(owner.getAttributes().flags & WindowManager.LayoutParams.FLAG_FULLSCREEN);
                }
            }
            NotebookUi.show(dialog);
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
                window.setLayout(Math.min(ui.dp(410), ui.context.getResources().getDisplayMetrics().widthPixels - ui.dp(16)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                finishWheelInput();
                int endMinute = hasEnd.isChecked() ? to : NO_END;
                if (endMinute != NO_END && endMinute <= from) {
                    error.setVisibility(View.VISIBLE);
                    scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                    return;
                }
                callback.onTimeSelected(from, endMinute);
                dialog.dismiss();
            });
            return dialog;
        }

        private void selectField(boolean selectEnd) {
            finishWheelInput();
            editingEnd = selectEnd;
            syncPicker();
        }

        private void switchMode() {
            finishWheelInput();
            usingClock = !usingClock;
            clock.setVisibility(usingClock ? View.VISIBLE : View.GONE);
            wheels.row.setVisibility(usingClock ? View.GONE : View.VISIBLE);
            mode.setText(usingClock ? R.string.desktop_agenda_use_wheels : R.string.desktop_agenda_use_clock);
            syncPicker();
        }

        private void syncPicker() {
            int value = editingEnd ? to : from;
            clock.setTime(value);
            wheels.setMinutes(value);
            wheels.setGroup(ui, editingEnd ? R.string.desktop_agenda_time_end : R.string.desktop_agenda_time_start);
            error.setVisibility(View.GONE);
            updateFields();
        }

        private void changed(int minute) {
            if (editingEnd) to = minute;
            else from = minute;
            error.setVisibility(View.GONE);
            updateFields();
        }

        private void finishWheelInput() {
            if (usingClock) return;
            wheels.finishInput();
            changed(wheels.minutes());
        }

        private void updateFields() {
            field(start, R.string.desktop_agenda_time_start, from, !editingEnd);
            field(end, R.string.desktop_agenda_time_end, hasEnd.isChecked() ? to : NO_END, editingEnd);
            end.setEnabled(hasEnd.isChecked());
        }

        private void field(NotebookButton button, int name, int value, boolean selected) {
            String time = value == NO_END ? "–" : label(ui, value, NO_END);
            button.setText(time);
            button.setContentDescription(ui.context.getString(name) + ", " + time);
            button.setSelected(selected);
            GradientDrawable border = ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 9);
            if (selected) border.setStroke(ui.dp(2), NotebookDesktopUi.RULE);
            button.setBackground(border);
        }
    }

    private static final class TimeWheels {
        final LinearLayout row;
        private final NumberPicker hour, minute, halfDay;

        TimeWheels(NotebookDesktopUi ui, boolean is24Hour) {
            Locale locale = ui.context.getResources().getConfiguration().getLocales().get(0);
            row = ui.row();
            row.setFocusableInTouchMode(true);
            hour = wheel(ui, is24Hour ? 0 : 1, is24Hour ? 23 : 12, true);
            minute = wheel(ui, 0, 59, true);
            minute.setFormatter(number -> String.format(locale, "%02d", number));
            int height = ui.dp(138);
            row.addView(hour, new LinearLayout.LayoutParams(0, height, 1));
            TextView colon = ui.text(":", 18);
            colon.setGravity(Gravity.CENTER);
            colon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(colon);
            row.addView(minute, new LinearLayout.LayoutParams(0, height, 1));
            if (is24Hour) halfDay = null;
            else {
                halfDay = wheel(ui, 0, 1, false);
                halfDay.setDisplayedValues(DateFormatSymbols.getInstance(locale).getAmPmStrings());
                row.addView(halfDay, new LinearLayout.LayoutParams(0, height, 1.1f));
            }
        }

        void finishInput() {
            View focused = row.findFocus();
            if (!(focused instanceof EditText)) return;
            NotebookFloatingKeyboard.hide(focused);
            row.requestFocus();
        }

        void setGroup(NotebookDesktopUi ui, int label) {
            String group = ui.context.getString(label);
            hour.setContentDescription(ui.context.getString(R.string.desktop_agenda_time_hour, group));
            minute.setContentDescription(ui.context.getString(R.string.desktop_agenda_time_minute, group));
            if (halfDay != null)
                halfDay.setContentDescription(ui.context.getString(R.string.desktop_agenda_time_am_pm, group));
        }

        void setMinutes(int value) {
            int rawHour = value / 60;
            if (halfDay == null) hour.setValue(rawHour);
            else {
                hour.setValue((rawHour + 11) % 12 + 1);
                halfDay.setValue(rawHour / 12);
            }
            minute.setValue(value % 60);
        }

        int minutes() {
            int rawHour = hour.getValue();
            if (halfDay != null) rawHour = rawHour % 12 + halfDay.getValue() * 12;
            return rawHour * 60 + minute.getValue();
        }

        void onChange(Runnable changed) {
            NumberPicker.OnValueChangeListener listener = (picker, oldValue, newValue) -> changed.run();
            hour.setOnValueChangedListener(listener);
            minute.setOnValueChangedListener(listener);
            if (halfDay != null) halfDay.setOnValueChangedListener(listener);
        }

        private static NumberPicker wheel(NotebookDesktopUi ui, int min, int max, boolean editable) {
            NumberPicker picker = new NumberPicker(ui.context);
            picker.setMinValue(min);
            picker.setMaxValue(max);
            picker.setTextColor(Color.BLACK);
            picker.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18,
                ui.context.getResources().getDisplayMetrics()));
            picker.setVerticalFadingEdgeEnabled(false);
            if (!editable) picker.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            for (int child = 0; child < picker.getChildCount(); child++) {
                if (!(picker.getChildAt(child) instanceof EditText)) continue;
                EditText input = (EditText) picker.getChildAt(child);
                input.setShowSoftInputOnFocus(false);
                if (editable) {
                    Runnable edit = () -> {
                        input.setVisibility(View.VISIBLE);
                        input.requestFocus();
                        input.post(() -> NotebookFloatingKeyboard.show(input));
                    };
                    picker.setOnClickListener(view -> edit.run());
                    picker.setOnLongClickListener(view -> { edit.run(); return true; });
                    input.setOnClickListener(view -> edit.run());
                } else input.setCursorVisible(false);
            }
            return picker;
        }
    }

    private NotebookDesktopAgendaTimePicker() { }
}
