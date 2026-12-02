package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.eink.inkprobe.R;

import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.ALL_DAY;
import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.NO_END;
import org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.Item;

/** A single handwritten planner entry, using the ordinary notebook's native writing surface. */
public class NotebookDesktopInkActivity extends NotebookDisplayActivity implements NotebookInkBackend.Listener {
    private static final String TAG = "NotebookDesktopInk";
    private static final long NO_DATE = Long.MIN_VALUE;
    // A replacement Activity must read its draft after the previous instance's final snapshot.
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private NotebookDesktopUi ui;
    private NotebookDesktopPlannerStore store;
    private FrameLayout paperSlot, paperSheet;
    private LinearLayout metadata;
    private NotebookIconButton pen, eraser, undo, redo, delete;
    private NotebookButton save, time;
    private TextView detail, instruction;
    private AlertDialog overlay;
    private String itemId, originalInk, draftId;
    private String title = "";
    private LocalDate day;
    private int startMinute = ALL_DAY, endMinute = NO_END, originalStart, originalEnd;
    private boolean creating, resumed, busy = true, penContact, inkError;
    private NotebookPage original;
    private NotebookEdits edits;
    private NotebookInkBackend ink;
    private NotebookInkBackend.Tool tool = NotebookInkBackend.Tool.PEN;

    static void edit(Activity host, Item item, LocalDate day) {
        host.startActivity(editIntent(host, item, day));
        host.overridePendingTransition(0, 0);
    }

    static Intent editIntent(Context context, Item item, LocalDate day) {
        Intent intent = new Intent(context, NotebookDesktopInkActivity.class);
        if (item != null) intent.putExtra("item", item.id);
        if (day != null) intent.putExtra("day", day.toEpochDay());
        return intent;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setWindowAnimations(0);
        ui = new NotebookDesktopUi(this);
        store = new NotebookDesktopPlannerStore(this);
        itemId = getIntent().getStringExtra("item");
        creating = itemId == null;
        if (creating) itemId = state == null ? UUID.randomUUID().toString() : state.getString("itemId", UUID.randomUUID().toString());
        draftId = state == null ? UUID.randomUUID().toString() : state.getString("draftId", UUID.randomUUID().toString());
        long date = getIntent().getLongExtra("day", NO_DATE);
        day = date == NO_DATE ? null : LocalDate.ofEpochDay(date);
        buildLayout();
        IO.execute(() -> load(state));
    }

