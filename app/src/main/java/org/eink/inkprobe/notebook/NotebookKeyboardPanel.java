package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import java.util.List;

/** Compact monochrome keys and a scrollable suggestion row. */
@SuppressLint("ViewConstructor")
final class NotebookKeyboardPanel extends LinearLayout {
    interface Actions {
        void type(String text);
        void space();
        void backspace();
        void enter();
        void switchLanguage();
        void hide();
        void literal();
        void resize();
    }

    static final class Suggestion {
        final String text, description;
        final Runnable choose;

        Suggestion(String text, String description, Runnable choose) {
            this.text = text;
            this.description = description;
            this.choose = choose;
        }
    }

    private final Actions actions;
    private final Button language, spelling;
    private final LinearLayout composition, candidates, keys;
    private final HorizontalScrollView candidateScroller;
    private final boolean numeric, restricted, englishSuggestions;
    private final String enterLabel;
    private boolean chinese, shifted, symbols;

    NotebookKeyboardPanel(Context context, boolean chinese, boolean numeric, boolean restricted, boolean englishSuggestions, String enterLabel,
            Actions actions, OnTouchListener drag) {
        super(context);
        this.chinese = chinese;
        this.numeric = numeric;
        this.restricted = restricted;
        this.englishSuggestions = englishSuggestions;
        this.enterLabel = enterLabel;
        this.actions = actions;
        setOrientation(VERTICAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setPadding(dp(6), dp(4), dp(6), dp(6));
        setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 12));
        setAccessibilityPaneTitle("Scriflow keyboard");

        LinearLayout header = horizontal();
        language = button("", "", actions::switchLanguage, true);
        header.addView(language, new LayoutParams(dp(56), -1));
        NotebookIconButton grip = new NotebookIconButton(context, NotebookIconDrawable.Icon.MOVE, "Move keyboard");
        grip.setCircleVisible(false);
        grip.setFocusable(false);
        grip.setOnTouchListener(drag);
        header.addView(grip, new LayoutParams(0, -1, 1));
        NotebookIconButton close = new NotebookIconButton(context, NotebookIconDrawable.Icon.CLOSE, "Hide keyboard");
        close.setCircleVisible(false);
        close.setFocusable(false);
        close.setOnClickListener(view -> actions.hide());
        header.addView(close, new LayoutParams(dp(38), -1));
        addView(header, new LayoutParams(-1, 0, 0.85f));

        composition = horizontal();
        spelling = button("", "", actions::literal, false);
        spelling.setMaxWidth(dp(120));
        spelling.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        composition.addView(spelling, new LayoutParams(-2, -1));
        candidateScroller = new HorizontalScrollView(context);
        candidateScroller.setHorizontalScrollBarEnabled(false);
        candidateScroller.setOverScrollMode(OVER_SCROLL_NEVER);
        candidates = horizontal();
        candidateScroller.addView(candidates, new HorizontalScrollView.LayoutParams(-2, -1));
        composition.addView(candidateScroller, new LayoutParams(0, -1, 1));
        addView(composition, new LayoutParams(-1, 0, 1));

