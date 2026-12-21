package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.eink.inkprobe.R;

/** Keep the dial, date and lunar calendar static between changes of day or period. */
final class NotebookDeskClockView extends ViewGroup {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface digits = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface chalk, clockLunar, calendarLunar, festival;
    private final Picture mark, numerals;
    private String monthTitle, monthDay;
    private Typeface weekdayFace, monthFace;
    private final View reading;
    private NotebookDeskClock clock;
    private boolean wide;
    private float scale, offsetX, offsetY;
    private int x, y, radius, baseline;

    NotebookDeskClockView(Context context) {
        super(context);
        setBackgroundColor(Color.WHITE);
        setWillNotDraw(false);
        reading = new View(context) {
            @Override protected void onDraw(Canvas canvas) { drawReading(canvas); }
        };
        addView(reading);
        mark = NotebookDesktopArtwork.picture(context, R.raw.scriflow_wordmark);
        numerals = NotebookDesktopArtwork.picture(context, R.raw.scriflow_dial_numerals);
        chalk = getResources().getFont(R.font.scriflow_chalk_dates);
        clockLunar = getResources().getFont(NotebookSettings.lunarCalligraphy(context).font);
        int font = NotebookSettings.calendarLunarCalligraphy(context).font;
        calendarLunar = font == 0 ? Typeface.DEFAULT : getResources().getFont(font);
        festival = font == 0 ? Typeface.DEFAULT_BOLD : calendarLunar;
        pen.setTextAlign(Paint.Align.CENTER);
        pen.setStrokeCap(Paint.Cap.ROUND);
    }

