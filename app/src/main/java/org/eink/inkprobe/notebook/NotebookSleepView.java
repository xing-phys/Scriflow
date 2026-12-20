package org.eink.inkprobe.notebook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import androidx.core.content.ContextCompat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.eink.inkprobe.R;

/** Paper-white clock and monthly calendar, with no personal workspace content. */
final class NotebookSleepView extends SurfaceView implements SurfaceHolder.Callback {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface digits = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface chalk, clockLunar, calendarLunar, festival;
    private final Picture mark, numerals;
    private String monthTitle, monthDay;
    private Typeface weekdayFace, monthFace;
    private final int rotation;
    private NotebookSleepClock clock;
    private final Runnable prepareFrame;
    private final Runnable retry = () -> update(System.currentTimeMillis());
    private boolean ready, paused;
    private int postedRotation = -1, retries;
    int frames, failures;
    String lastTime;

    NotebookSleepView(Context context, int rotation) {
        this(context, rotation, () -> { });
    }

    NotebookSleepView(Context context, int rotation, Runnable prepareFrame) {
        super(context);
        this.rotation = rotation;
        this.prepareFrame = prepareFrame;
        // The sleep window is opaque. Put the surface above its backing window.
        setZOrderOnTop(true);
        getHolder().setFormat(PixelFormat.RGBX_8888);
        getHolder().addCallback(this);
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

    @Override public void surfaceCreated(SurfaceHolder holder) { }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        ready = width > 0 && height > 0;
        resetFrame();
        update(System.currentTimeMillis());
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        ready = false;
        resetFrame();
    }

    void setPaused(boolean pause) {
        paused = pause;
        if (pause) resetFrame();
    }

    private void resetFrame() {
        removeCallbacks(retry);
        postedRotation = -1;
        retries = 0;
    }

    static IntentFilter timeChanges() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_LOCALE_CHANGED);
        return filter;
    }

    // Settings shows a live preview using ordinary broadcasts only.
    void startPreview(android.app.Dialog dialog) {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                update(System.currentTimeMillis());
            }
        };
        ContextCompat.registerReceiver(getContext(), receiver, timeChanges(), ContextCompat.RECEIVER_NOT_EXPORTED);
        dialog.setOnDismissListener(ignored -> getContext().unregisterReceiver(receiver));
    }

    void update(long now) {
        Display display = getDisplay();
        if (paused || !ready || display == null) return;
        int windowRotation = display.getRotation();
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        NotebookSleepClock next = NotebookSleepClock.at(now, ZoneId.systemDefault(), locale,
            DateFormat.is24HourFormat(getContext()), clock);
        if (next == clock && postedRotation == windowRotation) return;
        if (next != clock) resetFrame();
        if (clock == null || next.month != clock.month) {
            boolean english = "en".equals(locale.getLanguage());
            weekdayFace = english ? chalk : Typeface.create("serif", Typeface.BOLD);
            monthFace = english ? chalk : Typeface.DEFAULT_BOLD;
            monthTitle = next.date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale));
            monthDay = next.date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale));
        }
        clock = next;
        // invalidate() only queues a future traversal. Submit pixels before the
        // alarm receiver returns, even if no new View frame is being dispatched.
        prepareFrame.run();
        removeCallbacks(retry);
        if (postFrame(windowRotation)) {
            postedRotation = windowRotation;
            retries = 0;
            frames++;
            lastTime = clock.period.isEmpty() ? clock.time : clock.time + " " + clock.period;
        } else {
            failures++;
            postedRotation = -1;
            if (retries++ == 0) postDelayed(retry, 150);
        }
    }

    private boolean postFrame(int windowRotation) {
        SurfaceHolder holder = getHolder();
        if (!holder.getSurface().isValid()) return false;
        try {
            Canvas canvas = holder.lockCanvas();
            if (canvas == null) return false;
            try {
                paintClock(canvas, windowRotation);
            } finally {
                holder.unlockCanvasAndPost(canvas);
            }
            return true;
        } catch (IllegalArgumentException | IllegalStateException | Surface.OutOfResourcesException unavailable) {
            Log.w("ScriflowSleep", "Sleep surface unavailable during refresh", unavailable);
            return false;
        }
    }

    private void paintClock(Canvas canvas, int windowRotation) {
        canvas.drawColor(Color.WHITE);
        int turns = NotebookSleepClock.turns(rotation, windowRotation);
        boolean sideways = turns % 2 != 0;
        int width = sideways ? canvas.getHeight() : canvas.getWidth();
        int height = sideways ? canvas.getWidth() : canvas.getHeight();
        boolean wide = width > height;
        float w = wide ? 1872 : 1404, h = wide ? 1404 : 1872;
        int save = canvas.save();
        canvas.translate(canvas.getWidth() / 2f, canvas.getHeight() / 2f);
        canvas.rotate(90 * turns);
        float scale = Math.min(width / w, height / h);
        canvas.scale(scale, scale);
        canvas.translate(-w / 2, -h / 2);

        float x = wide ? 454 : 702;
        dial(canvas, x, wide ? 435 : 305, wide ? 255 : 212);
        int baseline = wide ? 888 : 682;
        pen.setFontFeatureSettings("tnum");
        text(canvas, clock.time, x, baseline, wide ? 170 : 150, digits, 745);
        pen.setFontFeatureSettings(null);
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
        if (numerals != null) {
            int artwork = canvas.save();
            canvas.translate(-radius, -radius);
            canvas.scale(radius / 60, radius / 60);
            canvas.drawPicture(numerals);
            canvas.restoreToCount(artwork);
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
        NotebookSleepClock.Month month = clock.month;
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
