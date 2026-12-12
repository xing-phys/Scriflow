package org.eink.inkprobe.notebook;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;

/** Completed planner items use muted text and ink with a black strike. */
final class NotebookDesktopCompletion {
    // Match the light gray used by the note's stroke eraser on the MatePad.
    static final int INK = NotebookEraserCommit.COLOR;
    static final PorterDuffColorFilter INK_FILTER = new PorterDuffColorFilter(INK, PorterDuff.Mode.SRC_IN);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();
    private final int height, length;

    NotebookDesktopCompletion(NotebookDesktopUi ui) {
        height = ui.dp(2);
        length = Math.max(1, ui.dp(10));
        paint.setColor(Color.BLACK);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1, ui.dp(1)));
    }

    void draw(Canvas canvas, float start, float end, float y) {
        if (end <= start) return;
        int waves = Math.max(1, Math.round((end - start) / length));
        float step = (end - start) / waves;
        wave.rewind();
        wave.moveTo(start, y);
        for (int i = 0; i < waves; i++) {
            float left = start + i * step;
            wave.quadTo(left + step / 4, y - height, left + step / 2, y);
            wave.quadTo(left + 3 * step / 4, y + height, left + step, y);
        }
        canvas.drawPath(wave, paint);
    }
}
