package org.eink.inkprobe.notebook;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.DateFormatSymbols;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/** A two-hand dial and a seconds readout with separate redraws. */
final class NotebookDesktopClock extends LinearLayout {
    private final NotebookDesktopUi ui;
    private final boolean landscape;
    private final Locale locale;
    private final DateTimeFormatter monthDayFormat;
    private final String[] periods;
    private final Calendar time = Calendar.getInstance();
    private final NumberFormat digits, unpaddedHour;
    private final Dial dial;
    private final Readout readout;
    private final TextView period, weekday, monthDay, lunarDate, lunarOccasions;
    private LocalDate shownDate;
    private boolean use24Hour;

    NotebookDesktopClock(NotebookDesktopUi ui, Locale locale, boolean landscape) {
        super(ui.context);
        this.ui = ui;
        this.locale = locale;
        this.landscape = landscape;
        monthDayFormat = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale);
        periods = DateFormatSymbols.getInstance(locale).getAmPmStrings();
        digits = NumberFormat.getIntegerInstance(locale);
        digits.setGroupingUsed(false);
        unpaddedHour = (NumberFormat) digits.clone();
        digits.setMinimumIntegerDigits(2);

        setOrientation(landscape ? VERTICAL : HORIZONTAL);
        setGravity(landscape ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        setBackground(ui.surface(NotebookDesktopUi.PAPER, NotebookDesktopUi.RULE, 13));
        int horizontalPadding = ui.dp(landscape ? 12 : 16);
        setPaddingRelative(horizontalPadding, ui.dp(12), horizontalPadding, ui.dp(12));

        dial = new Dial();
        LinearLayout.LayoutParams dialPosition = new LinearLayout.LayoutParams(0, 0);
        if (landscape) dialPosition.bottomMargin = ui.dp(12);
        else dialPosition.setMarginEnd(ui.dp(12));
        addView(dial, dialPosition);

        LinearLayout details = ui.column();
        if (landscape) details.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(details, new LinearLayout.LayoutParams(landscape ? -1 : 0, -2, landscape ? 0 : 1));
        readout = new Readout();
        details.addView(readout, new LinearLayout.LayoutParams(-1, ui.dp(40)));

        period = caption(12);
        // The time includes the period when exposed to accessibility.
        period.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        details.addView(period, new LinearLayout.LayoutParams(-1, -2));

        View line = ui.rule();
        LinearLayout.LayoutParams underline = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(1));
        underline.topMargin = ui.dp(5);
        underline.bottomMargin = ui.dp(7);
        details.addView(line, underline);

