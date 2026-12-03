package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.eink.inkprobe.R;
import org.eink.inkprobe.notebook.NotebookDesktopInkFiles.Lines;
import org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.Item;

import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.ALL_DAY;
import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.NO_END;

/** Planner dialog with one stationary native writing surface and a vector preview of the other lines. */
public class NotebookDesktopInkActivity extends NotebookDisplayActivity implements NotebookInkBackend.Listener {
    private static final String TAG = "NotebookDesktopInk";
    private static final long NO_DATE = Long.MIN_VALUE;
    private static final int PADDING_Y = 12, BAR = 42, MESSAGE = 26;
    // A replacement Activity reads state after the previous instance's last queued snapshot.
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private final List<Draft> entries = new ArrayList<>();
    private NotebookDesktopUi ui;
    private NotebookDesktopPlannerLayout plannerLayout;
    private NotebookDesktopPlannerStore store;
    private FrameLayout paperSlot, paperSheet;
    private ScrollView previewScroll;
    private LinearLayout previewLines, entryNavigation, metadata;
    private NotebookIconButton pen, eraser, undo, redo, delete, previous, next;
    private NotebookButton save, time, addEntry, addLine;
    private TextView detail, instruction, entryPosition;
    private AlertDialog overlay;
    private String itemId, draftId;
    private LocalDate day;
    private int activeEntry;
    private boolean resumed, busy = true, penContact, inkError, loadError;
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
        setFinishOnTouchOutside(false);
        ui = new NotebookDesktopUi(this);
        plannerLayout = new NotebookDesktopPlannerLayout(getResources().getConfiguration());
        store = new NotebookDesktopPlannerStore(this);
        itemId = getIntent().getStringExtra("item");
        draftId = state == null ? newId() : state.getString("draftId", newId());
        long date = getIntent().getLongExtra("day", NO_DATE);
        day = date == NO_DATE ? null : LocalDate.ofEpochDay(date);
        buildLayout();
        sizeWindow();
        IO.execute(() -> load(state));
    }

    private boolean creating() { return itemId == null; }

    private void buildLayout() {
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(PADDING_Y), ui.dp(14), ui.dp(PADDING_Y));

        LinearLayout header = ui.row();
        addIcon(header, NotebookIconDrawable.Icon.CLOSE, android.R.string.cancel, this::onBackPressed);
        int heading = day != null
            ? (creating() ? R.string.desktop_add_agenda : R.string.desktop_edit_agenda)
            : (creating() ? R.string.desktop_add_task : R.string.desktop_edit_task);
        TextView label = ui.title(heading);
        label.setTextSize(18);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setPaddingRelative(ui.dp(6), 0, ui.dp(6), 0);
        header.addView(label, new LinearLayout.LayoutParams(0, -1, 1));
        if (!creating()) delete = addIcon(header, NotebookIconDrawable.Icon.DELETE, R.string.desktop_delete_item, this::confirmDelete);
        save = ui.action(R.string.desktop_sticky_save, NotebookIconDrawable.Icon.CHECK, this::saveEntries);
        header.addView(save, new LinearLayout.LayoutParams(-2, ui.dp(38)));
        root.addView(header, new LinearLayout.LayoutParams(-1, ui.dp(BAR)));

        if (creating()) {
            LinearLayout entriesBar = ui.row();
            FrameLayout navSpace = new FrameLayout(this);
            entriesBar.addView(navSpace, new LinearLayout.LayoutParams(0, -1, 1));
            entryNavigation = ui.row();
            navSpace.addView(entryNavigation, new FrameLayout.LayoutParams(-2, -1, Gravity.START));
            previous = addIcon(entryNavigation, NotebookIconDrawable.Icon.PREVIOUS,
                R.string.desktop_ink_previous_entry, () -> selectEntry(activeEntry - 1));
            entryPosition = ui.text("", 14);
            entryPosition.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            entryNavigation.addView(entryPosition, new LinearLayout.LayoutParams(-2, -1));
            next = addIcon(entryNavigation, NotebookIconDrawable.Icon.NEXT,
                R.string.desktop_ink_next_entry, () -> selectEntry(activeEntry + 1));
            addEntry = ui.action(day == null ? R.string.desktop_ink_another_task : R.string.desktop_ink_another_agenda,
                NotebookIconDrawable.Icon.PLUS, this::appendEntry);
            entriesBar.addView(addEntry, new LinearLayout.LayoutParams(-2, ui.dp(36)));
            root.addView(entriesBar, new LinearLayout.LayoutParams(-1, ui.dp(BAR)));
        }

        metadata = ui.row();
        detail = ui.text("", 14);
        detail.setSingleLine(true);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        metadata.addView(detail, new LinearLayout.LayoutParams(0, -1, 1));
        if (day != null) {
            time = ui.action(R.string.desktop_agenda_set_time, NotebookIconDrawable.Icon.HISTORY, this::showTime);
            time.setSingleLine(true);
            time.setMaxWidth(ui.dp(205));
            time.setEllipsize(TextUtils.TruncateAt.END);
            metadata.addView(time, new LinearLayout.LayoutParams(-2, ui.dp(36)));
        }
        root.addView(metadata, new LinearLayout.LayoutParams(-1, ui.dp(BAR)));

        LinearLayout tools = ui.row();
        pen = addIcon(tools, NotebookIconDrawable.Icon.PEN, R.string.desktop_ink_pen,
            () -> chooseTool(NotebookInkBackend.Tool.PEN));
        eraser = addIcon(tools, NotebookIconDrawable.Icon.ERASER, R.string.desktop_ink_eraser,
            () -> chooseTool(NotebookInkBackend.Tool.ERASER));
        undo = addIcon(tools, NotebookIconDrawable.Icon.UNDO, R.string.desktop_ink_undo, () -> history(false));
        redo = addIcon(tools, NotebookIconDrawable.Icon.REDO, R.string.desktop_ink_redo, () -> history(true));
        tools.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        addLine = ui.action(R.string.desktop_ink_add_line, NotebookIconDrawable.Icon.PLUS, this::appendLine);
        tools.addView(addLine, new LinearLayout.LayoutParams(-2, ui.dp(36)));
        root.addView(tools, new LinearLayout.LayoutParams(-1, ui.dp(BAR)));

        instruction = ui.text("", 13);
        instruction.setTextColor(NotebookDesktopUi.MUTED);
        instruction.setSingleLine(true);
        instruction.setEllipsize(TextUtils.TruncateAt.END);
        instruction.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(instruction, new LinearLayout.LayoutParams(-1, ui.dp(MESSAGE)));

        paperSlot = new FrameLayout(this);
        root.addView(paperSlot, new LinearLayout.LayoutParams(-1, -2));
        paperSheet = new FrameLayout(this);
        paperSheet.setBackground(ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 4));
        int border = ui.dp(1);
        paperSheet.setPadding(border, border, border, border);
        paperSlot.addView(paperSheet, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        paperSlot.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL) placePaper();
        });

        previewScroll = new ScrollView(this);
        previewScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        previewLines = ui.column();
        previewScroll.addView(previewLines, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams previewSpace = new LinearLayout.LayoutParams(-1, 0);
        previewSpace.topMargin = ui.dp(6);
        root.addView(previewScroll, previewSpace);
        previewScroll.setVisibility(View.GONE);

        refreshMetadata();
        refreshControls();
        setContentView(root);
    }

    private NotebookIconButton addIcon(LinearLayout row, NotebookIconDrawable.Icon icon, int label, Runnable action) {
        NotebookIconButton button = ui.iconButton(icon, label, action);
        button.setCircleVisible(false);
        row.addView(button, new LinearLayout.LayoutParams(ui.dp(38), ui.dp(BAR)));
        return button;
    }

    private void sizeWindow() {
        Configuration configuration = getResources().getConfiguration();
        int width = Math.min(ui.dp(820), ui.dp(configuration.screenWidthDp) - ui.dp(24));
        getWindow().setLayout(Math.max(ui.dp(240), width), WindowManager.LayoutParams.WRAP_CONTENT);
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        releaseInk();
        sizeWindow();
        paperSlot.post(this::placePaper);
    }

    private void load(Bundle state) {
        try {
            Item item = creating() ? null : store.find(itemId);
            if (!creating() && item == null) throw new IOException("Planner entry was removed");
            Lines original = item != null && item.hasInk ? NotebookDesktopInkFiles.read(this, item.inkId) : Lines.EMPTY;
            List<Draft> restored = restoreDrafts(state, item, original);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (restored.isEmpty()) entries.add(new Draft(item == null ? newId() : item.id, item, original, original));
                else {
                    entries.addAll(restored);
                    activeEntry = Math.min(Math.max(0, state.getInt("activeEntry")), entries.size() - 1);
                }
                busy = false;
                showDraft();
            });
        } catch (IOException | RuntimeException failure) {
            Log.w(TAG, "Could not load planner entry", failure);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                loadError = true;
                busy = false;
                refreshControls();
            });
        }
    }

    private List<Draft> restoreDrafts(Bundle state, Item item, Lines original) {
        if (state == null || state.getString("snapshot") == null) return Collections.emptyList();
        if (item != null && (!Objects.equals(state.getString("baseInk"), item.inkId)
                || !item.title.equals(state.getString("baseTitle")) || state.getInt("baseStart") != item.minute
                || state.getInt("baseEnd") != item.endMinute)) {
            return Collections.emptyList();
        }
        ArrayList<Bundle> rows = state.getParcelableArrayList("entries");
        if (rows == null || rows.isEmpty() || item != null && rows.size() != 1) return Collections.emptyList();
        try {
            List<Lines> saved = NotebookDesktopInkFiles.readDraft(this, draftId, state.getString("snapshot"), rows.size());
            if (saved.size() != rows.size()) return Collections.emptyList();
            Set<String> committed = new HashSet<>();
            if (item == null) for (Item persisted : store.items()) committed.add(persisted.id);
            List<Draft> restored = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                Bundle row = rows.get(i);
                String id = row.getString("id");
                if (id == null || committed.contains(id) || item != null && !item.id.equals(id))
                    return Collections.emptyList();
                Draft draft = new Draft(id, item, original, saved.get(i));
                draft.start = row.getInt("start", ALL_DAY);
                draft.end = row.getInt("end", NO_END);
                draft.activeLine = Math.min(Math.max(0, row.getInt("line")), draft.lines.size() - 1);
                restored.add(draft);
            }
            return restored;
        } catch (IOException | RuntimeException failure) {
            Log.w(TAG, "Could not recover planner draft", failure);
            return Collections.emptyList();
        }
    }

    private Draft current() { return entries.get(activeEntry); }

    private NotebookEdits edits() { return current().lines.get(current().activeLine); }

    private void selectEntry(int index) {
        if (blocked() || index < 0 || index >= entries.size() || index == activeEntry) return;
        releaseInk();
        activeEntry = index;
        showDraft();
    }

    private void appendEntry() {
        if (blocked()) return;
        entries.add(new Draft(newId(), null, Lines.EMPTY, Lines.EMPTY));
        selectEntry(entries.size() - 1);
    }

    private void selectLine(int index) {
        if (blocked() || index == current().activeLine) return;
        releaseInk();
        current().activeLine = index;
        showDraft();
    }

    private void appendLine() {
        if (blocked()) return;
        current().lines.add(new NotebookEdits(plannerLayout.newLine()));
        selectLine(current().lines.size() - 1);
    }

    private void showDraft() {
        refreshMetadata();
        refreshControls();
        previewLines.removeAllViews();
        Draft draft = current();
        for (int i = 0; i < draft.lines.size(); i++) {
            if (i == draft.activeLine) continue;
            if (previewLines.getChildCount() > 0) previewLines.addView(ui.rule());
            final int line = i;
            LinearLayout row = ui.row();
            TextView number = ui.text(getString(R.string.desktop_ink_line, i + 1), 12);
            number.setTextColor(NotebookDesktopUi.MUTED);
            row.addView(number, new LinearLayout.LayoutParams(ui.dp(64), -2));
            NotebookDesktopInkPreview preview = new NotebookDesktopInkPreview(ui);
            preview.bindDraft("", draft.lines.get(i).current(), i == 0 && draft.legacyFirst);
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(preview, new LinearLayout.LayoutParams(0, -2, 1));
            row.setFocusable(true);
            row.setContentDescription(getString(R.string.desktop_ink_edit_line, i + 1));
            row.setOnClickListener(view -> selectLine(line));
            previewLines.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        previewScroll.scrollTo(0, 0);
        placePaper();
    }

    private void placePaper() {
        if (entries.isEmpty() || isFinishing()) return;
        int border = paperSheet.getPaddingLeft() + paperSheet.getPaddingRight();
        int maxWidth = paperSlot.getWidth() - border;
        if (maxWidth <= 0) return;
        NotebookPage page = edits().current();
        int previewCount = previewLines.getChildCount() == 0 ? 0 : current().lines.size() - 1;
        int available = ui.dp(getResources().getConfiguration().screenHeightDp - 32 - 2 * PADDING_Y - 2 * BAR - MESSAGE);
        if (creating()) available -= ui.dp(BAR);
        if (metadata.getVisibility() == View.VISIBLE) available -= ui.dp(BAR);
        int maxHeight = Math.max(ui.dp(34), available - (previewCount > 0 ? ui.dp(46) : 0));
        int limit = current().legacyFirst && current().activeLine == 0 ? 210 : 132;
        int height = Math.min(Math.min(maxHeight, ui.dp(limit)), Math.max(1, Math.round((float) maxWidth * page.height / page.width)));
        int width = Math.min(maxWidth, Math.max(1, Math.round((float) height * page.width / page.height)));
        FrameLayout.LayoutParams sheet = (FrameLayout.LayoutParams) paperSheet.getLayoutParams();
        if (sheet.width != width + border || sheet.height != height + border) {
            sheet.width = width + border;
            sheet.height = height + border;
            paperSheet.setLayoutParams(sheet);
        }
        int previewHeight = previewCount == 0 ? 0 : Math.min(ui.dp(175),
            Math.min(ui.dp(previewCount * (NotebookDesktopPlannerLayout.LINE_HEIGHT + 1)), available - height - ui.dp(8)));
        previewScroll.setVisibility(previewHeight > 0 ? View.VISIBLE : View.GONE);
        if (previewHeight > 0 && previewScroll.getLayoutParams().height != previewHeight) {
            LinearLayout.LayoutParams space = (LinearLayout.LayoutParams) previewScroll.getLayoutParams();
            space.height = previewHeight;
            previewScroll.setLayoutParams(space);
        }
        if (ink == null && !inkError) createInk();
    }

    private void createInk() {
        releaseInk();
        try {
            ink = createWritingSurface(edits().current(), this);
            ink.setTool(inputTool());
            ink.view().setContentDescription(getString(R.string.desktop_ink_write));
            paperSheet.addView(ink.view(), new FrameLayout.LayoutParams(-1, -1));
            resumeInk();
        } catch (Exception failure) {
            Log.w(TAG, "Could not create native planner ink surface", failure);
            onError(failure.getMessage());
        }
    }

    private void releaseInk() {
        if (ink == null) return;
        ink.release();
        paperSheet.removeView(ink.view());
        ink = null;
    }

    protected NotebookInkBackend createWritingSurface(NotebookPage page, NotebookInkBackend.Listener listener) throws Exception {
        return new NotebookInk(this, page, listener);
    }

    @Override public void onGeometryReady(int width, int height) {
        if (ink == null || inkError || width <= 0 || height <= 0) return;
        NotebookPage page = edits().current();
        ink.pauseForEdit();
        ink.setPage(edits().current());
        float penWidth = NotebookToolSettings.penWidth(this);
        if (current().legacyFirst && current().activeLine == 0) {
            if (NotebookSettings.penWidthMode(this) == NotebookPenConfig.WidthMode.SCREEN)
                penWidth /= (float) Math.sqrt((double) width / page.width * height / page.height);
        } else {
            // Default to a 2.2 dp nominal stroke at the sticker's line height.
            float displayed = Math.max(1.7f, 2.2f * penWidth / NotebookWidthRange.PEN.defaultWidth);
            penWidth = displayed * page.height / NotebookDesktopPlannerLayout.LINE_HEIGHT;
        }
        ink.setPenWidth(Math.min(1024f, penWidth));
        ink.setEraserWidth(NotebookToolSettings.eraserWidth(this));
        resumeInk();
    }

    @Override public void onStrokeComplete(NotebookPage.Stroke stroke) {
        try { edits().append(stroke); }
        catch (IllegalArgumentException limit) {
            Log.w(TAG, "Planner stroke exceeds page bounds or limits", limit);
            if (ink != null) ink.view().post(this::replaceInk);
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
        refreshControls();
    }

    @Override public void onEraseGesture(List<NotebookPage.Point> path, float radius) {
        edits().erase(path, radius);
        replaceInk();
    }

    @Override public void onLassoGesture(List<NotebookPage.Point> path) {
        NotebookPage page = edits().current();
        List<NotebookPage.Point> outline = NotebookRegionEraser.clip(path, 0, 0, page.width, page.height);
        NotebookLasso.Selection selection = NotebookLasso.select(page, outline);
        if (!selection.isEmpty()) edits().editSelection(selection, NotebookLasso.Action.DELETE, 0, 0);
        replaceInk();
    }

    private void replaceInk() {
        if (ink == null || inkError) return;
        ink.pauseForEdit();
        if (ink.updateViewport(edits().current(), null)) resumeInk();
        else if (!inkError) createInk();
        refreshControls();
    }

    private void chooseTool(NotebookInkBackend.Tool nextTool) {
        if (blocked() || ink == null || inkError || nextTool == tool) return;
        tool = nextTool;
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
        boolean changed = forward ? edits().redo() : edits().undo();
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
        state.putString("draftId", draftId);
        if (entries.isEmpty() || busy || isFinishing()) return;
        if (ink != null) ink.pauseForEdit();
        String snapshot = newId();
        state.putString("snapshot", snapshot);
        state.putInt("activeEntry", activeEntry);
        Item original = current().item;
        if (original != null) {
            state.putString("baseInk", original.inkId);
            state.putString("baseTitle", original.title);
            state.putInt("baseStart", original.minute);
            state.putInt("baseEnd", original.endMinute);
        }
        ArrayList<Bundle> entryStates = new ArrayList<>();
        List<Lines> pages = new ArrayList<>();
        for (Draft entry : entries) {
            Bundle row = new Bundle();
            row.putString("id", entry.id);
            row.putInt("line", entry.activeLine);
            row.putInt("start", entry.start);
            row.putInt("end", entry.end);
            entryStates.add(row);
            pages.add(entry.snapshot());
        }
        state.putParcelableArrayList("entries", entryStates);
        IO.execute(() -> {
            try { NotebookDesktopInkFiles.writeDraft(this, draftId, snapshot, pages); }
            catch (IOException | RuntimeException failure) { Log.w(TAG, "Could not preserve planner draft", failure); }
        });
        resumeInk();
    }

    @Override protected void onDestroy() {
        releaseInk();
        if (isFinishing()) IO.execute(() -> {
            try { NotebookDesktopInkFiles.deleteDraft(this, draftId); }
            catch (RuntimeException failure) { Log.w(TAG, "Could not remove planner draft", failure); }
        });
        super.onDestroy();
    }

    private void resumeInk() {
        if (resumed && !isFinishing() && ink != null && !inkError && !busy && overlay == null) ink.start();
    }

    private boolean hasActiveGesture() {
        return penContact || tool == NotebookInkBackend.Tool.ERASER && ink != null && ink.hasPendingInput();
    }

    private boolean blocked() { return busy || entries.isEmpty() || hasActiveGesture() || overlay != null || isFinishing(); }

    private void refreshMetadata() {
        Draft draft = entries.isEmpty() ? null : current();
        String title = draft == null || draft.item == null ? "" : draft.item.title;
        metadata.setVisibility(day != null || !title.isEmpty() ? View.VISIBLE : View.GONE);
        if (day != null) {
            DateTimeFormatter formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(getResources().getConfiguration().getLocales().get(0));
            String date = formatter.format(day);
            detail.setText(title.isEmpty() ? date : date + " · " + title);
            String label = NotebookDesktopAgendaTimePicker.label(ui, draft == null ? ALL_DAY : draft.start,
                draft == null ? NO_END : draft.end);
            time.setText(label);
            time.setContentDescription(getString(R.string.desktop_agenda_set_time) + ", " + label);
        } else detail.setText(title);
    }

    private void refreshControls() {
        boolean loaded = !entries.isEmpty() && !busy;
        boolean writing = loaded && ink != null && !inkError;
        pen.setAvailable(writing);
        eraser.setAvailable(writing);
        pen.setToolSelected(tool == NotebookInkBackend.Tool.PEN);
        eraser.setToolSelected(tool == NotebookInkBackend.Tool.ERASER);
        undo.setAvailable(writing && edits().canUndo());
        redo.setAvailable(writing && edits().canRedo());
        save.setEnabled(loaded);
        addLine.setEnabled(loaded);
        if (delete != null) delete.setAvailable(loaded);
        if (time != null) time.setEnabled(loaded);
        if (addEntry != null) {
            addEntry.setEnabled(loaded);
            entryNavigation.setVisibility(entries.size() > 1 ? View.VISIBLE : View.GONE);
            previous.setAvailable(loaded && activeEntry > 0);
            next.setAvailable(loaded && activeEntry + 1 < entries.size());
            entryPosition.setText(getString(R.string.desktop_ink_entry_position, activeEntry + 1, entries.size()));
        }
        if (loadError) instruction.setText(R.string.desktop_ink_open_failed);
        else if (inkError) instruction.setText(R.string.desktop_ink_unavailable);
        else if (!entries.isEmpty() && current().lines.size() > 1)
            instruction.setText(getString(R.string.desktop_ink_line_position, current().activeLine + 1, current().lines.size()));
        else instruction.setText(R.string.desktop_ink_write);
    }

    private void showTime() {
        if (blocked()) return;
        if (ink != null) ink.pauseForEdit();
        Draft draft = current();
        trackOverlay(NotebookDesktopAgendaTimePicker.show(ui, draft.start, draft.end, (start, end) -> {
            draft.start = start;
            draft.end = end;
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

    private void saveEntries() {
        if (blocked()) return;
        if (ink != null) ink.pauseForEdit();
        List<Save> snapshots = new ArrayList<>();
        for (Draft entry : entries) {
            Save snapshot = new Save(entry);
            if (!snapshot.title.isEmpty() || !snapshot.lines.pages.isEmpty()) snapshots.add(snapshot);
        }
        if (snapshots.isEmpty()) {
            toast(R.string.desktop_ink_empty);
            resumeInk();
            return;
        }
        setBusy();
        IO.execute(() -> publish(snapshots));
    }

    private void publish(List<Save> snapshots) {
        List<String> staged = new ArrayList<>(), superseded = new ArrayList<>();
        List<NotebookDesktopPlannerStore.Update> updates = new ArrayList<>();
        try {
            for (Save save : snapshots) {
                String revision = save.item == null ? null : save.item.inkId;
                if (save.inkChanged) {
                    if (revision != null) superseded.add(revision);
                    revision = save.lines.pages.isEmpty() ? null : NotebookDesktopInkFiles.write(this, save.lines);
                    if (revision != null) staged.add(revision);
                }
                updates.add(new NotebookDesktopPlannerStore.Update(save.item, save.id, save.title, day,
                    save.start, save.end, revision, save.lines.pages.size()));
            }
            store.save(updates);
        } catch (IOException | RuntimeException failure) {
            for (String revision : staged) discardRevision(revision);
            reportWriteFailure(failure);
            return;
        }
        for (String revision : superseded) discardRevision(revision);
        runOnUiThread(this::closeEditor);
    }

    private void confirmDelete() {
        if (blocked()) return;
        confirm(R.string.desktop_ink_delete_confirm, R.string.desktop_delete_item, this::deleteEntry);
    }

    private void deleteEntry() {
        Item original = current().item;
        setBusy();
        IO.execute(() -> {
            try {
                Item removed = store.remove(original);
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

    @Override public void onBackPressed() {
        if (hasActiveGesture() || overlay != null || busy && !entries.isEmpty()) return;
        if (ink != null) ink.pauseForEdit();
        for (Draft entry : entries) {
            int baseStart = entry.item == null ? ALL_DAY : entry.item.minute;
            int baseEnd = entry.item == null ? NO_END : entry.item.endMinute;
            if (!entry.snapshot().withoutEmptyPages().sameStrokes(entry.original)
                    || entry.start != baseStart || entry.end != baseEnd) {
                confirm(R.string.desktop_ink_discard_confirm, R.string.desktop_ink_discard, this::closeEditor);
                return;
            }
        }
        closeEditor();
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

    private static String newId() { return UUID.randomUUID().toString(); }

    private final class Draft {
        final String id;
        final Item item;
        final Lines original;
        final boolean legacyFirst;
        final List<NotebookEdits> lines = new ArrayList<>();
        int start, end, activeLine;

        Draft(String id, Item item, Lines original, Lines draft) {
            this.id = id;
            this.item = item;
            this.original = original;
            legacyFirst = draft.legacyFirst;
            start = item == null ? ALL_DAY : item.minute;
            end = item == null ? NO_END : item.endMinute;
            for (NotebookPage page : draft.pages) lines.add(new NotebookEdits(page));
            if (lines.isEmpty()) lines.add(new NotebookEdits(plannerLayout.newLine()));
        }

        Lines snapshot() {
            List<NotebookPage> pages = new ArrayList<>();
            for (NotebookEdits line : lines) pages.add(line.current());
            return new Lines(pages, legacyFirst);
        }
    }

    private static final class Save {
        final String id, title;
        final Item item;
        final Lines lines;
        final int start, end;
        final boolean inkChanged;

        Save(Draft draft) {
            id = draft.id;
            item = draft.item;
            title = item == null ? "" : item.title;
            lines = draft.snapshot().withoutEmptyPages();
            start = draft.start;
            end = draft.end;
            inkChanged = !lines.sameStrokes(draft.original);
        }
    }
}
