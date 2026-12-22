package org.eink.inkprobe.notebook;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.DateFormatSymbols;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.function.IntConsumer;
import org.eink.inkprobe.R;

/** Analog picker with white surfaces and outlines that remain visible on e-ink. */
final class NotebookDesktopClockFace extends LinearLayout {
    private final NotebookDesktopUi ui;
    private final boolean twentyFourHour;
    private final IntConsumer changed;
    private final NumberFormat number, twoDigits;
    private final NotebookButton hour, minute, am, pm;
    private final Dial dial;
    private int time;
    private boolean choosingMinute;

    NotebookDesktopClockFace(NotebookDesktopUi ui, boolean twentyFourHour, IntConsumer changed) {
        super(ui.context);
        this.ui = ui;
        this.twentyFourHour = twentyFourHour;
        this.changed = changed;
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        number = NumberFormat.getIntegerInstance(locale);
        number.setGroupingUsed(false);
        twoDigits = (NumberFormat) number.clone();
        twoDigits.setMinimumIntegerDigits(2);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setBackgroundColor(Color.WHITE);

        LinearLayout readout = ui.row();
        readout.setGravity(Gravity.CENTER);
        readout.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        hour = button(29, () -> chooseMinute(false));
        minute = button(29, () -> chooseMinute(true));
        LinearLayout period = ui.row();
        if (twentyFourHour) {
            am = pm = null;
        } else {
            String[] periods = DateFormatSymbols.getInstance(locale).getAmPmStrings();
            am = button(14, () -> selectPeriod(0));
            am.setText(periods[0]);
            pm = button(14, () -> selectPeriod(1));
            pm.setText(periods[1]);
            period.setPadding(ui.dp(7), 0, ui.dp(7), 0);
            period.addView(am, new LayoutParams(ui.dp(44), ui.dp(34)));
            period.addView(pm, new LayoutParams(ui.dp(44), ui.dp(34)));
        }
        String pattern = DateFormat.getBestDateTimePattern(locale, "hma");
        boolean periodFirst = pattern.startsWith("a");
        if (!twentyFourHour && periodFirst) readout.addView(period);
        int timeBox = ui.dp(54);
        readout.addView(hour, new LayoutParams(timeBox, timeBox));
        TextView colon = ui.text(":", 27);
        colon.setGravity(Gravity.CENTER);
        colon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        readout.addView(colon, new LayoutParams(ui.dp(14), timeBox));
        readout.addView(minute, new LayoutParams(timeBox, timeBox));
        if (!twentyFourHour && !periodFirst) readout.addView(period);
        addView(readout, new LayoutParams(-1, ui.dp(64)));

        dial = new Dial();
        LayoutParams face = new LayoutParams(-2, -2);
        face.bottomMargin = ui.dp(8);
        addView(dial, face);
        dial.updateLabels();
        setTime(0);
    }