        keys = new LinearLayout(context);
        keys.setOrientation(VERTICAL);
        addView(keys, new LayoutParams(-1, 0, 4));
        renderKeys();
    }

    int height() { return dp(numeric ? 124 : symbols ? 232 : offersSuggestions() ? 228 : 194); }
    boolean composes() { return chinese && !symbols; }
    boolean offersSuggestions() { return !symbols && !restricted && (chinese || englishSuggestions); }

    void language(boolean value) {
        chinese = value;
        shifted = false;
        symbols = false;
        renderKeys();
        actions.resize();
    }

    void candidates(String text, List<Suggestion> values, boolean loading) {
        spelling.setText(text.isEmpty() ? "Type Pinyin" : text);
        spelling.setContentDescription(text.isEmpty() ? "Type Pinyin" : "Insert Pinyin as typed: " + text);
        spelling.setClickable(!text.isEmpty());
        candidates.removeAllViews();
        if (loading && !text.isEmpty()) {
            Button loadingLabel = button("Loading candidates…", "Loading candidates", null, false);
            candidates.addView(loadingLabel, new LayoutParams(-2, -1));
        }
        for (Suggestion candidate : values) {
            Button key = button(candidate.text, candidate.description, candidate.choose, false);
            key.setPadding(dp(9), 0, dp(9), 0);
            candidates.addView(key, new LayoutParams(-2, -1));
        }
        candidateScroller.scrollTo(0, 0);
    }

    private void renderKeys() {
        language.setText(chinese ? "中文" : "EN");
        language.setContentDescription(chinese ? "Switch to English" : "Switch to Chinese Pinyin");
        language.setVisibility(restricted ? INVISIBLE : VISIBLE);
        composition.setVisibility(offersSuggestions() ? VISIBLE : GONE);
        spelling.setVisibility(chinese ? VISIBLE : GONE);
        keys.setLayoutParams(new LayoutParams(-1, 0, numeric ? 2.5f : symbols ? 5 : 4));
        keys.removeAllViews();
        if (numeric) {
            characters(row(), "1234567890");
            LinearLayout controls = row();
            characters(controls, "-+.:/*#");
            editingKeys(controls);
        } else if (symbols) {
            characters(row(), "1234567890");
            characters(row(), "@#$%&-+()/");
            characters(row(), "[]{}<>^*=\\");
            characters(row(), "~`_|!?:;'\"");
            LinearLayout bottom = row();
            key(bottom, "ABC", "Letters", 1.4f, this::switchSymbols, true);
            character(bottom, ",");
            key(bottom, "Space", "Space", 4, actions::space, true);
            character(bottom, ".");
            editingKeys(bottom);
        } else {
            characters(row(), "qwertyuiop");
            LinearLayout home = row();
            spacer(home, 0.45f);
            characters(home, "asdfghjkl");
            spacer(home, 0.45f);
            LinearLayout low = row();
            if (chinese) key(low, "'", "Pinyin syllable separator", 1.4f, () -> actions.type("'"), true);
            else key(low, "⇧", shifted ? "Shift on" : "Shift", 1.4f, this::shift, true);
            characters(low, "zxcvbnm");
            backspace(low);
            LinearLayout bottom = row();
            key(bottom, "123", "Numbers and symbols", 1.5f, this::switchSymbols, true);
            character(bottom, chinese ? "，" : ",");
            key(bottom, "Space", "Space", 4, actions::space, true);
            character(bottom, chinese ? "。" : ".");
            enter(bottom);
        }
    }

    private void switchSymbols() {
        actions.literal();
        symbols = !symbols;
        shifted = false;
        renderKeys();
        actions.resize();
    }

    private void shift() {
        shifted = !shifted;
        renderKeys();
    }

    private void characters(LinearLayout row, String letters) {
        for (int i = 0; i < letters.length(); i++) {
            char letter = letters.charAt(i);
            character(row, String.valueOf(shifted ? Character.toUpperCase(letter) : letter));
        }
    }

    private void character(LinearLayout row, String text) {
        key(row, text, text, 1, () -> {
            actions.type(text);
            if (shifted && Character.isLetter(text.charAt(0))) shift();
        }, false);
    }

    private void editingKeys(LinearLayout row) {
        backspace(row);
        enter(row);
    }

    private void backspace(LinearLayout row) {
        key(row, "⌫", "Backspace", 1.4f, actions::backspace, true);
    }

    private void enter(LinearLayout row) {
        key(row, enterLabel, "↵".equals(enterLabel) ? "Enter" : enterLabel, 1.55f, actions::enter, true);
    }

    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout row() {
        LinearLayout row = horizontal();
        keys.addView(row, new LayoutParams(-1, 0, 1));
        return row;
    }

    private void spacer(LinearLayout row, float weight) {
        row.addView(new View(getContext()), new LayoutParams(0, -1, weight));
    }

    private void key(LinearLayout row, String label, String description, float width, Runnable click, boolean action) {
        LayoutParams size = new LayoutParams(0, -1, width);
        size.setMargins(dp(1), dp(1), dp(1), dp(1));
        row.addView(button(label, description, click, action), size);
    }

    private Button button(String label, String name, Runnable click, boolean action) {
        Button key = new NotebookButton(getContext());
        key.setFocusable(false);
        key.setText(label);
        key.setTextColor(Color.BLACK);
        key.setTextSize(action ? 13 : 16);
        key.setTypeface(Typeface.DEFAULT, action ? Typeface.BOLD : Typeface.NORMAL);
        key.setSingleLine(true);
        key.setGravity(Gravity.CENTER);
        key.setPadding(dp(3), 0, dp(3), 0);
        key.setIncludeFontPadding(false);
        android.graphics.drawable.GradientDrawable background = NotebookUi.rounded(getResources().getDisplayMetrics().density, 5);
        background.setColor(action ? 0xffeeeeee : Color.WHITE);
        key.setBackground(background);
        key.setContentDescription(name);
        if (click != null) key.setOnClickListener(view -> click.run());
        return key;
    }

    private int dp(float amount) { return Math.round(amount * getResources().getDisplayMetrics().density); }
}
