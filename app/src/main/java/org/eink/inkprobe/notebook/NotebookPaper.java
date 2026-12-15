package org.eink.inkprobe.notebook;

import android.graphics.Canvas;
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

    private NotebookPaper() { }
}
