package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.eink.inkprobe.R;
import org.eink.inkprobe.notebook.NotebookAiHistory.Entry;
import org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** The desktop opens a local index. Only an explicit choice starts a chat workspace. */
public final class NotebookAiHomeActivity extends NotebookDisplayActivity {
    private final List<Entry> matches = new ArrayList<>();
    private final Set<String> pinned = new HashSet<>();
    private final Cards cards = new Cards();
    private final NotebookButton[] filters = new NotebookButton[3];
    private List<Entry> archive = Collections.emptyList();
    private NotebookDesktopUi ui;
    private EditText query;
    private NotebookButton provider;
    private TextView heading, emptyTitle, emptyHint;
    private GridView grid;
    private AlertDialog dialog;
    private int filter, request;
    private boolean loading, deleting, launching;
    private String failure;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setWindowAnimations(0);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ui = new NotebookDesktopUi(this);
        pinned.addAll(getPreferences(MODE_PRIVATE).getStringSet("pinned", Collections.emptySet()));
        LinearLayout screen = NotebookBrowserUi.column(this);
        screen.setFocusableInTouchMode(true);
        LinearLayout header = desktopHeader(this, desktopTitle(this, "AI chats"),
            () -> NotebookDesktopTasks.returnHome(this));
        addDesktopStatus(header);
        screen.addView(header);

