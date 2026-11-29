package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Non-animated progress meter for e-ink. An unknown total uses a hatched track. */
final class NotebookProgressLine extends View {
    private final Paint paint = new Paint();
    private int percent = -1;

    NotebookProgressLine(Context context) {
        super(context);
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
