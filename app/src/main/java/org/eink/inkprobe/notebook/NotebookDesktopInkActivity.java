package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.eink.inkprobe.R;
import org.eink.inkprobe.notebook.NotebookDesktopInkFiles.Lines;
import org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.Item;

import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.ALL_DAY;
import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.IO;
import static org.eink.inkprobe.notebook.NotebookDesktopPlannerStore.NO_END;

/** A floating, editable view of the current Agenda or To-do sticker. */
public class NotebookDesktopInkActivity extends NotebookDisplayActivity {
    private static final String TAG = "NotebookDesktopInk";
    private static final long NO_DATE = Long.MIN_VALUE;
    private static final int BAR = 38, PADDING = 10;
    private static final String PEN_THICKNESS = "penThickness";

    private final List<Draft> entries = new ArrayList<>();
    private final List<Item> removed = new ArrayList<>();
    private final ArrayDeque<NotebookEdits> undoStack = new ArrayDeque<>(), redoStack = new ArrayDeque<>();
    private final Map<NotebookEdits, EntryView> timeFields = new HashMap<>();
    private NotebookDesktopUi ui;
    private NotebookDesktopPlannerLayout plannerLayout;
    private NotebookDesktopPlannerStore store;
    private NotebookDesktopPlannerViewport viewport;
    private LinearLayout root, toolbar;
    private NotebookIconButton pen, eraser, undo, redo;
    private NotebookButton save, addEntry;
    private TextView message;
    private AlertDialog overlay;
    private NotebookWidthPopup widthPopup;
    private String targetId, draftId;
    private LocalDate day;
    private float penThickness;
    private boolean resumed, busy = true, loaded, inkError;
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
        penThickness = NotebookWidthRange.PLANNER_PEN.restore(
            getPreferences(MODE_PRIVATE).getFloat(PEN_THICKNESS, NotebookWidthRange.PLANNER_PEN.defaultWidth));
        store = new NotebookDesktopPlannerStore(this);
        targetId = getIntent().getStringExtra("item");
        draftId = state == null ? newId() : state.getString("draftId", newId());
        long date = getIntent().getLongExtra("day", NO_DATE);
        day = date == NO_DATE ? null : LocalDate.ofEpochDay(date);
        buildLayout();
        sizeWindow();
        IO.execute(() -> load(state));
    }

    private void buildLayout() {
        root = ui.column();
        int sidePadding = ui.dp(NotebookDesktopPlannerLayout.EDITOR_SIDE_PADDING);
        root.setPadding(sidePadding, ui.dp(PADDING), sidePadding, ui.dp(PADDING));

        LinearLayout header = ui.row();
        addIcon(header, NotebookIconDrawable.Icon.CLOSE, android.R.string.cancel, BAR, this::onBackPressed);
        TextView heading = ui.title(day == null ? R.string.desktop_todo : R.string.desktop_agenda);
        if (day != null) {
            DateTimeFormatter formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(getResources().getConfiguration().getLocales().get(0));
            heading.setText(getString(R.string.desktop_agenda_editor_title,
                getString(R.string.desktop_agenda), formatter.format(day)));
        }
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setTextSize(16);
        header.addView(heading, new LinearLayout.LayoutParams(0, -1, 1));
        save = ui.action(R.string.desktop_sticky_save, NotebookIconDrawable.Icon.CHECK, this::saveEntries);
        header.addView(save, new LinearLayout.LayoutParams(-2, ui.dp(34)));
        root.addView(header, new LinearLayout.LayoutParams(-1, ui.dp(BAR)));

        toolbar = ui.row();
        pen = addIcon(toolbar, NotebookIconDrawable.Icon.PEN, R.string.desktop_ink_pen, BAR,
            () -> chooseTool(NotebookInkBackend.Tool.PEN));
        pen.setTooltipText(getString(R.string.desktop_ink_pen_width));
        eraser = addIcon(toolbar, NotebookIconDrawable.Icon.ERASER, R.string.desktop_ink_eraser, BAR,
            () -> chooseTool(NotebookInkBackend.Tool.ERASER));
        undo = addIcon(toolbar, NotebookIconDrawable.Icon.UNDO, R.string.desktop_ink_undo, BAR, () -> history(false));
        redo = addIcon(toolbar, NotebookIconDrawable.Icon.REDO, R.string.desktop_ink_redo, BAR, () -> history(true));
        toolbar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        addEntry = ui.action(day == null ? R.string.desktop_add_task : R.string.desktop_ink_new_agenda,
            NotebookIconDrawable.Icon.PLUS, this::appendEntry);
        toolbar.addView(addEntry, new LinearLayout.LayoutParams(-2, ui.dp(32)));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, ui.dp(BAR)));
        root.addView(ui.rule());

        message = ui.text("", 13);
        message.setTextColor(NotebookDesktopUi.MUTED);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        message.setVisibility(View.GONE);
        root.addView(message, new LinearLayout.LayoutParams(-1, ui.dp(32)));

        viewport = new NotebookDesktopPlannerViewport(ui, new NotebookDesktopPlannerViewport.Host() {
            @Override public NotebookInkBackend create(NotebookPage page, NotebookInkBackend.Listener listener) throws Exception {
                return createWritingSurface(page, listener);
            }
            @Override public void contact(boolean down) {
                setWritingContact(down, tool == NotebookInkBackend.Tool.ERASER);
            }
            @Override public void edited(NotebookEdits line) { recordEdit(line); }
            @Override public void historyChanged() {
                refreshHistory();
                updateTimeFields();
            }
            @Override public void rejected() { toast(R.string.desktop_ink_save_failed); }
            @Override public void unavailable(String reason) {
                Log.w(TAG, reason);
                inkError = true;
                showMessage(R.string.desktop_ink_unavailable);
                refreshControls();
            }
        });
        root.addView(viewport, new LinearLayout.LayoutParams(-1, -2));
        refreshControls();
        setContentView(root);
    }

    private NotebookIconButton addIcon(LinearLayout row, NotebookIconDrawable.Icon icon, int label, int size, Runnable action) {
        NotebookIconButton button = ui.iconButton(icon, label, action);
        button.setCircleVisible(false);
        row.addView(button, new LinearLayout.LayoutParams(ui.dp(size), ui.dp(size)));
        return button;
    }

    private void sizeWindow() {
        int height = Math.max(48, plannerLayout.shortSide - 54 - 2 * BAR - 2 * PADDING);
        getWindow().setLayout(ui.dp(plannerLayout.editorWidth()), WindowManager.LayoutParams.WRAP_CONTENT);
        viewport.setLimits(ui.dp(height), plannerLayout.lineWidth(day != null), checkGutter());
        for (EntryView entry : timeFields.values()) {
            LinearLayout.LayoutParams position = (LinearLayout.LayoutParams) entry.timeBar.getLayoutParams();
            position.width = ui.dp(plannerLayout.timeFieldWidth());
            entry.timeBar.setLayoutParams(position);
        }
        updateBrush();
    }

    private int checkGutter() { return day == null ? NotebookDesktopPlannerLayout.CHECK_COLUMN : 0; }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (widthPopup != null) widthPopup.dismiss();
        plannerLayout = new NotebookDesktopPlannerLayout(configuration);
        sizeWindow();
    }

    private void load(Bundle state) {
        try {
            List<Draft> group = new ArrayList<>();
            for (Item item : store.forEditor(day)) group.add(load(item));
            List<Item> deleted = new ArrayList<>();
            boolean restored = restore(state, group, deleted);
            Draft reveal = null;
            if (!restored) {
                if (targetId == null) {
                    reveal = newDraft();
                    group.add(0, reveal);
                } else {
                    for (Draft entry : group) if (targetId.equals(entry.id)) reveal = entry;
                }
            }
            Draft focus = reveal;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                entries.addAll(group);
                removed.addAll(deleted);
                loaded = true;
                busy = false;
                showRows(focus, null, restored ? state.getInt("plannerScroll", 0) : 0);
                refreshControls();
            });
        } catch (IOException | RuntimeException failure) {
            Log.w(TAG, "Could not load planner entries", failure);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                showMessage(R.string.desktop_ink_open_failed);
                refreshControls();
            });
        }
    }

    private Draft load(Item item) {
        Lines original = Lines.EMPTY;
        if (item.hasInk) {
            try {
                original = NotebookDesktopInkFiles.read(this, item.inkId);
                for (NotebookPage page : original.pages) {
                    if (!page.isInitialized()) throw new IOException("Missing planner line size");
                }
            } catch (IOException | RuntimeException failure) {
                // A damaged revision is left intact and cannot block editing the rest of the day.
                Log.w(TAG, "Could not load planner ink", failure);
                original = null;
            }
        }
        NotebookPage timePage = null;
        if (item.timeInkId != null) {
            try {
                Lines savedTime = NotebookDesktopInkFiles.read(this, item.timeInkId);
                if (savedTime.pages.size() != 1 || !savedTime.pages.get(0).isInitialized())
                    throw new IOException("Invalid agenda time ink");
                timePage = savedTime.pages.get(0);
            } catch (IOException | RuntimeException failure) {
                Log.w(TAG, "Could not load agenda time ink", failure);
            }
        }
        return new Draft(item.id, item, original, original, timePage, true);
    }

    private boolean restore(Bundle state, List<Draft> group, List<Item> deleted) {
        if (state == null) return false;
        ArrayList<Bundle> rows = state.getParcelableArrayList("plannerChanges");
        boolean oldDraft = rows == null;
        if (oldDraft) rows = state.getParcelableArrayList("entries");
        if (rows == null) return false;
        List<Lines> snapshots = new ArrayList<>();
        if (!rows.isEmpty()) {
            String snapshot = state.getString("snapshot");
            if (snapshot == null) return false;
            try {
                snapshots = NotebookDesktopInkFiles.readDraft(this, draftId, snapshot, rows.size());
                if (snapshots.size() != rows.size()) return false;
            } catch (IOException | RuntimeException failure) {
                Log.w(TAG, "Could not recover planner draft", failure);
                return false;
            }
        }
        Map<String, Draft> saved = new HashMap<>();
        for (Draft draft : group) saved.put(draft.id, draft);
        ArrayList<Bundle> deletions = state.getParcelableArrayList("plannerRemoved");
        if (deletions != null) for (Bundle row : deletions) {
            Draft draft = saved.get(row.getString("id"));
            if (matches(draft, row)) {
                group.remove(draft);
                deleted.add(draft.item);
            }
        }
        for (int i = 0; i < rows.size(); i++) {
            Bundle row = rows.get(i);
            String id = row.getString("id");
            if (id == null) continue;
            Lines snapshot = snapshots.get(i);
            NotebookPage timePage = null;
            if (day != null && row.getBoolean("hasTimeInk") && !snapshot.pages.isEmpty()) {
                int last = snapshot.pages.size() - 1;
                timePage = snapshot.pages.get(last);
                snapshot = new Lines(snapshot.pages.subList(0, last), snapshot.legacyFirst);
            }
            Draft draft = saved.get(id);
            if ((oldDraft && targetId != null) || row.getBoolean("saved")) {
                if (!matches(draft, oldDraft ? state : row) || !group.contains(draft)) continue;
                draft.restore(snapshot, false);
            } else {
                if (draft != null) continue; // The transaction may already have committed this entry.
                draft = new Draft(id, null, Lines.EMPTY, snapshot, null, false);
                int at = Math.max(0, Math.min(group.size(), row.getInt("position", i)));
                group.add(at, draft);
                saved.put(id, draft);
            }
            draft.start = row.getInt("start", ALL_DAY);
            draft.end = row.getInt("end", NO_END);
            if (day != null) draft.timeInk = new NotebookEdits(timePage != null && timePage.isInitialized()
                ? timePage : plannerLayout.newTimeLine());
            draft.done = row.getBoolean("done", draft.done);
        }
        return true;
    }

    private static boolean matches(Draft draft, Bundle state) {
        if (draft == null || draft.item == null) return false;
        Item item = draft.item;
        return Objects.equals(state.getString("baseInk"), item.inkId) && item.title.equals(state.getString("baseTitle"))
            && Objects.equals(state.getString("baseTimeInk"), item.timeInkId)
            && state.getInt("baseStart") == item.minute && state.getInt("baseEnd") == item.endMinute;
    }

    private static Bundle baseline(Item item) {
        Bundle row = new Bundle();
        row.putString("id", item.id);
        row.putBoolean("saved", true);
        row.putString("baseInk", item.inkId);
        row.putString("baseTimeInk", item.timeInkId);
        row.putString("baseTitle", item.title);
        row.putInt("baseStart", item.minute);
        row.putInt("baseEnd", item.endMinute);
        return row;
    }

    private Draft newDraft() { return new Draft(newId(), null, Lines.EMPTY, Lines.EMPTY, null, true); }

    private void showRows(Draft revealEntry, NotebookEdits revealLine, int scrollY) {
        viewport.pauseSurface();
        viewport.rows.removeAllViews();
        timeFields.clear();
        List<NotebookDesktopPlannerViewport.Paper> papers = new ArrayList<>();
        View reveal = null;
        if (entries.isEmpty()) {
            TextView empty = ui.text(getString(day == null ? R.string.desktop_todo_empty : R.string.desktop_agenda_empty), 14);
            empty.setPaddingRelative(ui.dp(4), 0, 0, 0);
            viewport.rows.addView(empty, new LinearLayout.LayoutParams(-1, ui.dp(54)));
        }
        for (int i = 0; i < entries.size(); i++) {
            Draft draft = entries.get(i);
            if (i > 0) viewport.rows.addView(ui.rule());
            EntryView entry = new EntryView(draft, i + 1);
            viewport.rows.addView(entry, new LinearLayout.LayoutParams(-1, -2));
            if (entry.time != null) {
                papers.add(entry.time);
                timeFields.put(draft.timeInk, entry);
            }
            papers.addAll(entry.papers);
            if (draft == revealEntry) reveal = entry;
            if (revealLine != null) {
                int index = draft.lines.indexOf(revealLine);
                if (index >= 0) reveal = entry.papers.get(index);
            }
        }
        viewport.setPapers(papers);
        viewport.restoreScroll(scrollY);
        if (reveal != null) viewport.reveal(reveal);
    }

    private final class EntryView extends LinearLayout {
        final List<NotebookDesktopPlannerViewport.Paper> papers = new ArrayList<>();
        final Draft draft;
        private FrameLayout timeBar;
        private NotebookDesktopPlannerViewport.TimePaper time;
        private NotebookIconButton timeToggle;
        private CheckBox check;

        EntryView(Draft draft, int index) {
            super(NotebookDesktopInkActivity.this);
            this.draft = draft;
            setOrientation(VERTICAL);
            setPadding(0, ui.dp(2), 0, ui.dp(4));
            LinearLayout heading = ui.row();
            TextView title = ui.text(draft.title(), 14);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setPaddingRelative(ui.dp(4), 0, ui.dp(4), 0);
            if (day != null) {
                timeBar = new FrameLayout(NotebookDesktopInkActivity.this);
                time = viewport.new TimePaper(draft.timeInk, getString(R.string.desktop_agenda_write_time), () -> showTime(this));
                timeBar.addView(time, new FrameLayout.LayoutParams(-1, -1));
                timeToggle = ui.iconButton(NotebookIconDrawable.Icon.SCAN_TIME, R.string.desktop_agenda_recognize_time, () -> toggleTime(this));
                timeToggle.setCircleVisible(false);
                timeToggle.setTooltipText(getString(R.string.desktop_agenda_recognize_time));
                timeBar.addView(timeToggle, new FrameLayout.LayoutParams(ui.dp(NotebookDesktopPlannerLayout.TIME_ACTION_WIDTH),
                    -1, Gravity.END));
                heading.addView(timeBar, new LinearLayout.LayoutParams(ui.dp(plannerLayout.timeFieldWidth()), -1));
                heading.addView(new View(NotebookDesktopInkActivity.this), new LinearLayout.LayoutParams(0, 1, 1));
                setTime();
            } else {
                check = new CheckBox(NotebookDesktopInkActivity.this);
                check.setPadding(0, 0, 0, 0);
                check.setMinimumWidth(0);
                check.setMinWidth(0);
                check.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
                check.setChecked(draft.done);
                title.setTextColor(draft.done ? NotebookDesktopCompletion.INK : Color.BLACK);
                describeCheck(draft);
                check.setOnClickListener(v -> {
                    if (blocked()) { check.setChecked(draft.done); return; }
                    viewport.pauseSurface();
                    draft.done = check.isChecked();
                    describeCheck(draft);
                    title.setTextColor(draft.done ? NotebookDesktopCompletion.INK : Color.BLACK);
                    for (NotebookDesktopPlannerViewport.Paper paper : papers) paper.setCompleted(draft.done);
                    viewport.refreshInk();
                });
                heading.addView(check, new LinearLayout.LayoutParams(ui.dp(checkGutter()), -1));
                heading.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
            }
            int actionSize = NotebookDesktopPlannerViewport.LINE_ACTION_WIDTH;
            if (draft.original != null)
                addIcon(heading, NotebookIconDrawable.Icon.PLUS, R.string.desktop_ink_add_line, actionSize, () -> appendLine(draft));
            addIcon(heading, NotebookIconDrawable.Icon.DELETE, R.string.desktop_delete_item, actionSize, () -> removeEntry(draft));
            LinearLayout.LayoutParams headingPosition = new LinearLayout.LayoutParams(-1,
                ui.dp(day == null ? actionSize : NotebookDesktopPlannerLayout.TIME_HEIGHT));
            if (day != null) headingPosition.bottomMargin = ui.dp(6);
            addView(heading, headingPosition);
            if (day != null && !draft.title().isEmpty()) addView(title, new LinearLayout.LayoutParams(-1, ui.dp(24)));

            if (draft.original == null) {
                TextView error = ui.text(getString(R.string.desktop_ink_open_failed), 13);
                error.setTextColor(NotebookDesktopUi.MUTED);
                addView(error, new LinearLayout.LayoutParams(-1, ui.dp(28)));
            }
            for (int i = 0; i < draft.lines.size(); i++) {
                NotebookEdits line = draft.lines.get(i);
                LinearLayout row = ui.row();
                row.setPaddingRelative(ui.dp(checkGutter()), 0, 0, 0);
                NotebookDesktopPlannerViewport.Paper paper = viewport.new Paper(line, i == 0 && draft.legacyFirst, draft.done,
                    getString(R.string.desktop_ink_write_line, i + 1, index));
                row.addView(paper, new LinearLayout.LayoutParams(0, -2, 1));
                NotebookIconButton remove = addIcon(row, NotebookIconDrawable.Icon.MINIMIZE,
                    R.string.desktop_ink_remove_line, actionSize, () -> removeLine(draft, line));
                remove.setTooltipText(getString(R.string.desktop_ink_remove_line));
                LinearLayout.LayoutParams linePosition = new LinearLayout.LayoutParams(-1, -2);
                linePosition.bottomMargin = ui.dp(2);
                addView(row, linePosition);
                papers.add(paper);
            }
        }

        private void setTime() {
            boolean formatted = draft.start != ALL_DAY;
            time.showTime(formatted ? NotebookDesktopAgendaTimePicker.label(ui, draft.start, draft.end) : "");
            timeToggle.setIcon(formatted ? NotebookIconDrawable.Icon.PEN : NotebookIconDrawable.Icon.SCAN_TIME);
            int action = formatted ? R.string.desktop_agenda_edit_time_ink
                : draft.timeRequest != null ? R.string.desktop_agenda_recognizing_time : R.string.desktop_agenda_recognize_time;
            String label = getString(action);
            if (!TextUtils.equals(label, timeToggle.getContentDescription())) {
                timeToggle.setContentDescription(label);
                timeToggle.setTooltipText(label);
            }
            timeToggle.setAvailable(draft.timeRequest == null);
        }

        private void describeCheck(Draft draft) {
            String title = draft.title();
            if (title.isEmpty()) title = getString(R.string.desktop_handwritten_entry);
            check.setContentDescription(getString(draft.done ? R.string.desktop_uncheck_task : R.string.desktop_check_task, title));
        }
    }

    private void appendEntry() {
        if (blocked()) return;
        Draft draft = newDraft();
        entries.add(draft);
        showRows(draft, null, viewport.scrollPosition());
    }

    private void appendLine(Draft draft) {
        if (blocked()) return;
        NotebookEdits line = new NotebookEdits(plannerLayout.newLine(day != null));
        draft.lines.add(line);
        showRows(null, line, viewport.scrollPosition());
    }

    private void removeLine(Draft draft, NotebookEdits line) {
        if (blocked()) return;
        viewport.pauseSurface();
        Runnable remove = () -> {
            if (draft.lines.indexOf(line) == 0) draft.legacyFirst = false;
            draft.lines.remove(line);
            forget(line);
            showRows(null, null, viewport.scrollPosition());
            refreshControls();
        };
        if (line.current().strokes.isEmpty()) remove.run();
        else confirm(R.string.desktop_ink_remove_line_confirm, R.string.desktop_ink_remove_line, remove);
    }

    private void removeEntry(Draft draft) {
        if (blocked()) return;
        viewport.pauseSurface();
        Runnable remove = () -> {
            entries.remove(draft);
            draft.cancelTimeRecognition();
            if (draft.timeInk != null) forget(draft.timeInk);
            if (draft.item != null) removed.add(draft.item);
            for (NotebookEdits line : draft.lines) forget(line);
            showRows(null, null, viewport.scrollPosition());
            refreshControls();
        };
        if (draft.item == null && !draft.hasTimeInk() && draft.snapshot().withoutEmptyPages().pages.isEmpty()) remove.run();
        else confirm(draft.item == null ? R.string.desktop_ink_delete_confirm : R.string.desktop_ink_remove_on_save,
            R.string.desktop_delete_item, remove);
    }

    private void forget(NotebookEdits line) {
        undoStack.removeIf(edited -> edited == line);
        redoStack.removeIf(edited -> edited == line);
    }

    protected NotebookInkBackend createWritingSurface(NotebookPage page, NotebookInkBackend.Listener listener) throws Exception {
        return new NotebookInk(this, page, listener);
    }

    private void chooseTool(NotebookInkBackend.Tool nextTool) {
        if (blocked() || inkError) return;
        if (nextTool == tool) {
            if (tool == NotebookInkBackend.Tool.PEN) showPenThickness();
            return;
        }
        tool = nextTool;
        updateBrush();
        refreshControls();
    }

    private void updateBrush() {
        NotebookInkBackend.Tool active = tool == NotebookInkBackend.Tool.ERASER && NotebookToolSettings.regionEraser(this)
            ? NotebookInkBackend.Tool.REGION_ERASER : tool;
        viewport.brush(active, penThickness, NotebookToolSettings.eraserWidth(this));
    }

    private void showPenThickness() {
        viewport.setWritable(false);
        int[] where = new int[2];
        toolbar.getLocationOnScreen(where);
        Rect bounds = new Rect(where[0], where[1], where[0] + toolbar.getWidth(), where[1] + toolbar.getHeight());
        widthPopup = new NotebookWidthPopup(this, NotebookWidthRange.PLANNER_PEN, penThickness, viewport.previewScale(),
            new NotebookWidthPopup.Listener() {
                @Override public boolean onContactStart() { return resumed && !busy && !inkError; }
                @Override public void onWidthChanged(float width) {
                    penThickness = width;
                    getPreferences(MODE_PRIVATE).edit().putFloat(PEN_THICKNESS, width).apply();
                    updateBrush();
                }
                @Override public void onContactEnd() { }
                @Override public void onClosed() {
                    widthPopup = null;
                    refreshControls();
                }
                @Override public void onBoundsChanged(Rect bounds) { }
            });
        widthPopup.show(root, pen, bounds, false);
    }

    private void recordEdit(NotebookEdits line) {
        undoStack.addLast(line);
        if (undoStack.size() > NotebookEdits.HISTORY_LIMIT) undoStack.removeFirst();
        redoStack.clear();
        timeEdited(line);
    }

    private void history(boolean forward) {
        if (blocked() || inkError) return;
        viewport.pauseSurface();
        ArrayDeque<NotebookEdits> source = forward ? redoStack : undoStack;
        ArrayDeque<NotebookEdits> destination = forward ? undoStack : redoStack;
        NotebookEdits line = source.pollLast();
        if (line != null && (forward ? line.redo() : line.undo())) {
            destination.addLast(line);
            timeEdited(line);
            updateTimeFields();
        }
        viewport.refreshInk();
        refreshControls();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        refreshControls();
    }

    @Override protected void onPause() {
        resumed = false;
        if (widthPopup != null) widthPopup.dismiss();
        viewport.setWritable(false);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("draftId", draftId);
        if (!loaded || busy || isFinishing()) return;
        viewport.pauseSurface();
        state.putInt("plannerScroll", viewport.scrollPosition());
        ArrayList<Bundle> changes = new ArrayList<>(), deletions = new ArrayList<>();
        List<Lines> pages = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Draft entry = entries.get(i);
            if (entry.item != null && !entry.changed()) continue;
            Bundle row = entry.item == null ? new Bundle() : baseline(entry.item);
            row.putString("id", entry.id);
            row.putInt("position", i);
            row.putInt("start", entry.start);
            row.putInt("end", entry.end);
            if (entry.item == null || entry.done != entry.item.done) row.putBoolean("done", entry.done);
            changes.add(row);
            Lines snapshot = entry.snapshot();
            if (entry.hasTimeInk()) {
                row.putBoolean("hasTimeInk", true);
                List<NotebookPage> withTime = new ArrayList<>(snapshot.pages);
                withTime.add(entry.timeInk.current());
                snapshot = new Lines(withTime, snapshot.legacyFirst);
            }
            pages.add(snapshot);
        }
        for (Item item : removed) deletions.add(baseline(item));
        state.putParcelableArrayList("plannerChanges", changes);
        state.putParcelableArrayList("plannerRemoved", deletions);
        if (!pages.isEmpty()) {
            String snapshot = newId();
            state.putString("snapshot", snapshot);
            IO.execute(() -> {
                try { NotebookDesktopInkFiles.writeDraft(this, draftId, snapshot, pages); }
                catch (IOException | RuntimeException failure) { Log.w(TAG, "Could not preserve planner draft", failure); }
            });
        }
        viewport.refreshInk();
    }

    @Override protected void onDestroy() {
        for (Draft entry : entries) entry.cancelTimeRecognition();
        viewport.release();
        if (isFinishing()) IO.execute(() -> {
            try { NotebookDesktopInkFiles.deleteDraft(this, draftId); }
            catch (RuntimeException failure) { Log.w(TAG, "Could not remove planner draft", failure); }
        });
        super.onDestroy();
    }

    private boolean blocked() {
        return !loaded || busy || viewport.gestureActive() || overlay != null || widthPopup != null || isFinishing();
    }

    private void refreshControls() {
        boolean editing = loaded && !busy;
        pen.setAvailable(editing && !inkError);
        eraser.setAvailable(editing && !inkError);
        pen.setToolSelected(tool == NotebookInkBackend.Tool.PEN);
        eraser.setToolSelected(tool == NotebookInkBackend.Tool.ERASER);
        refreshHistory();
        save.setEnabled(editing);
        addEntry.setEnabled(editing);
        viewport.setWritable(resumed && editing && !inkError && overlay == null && widthPopup == null && !isFinishing());
    }

    private void refreshHistory() {
        boolean editing = loaded && !busy && !inkError;
        undo.setAvailable(editing && !undoStack.isEmpty());
        redo.setAvailable(editing && !redoStack.isEmpty());
    }

    private void showMessage(int text) {
        message.setText(text);
        message.setVisibility(View.VISIBLE);
    }

    private void showTime(EntryView entry) {
        if (blocked()) return;
        viewport.setWritable(false);
        Draft draft = entry.draft;
        trackOverlay(NotebookDesktopAgendaTimePicker.show(ui, draft.start, draft.end, (start, end) -> {
            if (start != ALL_DAY && start == draft.start && end == draft.end) return;
            draft.cancelTimeRecognition();
            draft.start = start;
            draft.end = end;
            if (draft.hasTimeInk() || draft.timeInk.canRedo()) {
                forget(draft.timeInk);
                draft.timeInk = new NotebookEdits(draft.timeInk.current().withStrokes(Collections.emptyList()));
                showRows(null, null, viewport.scrollPosition());
            } else entry.setTime();
        }));
    }

    private void timeEdited(NotebookEdits ink) {
        EntryView entry = timeFields.get(ink);
        if (entry == null) return;
        entry.draft.editTimeInk();
    }

    private void toggleTime(EntryView entry) {
        if (blocked()) return;
        viewport.pauseSurface();
        Draft draft = entry.draft;
        if (draft.start != ALL_DAY) {
            draft.editTimeInk();
        } else if (draft.hasTimeInk()) {
            int attempt = ++draft.timeAttempt;
            draft.timeRequest = NotebookHandwritingRecognition.recognizeTime(this, draft.timeInk.current(), (words, failed) -> {
                Runnable display = () -> finishTimeRecognition(draft, attempt, NotebookAgendaTime.fromCandidates(words));
                if (inkError) display.run();
                else viewport.afterWriting(display);
            });
        }
        entry.setTime();
        viewport.refreshInk();
    }

    private void finishTimeRecognition(Draft draft, int attempt, NotebookAgendaTime result) {
        if (isFinishing() || isDestroyed() || attempt != draft.timeAttempt) return;
        viewport.pauseSurface();
        if (attempt == draft.timeAttempt) {
            draft.timeRequest = null;
            if (result != null) {
                draft.start = result.start;
                draft.end = result.end == null ? NO_END : result.end;
            } else if (resumed) toast(R.string.desktop_agenda_unreadable_time);
            timeFields.get(draft.timeInk).setTime();
        }
        viewport.refreshInk();
    }

    private void updateTimeFields() {
        for (EntryView entry : timeFields.values()) entry.setTime();
    }

    private void trackOverlay(AlertDialog dialog) {
        overlay = dialog;
        dialog.setOnDismissListener(ignored -> {
            overlay = null;
            refreshControls();
        });
    }

    private void saveEntries() {
        if (blocked()) return;
        viewport.pauseSurface();
        for (Draft entry : entries) {
            if (!entry.hasTimeInk() || entry.start != ALL_DAY) continue;
            toast(entry.timeRequest == null ? R.string.desktop_agenda_scan_before_save : R.string.desktop_agenda_recognizing_time);
            viewport.reveal(timeFields.get(entry.timeInk).timeBar);
            viewport.refreshInk();
            return;
        }
        viewport.setWritable(false);
        List<Save> snapshots = new ArrayList<>();
        for (Draft entry : entries) {
            Save snapshot = new Save(entry);
            if (!snapshot.changed) continue;
            if (snapshot.lines.pages.isEmpty() && snapshot.title.isEmpty() && (snapshot.item == null || snapshot.inkChanged)) {
                if (snapshot.item == null) continue;
                toast(R.string.desktop_ink_write_or_remove);
                showRows(entry, null, viewport.scrollPosition());
                refreshControls();
                return;
            }
            snapshots.add(snapshot);
        }
        if (snapshots.isEmpty() && removed.isEmpty()) {
            if (entries.stream().anyMatch(entry -> entry.item == null)) {
                toast(R.string.desktop_ink_empty);
                refreshControls();
            } else closeEditor();
            return;
        }
        busy = true;
        refreshControls();
        List<Item> deletions = new ArrayList<>(removed);
        IO.execute(() -> publish(snapshots, deletions));
    }

    private void publish(List<Save> snapshots, List<Item> deletions) {
        List<String> staged = new ArrayList<>(), superseded = new ArrayList<>();
        List<NotebookDesktopPlannerStore.Update> updates = new ArrayList<>();
        try {
            for (Save save : snapshots) {
                String revision = save.item == null ? null : save.item.inkId;
                String timeRevision = save.item == null ? null : save.item.timeInkId;
                int lineCount = save.item == null ? 0 : save.item.inkLines;
                if (save.inkChanged) {
                    if (revision != null) superseded.add(revision);
                    lineCount = save.lines.pages.size();
                    revision = lineCount == 0 ? null : NotebookDesktopInkFiles.write(this, save.lines);
                    if (revision != null) staged.add(revision);
                }
                if (save.timeInkChanged) {
                    if (timeRevision != null) superseded.add(timeRevision);
                    timeRevision = save.timePage == null ? null : NotebookDesktopInkFiles.write(this,
                        new Lines(Collections.singletonList(save.timePage), false));
                    if (timeRevision != null) staged.add(timeRevision);
                }
                updates.add(new NotebookDesktopPlannerStore.Update(save.item, save.id, save.title, day,
                    save.start, save.end, revision, lineCount, timeRevision, save.done));
            }
            for (Item item : deletions) {
                updates.add(new NotebookDesktopPlannerStore.Update(item));
                if (item.hasInk) superseded.add(item.inkId);
                if (item.timeInkId != null) superseded.add(item.timeInkId);
            }
            store.save(updates);
        } catch (IOException | RuntimeException failure) {
            for (String revision : staged) discardRevision(revision);
            Log.w(TAG, "Could not save planner entries", failure);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                toast(R.string.desktop_ink_save_failed);
                refreshControls();
            });
            return;
        }
        for (String revision : superseded) discardRevision(revision);
        runOnUiThread(this::closeEditor);
    }

    private void discardRevision(String revision) {
        try { NotebookDesktopInkFiles.delete(this, revision); }
        catch (RuntimeException failure) { Log.w(TAG, "Could not remove unused planner ink", failure); }
    }

    @Override public void onBackPressed() {
        if (widthPopup != null) { widthPopup.cancel(); return; }
        if (viewport.gestureActive() || overlay != null || busy && loaded) return;
        viewport.setWritable(false);
        if (!removed.isEmpty() || entries.stream().anyMatch(Draft::changed))
            confirm(R.string.desktop_ink_discard_confirm, R.string.desktop_ink_discard, this::closeEditor);
        else closeEditor();
    }

    private void confirm(int message, int action, Runnable confirmed) {
        viewport.setWritable(false);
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
        final NotebookPage originalTime;
        final List<NotebookEdits> lines = new ArrayList<>();
        NotebookEdits timeInk;
        NotebookHandwritingRecognition.Request timeRequest;
        boolean legacyFirst, done;
        int start, end, timeAttempt;

        Draft(String id, Item item, Lines original, Lines draft, NotebookPage originalTime, boolean blankIfEmpty) {
            this.id = id;
            this.item = item;
            this.original = original;
            this.originalTime = originalTime;
            start = item == null ? ALL_DAY : item.minute;
            end = item == null ? NO_END : item.endMinute;
            done = item != null && item.done;
            if (day != null) timeInk = new NotebookEdits(originalTime == null ? plannerLayout.newTimeLine() : originalTime);
            if (draft != null) restore(draft, blankIfEmpty);
        }

        void restore(Lines draft, boolean blankIfEmpty) {
            lines.clear();
            legacyFirst = draft.legacyFirst;
            for (NotebookPage page : draft.pages) lines.add(new NotebookEdits(page));
            if (lines.isEmpty() && blankIfEmpty) lines.add(new NotebookEdits(plannerLayout.newLine(day != null)));
        }

        String title() { return item == null ? "" : item.title; }

        boolean hasTimeInk() { return timeInk != null && !timeInk.current().strokes.isEmpty(); }

        void editTimeInk() {
            cancelTimeRecognition();
            start = ALL_DAY;
            end = NO_END;
        }

        void cancelTimeRecognition() {
            timeAttempt++;
            if (timeRequest != null) timeRequest.cancel();
            timeRequest = null;
        }

        Lines snapshot() {
            List<NotebookPage> pages = new ArrayList<>();
            for (NotebookEdits line : lines) pages.add(line.current());
            return new Lines(pages, legacyFirst);
        }

        boolean changed() {
            return new Save(this).changed;
        }
    }

    private static final class Save {
        final String id, title;
        final Item item;
        final Lines lines;
        final NotebookPage timePage;
        final int start, end;
        final Boolean done;
        final boolean inkChanged, timeInkChanged, changed;

        Save(Draft draft) {
            id = draft.id;
            item = draft.item;
            title = draft.title();
            lines = draft.snapshot().withoutEmptyPages();
            start = draft.start;
            end = draft.end;
            timePage = draft.hasTimeInk() ? draft.timeInk.current() : null;
            done = (item == null ? draft.done : draft.done != item.done) ? draft.done : null;
            inkChanged = draft.original != null && !lines.sameStrokes(draft.original);
            timeInkChanged = timePage == null
                ? draft.originalTime != null || item != null && item.timeInkId != null && start != item.minute
                : draft.originalTime == null || !timePage.strokes.equals(draft.originalTime.strokes);
            changed = inkChanged || timeInkChanged || done != null || start != (item == null ? ALL_DAY : item.minute)
                || end != (item == null ? NO_END : item.endMinute);
        }
    }
}
