package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.ImageView;
import android.widget.TextView;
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
        void handwrite();
        void copySelection(boolean cut);
        void paste();
        void pasteItem(NotebookClipboard.Entry entry);
        void undoInk();
        void clearInk();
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
    private final NotebookIconButton pen, copy, cut, undo, clear, recent;
    private final LinearLayout header, history;
    private final LinearLayout composition, candidates, keys;
    private final HorizontalScrollView candidateScroller;
    private final FrameLayout writingArea;
    private final boolean numeric, restricted, englishSuggestions;
    private final String enterLabel;
    private boolean chinese, shifted, symbols, handwriting;

    NotebookKeyboardPanel(Context context, boolean chinese, boolean numeric, boolean restricted, boolean englishSuggestions, boolean allowHistory, String enterLabel,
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

        header = horizontal();
        language = tab("", "", actions::switchLanguage, true);
        header.addView(language, new LayoutParams(dp(56), -1));
        pen = headerButton(header, NotebookIconDrawable.Icon.PEN, "Handwrite Chinese", actions::handwrite);
        headerButton(header, NotebookIconDrawable.Icon.PASTE, "Paste text or image", actions::paste);
        recent = allowHistory ? headerButton(header, NotebookIconDrawable.Icon.HISTORY, "Recent clipboard", this::showHistory) : null;
        copy = headerButton(header, NotebookIconDrawable.Icon.COPY, "Copy selected text", () -> actions.copySelection(false));
        cut = headerButton(header, NotebookIconDrawable.Icon.CUT, "Cut selected text", () -> actions.copySelection(true));
        selection(false);
        NotebookIconButton grip = new NotebookIconButton(context, NotebookIconDrawable.Icon.MOVE, "Move keyboard");
        grip.setCircleVisible(false);
        grip.setFocusable(false);
        grip.setOnTouchListener(drag);
        header.addView(grip, new LayoutParams(0, -1, 1));
        undo = headerButton(header, NotebookIconDrawable.Icon.UNDO, "Undo handwriting stroke", actions::undoInk);
        clear = headerButton(header, NotebookIconDrawable.Icon.DELETE, "Clear handwriting pad", actions::clearInk);
        headerButton(header, NotebookIconDrawable.Icon.CLOSE, "Hide keyboard", actions::hide);
        addView(header, new LayoutParams(-1, 0, 0.85f));

        composition = horizontal();
        spelling = tab("", "", actions::literal, false);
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
        writingArea = new FrameLayout(context);
        writingArea.setContentDescription("Chinese handwriting pad");
        writingArea.setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 5));
        // Keep the opaque native surface's square corners inside the rounded outline.
        int inkInset = dp(4);
        writingArea.setPadding(inkInset, inkInset, inkInset, inkInset);
        addView(writingArea, new LayoutParams(-1, 0, 4));
        history = new LinearLayout(context);
        history.setOrientation(VERTICAL);
        history.setVisibility(GONE);
        addView(history, new LayoutParams(-1, -1));
        renderKeys();
    }

    private void showHistory() {
        if (handwriting) return;
        header.setVisibility(GONE);
        composition.setVisibility(GONE);
        keys.setVisibility(GONE);
        history.removeAllViews();
        history.setVisibility(VISIBLE);
        LinearLayout bar = horizontal();
        headerButton(bar, NotebookIconDrawable.Icon.PREVIOUS, "Return to keyboard", this::closeHistory);
        TextView title = new TextView(getContext());
        title.setText("Recent clipboard");
        title.setTextColor(Color.BLACK);
        title.setGravity(Gravity.CENTER);
        bar.addView(title, new LayoutParams(0, -1, 1));
        headerButton(bar, NotebookIconDrawable.Icon.DELETE, "Clear recent clipboard", () -> {
            NotebookClipboard.clearHistory();
            showHistory();
        });
        history.addView(bar, new LayoutParams(-1, dp(38)));
        ScrollView scroll = new ScrollView(getContext());
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout items = new LinearLayout(getContext());
        items.setOrientation(VERTICAL);
        scroll.addView(items, new ScrollView.LayoutParams(-1, -2));
        history.addView(scroll, new LayoutParams(-1, 0, 1));
        List<NotebookClipboard.Entry> entries = NotebookClipboard.history();
        if (entries.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(Color.BLACK);
            empty.setText("No recent text or images");
            items.addView(empty, new LayoutParams(-1, dp(54)));
        }
        for (NotebookClipboard.Entry entry : entries) {
            LinearLayout item = horizontal();
            item.setPadding(dp(8), 0, dp(8), 0);
            item.setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 6));
            if (entry.preview != null) {
                ImageView image = new ImageView(getContext());
                image.setImageBitmap(entry.preview);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                item.addView(image, new LayoutParams(dp(84), -1));
            }
            TextView label = new TextView(getContext());
            label.setTextColor(Color.BLACK);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setText(entry.text == null ? "Image · " + entry.image.name : entry.text.substring(0, Math.min(160, entry.text.length())));
            item.addView(label, new LayoutParams(0, -2, 1));
            item.setOnClickListener(v -> { closeHistory(); actions.pasteItem(entry); });
            LayoutParams size = new LayoutParams(-1, dp(entry.preview == null ? 48 : 64));
            size.bottomMargin = dp(4);
            items.addView(item, size);
        }
    }

    boolean closeHistory() {
        if (history.getVisibility() != VISIBLE) return false;
        history.setVisibility(GONE);
        history.removeAllViews();
        header.setVisibility(VISIBLE);
        composition.setVisibility(offersSuggestions() ? VISIBLE : GONE);
        keys.setVisibility(VISIBLE);
        return true;
    }

    int height() { return dp(handwriting ? 228 : numeric ? 124 : symbols ? 232 : offersSuggestions() ? 228 : 194); }
    boolean composes() { return !handwriting && chinese && !symbols; }
    boolean offersSuggestions() { return !handwriting && !symbols && !restricted && (chinese || englishSuggestions); }
    FrameLayout writingArea() { return writingArea; }

    void selection(boolean selected) {
        copy.setVisibility(selected ? VISIBLE : GONE);
        cut.setVisibility(selected ? VISIBLE : GONE);
    }

    void handwriting(boolean value) {
        handwriting = value;
        renderKeys();
        actions.resize();
    }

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
        suggestions(loading && !text.isEmpty() ? "Loading candidates…" : "", values);
    }

    void handwritingCandidates(String status, List<Suggestion> values) {
        suggestions(status, values);
    }

    private void suggestions(String status, List<Suggestion> values) {
        candidates.removeAllViews();
        if (!status.isEmpty()) {
            TextView message = new TextView(getContext());
            message.setText(status);
            message.setTextSize(14);
            message.setTextColor(Color.DKGRAY);
            message.setSingleLine(true);
            message.setGravity(Gravity.CENTER_VERTICAL);
            message.setPadding(dp(8), 0, dp(8), 0);
            candidates.addView(message, new LayoutParams(-2, -1));
        }
        for (Suggestion candidate : values) {
            candidates.addView(tab(candidate.text, candidate.description, candidate.choose, false), new LayoutParams(-2, -1));
        }
        candidateScroller.scrollTo(0, 0);
    }

    private void renderKeys() {
        language.setText(handwriting ? "ABC" : chinese ? "中文" : "EN");
        language.setContentDescription(handwriting ? "Return to keyboard" : chinese ? "Switch to English" : "Switch to Chinese Pinyin");
        language.setVisibility(restricted ? INVISIBLE : VISIBLE);
        pen.setVisibility(!handwriting && !restricted ? VISIBLE : GONE);
        if (recent != null) recent.setVisibility(handwriting ? GONE : VISIBLE);
        undo.setVisibility(handwriting ? VISIBLE : GONE);
        clear.setVisibility(handwriting ? VISIBLE : GONE);
        composition.setVisibility(handwriting || offersSuggestions() ? VISIBLE : GONE);
        spelling.setVisibility(composes() ? VISIBLE : GONE);
        writingArea.setVisibility(handwriting ? VISIBLE : GONE);
        keys.setVisibility(handwriting ? GONE : VISIBLE);
        if (handwriting) return;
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
        Button delete = key(row, "⌫", "Backspace", 1.4f, actions::backspace, true);
        class Repeat implements Runnable {
            int ticks;
            @Override public void run() {
                if (!delete.isPressed() || !delete.isAttachedToWindow() || !delete.isShown()) return;
                actions.backspace();
                delete.postDelayed(this, ++ticks < 10 ? 34 : 20);
            }
        }
        Repeat repeat = new Repeat();
        // Let Android recognize taps and long presses. Consuming the long click
        // prevents another deletion on release, even between repeat ticks.
        delete.setOnLongClickListener(view -> { repeat.ticks = 0; repeat.run(); return true; });
        delete.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() != MotionEvent.ACTION_MOVE || event.getPointerCount() != 1)
                delete.removeCallbacks(repeat);
            return false;
        });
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

    private Button key(LinearLayout row, String label, String description, float width, Runnable click, boolean action) {
        LayoutParams size = new LayoutParams(0, -1, width);
        size.setMargins(dp(1), dp(1), dp(1), dp(1));
        Button button=button(label, description, click, action, false);
        row.addView(button,size);
        return button;
    }

    private NotebookIconButton headerButton(LinearLayout row, NotebookIconDrawable.Icon icon, String name, Runnable click) {
        NotebookIconButton button = new NotebookIconButton(getContext(), icon, name);
        button.setCircleVisible(false);
        button.setFocusable(false);
        button.setOnClickListener(view -> click.run());
        row.addView(button, new LayoutParams(dp(38), -1));
        return button;
    }

    private Button tab(String label, String name, Runnable click, boolean action) {
        return button(label, name, click, action, true);
    }

    private Button button(String label, String name, Runnable click, boolean action, boolean compact) {
        Button key = new NotebookButton(getContext());
        key.setFocusable(false);
        key.setText(label);
        key.setTextColor(Color.BLACK);
        key.setTextSize(action ? 13 : 16);
        key.setTypeface(Typeface.DEFAULT, action ? Typeface.BOLD : Typeface.NORMAL);
        key.setSingleLine(true);
        key.setGravity(Gravity.CENTER);
        key.setIncludeFontPadding(false);
        GradientDrawable background = NotebookUi.rounded(getResources().getDisplayMetrics().density, 5);
        if (compact) {
            // Separate the outlines while keeping the full height available for taps.
            int side = dp(3), vertical = dp(4);
            key.setBackground(new InsetDrawable(background, side, vertical, side, vertical));
        } else key.setBackground(background);
        int padding = dp(compact ? 8 : 3);
        key.setPadding(padding, 0, padding, 0);
        key.setContentDescription(name);
        if (click != null) key.setOnClickListener(view -> click.run());
        return key;
    }

    private int dp(float amount) { return Math.round(amount * getResources().getDisplayMetrics().density); }
}
