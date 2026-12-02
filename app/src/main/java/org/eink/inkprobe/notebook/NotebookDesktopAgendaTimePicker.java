package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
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
import android.widget.TextView;
import java.text.DateFormatSymbols;
import java.text.FieldPosition;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DecimalStyle;
import java.util.Locale;
import org.eink.inkprobe.R;

import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.ALL_DAY;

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
        if (end != ALL_DAY) {
            DateIntervalFormat format = DateIntervalFormat.getInstance(skeleton, locale);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            return format.format(new DateInterval(start * 60_000L, end * 60_000L),
                new StringBuffer(), new FieldPosition(0)).toString();
        }
        return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            .withDecimalStyle(DecimalStyle.of(locale)).format(LocalTime.of(start / 60, start % 60));
    }

    static AlertDialog show(NotebookDesktopUi ui, int startMinute, int endMinute, OnTimeSelected callback) {
        boolean is24Hour = DateFormat.is24HourFormat(ui.context);
        boolean hasEnd = endMinute != ALL_DAY;
        int first = startMinute == ALL_DAY ? LocalTime.now().toSecondOfDay() / 60 : startMinute;
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), 0);
        LinearLayout fields = ui.row();
        LinearLayout start = ui.column(), end = ui.column();
        fields.addView(start, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams endLayout = new LinearLayout.LayoutParams(0, -2, 1);
        endLayout.setMarginStart(ui.dp(10));
        fields.addView(end, endLayout);
        form.addView(fields, new LinearLayout.LayoutParams(-1, -2));

        TextView startTitle = ui.title(R.string.desktop_agenda_time_start);
        startTitle.setPaddingRelative(ui.dp(8), 0, 0, 0);
        start.addView(startTitle, new LinearLayout.LayoutParams(-1, ui.dp(44)));
        CheckBox hasEndControl = new CheckBox(ui.context);
        hasEndControl.setText(R.string.desktop_agenda_time_end);
        hasEndControl.setTextSize(16);
        hasEndControl.setTextColor(Color.BLACK);
        hasEndControl.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
        hasEndControl.setBackground(null);
        hasEndControl.setChecked(hasEnd);
        end.addView(hasEndControl, new LinearLayout.LayoutParams(-1, ui.dp(44)));

        TimeWheels startWheels = new TimeWheels(ui, is24Hour, R.string.desktop_agenda_time_start, first);
        TimeWheels endWheels = new TimeWheels(ui, is24Hour, R.string.desktop_agenda_time_end,
            hasEnd ? endMinute : suggestedEnd(first));
        start.addView(startWheels.row);
        end.addView(endWheels.row);
        endWheels.row.setVisibility(hasEnd ? View.VISIBLE : View.INVISIBLE);
        TextView error = ui.text(ui.context.getString(R.string.desktop_agenda_time_order), 13);
        error.setPaddingRelative(ui.dp(8), 0, ui.dp(8), ui.dp(4));
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        error.setVisibility(View.GONE);
        form.addView(error, new LinearLayout.LayoutParams(-1, -2));

        boolean[] endInitialized = {hasEnd};
        hasEndControl.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !endInitialized[0]) {
                endWheels.setMinutes(suggestedEnd(startWheels.minutes()));
                endInitialized[0] = true;
            }
            endWheels.row.setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
            error.setVisibility(View.GONE);
        });
        startWheels.onChange(() -> error.setVisibility(View.GONE));
        endWheels.onChange(() -> error.setVisibility(View.GONE));

        AlertDialog dialog = new AlertDialog.Builder(ui.context)
            .setTitle(R.string.desktop_agenda_set_time)
            .setView(form)
            .setNeutralButton(R.string.desktop_agenda_all_day, (value, which) -> callback.onTimeSelected(ALL_DAY, ALL_DAY))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .create();
        Window window = dialog.getWindow();
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            if (ui.context instanceof Activity) {
                Window owner = ((Activity) ui.context).getWindow();
                window.addFlags(owner.getAttributes().flags & WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }
        }
        NotebookUi.show(dialog);
        if (window != null) window.setLayout(Math.min(ui.dp(520),
            ui.context.getResources().getDisplayMetrics().widthPixels - ui.dp(24)), ViewGroup.LayoutParams.WRAP_CONTENT);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            int from = startWheels.minutes();
            int to = hasEndControl.isChecked() ? endWheels.minutes() : ALL_DAY;
            if (to != ALL_DAY && to <= from) {
                error.setVisibility(View.VISIBLE);
                return;
            }
            callback.onTimeSelected(from, to);
            dialog.dismiss();
        });
        return dialog;
    }

    private static int suggestedEnd(int start) {
        return Math.min(LAST_MINUTE, start + 30);
    }

    private static final class TimeWheels {
        final LinearLayout row;
        private final NumberPicker hour, minute, halfDay;

        TimeWheels(NotebookDesktopUi ui, boolean is24Hour, int label, int value) {
            Locale locale = ui.context.getResources().getConfiguration().getLocales().get(0);
            row = ui.row();
            String group = ui.context.getString(label);
            hour = wheel(ui, group, R.string.desktop_agenda_time_hour, is24Hour ? 0 : 1, is24Hour ? 23 : 12);
            minute = wheel(ui, group, R.string.desktop_agenda_time_minute, 0, 59);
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
                halfDay = wheel(ui, group, R.string.desktop_agenda_time_am_pm, 0, 1);
                halfDay.setDisplayedValues(DateFormatSymbols.getInstance(locale).getAmPmStrings());
                row.addView(halfDay, new LinearLayout.LayoutParams(0, height, 1.1f));
            }
            setMinutes(value);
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

        private static NumberPicker wheel(NotebookDesktopUi ui, String group, int label, int min, int max) {
            NumberPicker picker = new NumberPicker(ui.context);
            picker.setMinValue(min);
            picker.setMaxValue(max);
            picker.setTextColor(Color.BLACK);
            picker.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18,
                ui.context.getResources().getDisplayMetrics()));
            picker.setVerticalFadingEdgeEnabled(false);
            picker.setContentDescription(ui.context.getString(label, group));
            picker.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            for (int child = 0; child < picker.getChildCount(); child++) {
                if (picker.getChildAt(child) instanceof EditText) {
                    EditText input = (EditText) picker.getChildAt(child);
                    input.setShowSoftInputOnFocus(false);
                    input.setCursorVisible(false);
                }
            }
            return picker;
        }
    }

    private NotebookDesktopAgendaTimePicker() { }
}
