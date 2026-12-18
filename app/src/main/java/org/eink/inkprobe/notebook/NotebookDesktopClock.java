package org.eink.inkprobe.notebook;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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
import org.eink.inkprobe.R;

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
    private NotebookSettings.LunarCalligraphy lunarCalligraphy;
    private LocalDate shownDate;
    private boolean use24Hour;
    private long shownMinute = Long.MIN_VALUE;
    private final String[] secondsText = new String[60];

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
        for (int i = 0; i < secondsText.length; i++) secondsText[i] = ":" + digits.format(i);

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

        boolean englishDates = "en".equals(locale.getLanguage());
        weekday = caption((landscape ? 17 : 19) + (englishDates ? 5 : 0));
        weekday.setTextColor(Color.BLACK);
        weekday.setTypeface(englishDates ? getResources().getFont(R.font.scriflow_chalk_dates)
            : Typeface.create("serif", Typeface.BOLD));
        details.addView(weekday, new LinearLayout.LayoutParams(-1, -2));
        monthDay = caption(13);
        details.addView(monthDay, new LinearLayout.LayoutParams(-1, -2));
        lunarDate = caption(16);
        lunarDate.setTextColor(Color.BLACK);
        LinearLayout.LayoutParams lunarLine = new LinearLayout.LayoutParams(-1, -2);
        lunarLine.topMargin = ui.dp(4);
        details.addView(lunarDate, lunarLine);
        lunarOccasions = caption(16);
        lunarOccasions.setTextColor(Color.BLACK);
        lunarOccasions.setSingleLine(false);
        lunarOccasions.setMaxLines(2);
        details.addView(lunarOccasions, new LinearLayout.LayoutParams(-1, -2));
        refreshTimePreference();
        refreshLunarCalligraphy();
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
        shownMinute = Long.MIN_VALUE;
        time.setTimeZone(TimeZone.getDefault());
        use24Hour = DateFormat.is24HourFormat(getContext());
        period.setVisibility(use24Hour ? GONE : VISIBLE);
    }

    void refreshLunarCalligraphy() {
        NotebookSettings.LunarCalligraphy style = NotebookSettings.lunarCalligraphy(getContext());
        if (style == lunarCalligraphy) return;
        Typeface font = getResources().getFont(style.font);
        lunarDate.setTypeface(font);
        lunarOccasions.setTypeface(font);
        lunarCalligraphy = style;
    }

    void setTime(long millis) {
        // Only the small seconds view changes on an ordinary tick. Use wall time
        // directly so a delayed callback never has to catch up missed seconds.
        readout.setSeconds(secondsText[(int) (Math.floorMod(millis, 60000L) / 1000)]);
        long minuteKey = Math.floorDiv(millis, 60000L);
        if (minuteKey == shownMinute) return;
        shownMinute = minuteKey;
        time.setTimeInMillis(millis);
        int hour = time.get(Calendar.HOUR);
        int minute = time.get(Calendar.MINUTE);
        dial.setHands(hour, minute);
        String marker = use24Hour ? "" : periods[time.get(Calendar.AM_PM)];
        if (!TextUtils.equals(marker, period.getText())) period.setText(marker);
        String hours = use24Hour ? digits.format(time.get(Calendar.HOUR_OF_DAY))
            : unpaddedHour.format(hour == 0 ? 12 : hour);
        readout.setReading(hours + ":" + digits.format(minute), marker);
    }

    void setDate(LocalDate date) {
        if (date.equals(shownDate)) return;
        shownDate = date;
        weekday.setText(date.getDayOfWeek().getDisplayName(TextStyle.FULL, locale));
        monthDay.setText(date.format(monthDayFormat));
        NotebookDesktopLunarCalendar.Day lunar = NotebookDesktopLunarCalendar.forDate(date);
        lunarDate.setText(lunar.lunarDate.isEmpty() ? "" : lunar.yearName + " " + lunar.lunarDate);
        lunarDate.setVisibility(lunar.lunarDate.isEmpty() ? GONE : VISIBLE);
        String occasions = lunar.occasions();
        lunarOccasions.setText(occasions);
        lunarOccasions.setVisibility(occasions.isEmpty() ? GONE : VISIBLE);
    }

    private final class Readout extends ViewGroup {
        private static final float SECONDS_SCALE = .60f;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String sampleDigits = digits.format(88);
        private final float preferredSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 32,
            getResources().getDisplayMetrics());
        private final Paint small = new Paint();
        private final View secondDigits;
        private float baseline, startX, secondsWidth, secondsOffset;
        private String hoursMinutes = "", seconds = "", marker = "";

        Readout() {
            super(ui.context);
            paint.setColor(Color.BLACK);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setFontFeatureSettings("tnum");
            small.set(paint);
            setWillNotDraw(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            secondDigits = new View(ui.context) {
                @Override protected void onDraw(Canvas canvas) {
                    canvas.drawText(seconds, secondsOffset, baseline, small);
                }
            };
            secondDigits.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(secondDigits);
        }

        void setSeconds(String value) {
            if (value.equals(seconds)) return;
            seconds = value;
            secondDigits.invalidate();
        }

        void setReading(String hoursMinutes, String marker) {
            if (hoursMinutes.equals(this.hoursMinutes) && marker.equals(this.marker)) return;
            if (paint.measureText(this.hoursMinutes) != paint.measureText(hoursMinutes)) requestLayout();
            this.hoursMinutes = hoursMinutes;
            this.marker = marker;
            invalidate();
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            int width = getMeasuredWidth(), height = getMeasuredHeight();
            small.setTextSize(preferredSize * SECONDS_SCALE);
            paint.setTextSize(preferredSize);
            float fullWidth = paint.measureText(sampleDigits + ":" + sampleDigits) + small.measureText(":" + sampleDigits);
            float fullHeight = paint.descent() - paint.ascent();
            float mainSize = preferredSize * Math.min(1f, Math.min(width / fullWidth, height / fullHeight));
            paint.setTextSize(mainSize);
            baseline = (height - paint.ascent() - paint.descent()) / 2;
            small.setTextSize(mainSize * SECONDS_SCALE);
            secondsWidth = small.measureText(":" + sampleDigits);
            secondDigits.measure(MeasureSpec.makeMeasureSpec((int) Math.ceil(secondsWidth) + 1, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            float mainWidth = paint.measureText(hoursMinutes);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            startX = landscape ? (getWidth() - mainWidth - secondsWidth) / 2
                : rtl ? getWidth() - mainWidth - secondsWidth : 0;
            float x = startX + mainWidth;
            int start = (int) x;
            secondsOffset = x - start;
            secondDigits.layout(start, 0, start + secondDigits.getMeasuredWidth(), getHeight());
            secondDigits.invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawText(hoursMinutes, startX, baseline, paint);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(TextView.class.getName());
            info.setText(hoursMinutes + seconds + (marker.isEmpty() ? "" : " " + marker));
        }
    }

    private final class Dial extends View {
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Picture numerals = NotebookDesktopArtwork.picture(ui.context, R.raw.scriflow_dial_numerals);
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
            if (numerals != null) {
                int artwork = canvas.save();
                canvas.translate(-60, -60);
                canvas.drawPicture(numerals);
                canvas.restoreToCount(artwork);
            }
            drawHand(canvas, hour * 30f + minute * .5f, 26, 3);
            drawHand(canvas, minute * 6f, 37, 2);
            pen.setStyle(Paint.Style.FILL);
            canvas.drawCircle(0, 0, 2.5f, pen);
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
}
