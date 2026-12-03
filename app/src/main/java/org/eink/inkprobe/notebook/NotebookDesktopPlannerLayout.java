package org.eink.inkprobe.notebook;

import android.content.res.Configuration;

/** Shared sticker and handwriting dimensions, based on the short side of the screen. */
final class NotebookDesktopPlannerLayout {
    static final int CARD_PADDING = 10;
    static final int CHECK_COLUMN = 34;
    static final int LINE_HEIGHT = 34;

    final boolean plannerColumn;
    final int inset, gap, stickerWidth;

    NotebookDesktopPlannerLayout(Configuration screen) {
        int shortSide = screen.smallestScreenWidthDp;
        if (shortSide <= 0) shortSide = Math.min(screen.screenWidthDp, screen.screenHeightDp);
        shortSide = Math.min(shortSide, screen.screenWidthDp);
        plannerColumn = shortSide >= 550;
        inset = plannerColumn ? 16 : 10;
        gap = plannerColumn ? 10 : 8;
        int available = shortSide - 2 * inset - gap;
        stickerWidth = Math.max(1, plannerColumn ? Math.min(440, available * 55 / 100) : available / 2);
    }

    NotebookPage newLine() {
        int lineWidth = Math.max(1, stickerWidth - 2 * CARD_PADDING - CHECK_COLUMN);
        // Use the sticker's proportions at a higher coordinate resolution for pen capture.
        return NotebookPage.empty().withSize(4 * lineWidth, 4 * LINE_HEIGHT);
    }
}
