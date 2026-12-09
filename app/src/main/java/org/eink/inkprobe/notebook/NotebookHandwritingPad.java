package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** An in-memory blank note using the same native surface, brush, and stroke commits. */
final class NotebookHandwritingPad implements NotebookInkBackend.Listener {
    interface Listener {
        void candidates(String status, List<String> words);
        void insert(String text, Consumer<Boolean> completion);
    }

    private static final String WRITE = "Write Chinese from left to right";
    private final Activity activity;
    private final FrameLayout surface;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final NotebookWritingGate hostGate;
    private final NotebookWritingGate gate;
    private final Runnable recognize = this::recognize;
    private final Runnable resumeAfterMove = this::resumeAfterMove;
    private final List<NotebookPage.Stroke> strokes = new ArrayList<>();
    private NotebookPage page = NotebookPage.empty();
    private NotebookInkBackend ink;
    private NotebookHandwritingRecognition.Request request;
    private List<String> shown = Collections.emptyList();
    private long revision, shownRevision = -1;
    private boolean closed, moving, inserting, inContact, ownsNoteInput;

    NotebookHandwritingPad(Activity activity, FrameLayout surface, Listener listener) {
        this.activity = activity;
        this.surface = surface;
        this.listener = listener;
        hostGate = NotebookWritingGate.from(activity);
        ownsNoteInput = activity instanceof NotebookActivity;
        gate = new NotebookWritingGate(SystemClock::uptimeMillis, new NotebookWritingGate.Scheduler() {
            @Override public void postDelayed(Runnable task, long delay) { main.postDelayed(task, delay); }
            @Override public void removeCallbacks(Runnable task) { main.removeCallbacks(task); }
        }, this::hasPendingInput);
    }

    void open() {
        listener.candidates(WRITE, Collections.emptyList());
        install();
    }

    private void install() {
        try {
            // The notebook factory is shared so the emulator can exercise the same controller.
            ink = activity instanceof NotebookActivity
                ? ((NotebookActivity) activity).createWritingSurface(page, this)
                : new NotebookInk(activity, page, this);
            ink.setPenWidth(NotebookToolSettings.penWidth(activity));
            surface.addView(ink.view(), new FrameLayout.LayoutParams(-1, -1));
            ink.start();
        } catch (Exception error) {
            onError(error.toString());
        }
    }

    @Override public void onGeometryReady(int width, int height) {
        if (closed || ink == null) return;
        if (!page.isInitialized()) {
            page = page.withSize(width, height);
            ink.setPage(page);
        }
        if (!moving && !inserting) ink.start();
    }

    @Override public void onReady() { }

    @Override public void onPenStateChanged(boolean down) {
        if (closed) return;
        if (down) invalidateRecognition();
        gate.contact(down);
        contact(down);
        if (!down && !strokes.isEmpty()) gate.defer(recognize);
    }

    private void contact(boolean down) {
        if (inContact == down) return;
        inContact = down;
        if (hostGate != null) hostGate.contact(down);
        if (activity instanceof NotebookDisplayActivity) ((NotebookDisplayActivity) activity).setWritingContact(down);
    }

    @Override public void onStrokeComplete(NotebookPage.Stroke stroke) {
        if (closed) return;
        strokes.add(stroke);
        gate.defer(recognize);
    }

    boolean hasPendingInput() { return ink != null && ink.hasPendingInput(); }

    private void recognize() {
        if (closed || ink == null || moving || inserting || strokes.isEmpty()) return;
        long current = revision;
        request = NotebookHandwritingRecognition.recognize(activity, page.height, new ArrayList<>(strokes), (words, failed) -> {
            if (closed || current != revision || !gate.isQuiet()) return;
            request = null;
            shown = words;
            shownRevision = current;
            String message = failed ? "Couldn’t recognize handwriting. Try again."
                : words.isEmpty() ? "No match. Add a stroke or clear the pad." : "";
            listener.candidates(message, words);
        });
    }

    private void invalidateRecognition() {
        revision++;
        if (request != null) {
            request.cancel();
            request = null;
        }
    }

    void select(String text) {
        if (!canEdit() || !gate.isQuiet() || shownRevision != revision || !shown.contains(text)) return;
        inserting = true;
        ink.pauseForEdit();
        listener.insert(text, inserted -> {
            if (closed || ink == null) return;
            inserting = false;
            if (inserted) {
                strokes.clear();
                restore();
            } else ink.start();
        });
    }

    void undo() {
        if (!canEdit() || strokes.isEmpty()) return;
        ink.pauseForEdit();
        strokes.remove(strokes.size() - 1);
        restore();
    }

    void clear() {
        if (!canEdit() || strokes.isEmpty()) return;
        ink.pauseForEdit();
        strokes.clear();
        restore();
    }

    private boolean canEdit() {
        return !closed && !moving && !inserting && ink != null && ink.isReady() && !ink.hasPendingInput();
    }

    private void restore() {
        invalidateRecognition();
        shown = Collections.emptyList();
        gate.cancel(recognize);
        page = page.withStrokes(strokes);
        // Keep the original widget for normal edits, with the native note restoration path.
        if (ink.updateViewport(page, null)) ink.start();
        else {
            releaseSurface();
            install();
        }
        listener.candidates(strokes.isEmpty() ? WRITE : "Recognizing…", Collections.emptyList());
        if (!strokes.isEmpty()) gate.defer(recognize);
    }

    boolean startMove() {
        if (inserting || ink != null && ink.isPenDown()) return false;
        surface.removeCallbacks(resumeAfterMove);
        moving = true;
        gate.suspend();
        invalidateRecognition();
        if (ink != null) ink.pauseForEdit();
        return true;
    }

    void finishMove() {
        surface.postOnAnimation(resumeAfterMove);
    }

    private void resumeAfterMove() {
        if (closed) return;
        moving = false;
        gate.resume();
        if (ink != null) ink.start();
        if (!strokes.isEmpty()) gate.defer(recognize);
    }

    @Override public void onError(String message) {
        Log.w("ScriflowHandwriting", message);
        NotebookInkBackend failed = ink;
        main.post(() -> {
            if (closed || ink != failed) return;
            invalidateRecognition();
            gate.reset();
            contact(false);
            releaseSurface();
            returnNoteInput();
            listener.candidates("Native pen surface unavailable", Collections.emptyList());
        });
    }

    private void releaseSurface() {
        if (ink == null) return;
        NotebookInkBackend old = ink;
        ink = null;
        old.release();
        surface.removeView(old.view());
    }

    private void returnNoteInput() {
        if (!ownsNoteInput) return;
        ownsNoteInput = false;
        ((NotebookActivity) activity).endKeyboardHandwriting();
    }

    void close() {
        if (closed) return;
        closed = true;
        surface.removeCallbacks(resumeAfterMove);
        gate.close();
        invalidateRecognition();
        contact(false);
        releaseSurface();
        returnNoteInput();
    }
}
