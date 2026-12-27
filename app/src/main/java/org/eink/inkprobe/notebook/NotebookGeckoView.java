package org.eink.inkprobe.notebook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.KeyEvent;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;

/** Use Gecko's focused editor connection for browser and ebook form fields. */
@SuppressLint("ViewConstructor")
final class NotebookGeckoView extends GeckoView {
    NotebookGeckoView(Context context, GeckoSession session) {
        super(context);
        session.getTextInput().setDelegate(new GeckoSession.TextInputDelegate() {
            @Override public void showSoftInput(GeckoSession owner) {
                NotebookFloatingKeyboard.show(NotebookGeckoView.this);
            }

            @Override public void hideSoftInput(GeckoSession owner) {
                NotebookFloatingKeyboard.hide(NotebookGeckoView.this);
            }

            @Override public void restartInput(GeckoSession owner, int reason) {
                if (reason == RESTART_REASON_BLUR) hideSoftInput(owner);
                else if (reason == RESTART_REASON_FOCUS && NotebookFloatingKeyboard.isShowing(NotebookGeckoView.this)) {
                    hideSoftInput(owner);
                    showSoftInput(owner);
                }
            }

            @Override public void updateSelection(GeckoSession owner, int start, int end, int compositionStart, int compositionEnd) {
                NotebookFloatingKeyboard.editorChanged(NotebookGeckoView.this, start >= 0 && end >= 0 && start != end);
            }
        });
    }

    @Override public boolean dispatchKeyEventPreIme(KeyEvent event) {
        return NotebookFloatingKeyboard.back(this, event.getKeyCode(), event) || super.dispatchKeyEventPreIme(event);
    }
}