        FrameLayout center = new FrameLayout(this);
        screen.addView(center, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = ui.column();
        int inset = ui.dp(NotebookBrowserUi.compact(this) ? 14 : 24);
        body.setPadding(inset, ui.dp(10), inset, ui.dp(16));
        center.addView(body, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER_HORIZONTAL));
        center.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int width = Math.min(r - l, ui.dp(960));
            if (width <= 0 || body.getLayoutParams().width == width) return;
            body.getLayoutParams().width = width;
            body.requestLayout();
            grid.setNumColumns(Math.max(1, Math.min(3, (width - 2 * inset + ui.dp(12)) / ui.dp(230))));
        });

        LinearLayout actions = ui.row();
        query = NotebookBrowserUi.input(this, "Search chats", state == null ? "" : state.getString("query", ""));
        NotebookBrowserUi.field(query);
        query.setCompoundDrawablesRelative(ui.symbol(Icon.SEARCH, 19), null, null, null);
        query.setCompoundDrawablePadding(ui.dp(10));
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, action, event) -> { dismissSearchKeyboard(); return true; });
        FrameLayout search = new FrameLayout(this);
        search.addView(query, new FrameLayout.LayoutParams(-1, -1));
        NotebookIconButton clear = new NotebookIconButton(this, Icon.CLOSE, "Clear search");
        clear.setCircleVisible(false);
        clear.setOnClickListener(v -> query.setText(""));
        search.addView(clear, new FrameLayout.LayoutParams(ui.dp(44), -1, Gravity.END));
        actions.addView(search, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        NotebookButton create = NotebookBrowserUi.button(this, "New chat", () -> launch(NotebookAiLaunchMenu.newChat(this)));
        NotebookUi.action(create, Icon.PLUS);
        create.setTypeface(Typeface.DEFAULT_BOLD);
        create.setTextSize(15);
        actions.addView(create, NotebookBrowserUi.beside(this, 126, 48));
        body.addView(actions);

        provider = new NotebookButton(this);
        provider.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        provider.setSingleLine(true);
        provider.setEllipsize(TextUtils.TruncateAt.END);
        provider.setTextSize(13);
        provider.setCompoundDrawablesRelative(ui.symbol(Icon.SETTINGS, 18), null, null, null);
        provider.setCompoundDrawablePadding(ui.dp(8));
        provider.setOnClickListener(v -> launch(new Intent(this, NotebookSettingsActivity.class)
            .putExtra("showAiProviders", true)));
        body.addView(provider, new LinearLayout.LayoutParams(-1, ui.dp(46)));

        LinearLayout title = ui.row();
        heading = ui.text("Conversations", 18);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setAccessibilityHeading(true);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        title.addView(heading, new LinearLayout.LayoutParams(0, ui.dp(54), 1));
        body.addView(title);
        LinearLayout options = ui.row();
        String[] names = {"All", "Pinned", "Drafts"};
        for (int i = 0; i < filters.length; i++) {
            int choice = i;
            NotebookButton button = new NotebookButton(this);
            button.setText(names[i]);
            button.setTextSize(14);
            button.setGravity(Gravity.CENTER);
            button.setPadding(ui.dp(12), 0, ui.dp(12), 0);
            button.setOnClickListener(v -> {
                dismissSearchKeyboard();
                filter = choice;
                render();
            });
            options.addView(button, new LinearLayout.LayoutParams(-2, ui.dp(38)));
            filters[i] = button;
        }
        if (NotebookBrowserUi.compact(this)) body.addView(options);
        else title.addView(options);
        NotebookBrowserUi.space(body, ui.dp(8));

        FrameLayout results = new FrameLayout(this);
        body.addView(results, new LinearLayout.LayoutParams(-1, 0, 1));
        grid = new GridView(this);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(ui.dp(12));
        grid.setVerticalSpacing(ui.dp(12));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        grid.setAdapter(cards);
        results.addView(grid, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout empty = ui.column();
        empty.setGravity(Gravity.CENTER);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.desktop_chat);
        empty.addView(mark, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        emptyTitle = ui.text("", 20);
        emptyTitle.setTypeface(Typeface.create("serif", Typeface.BOLD));
        emptyTitle.setGravity(Gravity.CENTER);
        empty.addView(emptyTitle);
        emptyHint = ui.text("", 14);
        emptyHint.setGravity(Gravity.CENTER);
        emptyHint.setTextColor(NotebookDesktopUi.MUTED);
        emptyHint.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(24));
        empty.addView(emptyHint);
        empty.setOnClickListener(v -> { if (failure != null) refresh(); });
        results.addView(empty, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        grid.setEmptyView(empty);
        if (state != null) filter = state.getInt("filter");
        Runnable updateSearch = () -> {
            clear.setVisibility(query.length() == 0 ? View.GONE : View.VISIBLE);
            query.setPaddingRelative(ui.dp(12), 0, ui.dp(query.length() == 0 ? 12 : 44), 0);
        };
        updateSearch.run();
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            public void onTextChanged(CharSequence text, int start, int before, int count) { }
            public void afterTextChanged(Editable text) { updateSearch.run(); render(); }
        });
        setContentView(screen);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("query", query.getText().toString());
        state.putInt("filter", filter);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        launching = false;
        refresh();
    }

    @Override protected void onPause() {
        dismissSearchKeyboard();
        if (dialog != null) dialog.dismiss();
        super.onPause();
    }

    private void dismissSearchKeyboard() {
        NotebookFloatingKeyboard.dismiss(this);
        if (!query.hasFocus()) return;
        getSystemService(android.view.inputmethod.InputMethodManager.class)
            .hideSoftInputFromWindow(query.getWindowToken(), 0);
        query.clearFocus();
    }

    @Override public void onBackPressed() {
        if (NotebookFloatingKeyboard.dismiss(this)) return;
        if (query.length() > 0) query.setText("");
        else super.onBackPressed();
    }

    private String destination(NotebookAiConfig config) {
        if (config == null) return "Earlier chat";
        String name = NotebookAiSettings.name(this, config.providerId, config.provider);
        return config.model.isEmpty() ? name : name + " · " + config.model;
    }

    private void refresh() {
        provider.setText(NotebookAiSettings.configured(this)
            ? destination(NotebookAiSettings.publicConfig(this)) : "Set up an AI provider");
        int ticket = ++request;
        loading = true;
        failure = null;
        if (archive.isEmpty()) render();
        NotebookAiSession.savedChats(getFilesDir(), NotebookAiSettings.publicConfigs(this), (entries, error) ->
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || ticket != request) return;
                loading = false;
                failure = error;
                archive = entries == null ? Collections.emptyList() : entries;
                render();
            }));
    }

    private void render() {
        for (int i = 0; i < filters.length; i++) {
            filters[i].setSelected(i == filter);
            filters[i].setTypeface(i == filter ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            filters[i].setBackground(i == filter ? ui.surface(Color.WHITE, Color.BLACK, 19) : null);
        }
        String term = query.getText().toString().trim().toLowerCase(Locale.ROOT);
        matches.clear();
        for (Entry entry : archive) {
            if (filter == 1 && !pinned.contains(entry.id) || filter == 2 && !entry.draft) continue;
            if (term.isEmpty() || entry.title.toLowerCase(Locale.ROOT).contains(term)
                    || destination(entry.config).toLowerCase(Locale.ROOT).contains(term)) matches.add(entry);
        }
        // The archive is newest first. A stable sort preserves that order within both groups.
        matches.sort((a, b) -> Boolean.compare(pinned.contains(b.id), pinned.contains(a.id)));
        heading.setText(matches.isEmpty() ? "Conversations" : "Conversations  ·  " + matches.size());
        if (loading) empty("Loading chats…", "");
        else if (failure != null) empty("Tap to retry", failure);
        else if (!term.isEmpty()) empty("No matching chats", "Search by title, model or provider.");
        else if (filter == 1) empty("No pinned chats", "Open a chat’s menu to pin it here.");
        else if (filter == 2) empty("No drafts", "Unsent messages appear here automatically.");
        else empty("Start a conversation", "Choose New chat above. Messages and drafts are saved on this device.");
        cards.notifyDataSetChanged();
        grid.setSelection(0);
    }

    private void empty(String title, String hint) {
        emptyTitle.setText(title);
        emptyHint.setText(hint);
    }

    private void launch(Intent intent) {
        if (deleting || launching || isFinishing()) return;
        launching = true;
        dismissSearchKeyboard();
        startActivity(intent);
        overridePendingTransition(0, 0);
    }

    private void open(Entry entry) {
        if (!entry.error.isEmpty()) { manage(entry); return; }
        if (entry.config != null) launch(NotebookAiLaunchMenu.selected(this, entry.config, entry.id, false));
        else {
            NotebookAiConfig current = NotebookAiSettings.publicConfig(this);
            show(NotebookAiHistoryDialog.confirmEarlier(this, current,
                () -> launch(NotebookAiLaunchMenu.selected(this, current, entry.id, true))));
        }
    }

    private void show(AlertDialog next) {
        dismissSearchKeyboard();
        dialog = next;
        next.setOnDismissListener(d -> { if (dialog == next) dialog = null; });
        NotebookUi.show(next);
        next.getWindow().setLayout(Math.min(ui.dp(360), getResources().getDisplayMetrics().widthPixels - ui.dp(28)), -2);
    }

    private void manage(Entry entry) {
        if (deleting || launching || dialog != null) return;
        boolean pin = !pinned.contains(entry.id);
        String[] choices = entry.error.isEmpty() ? new String[]{pin ? "Pin chat" : "Unpin chat", "Delete chat"}
            : new String[]{"Delete chat"};
        show(new AlertDialog.Builder(this).setTitle(entry.title).setItems(choices, (d, which) -> {
            if (which == choices.length - 1) show(NotebookAiHistoryDialog.confirmDelete(this, entry, () -> remove(entry)));
            else {
                if (pin) pinned.add(entry.id); else pinned.remove(entry.id);
                savePins();
                render();
            }
        }).create());
    }

    private void savePins() {
        getPreferences(MODE_PRIVATE).edit().putStringSet("pinned", new HashSet<>(pinned)).apply();
    }

    private void remove(Entry entry) {
        deleting = true;
        NotebookAiSession.deleteSavedChat(getFilesDir(), entry.id, error -> runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            deleting = false;
            if (error != null) Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            else if (pinned.remove(entry.id)) savePins();
            refresh();
        }));
    }

    private final class Cards extends BaseAdapter {
        @Override public int getCount() { return matches.size(); }
        @Override public Entry getItem(int position) { return matches.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            Card card = recycled instanceof Card ? (Card) recycled : new Card();
            card.bind(getItem(position));
            return card;
        }
    }

    private final class Card extends LinearLayout {
        private final TextView date, title, model, status;
        private final NotebookIconButton menu;
        private Entry entry;

        Card() {
            super(NotebookAiHomeActivity.this);
            setOrientation(VERTICAL);
            setBackground(ui.surface(Color.WHITE, Color.BLACK, 12));
            setPadding(ui.dp(14), ui.dp(2), ui.dp(8), ui.dp(12));
            LinearLayout top = ui.row();
            date = ui.text("", 12);
            date.setSingleLine(true);
            date.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(date, new LayoutParams(0, -2, 1));
            menu = new NotebookIconButton(getContext(), Icon.MORE, "Chat options");
            menu.setCircleVisible(false);
            menu.setOnClickListener(v -> manage(entry));
            top.addView(menu, new LayoutParams(ui.dp(42), ui.dp(42)));
            addView(top);
            title = ui.text("", 16);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setGravity(Gravity.TOP | Gravity.START);
            addView(title);
            model = ui.text("", 12);
            model.setSingleLine(true);
            model.setEllipsize(TextUtils.TruncateAt.END);
            model.setPadding(0, ui.dp(12), 0, 0);
            addView(model);
            status = ui.text("", 12);
            status.setTextColor(NotebookDesktopUi.MUTED);
            status.setSingleLine(true);
            addView(status);
            setFocusable(true);
            setOnClickListener(v -> open(entry));
            setOnLongClickListener(v -> { manage(entry); return true; });
        }

        void bind(Entry value) {
            entry = value;
            date.setText(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(entry.updated)));
            boolean pin = pinned.contains(entry.id);
            date.setCompoundDrawablesRelative(pin ? ui.symbol(Icon.RIBBON, 16) : null, null, null, null);
            date.setCompoundDrawablePadding(ui.dp(5));
            title.setText(entry.title);
            model.setText(entry.error.isEmpty() ? destination(entry.config) : "Unavailable");
            String detail = (entry.draft ? "Draft  ·  " : "") + entry.messages + (entry.messages == 1 ? " message" : " messages");
            status.setText(detail);
            menu.setContentDescription("Chat options for " + entry.title);
            setContentDescription((pin ? "Pinned. " : "") + entry.title + ". " + model.getText() + ". "
                + status.getText() + ". " + date.getText());
        }
    }
}
