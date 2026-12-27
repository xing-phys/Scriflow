package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipDescription;
import android.view.inputmethod.InputContentInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import android.widget.Toast;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** A touchable app panel keeps key focus in the current editor. */
final class NotebookFloatingKeyboard implements NotebookKeyboardPanel.Actions, View.OnAttachStateChangeListener {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<NotebookFloatingKeyboard> active = new WeakReference<>(null);
    private static NotebookPinyin dictionary;
    private static NotebookEnglishWords english;
    private static boolean opening, dictionaryRequested, dictionaryLoading, englishRequested;

    private final Activity activity;
    private final View target, decor;
    private final ViewTreeObserver observer;
    private final WindowManager windows;
    private final WindowManager.LayoutParams position;
    private final SharedPreferences prefs;
    private final SharedPreferences shortcuts;
    private final boolean personalize, completeEnglish, password, allowHistory, acceptsPng;
    private final NotebookKeyboardPanel panel;
    private NotebookHandwritingPad handwriting;
    private final InputConnection input;
    private final int editorAction;
    private final Rect usable = new Rect();
    private final Rect bounds = new Rect();
    private final Rect editorBounds = new Rect();
    private final boolean multiline;
    private final int slop;
    private final View.OnLayoutChangeListener layout = (v, l, t, r, b, ol, ot, or, ob) -> place();
    private final ViewTreeObserver.OnWindowFocusChangeListener windowFocus = focused -> {
        if (!focused) hide();
    };
    private final ViewTreeObserver.OnGlobalFocusChangeListener viewFocus = (oldView, newView) -> focusChanged(newView);
    private final Runnable readEditor = this::readEditorSuggestions;
    private volatile boolean closed;
    private boolean chinese, moved, dragging;
    private float fractionX, fractionY, downX, downY;
    private int startX, startY;
    private int editorRevision;
    private String pinyin = "";
    private List<NotebookPinyin.Candidate> candidates = Collections.emptyList();

    static boolean show(View target) { return show(target, null); }

    static boolean show(View target, Rect fieldBounds) {
        if (opening || !ready(target)) return false;
        NotebookFloatingKeyboard current = active.get();
        if (current != null && current.target == target) {
            if (fieldBounds != null && !fieldBounds.equals(current.editorBounds)) {
                current.editorBounds.set(fieldBounds);
                current.place();
            }
            current.scheduleEditorSuggestions();
            return true;
        }
        Activity owner = NotebookPopupHost.activity(target.getContext());
        if (owner == null || owner.isFinishing() || owner.isDestroyed()) return false;
        // Gecko can request soft input again while creating its input connection.
        opening = true;
        try {
            EditorInfo info = new EditorInfo();
            InputConnection connection = target.onCreateInputConnection(info);
            if (connection == null || !ready(target)) return false;
            if (current != null) current.hide();
            NotebookFloatingKeyboard keyboard = new NotebookFloatingKeyboard(owner, target, connection, info, fieldBounds);
            active = new WeakReference<>(keyboard);
            return keyboard.open();
        } finally {
            opening = false;
        }
    }

    private static boolean ready(View target) {
        return target.isShown() && target.hasFocus() && target.hasWindowFocus() && target.getApplicationWindowToken() != null;
    }

    static void hide(View target) {
        NotebookFloatingKeyboard current = active.get();
        if (current != null && current.target == target) current.hide();
    }

    static boolean dismiss(Activity owner) {
        NotebookFloatingKeyboard current = active.get();
        if (current == null || current.activity != owner) return false;
        current.hide();
        return true;
    }

    static boolean isShowing(View target) {
        NotebookFloatingKeyboard current = active.get();
        return current != null && current.target == target;
    }

    static boolean hasPendingHandwriting(Activity owner) {
        NotebookFloatingKeyboard current = active.get();
        return current != null && current.activity == owner && current.handwriting != null
            && current.handwriting.hasPendingInput();
    }

    static void editorChanged(View target, boolean selected) {
        NotebookFloatingKeyboard current = active.get();
        if (current == null || current.target != target) return;
        current.panel.selection(selected && !current.password);
        current.scheduleEditorSuggestions();
    }

