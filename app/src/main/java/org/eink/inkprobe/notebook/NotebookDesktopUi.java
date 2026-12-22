package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Paper, typography and controls shared by the launcher surfaces. */
class NotebookDesktopUi {
    static final int PAPER = Color.WHITE;
    static final int RULE = Color.BLACK;
    static final int MUTED = 0xff505050;
    final Context context;
    private final float density;

    NotebookDesktopUi(Context context) {
        this.context = context;
        density = context.getResources().getDisplayMetrics().density;
    }

    int dp(float value) { return Math.round(value * density); }

    LinearLayout column() {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    LinearLayout row() {
        LinearLayout view = new LinearLayout(context);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    TextView text(CharSequence label, int size) {
        TextView view = new TextView(context);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(Color.BLACK);
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return view;
    }

    NotebookButton action(int label, NotebookIconDrawable.Icon icon, Runnable run) {
        NotebookButton view = new NotebookButton(context);
        view.setText(label);
        view.setTextSize(14);
        view.setGravity(Gravity.CENTER);
        view.setPaddingRelative(dp(10), 0, dp(10), 0);
        view.setBackground(outlined(9));
        if (icon != null) {
            view.setCompoundDrawablesRelative(symbol(icon, 18), null, null, null);
            view.setCompoundDrawablePadding(dp(6));
        }
        view.setOnClickListener(v -> run.run());
        return view;
    }

    NotebookIconButton iconButton(NotebookIconDrawable.Icon icon, int description, Runnable run) {
        NotebookIconButton view = new NotebookIconButton(context, icon, context.getString(description));
        view.setOnClickListener(v -> run.run());
        return view;
    }

    NotebookIconDrawable symbol(NotebookIconDrawable.Icon icon, int dimension) {
        NotebookIconDrawable drawable = new NotebookIconDrawable(icon);
        drawable.setBounds(0, 0, dp(dimension), dp(dimension));
        return drawable;
    }

    GradientDrawable outlined(int radius) {
        return surface(PAPER, RULE, radius);
    }

    GradientDrawable surface(int fill, int outline, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(fill);
        result.setCornerRadius(dp(radius));
        if (outline != Color.TRANSPARENT) result.setStroke(dp(1), outline);
        return result;
    }

    View rule() {
        View view = new View(context);
        view.setBackgroundColor(RULE);
        view.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(1)));
        return view;
    }

    LinearLayout card() {
        LinearLayout view = column();
        view.setPadding(dp(16), dp(12), dp(16), dp(12));
        view.setBackground(outlined(13));
        return view;
    }

    TextView title(int label) {
        TextView title = text(context.getString(label), 16);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setAccessibilityHeading(true);
        return title;
    }
}
