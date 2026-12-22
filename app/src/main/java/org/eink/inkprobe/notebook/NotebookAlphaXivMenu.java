package org.eink.inkprobe.notebook;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** A bounded list anchored to its toolbar button, including near a window edge. */
final class NotebookAlphaXivMenu {
    private final NotebookAlphaXivUi ui;
    private final View anchor;
    private final ScrollView scroll;
    private final PopupWindow popup;
    private final LinearLayout items;
    private final int width;

    NotebookAlphaXivMenu(NotebookAlphaXivUi ui, View anchor, int widthDp) {
        this.ui = ui;
        this.anchor = anchor;
        items = ui.column();
        scroll = new ScrollView(ui.context);
        scroll.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        scroll.setBackground(ui.outlined(12));
        scroll.addView(items);
        width = Math.min(ui.dp(widthDp), anchor.getRootView().getWidth() - ui.dp(16));
        popup = new PopupWindow(scroll, width, -2, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setAnimationStyle(0);
        popup.setOutsideTouchable(true);
        popup.setIsClippedToScreen(true);
    }

    void heading(String name) {
        TextView label = ui.text(name, 12);
        label.setTextColor(NotebookDesktopUi.MUTED);
        label.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(4));
        items.addView(label);
    }

    void option(Icon icon, String name, boolean selected, Runnable action) {
        item(icon, name, selected).setOnClickListener(v -> { popup.dismiss(); action.run(); });
    }

    TextView item(Icon icon, String name, boolean selected) {
        NotebookButton row = new NotebookButton(ui.context);
        row.setText(name);
        row.setTextSize(14);
        NotebookUi.choice(row, selected);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setMinHeight(ui.dp(44));
        row.setMaxLines(2);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setTooltipText(name);
        row.setCompoundDrawablePadding(ui.dp(8));
        row.setCompoundDrawablesRelative(icon == null ? null : ui.symbol(icon, 18), null,
            selected ? ui.symbol(Icon.CHECK, 18) : null, null);
        if (selected) row.setTypeface(NotebookAlphaXivUi.MEDIUM);
        row.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
        items.addView(row);
        return row;
    }

    void clear() { items.removeAllViews(); }
    boolean visible() { return popup.isShowing(); }
    void dismiss() { popup.dismiss(); }

    void show() {
        if (!anchor.isAttachedToWindow() || width <= 0) return;
        int gap = ui.dp(4);
        int limit = Math.min(ui.dp(380), popup.getMaxAvailableHeight(anchor, gap) - 2 * gap);
        if (limit <= 0) return;
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.AT_MOST));
        if (visible()) {
            popup.update(anchor, width, scroll.getMeasuredHeight());
            return;
        }
        popup.setHeight(scroll.getMeasuredHeight());
        int[] xy = new int[2];
        anchor.getLocationInWindow(xy);
        int left = Math.max(gap, Math.min(xy[0] + anchor.getWidth() / 2 - width / 2,
            anchor.getRootView().getWidth() - width - gap));
        popup.showAsDropDown(anchor, left - xy[0], gap, Gravity.LEFT);
    }
}
