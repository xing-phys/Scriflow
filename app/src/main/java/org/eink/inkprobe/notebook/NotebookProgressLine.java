package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Non-animated progress meter for e-ink. An unknown total uses a hatched track. */
final class NotebookProgressLine extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean rounded;
    private int percent = -1;

    NotebookProgressLine(Context context) {
        this(context, false);
    }

    NotebookProgressLine(Context context, boolean rounded) {
        super(context);
        this.rounded = rounded;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setProgress(int value) {
        if (percent == value) return;
        percent = value;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth(), height = getHeight();
        if (height <= 0) return;
        if (rounded && percent >= 0) {
            float radius = height / 2;
            paint.setColor(0xffe6e6e6);
            canvas.drawRoundRect(0, 0, width, height, radius, radius, paint);
            paint.setColor(0xff262626);
            canvas.drawRoundRect(0, 0, width * Math.min(100, percent) / 100, height, radius, radius, paint);
            return;
        }
        canvas.drawColor(0xffdddddd);
        paint.setColor(0xff262626);
        if (percent >= 0) {
            canvas.drawRect(0, 0, width * Math.min(100, percent) / 100, height, paint);
            return;
        }
        paint.setColor(0xff777777);
        for (float x = 0; x < width; x += 4 * height) canvas.drawRect(x, 0, x + height, height, paint);
    }
}