    private NotebookButton button(int size, Runnable action) {
        NotebookButton button = new NotebookButton(ui.context);
        button.setTextSize(size);
        button.setGravity(Gravity.CENTER);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    void setTime(int value) {
        time = value;
        int hours = value / 60;
        String hourText = twentyFourHour ? twoDigits.format(hours) : number.format((hours + 11) % 12 + 1);
        String minuteText = twoDigits.format(value % 60);
        hour.setText(hourText);
        minute.setText(minuteText);
        hour.setContentDescription(getResources().getString(R.string.desktop_agenda_clock_hours, hourText));
        minute.setContentDescription(getResources().getString(R.string.desktop_agenda_clock_minutes, minuteText));
        mark(hour, !choosingMinute, 50);
        mark(minute, choosingMinute, 50);
        if (am != null) {
            mark(am, value < 12 * 60, 4);
            mark(pm, value >= 12 * 60, 4);
        }
        dial.updateSelection();
    }

    private void mark(NotebookButton button, boolean selected, int corner) {
        button.setSelected(selected);
        android.graphics.drawable.GradientDrawable outline = ui.outlined(corner);
        if (selected) outline.setStroke(ui.dp(2), Color.BLACK);
        button.setBackground(new android.graphics.drawable.InsetDrawable(outline, ui.dp(1)));
    }

    private void chooseMinute(boolean value) {
        if (choosingMinute == value) return;
        choosingMinute = value;
        dial.updateLabels();
        setTime(time);
    }

    private void selectPeriod(int halfDay) {
        setTime(time % (12 * 60) + halfDay * 12 * 60);
        changed.accept(time);
    }

    private void select(int value) {
        if (choosingMinute) {
            setTime(time - time % 60 + value);
        } else {
            int hours = twentyFourHour ? value : value % 12 + time / (12 * 60) * 12;
            time = hours * 60 + time % 60;
            chooseMinute(true);
        }
        changed.accept(time);
    }

    private boolean doubleRing() { return twentyFourHour && !choosingMinute; }

    private int labelValue(int index) {
        if (choosingMinute) return index * 5;
        if (index == 0) return 12;
        if (index == 12) return 0;
        return index;
    }

    private final class Dial extends ViewGroup {
        private static final double TURN = 2 * Math.PI;
        private static final float OUTER = .395f, INNER = .254f;
        private final NotebookButton[] labels = new NotebookButton[24];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dial() {
            super(ui.context);
            setWillNotDraw(false);
            for (int i = 0; i < labels.length; i++) {
                int index = i;
                labels[i] = button(i < 12 ? 16 : 13, () -> select(labelValue(index)));
                labels[i].setBackground(new android.graphics.drawable.InsetDrawable(ui.outlined(50), ui.dp(2)));
                addView(labels[i]);
            }
        }

        void updateLabels() {
            for (int i = 0; i < labels.length; i++) {
                boolean visible = i < 12 || doubleRing();
                labels[i].setVisibility(visible ? VISIBLE : GONE);
                if (visible) labels[i].setText(choosingMinute || i == 12
                    ? twoDigits.format(labelValue(i)) : number.format(labelValue(i)));
            }
        }

        void updateSelection() {
            int selected = selectedValue();
            for (int i = 0; i < labels.length; i++) {
                if (labels[i].getVisibility() != VISIBLE) continue;
                boolean active = labelValue(i) == selected;
                if (labels[i].isSelected() != active) {
                    labels[i].setSelected(active);
                    android.graphics.drawable.GradientDrawable outline = ui.outlined(50);
                    if (active) outline.setStroke(ui.dp(2), Color.BLACK);
                    labels[i].setBackground(new android.graphics.drawable.InsetDrawable(outline, ui.dp(2)));
                }
            }
            invalidate();
        }

        private int selectedValue() {
            int hours = time / 60;
            return choosingMinute ? time % 60 : twentyFourHour ? hours : (hours + 11) % 12 + 1;
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int size = resolveSize(ui.dp(248), widthSpec);
            int hit = Math.max(1, Math.round(size * .14f));
            int box = MeasureSpec.makeMeasureSpec(hit, MeasureSpec.EXACTLY);
            for (View label : labels) if (label.getVisibility() == VISIBLE) label.measure(box, box);
            setMeasuredDimension(size, size);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            float center = getWidth() / 2f;
            for (int i = 0; i < labels.length; i++) {
                NotebookButton label = labels[i];
                if (label.getVisibility() != VISIBLE) continue;
                float radius = getWidth() * (i >= 12 ? INNER : OUTER);
                double angle = i * TURN / 12;
                int x = Math.round(center + (float) Math.sin(angle) * radius - label.getMeasuredWidth() / 2f);
                int y = Math.round(center - (float) Math.cos(angle) * radius - label.getMeasuredHeight() / 2f);
                label.layout(x, y, x + label.getMeasuredWidth(), y + label.getMeasuredHeight());
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            float size = getWidth(), center = size / 2f;
            float boundary = center - ui.dp(2);
            if (boundary <= 0) return;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(center, center, boundary, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(ui.dp(1));
            canvas.drawCircle(center, center, boundary, paint);

            int selected = selectedValue();
            boolean inner = doubleRing() && (selected == 0 || selected > 12);
            float radius = size * (inner ? INNER : OUTER);
            double angle = selected * TURN / (choosingMinute ? 60 : 12);
            float dx = (float) Math.sin(angle), dy = -(float) Math.cos(angle);
            boolean betweenNumbers = choosingMinute && selected % 5 != 0;
            float ring = size * (betweenNumbers ? .020f : inner ? .059f : .069f);
            canvas.drawLine(center, center, center + dx * (radius - ring), center + dy * (radius - ring), paint);
            if (betweenNumbers) canvas.drawCircle(center + dx * radius, center + dy * radius, ring, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(center, center, ui.dp(2), paint);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            return event.getActionMasked() == MotionEvent.ACTION_DOWN && valueAt(event) >= 0;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (valueAt(event) < 0) return false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_UP:
                    int value = valueAt(event);
                    if (value >= 0) {
                        performClick();
                        select(value);
                    }
                    return true;
                default:
                    return true;
            }
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }

        private int valueAt(MotionEvent event) {
            float center = getWidth() / 2f;
            float x = event.getX() - center, y = event.getY() - center;
            double distance = Math.hypot(x, y);
            if (distance < getWidth() * .16f || distance > center) return -1;
            int ticks = choosingMinute ? 60 : 12;
            int tick = Math.floorMod((int) Math.round(Math.atan2(x, -y) * ticks / TURN), ticks);
            if (choosingMinute) return tick;
            if (doubleRing() && distance < getWidth() * (INNER + OUTER) / 2f) return tick == 0 ? 0 : tick + 12;
            return tick == 0 ? 12 : tick;
        }
    }
}