    private void buildLayout() {
        LinearLayout root = ui.column();
        root.setBackgroundColor(Color.WHITE);
        root.setPadding(ui.dp(22), ui.dp(10), ui.dp(22), ui.dp(16));

        LinearLayout header = ui.row();
        addIcon(header, NotebookIconDrawable.Icon.CLOSE, android.R.string.cancel, this::onBackPressed);
        int heading = day != null
            ? (creating ? R.string.desktop_add_agenda : R.string.desktop_edit_agenda)
            : (creating ? R.string.desktop_add_task : R.string.desktop_edit_task);
        TextView label = ui.title(heading);
        label.setTextSize(19);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setPaddingRelative(ui.dp(8), 0, ui.dp(8), 0);
        header.addView(label, new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        if (!creating) delete = addIcon(header, NotebookIconDrawable.Icon.DELETE, R.string.desktop_delete_item, this::confirmDelete);
        save = ui.action(R.string.desktop_sticky_save, NotebookIconDrawable.Icon.CHECK, this::saveEntry);
        header.addView(save, new LinearLayout.LayoutParams(-2, ui.dp(40)));
        root.addView(header, new LinearLayout.LayoutParams(-1, ui.dp(50)));

        metadata = ui.row();
        metadata.setMinimumHeight(ui.dp(42));
        detail = ui.text("", 14);
        detail.setSingleLine(true);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        metadata.addView(detail, new LinearLayout.LayoutParams(0, ui.dp(42), 1));
        if (day != null) {
            time = ui.action(R.string.desktop_agenda_set_time, NotebookIconDrawable.Icon.HISTORY, this::showTime);
            metadata.addView(time, new LinearLayout.LayoutParams(-2, ui.dp(36)));
        }
        root.addView(metadata);

        LinearLayout tools = ui.row();
        pen = addIcon(tools, NotebookIconDrawable.Icon.PEN, R.string.desktop_ink_pen,
            () -> chooseTool(NotebookInkBackend.Tool.PEN));
        eraser = addIcon(tools, NotebookIconDrawable.Icon.ERASER, R.string.desktop_ink_eraser,
            () -> chooseTool(NotebookInkBackend.Tool.ERASER));
        undo = addIcon(tools, NotebookIconDrawable.Icon.UNDO, R.string.desktop_ink_undo, () -> history(false));
        redo = addIcon(tools, NotebookIconDrawable.Icon.REDO, R.string.desktop_ink_redo, () -> history(true));
        instruction = ui.text(getString(R.string.desktop_ink_write), 13);
        instruction.setTextColor(NotebookDesktopUi.MUTED);
        instruction.setSingleLine(true);
        instruction.setEllipsize(TextUtils.TruncateAt.END);
        instruction.setPaddingRelative(ui.dp(8), 0, 0, 0);
        tools.addView(instruction, new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        root.addView(tools, new LinearLayout.LayoutParams(-1, ui.dp(46)));

        paperSlot = new FrameLayout(this);
        root.addView(paperSlot, new LinearLayout.LayoutParams(-1, 0, 1));
        paperSheet = new FrameLayout(this);
        paperSheet.setBackground(ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 3));
        int line = Math.max(1, ui.dp(1));
        paperSheet.setPadding(line, line, line, line);
        paperSlot.addView(paperSheet, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        paperSlot.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL || b - t != oldB - oldT) placePaper();
        });
        refreshMetadata();
        refreshControls();
        setContentView(root);
    }

    private NotebookIconButton addIcon(LinearLayout row, NotebookIconDrawable.Icon icon, int label, Runnable action) {
        NotebookIconButton button = ui.iconButton(icon, label, action);
        button.setCircleVisible(false);
        row.addView(button, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        return button;
    }

    private void load(Bundle state) {
        try {
            Item item = creating ? null : store.find(itemId);
            if (!creating && item == null) throw new IOException("Planner entry was removed");
            NotebookPage page = item != null && item.inkId != null
                ? NotebookDesktopInkFiles.read(this, item.inkId) : NotebookPage.empty();
            int savedStart = item == null ? ALL_DAY : item.minute;
            int savedEnd = item == null ? NO_END : item.endMinute;
            boolean restore = state != null && state.getBoolean("draftSaved")
                && Objects.equals(state.getString("baseInkId"), item == null ? null : item.inkId)
                && state.getInt("baseStart") == savedStart && state.getInt("baseEnd") == savedEnd;
            NotebookPage draft = restore && state.getBoolean("inkDraft") ? restoreDraft() : null;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (item != null) {
                    title = item.title;
                    originalInk = item.inkId;
                    startMinute = item.minute;
                    endMinute = item.endMinute;
                }
                originalStart = startMinute;
                originalEnd = endMinute;
                if (restore) {
                    startMinute = state.getInt("startMinute", originalStart);
                    endMinute = state.getInt("endMinute", originalEnd);
                }
                original = page;
                edits = new NotebookEdits(draft == null ? page : draft);
                busy = false;
                refreshMetadata();
                refreshControls();
                placePaper();
            });
        } catch (IOException | RuntimeException failure) {
            Log.w(TAG, "Could not load planner entry", failure);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                instruction.setText(R.string.desktop_ink_open_failed);
                busy = false;
                refreshControls();
            });
        }
    }

    private NotebookPage restoreDraft() {
        try { return NotebookDesktopInkFiles.readDraft(this, draftId); }
        catch (IOException | RuntimeException failure) {
            Log.w(TAG, "Could not recover planner draft", failure);
            return null;
        }
    }

    private void placePaper() {
        if (edits == null || isFinishing()) return;
        int border = paperSheet.getPaddingLeft() + paperSheet.getPaddingRight();
        int width = Math.min(paperSlot.getWidth() - border, ui.dp(760));
        int height = Math.min(paperSlot.getHeight() - border, ui.dp(360));
        if (width <= 0 || height <= 0) return;
        NotebookPage page = edits.current();
        float aspect = page.isInitialized() ? (float) page.width / page.height : 2f;
        width = Math.min(width, Math.max(1, Math.round(height * aspect)));
        height = Math.min(height, Math.max(1, Math.round(width / aspect)));
        FrameLayout.LayoutParams box = (FrameLayout.LayoutParams) paperSheet.getLayoutParams();
        if (box.width != width + border || box.height != height + border) {
            box.width = width + border;
            box.height = height + border;
            paperSheet.setLayoutParams(box);
        }
        if (!page.isInitialized()) edits.setPageSize(width, height);
        if (ink == null && !inkError) createInk();
    }

    private void createInk() {
        if (ink != null) {
            ink.release();
            paperSheet.removeView(ink.view());
        }
        try {
            ink = createWritingSurface(edits.current(), this);
            ink.setTool(inputTool());
            ink.view().setContentDescription(getString(R.string.desktop_ink_write));
            paperSheet.addView(ink.view(), new FrameLayout.LayoutParams(-1, -1));
            resumeInk();
        } catch (Exception failure) {
            Log.w(TAG, "Could not create native planner ink surface", failure);
            onError(failure.getMessage());
        }
    }

    protected NotebookInkBackend createWritingSurface(NotebookPage page, NotebookInkBackend.Listener listener) throws Exception {
        return new NotebookInk(this, page, listener);
    }

    @Override public void onGeometryReady(int width, int height) {
        if (ink == null || inkError || width <= 0 || height <= 0) return;
        NotebookPage page = edits.current();
        ink.pauseForEdit();
        ink.setPage(edits.current());
        float scale = (float) Math.sqrt((double) width / page.width * height / page.height);
        float penWidth = NotebookToolSettings.penWidth(this);
        if (NotebookSettings.penWidthMode(this) == NotebookPenConfig.WidthMode.SCREEN) penWidth /= scale;
        ink.setPenWidth(Math.min(1024f, penWidth));
        ink.setEraserWidth(NotebookToolSettings.eraserWidth(this));
        resumeInk();
    }

    @Override public void onStrokeComplete(NotebookPage.Stroke stroke) {
        try { edits.append(stroke); }
        catch (IllegalArgumentException limit) {
            Log.w(TAG, "Planner stroke exceeds page bounds or limits", limit);
            ink.view().post(this::replaceInk);
            toast(R.string.desktop_ink_save_failed);
        }
        refreshControls();
    }

    @Override public void onPenStateChanged(boolean down) {
        penContact = down;
        setWritingContact(down, tool == NotebookInkBackend.Tool.ERASER);
    }

    @Override public void onReady() { refreshControls(); }

    @Override public void onError(String message) {
        Log.w(TAG, "Native planner handwriting unavailable: " + message);
        inkError = true;
        instruction.setText(R.string.desktop_ink_unavailable);
        refreshControls();
    }

    @Override public void onEraseGesture(List<NotebookPage.Point> path, float radius) {
        edits.erase(path, radius);
        replaceInk();
    }

    @Override public void onLassoGesture(List<NotebookPage.Point> path) {
        NotebookPage page = edits.current();
        List<NotebookPage.Point> outline = NotebookRegionEraser.clip(path, 0, 0, page.width, page.height);
        NotebookLasso.Selection selection = NotebookLasso.select(page, outline);
        if (!selection.isEmpty()) edits.editSelection(selection, NotebookLasso.Action.DELETE, 0, 0);
        replaceInk();
    }

    private void replaceInk() {
        if (ink == null || inkError) return;
        ink.pauseForEdit();
        if (ink.updateViewport(edits.current(), null)) resumeInk();
        else createInk();
        refreshControls();
    }

    private void chooseTool(NotebookInkBackend.Tool next) {
        if (blocked() || ink == null || inkError || next == tool) return;
        tool = next;
        ink.setTool(inputTool());
        refreshControls();
    }

    private NotebookInkBackend.Tool inputTool() {
        return tool == NotebookInkBackend.Tool.ERASER && NotebookToolSettings.regionEraser(this)
            ? NotebookInkBackend.Tool.REGION_ERASER : tool;
    }

    private void history(boolean forward) {
        if (blocked() || ink == null || inkError) return;
        ink.pauseForEdit();
        boolean changed = forward ? edits.redo() : edits.undo();
        if (changed) replaceInk(); else resumeInk();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        resumeInk();
    }

    @Override protected void onPause() {
        resumed = false;
        if (ink != null) ink.stop();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("itemId", itemId);
        state.putString("draftId", draftId);
        if (edits == null || busy || isFinishing()) return;
        // Finish any accepted pen UP before snapshotting. An interrupted partial stroke is discarded.
        if (ink != null) ink.pauseForEdit();
        NotebookPage snapshot = edits.current();
        state.putBoolean("draftSaved", true);
        state.putString("baseInkId", originalInk);
        state.putInt("baseStart", originalStart);
        state.putInt("baseEnd", originalEnd);
        state.putInt("startMinute", startMinute);
        state.putInt("endMinute", endMinute);
        if (!snapshot.strokes.equals(original.strokes)) {
            state.putBoolean("inkDraft", true);
            IO.execute(() -> {
                try { NotebookDesktopInkFiles.writeDraft(this, draftId, snapshot); }
                catch (IOException | RuntimeException failure) { Log.w(TAG, "Could not preserve planner draft", failure); }
            });
        }
        resumeInk();
    }

    @Override protected void onDestroy() {
        if (ink != null) ink.release();
        if (isFinishing()) IO.execute(this::cleanDraft);
        super.onDestroy();
    }

    private void resumeInk() {
        if (resumed && !isFinishing() && ink != null && !inkError && !busy && overlay == null) ink.start();
    }

    private boolean hasActiveGesture() {
        return penContact || (tool == NotebookInkBackend.Tool.ERASER && ink != null && ink.hasPendingInput());
    }

    private boolean blocked() { return busy || hasActiveGesture() || overlay != null || isFinishing(); }

    private void refreshMetadata() {
        metadata.setVisibility(day != null || !title.isEmpty() ? View.VISIBLE : View.GONE);
        if (day != null) {
            DateTimeFormatter date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(getResources().getConfiguration().getLocales().get(0));
            detail.setText(title.isEmpty() ? date.format(day) : date.format(day) + " · " + title);
        } else detail.setText(title);
        if (time != null) {
            String label = NotebookDesktopAgendaTimePicker.label(ui, startMinute, endMinute);
            time.setText(label);
            time.setContentDescription(getString(R.string.desktop_agenda_set_time) + ", " + label);
        }
    }

    private void refreshControls() {
        boolean loaded = edits != null && !busy;
        boolean writing = loaded && ink != null && !inkError;
        pen.setAvailable(writing);
        eraser.setAvailable(writing);
        pen.setToolSelected(tool == NotebookInkBackend.Tool.PEN);
        eraser.setToolSelected(tool == NotebookInkBackend.Tool.ERASER);
        undo.setAvailable(writing && edits.canUndo());
        redo.setAvailable(writing && edits.canRedo());
        save.setEnabled(loaded);
        if (delete != null) delete.setAvailable(loaded);
        if (time != null) time.setEnabled(loaded);
    }

    private void showTime() {
        if (blocked() || edits == null) return;
        if (ink != null) ink.pauseForEdit();
        trackOverlay(NotebookDesktopAgendaTimePicker.show(ui, startMinute, endMinute, (start, end) -> {
            startMinute = start;
            endMinute = end;
            refreshMetadata();
        }));
    }

    private void trackOverlay(AlertDialog dialog) {
        overlay = dialog;
        dialog.setOnDismissListener(ignored -> {
            overlay = null;
            resumeInk();
        });
    }

    private void saveEntry() {
        if (blocked() || edits == null) return;
        if (ink != null) ink.pauseForEdit();
        NotebookPage page = edits.current();
        if (title.isEmpty() && page.strokes.isEmpty()) {
            toast(R.string.desktop_ink_empty);
            resumeInk();
            return;
        }
        setBusy();
        boolean changed = !page.strokes.equals(original.strokes);
        IO.execute(() -> {
            String revision = originalInk;
            Item replaced;
            try {
                if (changed) revision = page.strokes.isEmpty() ? null : NotebookDesktopInkFiles.write(this, page);
                replaced = store.save(itemId, creating, title, day, startMinute, endMinute, originalInk, revision);
            } catch (IOException | RuntimeException failure) {
                if (!Objects.equals(revision, originalInk)) discardRevision(revision);
                reportWriteFailure(failure);
                return;
            }
            if (replaced != null && !Objects.equals(replaced.inkId, revision)) discardRevision(replaced.inkId);
            runOnUiThread(this::closeEditor);
        });
    }

    private void confirmDelete() {
        if (blocked() || edits == null) return;
        confirm(R.string.desktop_ink_delete_confirm, R.string.desktop_delete_item, this::deleteEntry);
    }

    private void deleteEntry() {
        setBusy();
        IO.execute(() -> {
            try {
                Item item = store.find(itemId);
                Item removed = item == null ? null : store.remove(item);
                if (removed != null) discardRevision(removed.inkId);
                runOnUiThread(this::closeEditor);
            } catch (IOException | RuntimeException failure) { reportWriteFailure(failure); }
        });
    }

    private void setBusy() {
        busy = true;
        refreshControls();
    }

    private void reportWriteFailure(Throwable failure) {
        Log.w(TAG, "Could not save planner entry", failure);
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            busy = false;
            toast(R.string.desktop_ink_save_failed);
            refreshControls();
            resumeInk();
        });
    }

    private void discardRevision(String revision) {
        try { NotebookDesktopInkFiles.delete(this, revision); }
        catch (RuntimeException failure) { Log.w(TAG, "Could not remove unused planner ink", failure); }
    }

    private void cleanDraft() {
        try { NotebookDesktopInkFiles.deleteDraft(this, draftId); }
        catch (RuntimeException failure) { Log.w(TAG, "Could not remove planner draft", failure); }
    }

    @Override public void onBackPressed() {
        if (hasActiveGesture() || overlay != null || busy && edits != null) return;
        if (ink != null) ink.pauseForEdit();
        if (edits != null && (!edits.current().strokes.equals(original.strokes)
                || originalStart != startMinute || originalEnd != endMinute)) {
            confirm(R.string.desktop_ink_discard_confirm, R.string.desktop_ink_discard, this::closeEditor);
        } else closeEditor();
    }

    private void confirm(int message, int action, Runnable confirmed) {
        if (ink != null) ink.pauseForEdit();
        AlertDialog dialog = new AlertDialog.Builder(this).setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(action, (ignored, which) -> confirmed.run()).create();
        NotebookUi.show(dialog);
        trackOverlay(dialog);
    }

    private void closeEditor() {
        finish();
        overridePendingTransition(0, 0);
    }

    private void toast(int message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
}
