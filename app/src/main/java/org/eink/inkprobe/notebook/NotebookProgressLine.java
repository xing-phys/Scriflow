package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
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
        if (height <= 0 || width <= 0) return;
        float radius = rounded ? height / 2 : 0;
        float stroke = Math.min(height / 4, getResources().getDisplayMetrics().density);
        float inset = stroke / 2;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawRoundRect(0, 0, width, height, radius, radius, paint);
        paint.setColor(Color.BLACK);
        if (percent >= 0) {
            canvas.drawRoundRect(0, 0, width * Math.min(100, percent) / 100, height, radius, radius, paint);
        } else {
            for (float x = height; x + height < width; x += 4 * height)
                canvas.drawRect(x, 0, x + height, height, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        canvas.drawRoundRect(inset, inset, width - inset, height - inset,
            Math.max(0, radius - inset), Math.max(0, radius - inset), paint);
    }
}