        weekday = caption(landscape ? 17 : 19);
        weekday.setTextColor(Color.BLACK);
        weekday.setTypeface(Typeface.create("serif", Typeface.BOLD));
        details.addView(weekday, new LinearLayout.LayoutParams(-1, -2));
        monthDay = caption(13);
        details.addView(monthDay, new LinearLayout.LayoutParams(-1, -2));
        lunarDate = caption(13);
        LinearLayout.LayoutParams lunarLine = new LinearLayout.LayoutParams(-1, -2);
        lunarLine.topMargin = ui.dp(4);
        details.addView(lunarDate, lunarLine);
        lunarOccasions = caption(13);
        lunarOccasions.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        details.addView(lunarOccasions, new LinearLayout.LayoutParams(-1, -2));
        refreshTimePreference();
    }

    private TextView caption(int size) {
        TextView label = ui.text("", size);
        label.setTextColor(NotebookDesktopUi.MUTED);
        label.setGravity(landscape ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = Math.max(0, MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight());
        int height = Math.max(0, MeasureSpec.getSize(heightSpec) - getPaddingTop() - getPaddingBottom());
        int size = landscape
            ? Math.min(Math.min(ui.dp(110), width), Math.max(0, height - ui.dp(132)))
            : Math.min(Math.min(ui.dp(128), width * 48 / 100), height);
        dial.getLayoutParams().width = size;
        dial.getLayoutParams().height = size;
        super.onMeasure(widthSpec, heightSpec);
    }

    void refreshTimePreference() {
        time.setTimeZone(TimeZone.getDefault());
        use24Hour = DateFormat.is24HourFormat(getContext());
        period.setVisibility(use24Hour ? GONE : VISIBLE);
    }

    void setTime(long millis) {
        time.setTimeInMillis(millis);
        int hour = time.get(Calendar.HOUR);
        int minute = time.get(Calendar.MINUTE);
        dial.setHands(hour, minute);
        String marker = use24Hour ? "" : periods[time.get(Calendar.AM_PM)];
        if (!TextUtils.equals(marker, period.getText())) period.setText(marker);
        String hours = use24Hour ? digits.format(time.get(Calendar.HOUR_OF_DAY))
            : unpaddedHour.format(hour == 0 ? 12 : hour);
        readout.setReading(hours + ":" + digits.format(minute), ":" + digits.format(time.get(Calendar.SECOND)), marker);
    }

    void setDate(LocalDate date) {
        if (date.equals(shownDate)) return;
        shownDate = date;
        weekday.setText(date.getDayOfWeek().getDisplayName(TextStyle.FULL, locale));
        monthDay.setText(date.format(monthDayFormat));
        NotebookDesktopLunarCalendar.Day lunar = NotebookDesktopLunarCalendar.forDate(date);
        lunarDate.setText(lunar.lunarDate.isEmpty() ? "" : "农历" + lunar.lunarDate);
        lunarDate.setVisibility(lunar.lunarDate.isEmpty() ? GONE : VISIBLE);
        String occasions = lunar.occasions();
        lunarOccasions.setText(occasions);
        lunarOccasions.setVisibility(occasions.isEmpty() ? GONE : VISIBLE);
    }

    private final class Readout extends View {
        private static final float SECONDS_SCALE = .60f;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String sampleDigits = digits.format(88);
        private final float preferredSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 32,
            getResources().getDisplayMetrics());
        private float mainSize, baseline, secondsWidth;
        private String hoursMinutes = "", seconds = "", marker = "";

        Readout() {
            super(ui.context);
            paint.setColor(Color.BLACK);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setFontFeatureSettings("tnum");
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        void setReading(String hoursMinutes, String seconds, String marker) {
            if (hoursMinutes.equals(this.hoursMinutes) && seconds.equals(this.seconds) && marker.equals(this.marker)) return;
            this.hoursMinutes = hoursMinutes;
            this.seconds = seconds;
            this.marker = marker;
            invalidate();
        }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            paint.setTextSize(preferredSize * SECONDS_SCALE);
            float smallRun = paint.measureText(":" + sampleDigits);
            paint.setTextSize(preferredSize);
            float fullWidth = paint.measureText(sampleDigits + ":" + sampleDigits) + smallRun;
            float fullHeight = paint.descent() - paint.ascent();
            mainSize = preferredSize * Math.min(1f, Math.min(width / fullWidth, height / fullHeight));
            paint.setTextSize(mainSize);
            baseline = (height - paint.ascent() - paint.descent()) / 2;
            paint.setTextSize(mainSize * SECONDS_SCALE);
            secondsWidth = paint.measureText(":" + sampleDigits);
        }

        @Override protected void onDraw(Canvas canvas) {
            paint.setTextSize(mainSize);
            float mainWidth = paint.measureText(hoursMinutes);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float x = landscape ? (getWidth() - mainWidth - secondsWidth) / 2
                : rtl ? getWidth() - mainWidth - secondsWidth : 0;
            canvas.drawText(hoursMinutes, x, baseline, paint);
            paint.setTextSize(mainSize * SECONDS_SCALE);
            canvas.drawText(seconds, x + mainWidth, baseline, paint);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(TextView.class.getName());
            info.setText(hoursMinutes + seconds + (marker.isEmpty() ? "" : " " + marker));
        }
    }

    private final class Dial extends View {
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int hour = -1, minute = -1;

        Dial() {
            super(ui.context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            pen.setColor(Color.BLACK);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeJoin(Paint.Join.ROUND);
        }

        void setHands(int hour, int minute) {
            if (this.hour == hour && this.minute == minute) return;
            this.hour = hour;
            this.minute = minute;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (hour < 0) return;
            int saved = canvas.save();
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            float scale = Math.min(getWidth(), getHeight()) / 120f;
            canvas.scale(scale, scale);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(1.2f);
            canvas.drawCircle(0, 0, 58, pen);
            for (int tick = 0; tick < 60; tick++) {
                boolean hourTick = tick % 5 == 0;
                pen.setStrokeWidth(hourTick ? 1.35f : .75f);
                int mark = canvas.save();
                canvas.rotate(tick * 6);
                canvas.drawLine(0, -54, 0, hourTick ? -49 : -52, pen);
                canvas.restoreToCount(mark);
            }
            for (int number = 1; number <= 12; number++) {
                double angle = Math.toRadians(number * 30);
                drawNumeral(canvas, number, (float) Math.sin(angle) * 41, (float) -Math.cos(angle) * 41);
            }
            drawHand(canvas, hour * 30f + minute * .5f, 26, 3);
            drawHand(canvas, minute * 6f, 37, 2);
            pen.setStyle(Paint.Style.FILL);
            canvas.drawCircle(0, 0, 2.5f, pen);
            canvas.restoreToCount(saved);
        }

        private void drawNumeral(Canvas canvas, int number, float x, float y) {
            int saved = canvas.save();
            canvas.translate(x, y);
            canvas.scale(.42f, .42f);
            pen.setStrokeWidth(2.25f);
            if (number >= 10) {
                canvas.translate(-18, -15);
                canvas.drawPath(NUMERALS[1], pen);
                canvas.translate(16, 0);
            } else canvas.translate(-10, -15);
            canvas.drawPath(NUMERALS[number % 10], pen);
            canvas.restoreToCount(saved);
        }

        private void drawHand(Canvas canvas, float angle, int length, float width) {
            int saved = canvas.save();
            canvas.rotate(angle);
            pen.setStrokeWidth(width);
            canvas.drawLine(0, 3, 0, -length, pen);
            canvas.restoreToCount(saved);
        }
    }

    // Original pen strokes on a 20 × 30 grid, with round ends and irregular curves.
    private static final Path[] NUMERALS = createNumerals();

    private static Path[] createNumerals() {
        Path[] glyphs = new Path[10];
        for (int i = 0; i < glyphs.length; i++) glyphs[i] = new Path();

        glyphs[0].moveTo(11, 3);
        glyphs[0].cubicTo(5, 2, 2, 9, 2.5f, 18);
        glyphs[0].cubicTo(3, 25, 5.5f, 28, 10, 27);
        glyphs[0].cubicTo(16, 26, 18.5f, 19, 17.5f, 11);
        glyphs[0].cubicTo(17, 6, 14.5f, 2.5f, 11, 3);

        glyphs[1].moveTo(5, 9);
        glyphs[1].quadTo(8, 8, 12, 3.5f);
        glyphs[1].quadTo(11, 16, 11.5f, 27);
        glyphs[1].moveTo(5.5f, 27);
        glyphs[1].quadTo(11, 26, 17, 26.5f);

        glyphs[2].moveTo(3, 8);
        glyphs[2].cubicTo(6, 0, 18, 2, 17, 10);
        glyphs[2].cubicTo(16.5f, 15, 8, 21, 3, 26);
        glyphs[2].quadTo(8.5f, 26, 18, 26.5f);

        glyphs[3].moveTo(3, 5.5f);
        glyphs[3].cubicTo(10, 0, 19, 4, 15.5f, 10);
        glyphs[3].quadTo(13, 13.5f, 8, 14);
        glyphs[3].cubicTo(20, 12, 21, 28, 9, 27);
        glyphs[3].quadTo(5, 27, 2.5f, 24.5f);

        glyphs[4].moveTo(13, 3.5f);
        glyphs[4].quadTo(8, 11, 3, 19.5f);
        glyphs[4].quadTo(10, 20, 18.5f, 19);
        glyphs[4].moveTo(14, 9);
        glyphs[4].quadTo(13, 18, 13.5f, 27);

        glyphs[5].moveTo(17, 4);
        glyphs[5].lineTo(5.5f, 4.5f);
        glyphs[5].quadTo(4.5f, 9, 4, 14);
        glyphs[5].cubicTo(12, 10, 18, 13, 17, 21);
        glyphs[5].cubicTo(16, 27, 7, 29, 3, 24.5f);

        glyphs[6].moveTo(15, 4);
        glyphs[6].cubicTo(8, 3, 3, 11, 3, 19.5f);
        glyphs[6].cubicTo(3, 28, 13, 30, 16.5f, 22);
        glyphs[6].cubicTo(20, 14, 10, 10, 4, 16.5f);

        glyphs[7].moveTo(3, 5);
        glyphs[7].quadTo(10, 4, 18, 4);
        glyphs[7].quadTo(11, 14, 7.5f, 27);

        glyphs[8].moveTo(10, 14);
        glyphs[8].cubicTo(-3, 8, 9, -1, 15, 5);
        glyphs[8].cubicTo(20, 10, 14, 13, 10, 14);
        glyphs[8].cubicTo(-4, 20, 3, 29, 12, 27);
        glyphs[8].cubicTo(21, 25, 18, 17, 10, 14);

        glyphs[9].moveTo(16, 13);
        glyphs[9].cubicTo(11, 19, 1, 17, 3, 9);
        glyphs[9].cubicTo(5, 1, 16.5f, 1, 17, 10);
        glyphs[9].cubicTo(17.5f, 19, 14, 26, 6, 27);
        return glyphs;
    }
}
