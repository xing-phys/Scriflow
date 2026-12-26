package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** Shared spacing, tap targets and ink for the Settings panes. */
final class NotebookSettingsUi extends NotebookDesktopUi {
    NotebookSettingsUi(Context context) { super(context); }

    ScrollView scroll(View content) {
        ScrollView scroll = new ScrollView(context);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(content);
        return scroll;
    }

    TextView heading(String title) {
        TextView text = text(title, 17);
        text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        text.setAccessibilityHeading(true);
        return text;
    }

    void section(LinearLayout body, String title) {
        TextView header = heading(title);
        header.setPadding(0, body.getChildCount() == 0 ? 0 : dp(24), 0, dp(10));
        body.addView(header);
        divider(body);
    }

    void divider(LinearLayout body) {
        body.addView(rule(), new LinearLayout.LayoutParams(-1, 1));
    }

    void hint(LinearLayout body, String message) {
        TextView note = text(message, 13);
        note.setTextColor(MUTED);
        note.setLineSpacing(dp(2), 1);
        note.setPadding(0, dp(4), 0, dp(6));
        body.addView(note);
    }

    NotebookButton button(String title, Icon icon, Runnable action) {
        NotebookButton button = new NotebookButton(context);
        button.setText(title);
        button.setTextSize(14);
        NotebookUi.action(button, icon);
        button.setMinHeight(dp(44));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    NotebookButton link(LinearLayout body, String title, Runnable action) {
        NotebookButton link = button(title, null, action);
        link.setBackground(null);
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setTextSize(15);
        link.setCompoundDrawablesRelative(null, null, symbol(Icon.NEXT, 16), null);
        link.setCompoundDrawablePadding(dp(10));
        link.setPaddingRelative(0, dp(8), dp(4), dp(8));
        link.setMinHeight(dp(52));
        body.addView(link, new LinearLayout.LayoutParams(-1, -2));
        return link;
    }

    /** The whole row opens the picker, even when a long font name is truncated. */
    TextView picker(LinearLayout body, String title, Runnable action) {
        return picker(body, title, value -> action.run());
    }

    TextView picker(LinearLayout body, String title, Consumer<TextView> action) {
        LinearLayout line = row();
        line.setMinimumHeight(dp(52));
        line.setPaddingRelative(0, dp(8), dp(4), dp(8));
        line.addView(text(title, 15), new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = text("", 14);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        value.setTextColor(MUTED);
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        value.setCompoundDrawablesRelative(null, null, symbol(Icon.NEXT, 16), null);
        value.setCompoundDrawablePadding(dp(8));
        value.setPaddingRelative(dp(8), 0, 0, 0);
        line.addView(value, new LinearLayout.LayoutParams(0, -2, 1));
        line.setFocusable(true);
        line.setOnClickListener(v -> action.accept(value));
        body.addView(line);
        return value;
    }

    CheckBox check(LinearLayout body, String title, boolean checked, Consumer<Boolean> save) {
        CheckBox check = new CheckBox(context);
        check.setText(title);
        check.setTextColor(Color.BLACK);
        check.setTextSize(15);
        check.setMinHeight(dp(52));
        check.setPadding(0, dp(6), 0, dp(6));
        check.setBackground(null);
        // Keep native checkable semantics and align the indicator with other row values.
        Drawable mark = check.getButtonDrawable();
        check.setButtonDrawable(null);
        check.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, mark, null);
        check.setCompoundDrawablePadding(dp(12));
        check.setChecked(checked);
        check.setOnCheckedChangeListener((view, value) -> save.accept(value));
        body.addView(check, new LinearLayout.LayoutParams(-1, -2));
        return check;
    }

    void stepper(LinearLayout body, String name, String unit, int initial, int min, int max, int step,
                 IntConsumer save) {
        stepper(body, name, name, unit, initial, min, max, step, save);
    }

    void stepper(LinearLayout body, String name, String description, String unit, int initial,
                 int min, int max, int step, IntConsumer save) {
        LinearLayout line = row();
        line.setMinimumHeight(dp(56));
        TextView label = text(name, 15);
        label.setPaddingRelative(0, dp(6), dp(10), dp(6));
        line.addView(label, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout control = row();
        control.setBackground(outlined(8));
        TextView value = text("", 14);
        value.setGravity(Gravity.CENTER);
        value.setFontFeatureSettings("tnum");
        NotebookButton less = adjust("−", "Decrease " + description);
        NotebookButton more = adjust("+", "Increase " + description);
        control.addView(less);
        control.addView(value, new LinearLayout.LayoutParams(-2, -2));
        control.addView(more);
        line.addView(control, new LinearLayout.LayoutParams(-2, -2));
        body.addView(line);

        int[] current = {initial};
        IntConsumer update = next -> {
            current[0] = next;
            value.setText(next + unit);
            value.setContentDescription(description + ": " + value.getText());
            less.setAvailable(next > min);
            more.setAvailable(next < max);
            less.setTextColor(next > min ? Color.BLACK : Color.GRAY);
            more.setTextColor(next < max ? Color.BLACK : Color.GRAY);
        };
        value.setMinWidth(Math.max(dp(62), (int) Math.ceil(value.getPaint().measureText(max + unit))));
        less.setOnClickListener(v -> {
            update.accept(Math.max(min, current[0] - step));
            save.accept(current[0]);
        });
        more.setOnClickListener(v -> {
            update.accept(Math.min(max, current[0] + step));
            save.accept(current[0]);
        });
        update.accept(initial);
    }

    private NotebookButton adjust(String sign, String description) {
        NotebookButton button = new NotebookButton(context);
        button.setBackground(null);
        button.setGravity(Gravity.CENTER);
        button.setText(sign);
        button.setTextSize(20);
        button.setContentDescription(description);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return button;
    }
}
