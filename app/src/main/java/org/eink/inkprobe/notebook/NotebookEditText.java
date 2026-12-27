package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.EditText;
import java.text.BreakIterator;

/** App-owned text field with the Android editor, selection and hardware key behavior. */
class NotebookEditText extends EditText {
    private boolean pendingKeyboard;
    private boolean holding;
    private float downX, downY;

    NotebookEditText(Context context) { this(context, null, android.R.attr.editTextStyle); }

    NotebookEditText(Context context, AttributeSet attributes, int style) {
        super(context, attributes, style);
        setShowSoftInputOnFocus(false);
        // Keep Android's word selection, handles and editing menu, including on unstyled fields.
        setLongClickable(true);
        setHighlightColor(0x40000000);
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
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            holding = true;
        } else if (holding && (event.getPointerCount() != 1 || action == MotionEvent.ACTION_CANCEL
                || Math.hypot(event.getX() - downX, event.getY() - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop())) {
            holding = false;
        }
        boolean handled = super.onTouchEvent(event);
        if (handled && action == MotionEvent.ACTION_UP) {
            if (holding && event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout()
                    && !hasSelection() && isEnabled() && getKeyListener() != null && length() > 0) {
                // Some popup/pen combinations place only a caret on a long press.
                int at = Math.min(length() - 1, getOffsetForPosition(downX, downY));
                if (at >= 0) {
                    if (at > 0 && Character.isWhitespace(getText().charAt(at))) at--;
                    BreakIterator words = BreakIterator.getWordInstance(getTextLocale());
                    words.setText(getText().toString());
                    int end = words.following(at);
                    setSelection(words.previous(), end);
                }
            }
            openKeyboard();
        }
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
        NotebookFloatingKeyboard.editorChanged(this, start >= 0 && end >= 0 && start != end);
    }

    @Override public boolean onTextContextMenuItem(int id) {
        String selected = null;
        if ((id == android.R.id.cut || id == android.R.id.copy) && hasSelection()
                && !(getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod)
                && NotebookClipboard.allowHistory(this, getInputType(), getImeOptions())) {
            int start = getSelectionStart(), end = getSelectionEnd();
            selected = getText().subSequence(Math.min(start, end), Math.max(start, end)).toString();
        }
        boolean handled = super.onTextContextMenuItem(id);
        if (handled && selected != null) NotebookClipboard.rememberText(selected);
        return handled;
    }

    @Override public boolean onKeyPreIme(int key, KeyEvent event) {
        return NotebookFloatingKeyboard.back(this, key, event) || super.onKeyPreIme(key, event);
    }
}
