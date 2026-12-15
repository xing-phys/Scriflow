package org.eink.inkprobe.notebook;

import android.content.res.Configuration;

/** Shared sticker and handwriting dimensions, based on the short side of the screen. */
final class NotebookDesktopPlannerLayout {
    static final int CARD_PADDING = 10;
    static final int CHECK_COLUMN = 34;
    static final int LINE_HEIGHT = 34;
    static final int EDITOR_SIDE_PADDING = 12;
    static final int TIME_HEIGHT = 42;
    private static final int MAX_TIME_WIDTH = 280;
    static final int TIME_ICON_SIZE = 18, TIME_ICON_GAP = 6;
    static final int TIME_ACTION_WIDTH = 42;
    static final int TIME_INSET = 10, TIME_VERTICAL_INSET = 4;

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

    int timeFieldWidth() {
        int available = editorWidth() - 2 * (EDITOR_SIDE_PADDING + NotebookDesktopPlannerViewport.LINE_ACTION_WIDTH);
        return Math.max(1, Math.min(MAX_TIME_WIDTH, available));
    }

    NotebookPage newTimeLine() {
        int inkWidth = Math.max(1, timeFieldWidth() - TIME_INSET - TIME_ICON_SIZE - 2 * TIME_ICON_GAP - TIME_ACTION_WIDTH);
        return NotebookPage.empty().withSize(4 * inkWidth, 4 * (TIME_HEIGHT - 2 * TIME_VERTICAL_INSET));
    }
}
