package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** Monochrome controls with stable touch targets. Icon labels also appear on long press. */
final class NotebookAlphaXivUi extends NotebookDesktopUi {
    static final int BORDER = 0xffb8b8b8, TINT = 0xffededed;
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    NotebookAlphaXivUi(Context context) { super(context); }

    ImageButton action(Icon icon, String name, Runnable run) {
        ImageButton view = new ImageButton(context);
        view.setImageDrawable(new NotebookIconDrawable(icon));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setBackground(null);
        view.setPadding(dp(13), dp(13), dp(13), dp(13));
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        view.setContentDescription(name);
        view.setTooltipText(name);
        if (run != null) view.setOnClickListener(v -> run.run());
        return view;
    }

    ImageButton menuButton(Icon icon, String name, View.OnClickListener click) {
        ImageButton button = action(icon, name, null);
        button.setOnClickListener(click);
        return button;
    }

    ImageButton round(Icon icon, String name, Runnable run) {
        ImageButton item = action(icon, name, run);
        item.setBackground(new android.graphics.drawable.InsetDrawable(pill(false), dp(4)));
        item.setPadding(dp(13), dp(13), dp(13), dp(13));
        return item;
    }

    void bookmarkState(NotebookButton button, String label) {
        boolean saved = !label.isEmpty();
        String description = saved ? "Manage folders, saved in " + label : "Manage folders";
        button.setText(label);
        button.setContentDescription(description);
        button.setTooltipText(description);
        button.setSelected(saved);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setMaxWidth(dp(240));
        button.setTextSize(14);
        button.setTypeface(MEDIUM);
        button.setBackground(new android.graphics.drawable.InsetDrawable(
            surface(saved ? 0xffdedede : TINT, Color.TRANSPARENT, 24), dp(4)));
        int padding = dp(saved ? 17 : 13);
        button.setPaddingRelative(padding, 0, padding, 0);
        button.setCompoundDrawablePadding(saved ? dp(8) : 0);
        button.setCompoundDrawablesRelative(symbol(saved ? Icon.SAVED_RIBBON : Icon.RIBBON, 22), null,
            saved ? symbol(Icon.CHEVRON_DOWN, 17) : null, null);
    }

    private GradientDrawable pill(boolean chosen) {
        if (!chosen) return surface(TINT, Color.TRANSPARENT, 28);
        GradientDrawable outline = surface(Color.WHITE, Color.BLACK, 28);
        outline.setStroke(dp(2), Color.BLACK);
        return outline;
    }

    View navigation(Icon icon, String name, boolean expanded, boolean selected, Runnable run) {
        View control;
        if (expanded) {
            TextView item = text(name, 14);
            item.setTypeface(MEDIUM);
            NotebookIconDrawable glyph = symbol(icon, 19);
            item.setCompoundDrawablesRelative(glyph, null, null, null);
            item.setCompoundDrawablePadding(dp(10));
            item.setPaddingRelative(dp(13), 0, dp(8), 0);
            item.setTextColor(Color.BLACK);
            item.setOnClickListener(v -> run.run());
            item.setTooltipText(name);
            control = item;
        } else {
            ImageButton item = action(icon, name, run);
            control = item;
        }
        control.setSelected(selected);
        if (selected) control.setBackground(pill(true));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(48));
        size.bottomMargin = dp(3);
        control.setLayoutParams(size);
        return control;
    }

    LinearLayout switcher() {
        LinearLayout group = row();
        group.setBackground(pill(false));
        group.setPadding(dp(3), dp(3), dp(3), dp(3));
        return group;
    }

    void option(LinearLayout group, String title, boolean selected, Runnable run) {
        TextView view = text(title, 14);
        view.setTypeface(MEDIUM);
        view.setSelected(selected);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(Color.BLACK);
        if (selected) view.setBackground(pill(true));
        view.setPaddingRelative(dp(16), 0, dp(16), 0);
        view.setOnClickListener(v -> run.run());
        group.addView(view, new LinearLayout.LayoutParams(-2, dp(38)));
    }

    LinearLayout searchBox(EditText query, String name, Runnable submit) {
        LinearLayout box = row();
        box.setBackground(surface(Color.WHITE, 0xff888888, 32));
        box.setPaddingRelative(dp(17), dp(4), dp(5), dp(4));
        query.setBackground(null);
        query.setSaveEnabled(false);
        query.setPadding(0, 0, dp(6), 0);
        query.setHintTextColor(0xff585858);
        query.setTextSize(14);
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((editor, id, event) -> {
            if (event == null || event.getAction() == android.view.KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
                submit.run();
            return true;
        });
        box.addView(query, new LinearLayout.LayoutParams(0, dp(48), 1));
        ImageButton go = action(Icon.SEARCH, name, submit);
        go.setBackground(pill(true));
        box.addView(go);
        return box;
    }

    void hideKeyboard(EditText input) {
        NotebookFloatingKeyboard.hide(input);
        android.view.inputmethod.InputMethodManager keyboard = context.getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.clearFocus();
    }

    TextView muted(String text) {
        TextView label = text(text, 13);
        label.setTextColor(MUTED);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    @Override LinearLayout card() {
        LinearLayout card = column();
        card.setBackground(surface(Color.WHITE, BORDER, 13));
        card.setPadding(dp(12), dp(10), dp(12), dp(4));
        return card;
    }

    void grow(LinearLayout parent) {
        parent.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1));
    }
}