    void update(long now) {
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        NotebookDeskClock next = NotebookDeskClock.at(now, ZoneId.systemDefault(), locale,
            DateFormat.is24HourFormat(getContext()), clock);
        if (next == clock) return;
        if (clock == null || next.month != clock.month) {
            boolean english = "en".equals(locale.getLanguage());
            weekdayFace = english ? chalk : Typeface.create("serif", Typeface.BOLD);
            monthFace = english ? chalk : Typeface.DEFAULT_BOLD;
            monthTitle = next.date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale));
            monthDay = next.date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale));
            invalidate();
        } else if (!clock.period.equals(next.period)) {
            invalidate();
        }
        clock = next;
        String time = clock.period.isEmpty() ? clock.time : clock.time + " " + clock.period;
        setContentDescription(getResources().getString(R.string.desk_clock_close, time, clock.weekday, monthDay));
        reading.invalidate();
    }

    // Fit the original 1404 x 1872 artwork in either orientation. Only the hands
    // and digits are in the child that needs a new display list every minute.
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        int width = getMeasuredWidth(), height = getMeasuredHeight();
        wide = width > height;
        int w = wide ? 1872 : 1404, h = wide ? 1404 : 1872;
        scale = Math.min((float) width / w, (float) height / h);
        offsetX = (width - w * scale) / 2;
        offsetY = (height - h * scale) / 2;
        x = wide ? 454 : 702;
        y = wide ? 435 : 305;
        radius = wide ? 255 : 212;
        baseline = wide ? 888 : 682;
        reading.measure(MeasureSpec.makeMeasureSpec(Math.round(800 * scale), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(Math.round((baseline + 60 - y + radius) * scale), MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int l = Math.round(offsetX + (x - 400) * scale);
        int t = Math.round(offsetY + (y - radius) * scale);
        reading.layout(l, t, l + reading.getMeasuredWidth(), t + reading.getMeasuredHeight());
    }

    private void drawReading(Canvas canvas) {
        if (clock == null) return;
        int save = canvas.save();
        canvas.translate(offsetX - reading.getLeft(), offsetY - reading.getTop());
        canvas.scale(scale, scale);
        pen.setFontFeatureSettings("tnum");
        text(canvas, clock.time, x, baseline, wide ? 170 : 150, digits, 745);
        pen.setFontFeatureSettings(null);
        canvas.translate(x, y);
        canvas.rotate(clock.hourDegrees);
        line(canvas, 0, 18, 0, -radius * .44f, 14);
        canvas.rotate(clock.minuteDegrees - clock.hourDegrees);
        line(canvas, 0, 27, 0, -radius * .7f, 7);
        canvas.drawCircle(0, 0, 14, pen);
        pen.setColor(Color.WHITE);
        canvas.drawCircle(0, 0, 4, pen);
        pen.setColor(Color.BLACK);
        canvas.restoreToCount(save);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (clock == null) return;
        int save = canvas.save();
        canvas.translate(offsetX, offsetY);
        canvas.scale(scale, scale);
        dial(canvas, x, y, radius);
        text(canvas, clock.weekday, x, baseline + 84, 64, weekdayFace, 740);
        String caption = clock.period.isEmpty() ? monthDay : monthDay + "  ·  " + clock.period;
        text(canvas, caption, x, baseline + 135, 34, Typeface.DEFAULT, 740);
        String occasions = clock.month.occasions[clock.today - 1];
        String lunar = clock.month.lunarDate + (occasions.isEmpty() ? "" : "   " + occasions);
        text(canvas, lunar, x, baseline + 207, 50, clockLunar, wide ? 780 : 1100);
        if (wide) line(canvas, 901, 185, 901, 1219, 2);
        else line(canvas, 255, 953, 1149, 953, 2);
        calendar(canvas, wide);
        if (mark != null) {
            canvas.translate((wide ? 936 : 702) - 75, (wide ? 1404 : 1872) - 123);
            canvas.scale(.46f, .46f);
            canvas.drawPicture(mark);
        }
        canvas.restoreToCount(save);
    }

    private void dial(Canvas canvas, float x, float y, float radius) {
        int save = canvas.save();
        canvas.translate(x, y);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(2);
        canvas.drawCircle(0, 0, radius, pen);
        pen.setStyle(Paint.Style.FILL);
        for (int tick = 0; tick < 60; tick++) {
            boolean hour = tick % 5 == 0;
            line(canvas, 0, 10 - radius, 0, (hour ? 32 : 17) - radius, hour ? 5 : 2);
            canvas.rotate(6);
        }
        if (numerals != null) {
            int artwork = canvas.save();
            canvas.translate(-radius, -radius);
            canvas.scale(radius / 60, radius / 60);
            canvas.drawPicture(numerals);
            canvas.restoreToCount(artwork);
        }
        canvas.restoreToCount(save);
    }

    private void calendar(Canvas canvas, boolean wide) {
        NotebookDeskClock.Month month = clock.month;
        int cx = wide ? 1385 : 702, y = wide ? 326 : 1060, dx = wide ? 119 : 144;
        int dy = Math.min(wide ? 145 : 113, (wide ? 762 : 570) / clock.rows());
        text(canvas, monthTitle, cx, y, 78, monthFace, 6.8f * dx);
        for (int i = 0; i < 7; i++)
            text(canvas, clock.weekdays[i], cx + (i - 3) * dx, y + 65, 30, Typeface.DEFAULT, dx - 10);
        line(canvas, cx - 3.39f * dx, y + 90, cx + 3.39f * dx, y + 90, 2);
        Typeface dayFace = month.chalkNumbers ? chalk : Typeface.DEFAULT_BOLD;
        for (int i = 0; i < clock.days; i++) {
            int cell = clock.firstCell + i;
            int x = cx + dx * (cell % 7 - 3), top = y + 112 + dy * (cell / 7);
            String label = month.lunarDays[i];
            int numberX = label.isEmpty() ? x : x - 13;
            if (i + 1 == clock.today) {
                canvas.drawCircle(numberX, top + 29, 32, pen);
                pen.setColor(Color.WHITE);
            }
            text(canvas, month.numbers[i], numberX, top + 46, 49, dayFace, 52);
            pen.setColor(Color.BLACK);
            // Keep the lunar day visible even on festivals and solar terms.
            int step = label.length() == 3 ? 19 : 25;
            for (int j = 0; j < label.length(); j++) {
                float center = top + 29 + (j - (label.length() - 1) / 2f) * step;
                text(canvas, label.substring(j, j + 1), x + 33, center + step * .35f, step, calendarLunar, 26);
            }
            text(canvas, month.occasions[i], x, top + 84, 24, festival, dx - 8);
        }
    }

    private void text(Canvas canvas, String label, float x, float y, float size, Typeface face, float limit) {
        pen.setTypeface(face);
        pen.setTextSize(size);
        float width = pen.measureText(label);
        if (width > limit) pen.setTextSize(size * limit / width);
        canvas.drawText(label, x, y, pen);
    }

    private void line(Canvas canvas, float x, float y, float endX, float endY, float width) {
        pen.setStrokeWidth(width);
        canvas.drawLine(x, y, endX, endY, pen);
    }
}