    static boolean back(View target, int key, KeyEvent event) {
        if (key != KeyEvent.KEYCODE_BACK || !isShowing(target)) return false;
        NotebookFloatingKeyboard current = active.get();
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && current != null && !current.panel.closeHistory())
            hide(target);
        return true;
    }

    @SuppressLint("RtlHardcoded") // The drag coordinates are measured from the physical left screen edge.
    private NotebookFloatingKeyboard(Activity activity, View target, InputConnection input, EditorInfo info, Rect fieldBounds) {
        this.activity = activity;
        this.target = target;
        this.input = input;
        decor = activity.getWindow().getDecorView();
        observer = target.getViewTreeObserver();
        windows = activity.getWindowManager();
        prefs = activity.getSharedPreferences("floating-keyboard", Context.MODE_PRIVATE);
        shortcuts = NotebookKeyboardShortcuts.preferences(activity);
        slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        moved = prefs.contains("x");
        fractionX = prefs.getFloat("x", 0.5f);
        fractionY = prefs.getFloat("y", 1f);
        if (fieldBounds != null) editorBounds.set(fieldBounds);
        int kind = info.inputType & InputType.TYPE_MASK_CLASS;
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        boolean numeric = kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE
            || kind == InputType.TYPE_CLASS_DATETIME;
        password = NotebookClipboard.password(info.inputType);
        chinese = !numeric && !password && prefs.getBoolean("chinese", false);
        personalize = !numeric && !password && (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0;
        completeEnglish = kind == InputType.TYPE_CLASS_TEXT && !password
            && (info.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0
            && variation != InputType.TYPE_TEXT_VARIATION_URI && variation != InputType.TYPE_TEXT_VARIATION_FILTER
            && variation != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS && variation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS;
        multiline = (info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        editorAction = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 ? EditorInfo.IME_ACTION_NONE
            : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        allowHistory = NotebookClipboard.allowHistory(target, info.inputType, info.imeOptions)
            && (activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) == 0;
        acceptsPng = info.contentMimeTypes != null && java.util.Arrays.stream(info.contentMimeTypes)
            .anyMatch(type -> ClipDescription.compareMimeTypes("image/png", type));
        panel = new NotebookKeyboardPanel(activity, chinese, numeric, numeric || password,
            completeEnglish || personalize, allowHistory, actionLabel(), this, this::drag);
        panel.selection(!password && info.initialSelStart >= 0 && info.initialSelEnd >= 0
            && info.initialSelStart != info.initialSelEnd);

        position = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        position.flags |= activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE;
        position.token = target.getApplicationWindowToken();
        position.gravity = Gravity.TOP | Gravity.LEFT;
        position.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        position.setTitle("Scriflow keyboard");
    }

    private boolean open() {
        place();
        try {
            windows.addView(panel, position);
        } catch (WindowManager.BadTokenException staleWindow) {
            hide();
            return false;
        }
        target.addOnAttachStateChangeListener(this);
        observer.addOnWindowFocusChangeListener(windowFocus);
        observer.addOnGlobalFocusChangeListener(viewFocus);
        decor.addOnLayoutChangeListener(layout);
        publishBounds();
        refreshCandidates();
        return true;
    }

    private void focusChanged(View next) {
        if (target.hasFocus()) return;
        hide();
        if (next instanceof NotebookEditText) ((NotebookEditText) next).openKeyboard();
    }

    @Override public void onViewAttachedToWindow(View view) { }

    @Override public void onViewDetachedFromWindow(View view) { hide(); }

    @Override public void hide() {
        if (closed) return;
        closed = true;
        if (active.get() == this) active.clear();
        MAIN.removeCallbacks(readEditor);
        closeHandwriting();
        decor.removeOnLayoutChangeListener(layout);
        target.removeOnAttachStateChangeListener(this);
        if (observer.isAlive()) {
            observer.removeOnWindowFocusChangeListener(windowFocus);
            observer.removeOnGlobalFocusChangeListener(viewFocus);
        }
        if (panel.getParent() != null) windows.removeViewImmediate(panel);
        if (activity instanceof NotebookActivity) ((NotebookActivity) activity).floatingKeyboardBoundsChanged(new Rect());
    }

    @Override public void resize() {
        place();
        refreshCandidates();
    }

    private void place() {
        if (closed || dragging) return;
        decor.getWindowVisibleDisplayFrame(usable);
        int[] location = new int[2];
        decor.getLocationOnScreen(location);
        Rect pane = new Rect(location[0], location[1], location[0] + decor.getWidth(), location[1] + decor.getHeight());
        if (!usable.intersect(pane)) usable.set(pane);
        if (usable.width() > dp(16) && usable.height() > dp(16)) usable.inset(dp(6), dp(6));

        position.width = Math.max(1, Math.min(dp(392), usable.width()));
        position.height = Math.max(1, Math.min(panel.height(), usable.height()));
        int x = usable.left + Math.round(fractionX * (usable.width() - position.width));
        int y = usable.top + Math.round(fractionY * (usable.height() - position.height));
        if (!moved) {
            Rect field = new Rect(editorBounds);
            if (field.isEmpty() && target instanceof EditText && target.getGlobalVisibleRect(field)) {
                target.getRootView().getLocationOnScreen(location);
                field.offset(location[0], location[1]);
            }
            if (Rect.intersects(field, new Rect(x, y, x + position.width, y + position.height))) {
                int above = field.top - dp(8) - position.height;
                int below = field.bottom + dp(8);
                if (above >= usable.top) y = above;
                else if (below + position.height <= usable.bottom) y = below;
            }
        }
        move(x, y);
    }

    private void move(int x, int y) {
        int left = Math.max(usable.left, Math.min(x, usable.right - position.width));
        int top = Math.max(usable.top, Math.min(y, usable.bottom - position.height));
        bounds.set(left, top, left + position.width, top + position.height);
        position.x = left;
        position.y = top;
        if (panel.getParent() != null) {
            windows.updateViewLayout(panel, position);
            publishBounds();
        }
    }

    private void publishBounds() {
        if (activity instanceof NotebookActivity) ((NotebookActivity) activity).floatingKeyboardBoundsChanged(bounds);
    }

    private boolean drag(View handle, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX(); downY = event.getRawY();
                startX = bounds.left; startY = bounds.top;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downX, dy = event.getRawY() - downY;
                if (!dragging && (Math.hypot(dx, dy) < slop || handwriting != null && !handwriting.startMove())) return true;
                dragging = true;
                move(startX + Math.round(dx), startY + Math.round(dy));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    moved = true;
                    fractionX = fraction(bounds.left - usable.left, usable.width() - bounds.width());
                    fractionY = fraction(bounds.top - usable.top, usable.height() - bounds.height());
                    prefs.edit().putFloat("x", fractionX).putFloat("y", fractionY).apply();
                    if (handwriting != null) handwriting.finishMove();
                }
                return true;
            default:
                return true;
        }
    }

    private static float fraction(int value, int range) { return range <= 0 ? 0 : (float) value / range; }

    @Override public void switchLanguage() {
        if (handwriting != null) {
            closeHandwriting();
            panel.handwriting(false);
            return;
        }
        literal();
        chinese = !chinese;
        prefs.edit().putBoolean("chinese", chinese).apply();
        panel.language(chinese);
    }

    @Override public void copySelection(boolean cut) {
        if (password) return;
        operate(connection -> {
            // Recheck on the editor thread. With no selection some editors cut the whole field.
            CharSequence selected = connection.getSelectedText(0);
            if (selected == null || selected.length() == 0) return;
            String snapshot = selected.toString();
            if (connection.performContextMenuAction(cut ? android.R.id.cut : android.R.id.copy)
                    && allowHistory && !(target instanceof EditText)) MAIN.post(() -> NotebookClipboard.rememberText(snapshot));
        });
    }

    @Override public void paste() {
        if (closed || !ready(target)) return;
        NotebookClipboard.read(activity, allowHistory, this::pasteItem, this::pasteProblem);
    }

    private void pasteProblem(String problem) {
        if (!closed) Toast.makeText(activity, problem, Toast.LENGTH_SHORT).show();
    }

    @Override public void pasteItem(NotebookClipboard.Entry entry) {
        if (closed || !ready(target)) return;
        if (entry.text != null) {
            literal();
            insert(entry.text);
            return;
        }
        Runnable unsupported = () -> pasteProblem("This field does not accept pasted images.");
        if (password) { unsupported.run(); return; }
        Runnable nativePaste = () -> {
            if (closed || !ready(target)) return;
            if (!acceptsPng || entry.uri == null) { unsupported.run(); return; }
            InputContentInfo content = new InputContentInfo(entry.uri,
                new ClipDescription("Note selection", new String[]{"image/png"}), null);
            operate(connection -> {
                try {
                    // Scriflow owns both the PNG provider and this in-process connection.
                    if (connection.commitContent(content, 0, null)) return;
                } catch (RuntimeException unavailable) { /* Stale attachment or editor. */ }
                MAIN.post(unsupported);
            });
        };
        if (target instanceof NotebookClipboard.ImageTarget
                && ((NotebookClipboard.ImageTarget) target).pasteImage(entry.image, nativePaste)) return;
        nativePaste.run();
    }

    @Override public void handwrite() {
        if (closed || handwriting != null || !ready(target)) return;
        if (activity instanceof NotebookActivity && !((NotebookActivity) activity).beginKeyboardHandwriting()) return;
        literal();
        editorRevision++;
        MAIN.removeCallbacks(readEditor);
        handwriting = new NotebookHandwritingPad(activity, panel.writingArea(), new NotebookHandwritingPad.Listener() {
            @Override public void candidates(String status, List<String> words) {
                NotebookHandwritingPad current = handwriting;
                if (current == null) return;
                List<NotebookKeyboardPanel.Suggestion> choices = new ArrayList<>();
                for (String word : words)
                    choices.add(new NotebookKeyboardPanel.Suggestion(word, "Insert " + word, () -> current.select(word)));
                panel.handwritingCandidates(status, choices);
            }

            @Override public void insert(String text, Consumer<Boolean> completion) {
                if (!operate(connection -> {
                    boolean inserted = connection.commitText(text, 1);
                    MAIN.post(() -> completion.accept(inserted));
                })) completion.accept(false);
            }
        });
        panel.handwriting(true);
        handwriting.open();
    }

    @Override public void undoInk() {
        if (handwriting != null) handwriting.undo();
    }

    @Override public void clearInk() {
        if (handwriting != null) handwriting.clear();
    }

    private void closeHandwriting() {
        if (handwriting == null) return;
        NotebookHandwritingPad old = handwriting;
        handwriting = null;
        old.close();
    }

    @Override public void type(String text) {
        if (panel.composes() && (text.charAt(0) >= 'a' && text.charAt(0) <= 'z' || "'".equals(text))) {
            if ("'".equals(text) && (pinyin.isEmpty() || pinyin.endsWith("'"))) return;
            if (pinyin.length() == NotebookPinyin.MAX_INPUT) literal();
            pinyin += text;
            refreshCandidates();
        } else {
            if (!pinyin.isEmpty()) {
                acceptCandidate();
                literal();
            }
            insert(text);
        }
    }

    @Override public void space() {
        if (pinyin.isEmpty()) insert(" ");
        else acceptCandidate();
    }

    @Override public void backspace() {
        if (pinyin.isEmpty()) sendKey(KeyEvent.KEYCODE_DEL);
        else {
            pinyin = pinyin.substring(0, pinyin.length() - 1);
            refreshCandidates();
        }
    }

    @Override public void enter() {
        if (!pinyin.isEmpty()) { acceptCandidate(); return; }
        if (editorAction != EditorInfo.IME_ACTION_NONE && editorAction != EditorInfo.IME_ACTION_UNSPECIFIED) {
            operate(connection -> {
                connection.performEditorAction(editorAction);
                if (editorAction == EditorInfo.IME_ACTION_DONE) MAIN.post(this::hide);
            });
        } else if (multiline) insert("\n");
        else sendKey(KeyEvent.KEYCODE_ENTER);
    }

    @Override public void literal() {
        if (pinyin.isEmpty()) return;
        insert(pinyin);
        pinyin = "";
        refreshCandidates();
    }

    private void choose(NotebookPinyin.Candidate candidate) {
        String spelling = pinyin.substring(0, candidate.consumed);
        operate(connection -> {
            if (connection.commitText(candidate.word, 1) && personalize) {
                MAIN.post(() -> prefs.edit().putString("pinyinHistory",
                    NotebookPinyin.remember(prefs.getString("pinyinHistory", ""), spelling, candidate.word)).apply());
            }
        });
        pinyin = pinyin.substring(candidate.consumed);
        refreshCandidates();
    }

    private void acceptCandidate() {
        if (candidates.isEmpty()) literal(); else choose(candidates.get(0));
    }

    private void refreshCandidates() {
        if (handwriting != null) return;
        editorRevision++;
        MAIN.removeCallbacks(readEditor);
        if (!panel.composes()) {
            candidates = Collections.emptyList();
            panel.candidates("", Collections.emptyList(), false);
            if (!panel.offersSuggestions()) return;
            if (completeEnglish && !englishRequested) {
                englishRequested = true;
                Context app = activity.getApplicationContext();
                new Thread(() -> loadEnglish(app), "Scriflow English words").start();
            }
            scheduleEditorSuggestions();
            return;
        }
        if (!dictionaryRequested) {
            dictionaryRequested = dictionaryLoading = true;
            Context app = activity.getApplicationContext();
            new Thread(() -> loadDictionary(app), "Scriflow Pinyin").start();
        }
        String typed = pinyin;
        candidates = dictionary == null ? Collections.emptyList() : dictionary.candidates(typed);
        if (personalize && !typed.isEmpty())
            candidates = NotebookPinyin.personalize(candidates, typed, prefs.getString("pinyinHistory", ""));
        List<NotebookKeyboardPanel.Suggestion> suggestions = new ArrayList<>();
        String expansion = shortcut(typed);
        if (expansion != null) suggestions.add(shortcutSuggestion(typed, expansion, () -> {
            if (!pinyin.equals(typed)) return;
            insert(expansion);
            pinyin = "";
            refreshCandidates();
        }));
        for (NotebookPinyin.Candidate candidate : candidates)
            suggestions.add(new NotebookKeyboardPanel.Suggestion(candidate.word, candidate.word, () -> {
                if (pinyin.equals(typed)) choose(candidate);
            }));
        panel.candidates(typed, suggestions, dictionaryLoading);
    }

    private String shortcut(String typed) {
        return personalize && !typed.isEmpty() ? NotebookKeyboardShortcuts.expansion(shortcuts, typed) : null;
    }

    private static NotebookKeyboardPanel.Suggestion shortcutSuggestion(String typed, String expansion, Runnable choose) {
        int end = expansion.offsetByCodePoints(0, Math.min(28, expansion.codePointCount(0, expansion.length())));
        String preview = expansion.substring(0, end).replace('\n', ' ');
        if (end < expansion.length()) preview += "…";
        return new NotebookKeyboardPanel.Suggestion(typed + " → " + preview,
            "Expand shortcut " + typed, choose);
    }

    private void scheduleEditorSuggestions() {
        if (closed || handwriting != null || chinese || !panel.offersSuggestions()) return;
        editorRevision++;
        MAIN.removeCallbacks(readEditor);
        MAIN.postDelayed(readEditor, 40);
    }

    private void readEditorSuggestions() {
        int request = editorRevision;
        operate(connection -> {
            String prefix = editorPrefix(connection);
            MAIN.post(() -> {
                if (!closed && request == editorRevision && !chinese && panel.offersSuggestions())
                    showEditorSuggestions(prefix);
            });
        });
    }

    private static String editorPrefix(InputConnection connection) {
        CharSequence selected = connection.getSelectedText(0);
        if (selected != null && selected.length() != 0) return "";
        return NotebookEnglishWords.prefix(connection.getTextBeforeCursor(NotebookEnglishWords.CONTEXT_LENGTH, 0),
            connection.getTextAfterCursor(2, 0));
    }

    private void showEditorSuggestions(String prefix) {
        List<NotebookKeyboardPanel.Suggestion> suggestions = new ArrayList<>();
        String expansion = shortcut(prefix);
        if (expansion != null)
            suggestions.add(shortcutSuggestion(prefix, expansion, () -> acceptEditorSuggestion(prefix, expansion, true)));
        if (completeEnglish && english != null) {
            for (String word : english.complete(prefix)) {
                suggestions.add(new NotebookKeyboardPanel.Suggestion(word, "Complete " + word,
                    () -> acceptEditorSuggestion(prefix, word.substring(prefix.length()), false)));
            }
        }
        panel.candidates("", suggestions, false);
    }

    private void acceptEditorSuggestion(String prefix, String text, boolean replace) {
        if (chinese || !panel.offersSuggestions()) return;
        operate(connection -> {
            // A delayed tap must still refer to the unselected word at the caret.
            if (!prefix.equals(editorPrefix(connection))) return;
            if (!replace) {
                connection.commitText(text, 1);
                return;
            }
            connection.beginBatchEdit();
            try {
                if (connection.deleteSurroundingText(prefix.length(), 0) && !connection.commitText(text, 1))
                    connection.commitText(prefix, 1);
            } finally {
                connection.endBatchEdit();
            }
        });
        scheduleEditorSuggestions();
    }

    private static void loadEnglish(Context app) {
        NotebookEnglishWords loaded = null;
        try (InputStream source = app.getAssets().open(NotebookEnglishWords.ASSET)) {
            loaded = new NotebookEnglishWords(source);
        } catch (IOException | IllegalArgumentException error) {
            Log.w("ScriflowKeyboard", "Could not load the English dictionary", error);
        }
        NotebookEnglishWords result = loaded;
        MAIN.post(() -> {
            english = result;
            NotebookFloatingKeyboard keyboard = active.get();
            if (keyboard != null) keyboard.scheduleEditorSuggestions();
        });
    }

    private static void loadDictionary(Context app) {
        NotebookPinyin loaded = null;
        try (InputStream source = app.getAssets().open(NotebookPinyin.ASSET)) {
            loaded = new NotebookPinyin(source);
        } catch (IOException | IllegalArgumentException error) {
            Log.w("ScriflowKeyboard", "Could not load the Pinyin dictionary", error);
        }
        NotebookPinyin result = loaded;
        MAIN.post(() -> {
            dictionary = result;
            dictionaryLoading = false;
            NotebookFloatingKeyboard keyboard = active.get();
            if (keyboard != null) keyboard.refreshCandidates();
        });
    }

    private String actionLabel() {
        switch (editorAction) {
            case EditorInfo.IME_ACTION_GO: return "Go";
            case EditorInfo.IME_ACTION_SEARCH: return "Search";
            case EditorInfo.IME_ACTION_SEND: return "Send";
            case EditorInfo.IME_ACTION_NEXT: return "Next";
            case EditorInfo.IME_ACTION_PREVIOUS: return "Prev";
            case EditorInfo.IME_ACTION_DONE: return "Done";
            default: return "↵";
        }
    }

    private void insert(String text) {
        operate(connection -> connection.commitText(text, 1));
        scheduleEditorSuggestions();
    }

    private void sendKey(int key) {
        long now = SystemClock.uptimeMillis();
        operate(connection -> {
            for (int action : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
                KeyEvent event = new KeyEvent(now, now, action, key, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD,
                    0, KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE);
                if (target instanceof EditText) target.dispatchKeyEvent(event);
                else connection.sendKeyEvent(event);
            }
        });
        scheduleEditorSuggestions();
    }

    private boolean operate(Consumer<InputConnection> operation) {
        if (closed || !target.hasFocus() || !target.hasWindowFocus() || !target.isShown()) return false;
        Handler handler = input.getHandler();
        if (handler != null && handler.getLooper() != Looper.myLooper()) {
            return handler.post(() -> { if (!closed) operation.accept(input); });
        }
        operation.accept(input);
        return true;
    }

    private int dp(float value) { return Math.round(value * panel.getResources().getDisplayMetrics().density); }

}
