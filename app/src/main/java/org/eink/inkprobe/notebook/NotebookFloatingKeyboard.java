package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.app.Activity;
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
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** A touchable app panel keeps key focus in the current editor. */
final class NotebookFloatingKeyboard implements NotebookKeyboardPanel.Actions, View.OnAttachStateChangeListener {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<NotebookFloatingKeyboard> active = new WeakReference<>(null);
    private static NotebookPinyin dictionary;
    private static boolean opening, dictionaryRequested, dictionaryLoading;

    private final Activity activity;
    private final View target, decor;
    private final ViewTreeObserver observer;
    private final WindowManager windows;
    private final WindowManager.LayoutParams position;
    private final SharedPreferences prefs;
    private final boolean learnPhrases;
    private final NotebookKeyboardPanel panel;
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
    private volatile boolean closed;
    private boolean chinese, moved, dragging;
    private float fractionX, fractionY, downX, downY;
    private int startX, startY;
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

    static boolean back(View target, int key, KeyEvent event) {
        if (key != KeyEvent.KEYCODE_BACK || !isShowing(target)) return false;
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) hide(target);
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
        slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        moved = prefs.contains("x");
        fractionX = prefs.getFloat("x", 0.5f);
        fractionY = prefs.getFloat("y", 1f);
        if (fieldBounds != null) editorBounds.set(fieldBounds);
        int kind = info.inputType & InputType.TYPE_MASK_CLASS;
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        boolean numeric = kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE
            || kind == InputType.TYPE_CLASS_DATETIME;
        boolean password = kind == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
            || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        chinese = !numeric && !password && prefs.getBoolean("chinese", false);
        learnPhrases = !numeric && !password && (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0;
        multiline = (info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        editorAction = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 ? EditorInfo.IME_ACTION_NONE
            : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        panel = new NotebookKeyboardPanel(activity, chinese, numeric, numeric || password, actionLabel(), this, this::drag);

        position = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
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
        decor.removeOnLayoutChangeListener(layout);
        target.removeOnAttachStateChangeListener(this);
        if (observer.isAlive()) {
            observer.removeOnWindowFocusChangeListener(windowFocus);
            observer.removeOnGlobalFocusChangeListener(viewFocus);
        }
        if (panel.getParent() != null) windows.removeViewImmediate(panel);
        if (activity instanceof NotebookActivity) ((NotebookActivity) activity).floatingKeyboardBoundsChanged(new Rect());
    }

    @Override public void resize() { place(); }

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
                if (!dragging && Math.hypot(dx, dy) < slop) return true;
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
                }
                return true;
            default:
                return true;
        }
    }

    private static float fraction(int value, int range) { return range <= 0 ? 0 : (float) value / range; }

    @Override public void switchLanguage() {
        literal();
        chinese = !chinese;
        prefs.edit().putBoolean("chinese", chinese).apply();
        panel.language(chinese);
        refreshCandidates();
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

    @Override public void choose(NotebookPinyin.Candidate candidate) {
        String spelling = pinyin.substring(0, candidate.consumed);
        operate(connection -> {
            if (connection.commitText(candidate.word, 1) && learnPhrases) {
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
        if (chinese && !dictionaryRequested) {
            dictionaryRequested = dictionaryLoading = true;
            Context app = activity.getApplicationContext();
            new Thread(() -> loadDictionary(app), "Scriflow Pinyin").start();
        }
        candidates = dictionary == null ? Collections.emptyList() : dictionary.candidates(pinyin);
        if (learnPhrases && !pinyin.isEmpty())
            candidates = NotebookPinyin.personalize(candidates, pinyin, prefs.getString("pinyinHistory", ""));
        panel.candidates(pinyin, candidates, dictionaryLoading);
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

    private void insert(String text) { operate(connection -> connection.commitText(text, 1)); }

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
    }

    private void operate(Consumer<InputConnection> operation) {
        if (closed || !target.hasFocus() || !target.hasWindowFocus() || !target.isShown()) return;
        Handler handler = input.getHandler();
        if (handler != null && handler.getLooper() != Looper.myLooper()) {
            handler.post(() -> { if (!closed) operation.accept(input); });
        } else operation.accept(input);
    }

    private int dp(float value) { return Math.round(value * panel.getResources().getDisplayMetrics().density); }

}
