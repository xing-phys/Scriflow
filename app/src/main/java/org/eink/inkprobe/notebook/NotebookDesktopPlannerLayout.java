package org.eink.inkprobe.notebook;

import android.content.res.Configuration;

/** Shared sticker and handwriting dimensions, based on the short side of the screen. */
final class NotebookDesktopPlannerLayout {
    static final int CARD_PADDING = 10;
    static final int CHECK_COLUMN = 34;
    static final int LINE_HEIGHT = 34;
    static final int TIME_HEIGHT = 42;

    final boolean plannerColumn;
    final int shortSide, inset, gap, stickerWidth;

    NotebookDesktopPlannerLayout(Configuration screen) {
        int reference = screen.smallestScreenWidthDp;
        if (reference <= 0) reference = Math.min(screen.screenWidthDp, screen.screenHeightDp);
        shortSide = Math.min(reference, screen.screenWidthDp);
        plannerColumn = shortSide >= 550;
        inset = plannerColumn ? 16 : 10;
        gap = plannerColumn ? 10 : 8;
        int available = shortSide - 2 * inset - gap;
        stickerWidth = Math.max(1, plannerColumn ? Math.min(440, available * 55 / 100) : available / 2);
    }

    int lineWidth(boolean agenda) {
        return Math.max(1, stickerWidth - 2 * CARD_PADDING - (agenda ? 0 : CHECK_COLUMN));
    }

    NotebookPage newLine(boolean agenda) {
        // Use the sticker's proportions at a higher coordinate resolution for pen capture.
        return NotebookPage.empty().withSize(4 * lineWidth(agenda), 4 * LINE_HEIGHT);
    }

    int editorWidth() { return Math.max(1, Math.min(stickerWidth + 90, shortSide - 32)); }

    NotebookPage newTimeLine() {
        int width = Math.max(1, editorWidth() - 24 - 2 * NotebookDesktopPlannerViewport.LINE_ACTION_WIDTH);
        return NotebookPage.empty().withSize(4 * width, 4 * TIME_HEIGHT);
    }
}
