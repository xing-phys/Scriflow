package org.eink.inkprobe.notebook;

import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.eink.inkprobe.R;

/** Gives access to app tiles that are covered by floating windows. */
final class NotebookDesktopAppDrawer {
    private final WindowManager manager;
    private View panel;

    NotebookDesktopAppDrawer(WindowManager manager) {
        this.manager = manager;
    }

    void show(NotebookDesktopActivity host, Point display) {
        if (panel != null) return;
        NotebookDesktopUi ui = new NotebookDesktopUi(host);
        LinearLayout paper = new LinearLayout(host) {
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event);
                if (event.getAction() == KeyEvent.ACTION_UP) dismiss();
                return true;
            }

            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() != MotionEvent.ACTION_OUTSIDE) return super.dispatchTouchEvent(event);
                dismiss();
                return true;
            }
        };
        paper.setOrientation(LinearLayout.VERTICAL);
        paper.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        paper.setBackground(ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 12));

        LinearLayout header = ui.row();
        header.setPaddingRelative(ui.dp(14), 0, ui.dp(6), 0);
        TextView title = ui.title(R.string.desktop_apps);
        header.addView(title, new LinearLayout.LayoutParams(0, ui.dp(42), 1));
        header.addView(ui.iconButton(NotebookIconDrawable.Icon.CLOSE, android.R.string.cancel, this::dismiss),
            new LinearLayout.LayoutParams(ui.dp(42), ui.dp(42)));
        paper.addView(header, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = ui.text(host.getText(R.string.desktop_float_open_hint), 13);
        hint.setTextColor(NotebookDesktopUi.MUTED);
        hint.setPaddingRelative(ui.dp(14), 0, ui.dp(14), ui.dp(4));
        paper.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        NotebookDesktopApps grid = new NotebookDesktopApps(host, this::dismiss, () -> { });
        grid.refresh();
        paper.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        int width = Math.min(ui.dp(648), display.x - ui.dp(44));
        int height = Math.min(ui.dp(510), display.y - ui.dp(88));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(width, height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        params.setTitle(host.getText(R.string.desktop_apps));
        try {
            manager.addView(paper, params);
            panel = paper;
        } catch (WindowManager.BadTokenException | IllegalArgumentException unavailable) {
            // The desktop’s Apps page remains available while the service reconnects.
        }
    }

    void dismiss() {
        if (panel == null) return;
        View displayed = panel;
        panel = null;
        try { manager.removeViewImmediate(displayed); }
        catch (IllegalArgumentException detached) { }
    }
}
