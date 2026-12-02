package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import org.eink.inkprobe.R;

/** Two touchable ends leave the native caption's center available for dragging. */
final class NotebookDesktopFloatingBar {
    private final WindowManager windows;
    private final NotebookDesktopUi ui;
    private final View left, right;
    private final Rect leftBounds = new Rect(), rightBounds = new Rect();

    NotebookDesktopFloatingBar(Context context, Runnable maximize, Runnable minimize, Runnable close) {
        ui = new NotebookDesktopUi(context);
        windows = context.getSystemService(WindowManager.class);
        left = button(NotebookIconDrawable.Icon.FULLSCREEN, R.string.desktop_float_full_screen, maximize);
        left.setBackgroundColor(Color.WHITE);
        LinearLayout actions = ui.row();
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        actions.setBackgroundColor(Color.WHITE);
        actions.addView(button(NotebookIconDrawable.Icon.MINIMIZE, R.string.desktop_float_minimize, minimize),
            new LinearLayout.LayoutParams(0, -1, 1));
        actions.addView(button(NotebookIconDrawable.Icon.CLOSE, R.string.desktop_float_close, close),
            new LinearLayout.LayoutParams(0, -1, 1));
        right = actions;
    }

    private NotebookIconButton button(NotebookIconDrawable.Icon icon, int title, Runnable action) {
        NotebookIconButton button = ui.iconButton(icon, title, action);
        button.setCircleVisible(false);
        return button;
    }

    void show(Rect caption, Rect nativeMaximize, Rect nativeClose) {
        Point size = new Point();
        windows.getDefaultDisplay().getRealSize(size);
        Rect visible = new Rect(caption);
        if (!visible.intersect(0, 0, size.x, size.y) || visible.height() < ui.dp(22)) {
            hide();
            return;
        }
        int near = visible.left + ui.dp(42);
        int far = Math.min(visible.right - ui.dp(86), Math.min(nativeMaximize.left, nativeClose.left));
        if (far - near < ui.dp(24)) {
            hide();
            return;
        }
        Rect first = new Rect(visible.left, visible.top, near, visible.bottom);
        Rect last = new Rect(far, visible.top, visible.right, visible.bottom);
        try {
            present(left, leftBounds, first);
            present(right, rightBounds, last);
        } catch (WindowManager.BadTokenException | SecurityException | IllegalArgumentException unavailable) {
            // Android can revoke the service or tear down the screen between events.
            hide();
        }
    }

    @SuppressLint("RtlHardcoded") // These are physical screen coordinates from the native window.
    private void present(View view, Rect previous, Rect bounds) {
        boolean attached = view.getParent() != null;
        if (attached && previous.equals(bounds)) return;
        WindowManager.LayoutParams position = new WindowManager.LayoutParams(bounds.width(), bounds.height(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        position.gravity = Gravity.TOP | Gravity.LEFT;
        position.x = bounds.left;
        position.y = bounds.top;
        position.setTitle(ui.context.getString(R.string.desktop_float_service_title));
        if (attached) windows.updateViewLayout(view, position);
        else windows.addView(view, position);
        previous.set(bounds);
    }

    void hide() {
        remove(left);
        remove(right);
        leftBounds.setEmpty();
        rightBounds.setEmpty();
    }

    private void remove(View view) {
        if (view.getParent() == null) return;
        try { windows.removeViewImmediate(view); }
        catch (IllegalArgumentException alreadyRemoved) { }
    }
}
