package org.eink.inkprobe.notebook;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/** Draws the page rules over the white backing, beneath figures and ink. */
final class NotebookPaper {
    static void draw(Canvas canvas, NotebookPage page, Paint paint, float rule) {
        if (page.template == NotebookPage.Template.BLANK) return;
        paint.setColor(page.template.color);
        paint.setStyle(Paint.Style.FILL);
        page.template.draw(page.width, page.height, rule,
            (left, top, right, bottom) -> canvas.drawRect(left, top, right, bottom, paint));
    }

    /** Screen-space page edges, shared by the active editor and companion reader. */
    static void drawBoundaries(Canvas drawing, NotebookViewport viewport, float scrollY, int width) {
        Paint boundary = new Paint();
        boundary.setColor(Color.BLACK); boundary.setStyle(Paint.Style.STROKE);
        boundary.setStrokeWidth(width);
        float inset = width / 2f;
        for (int id : viewport.visiblePages(scrollY)) {
            float left = viewport.viewLeft(id), top = viewport.viewTop(id, scrollY);
            float right = viewport.viewRight(id), bottom = viewport.viewBottom(id,scrollY);
            if (right - left > width && bottom - top > width)
                drawing.drawRect(left + inset, top + inset, right - inset, bottom - inset, boundary);
        }
    }

    private NotebookPaper() { }
}
