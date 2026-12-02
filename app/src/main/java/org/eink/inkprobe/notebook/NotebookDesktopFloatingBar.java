package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Region;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import org.eink.inkprobe.R;

/** The visible strip stays attached while input goes to the native caption beneath it. */
final class NotebookDesktopFloatingBar {
    private final WindowManager windows;
    private final NotebookDesktopUi ui;
    private final CaptionMask mask;
    private final Panel background, left, right;
    private boolean nativeButtonsTouchable;

    NotebookDesktopFloatingBar(Context context, Runnable maximize, Runnable minimize, Runnable close) {
        ui = new NotebookDesktopUi(context);
        windows = context.getSystemService(WindowManager.class);
        mask = new CaptionMask(context);
        background = new Panel(mask);
        left = new Panel(button(NotebookIconDrawable.Icon.FULLSCREEN, R.string.desktop_float_full_screen, maximize));
        LinearLayout actions = ui.row();
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        actions.addView(button(NotebookIconDrawable.Icon.MINIMIZE, R.string.desktop_float_minimize, minimize),
            new LinearLayout.LayoutParams(0, -1, 1));
        actions.addView(button(NotebookIconDrawable.Icon.CLOSE, R.string.desktop_float_close, close),
            new LinearLayout.LayoutParams(0, -1, 1));
        right = new Panel(actions);
    }

    private FrameLayout button(NotebookIconDrawable.Icon icon, int description, Runnable action) {
        FrameLayout hit = new FrameLayout(ui.context);
        hit.setContentDescription(ui.context.getText(description));
        hit.setFocusable(true);
        hit.setDefaultFocusHighlightEnabled(false);
        hit.setOnClickListener(view -> action.run());
        hit.setSoundEffectsEnabled(false);
        hit.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        NotebookIconButton glyph = new NotebookIconButton(ui.context, icon, "");
        glyph.setClickable(false);
        glyph.setFocusable(false);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = ui.dp(25);
        hit.addView(glyph, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        return hit;
    }

    void show(Rect caption, Rect nativeMaximize, Rect nativeClose, Region exposed) {
        if (exposed.isEmpty() || caption.height() < ui.dp(24)) {
            hide();
            return;
        }
        int near = caption.left + ui.dp(36);
        int far = Math.min(caption.right - ui.dp(72), Math.min(nativeMaximize.left, nativeClose.left));
        Rect first = new Rect(caption.left, caption.top, near, caption.bottom);
        Rect last = new Rect(far, caption.top, caption.right, caption.bottom);
        try {
            mask.expose(exposed, caption);
            background.present(caption, true);
            if (near + ui.dp(24) <= far && fullyExposed(exposed, first)) left.present(first, false);
            else left.remove();
            if (near + ui.dp(24) <= far && fullyExposed(exposed, last)) right.present(last, nativeButtonsTouchable);
            else right.remove();
        } catch (WindowManager.BadTokenException | SecurityException | IllegalArgumentException unavailable) {
            hide();
        }
    }

    private static boolean fullyExposed(Region exposed, Rect bounds) {
        Region covered = new Region(bounds);
        return !covered.op(exposed, Region.Op.DIFFERENCE);
    }

    void makeNativeButtonsTouchable(boolean touchable) {
        nativeButtonsTouchable = touchable;
        if (right.view.getParent() == null) return;
        try { right.present(right.bounds, touchable); }
        catch (WindowManager.BadTokenException | SecurityException | IllegalArgumentException unavailable) {
            right.remove();
        }
    }

    void hide() {
        left.remove();
        right.remove();
        background.remove();
    }

    private final class Panel {
        final View view;
        final Rect bounds = new Rect();
        private boolean passesTouches;

        Panel(View view) { this.view = view; }

        @SuppressLint("RtlHardcoded") // Native caption bounds are physical screen coordinates.
        void present(Rect next, boolean passThrough) {
            boolean attached = view.getParent() != null;
            if (attached && bounds.equals(next) && passesTouches == passThrough) return;
            int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            if (passThrough) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            WindowManager.LayoutParams position = new WindowManager.LayoutParams(next.width(), next.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT);
            position.gravity = Gravity.TOP | Gravity.LEFT;
            position.x = next.left;
            position.y = next.top;
            position.setTitle(ui.context.getString(R.string.desktop_float_service_title));
            if (attached) windows.updateViewLayout(view, position);
            else windows.addView(view, position);
            bounds.set(next);
            passesTouches = passThrough;
        }

        void remove() {
            if (view.getParent() == null) return;
            try { windows.removeViewImmediate(view); }
            catch (IllegalArgumentException alreadyRemoved) { }
            bounds.setEmpty();
        }
    }

    private final class CaptionMask extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Region exposed = new Region();
        private Path clip = new Path();

        CaptionMask(Context context) {
            super(context);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void expose(Region screenRegion, Rect caption) {
            Region local = new Region(screenRegion);
            local.translate(-caption.left, -caption.top);
            if (exposed.equals(local)) return;
            exposed.set(local);
            clip = exposed.getBoundaryPath();
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawColor(0xfff5f5f5);
            paint.setColor(NotebookDesktopUi.RULE);
            paint.setStrokeWidth(ui.dp(1));
            canvas.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1, paint);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(getWidth() / 2f - ui.dp(8), getHeight() / 2f,
                getWidth() / 2f + ui.dp(8), getHeight() / 2f, paint);
            canvas.restore();
        }
    }
}
