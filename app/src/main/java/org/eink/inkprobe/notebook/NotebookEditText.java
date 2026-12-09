package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.EditText;

/** App-owned text field with the Android editor, selection and hardware key behavior. */
class NotebookEditText extends EditText {
    private boolean pendingKeyboard;

    NotebookEditText(Context context) { this(context, null, android.R.attr.editTextStyle); }

    NotebookEditText(Context context, AttributeSet attributes, int style) {
        super(context, attributes, style);
        setShowSoftInputOnFocus(false);
    }

    void openKeyboard() {
        if (!isEnabled() || getKeyListener() == null) return;
        pendingKeyboard = true;
        post(this::showPendingKeyboard);
    }

    private void showPendingKeyboard() {
        if (pendingKeyboard && NotebookFloatingKeyboard.show(this)) pendingKeyboard = false;
    }

    @SuppressLint("ClickableViewAccessibility") // TextView owns touch handling, click dispatch and selection.
    @Override public boolean onTouchEvent(MotionEvent event) {
        boolean handled = super.onTouchEvent(event);
        if (handled && event.getActionMasked() == MotionEvent.ACTION_UP) openKeyboard();
        return handled;
    }

    @Override public boolean performClick() {
        boolean handled = super.performClick();
        if (!hasFocus() && isFocusableInTouchMode()) requestFocus();
        if (hasFocus()) openKeyboard();
        return handled;
    }

    @Override protected void onFocusChanged(boolean focused, int direction, Rect old) {
        super.onFocusChanged(focused, direction, old);
        if (!focused) pendingKeyboard = false;
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) showPendingKeyboard();
    }

    @Override protected void onSelectionChanged(int start, int end) {
        super.onSelectionChanged(start, end);
        NotebookFloatingKeyboard.editorChanged(this);
    }

    @Override public boolean onKeyPreIme(int key, KeyEvent event) {
        return NotebookFloatingKeyboard.back(this, key, event) || super.onKeyPreIme(key, event);
    }
}
