package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.View;
import java.time.LocalDateTime;
import java.util.Locale;
import org.eink.inkprobe.R;

/** Paper-white clock and monthly calendar, with no personal workspace content. */
final class NotebookSleepView extends View {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface serif = Typeface.create("serif", Typeface.NORMAL);
    private final Typeface heading = Typeface.create("serif", Typeface.BOLD);
    private final Picture mark;
    private final int rotation;
    private NotebookSleepClock clock;

    NotebookSleepView(Context context, int rotation) {
        super(context);
        this.rotation = rotation;
        mark = NotebookDesktopArtwork.picture(context, R.raw.scriflow_wordmark);
        pen.setTextAlign(Paint.Align.CENTER);
        pen.setStrokeCap(Paint.Cap.ROUND);
        update();
    }

    void update() {
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        clock = new NotebookSleepClock(LocalDateTime.now(), locale, DateFormat.is24HourFormat(getContext()));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.WHITE);
        int turns = NotebookSleepClock.turns(rotation, getDisplay().getRotation());
        boolean sideways = turns % 2 != 0;
        int width = sideways ? getHeight() : getWidth(), height = sideways ? getWidth() : getHeight();
        boolean wide = width > height;
        float w = wide ? 1872 : 1404, h = wide ? 1404 : 1872;
        int save = canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.rotate(90 * turns);
        float scale = Math.min(width / w, height / h);
        canvas.scale(scale, scale);
        canvas.translate(-w / 2, -h / 2);

        float x = wide ? 454 : 702;
        dial(canvas, x, wide ? 504 : 371, wide ? 276 : 235);
        text(canvas, clock.time, x, wide ? 974 : 796, wide ? 178 : 162, serif, 745);
        text(canvas, clock.date, x, wide ? 1074 : 879, wide ? 31 : 30, Typeface.DEFAULT, wide ? 756 : 1050);
        if (wide) line(canvas, 901, 215, 901, 1189, 2);
        else line(canvas, 255, 970, 1149, 970, 2);
        calendar(canvas, wide);
        if (mark != null) {
            canvas.translate(w / 2 - 75, h - 123);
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
        for (int hour = 1; hour <= 12; hour++) {
            double a = hour * Math.PI / 6;
            text(canvas, Integer.toString(hour), (float) Math.sin(a) * (radius - 64),
                14 - (float) Math.cos(a) * (radius - 64), 43, serif, 74);
        }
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

    private void calendar(Canvas canvas, boolean wide) {
        int cx = wide ? 1372 : 702, y = wide ? 414 : 1112, dx = wide ? 107 : 129;
        int dy = clock.rows() == 6 ? (wide ? 97 : 84) : (wide ? 109 : 94);
        text(canvas, clock.month, cx, y, 72, heading, 6.8f * dx);
        for (int i = 0; i < 7; i++)
            text(canvas, clock.weekdays[i], cx + (i - 3) * dx, y + 99, 30, Typeface.DEFAULT_BOLD, dx - 10);
        line(canvas, cx - 3.39f * dx, y + 132, cx + 3.39f * dx, y + 132, 2);
        for (int day = 1; day <= clock.days; day++) {
            int cell = clock.firstCell + day - 1;
            int x = cx + dx * (cell % 7 - 3), baseline = y + 212 + dy * (cell / 7);
            if (day == clock.today) {
                canvas.drawCircle(x, baseline - 18, 40, pen);
                pen.setColor(Color.WHITE);
            }
            text(canvas, Integer.toString(day), x, baseline, 52, serif, dx - 12);
            pen.setColor(Color.BLACK);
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
