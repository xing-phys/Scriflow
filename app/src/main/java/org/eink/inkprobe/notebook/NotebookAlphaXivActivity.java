package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.json.JSONException;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;
import org.eink.inkprobe.R;

/** Home's read-only research shelf. Remote lists and extracted text live only in this screen. */
public final class NotebookAlphaXivActivity extends NotebookDisplayActivity {
    private static final NotebookCredentials KEYS = new NotebookCredentials("scriflow-alphaxiv-v1");
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "alphaxiv"));
    private final EnumMap<Tab, Page> pages = new EnumMap<>(Tab.class);
    private NotebookAlphaXivClient client;
    private NotebookSession session;
    private SharedPreferences preferences;
    private NotebookDesktopUi ui;
    private LinearLayout body, tabs;
    private View refresh, settings;
    private TextView status;
    private AlertDialog dialog;
    private Tab tab = Tab.FOR_YOU;
    private Folder folder;
    private Paper paper;
    private int listPosition, folderPosition;
    private Future<?> request;
    private int generation;
    private NotebookPdfImport importing;
    private boolean opening, resumed;
    private int ready;
    private long readyGeneration;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setWindowAnimations(0);
        ui = new NotebookDesktopUi(this);
        preferences = getSharedPreferences("alphaXiv", MODE_PRIVATE);
        session = NotebookSession.get(this);
        client = new NotebookAlphaXivClient(NotebookUpdates.get(this).currentVersion());
        LinearLayout root = column(this);
        LinearLayout header = desktopHeader(this, desktopTitle(this, "alphaXiv"), () -> NotebookDesktopTasks.returnHome(this));
        refresh = icon(this, Icon.RETRY, "Refresh papers", () -> select(tab, true));
        settings = icon(this, Icon.SETTINGS, "Connection settings", this::connection);
        header.addView(refresh);
        header.addView(settings);
        addDesktopStatus(header);
        root.addView(header);
        LinearLayout content = column(this);
        content.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(10));
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        tabs = row(this);
        for (Tab item : Tab.values()) {
            NotebookButton button = button(this, item.title, () -> select(item, false));
            button.setTextSize(15);
            tabs.addView(button, cell(item != Tab.FOR_YOU));
        }
        content.addView(tabs);
        status = label(this, "", 14);
        status.setPadding(0, ui.dp(12), 0, ui.dp(12));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status);
        body = column(this);
        content.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        if (preferences.contains("key")) select(tab, false);
        else welcome();
    }

    private LinearLayout.LayoutParams cell(boolean gap) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, ui.dp(46), 1);
        if (gap) size.setMarginStart(ui.dp(10));
        return size;
    }

    private void status(String message) {
        status.setText(message);
        status.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private LinearLayout scroll() {
        body.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout article = column(this);
        article.setPadding(ui.dp(6), ui.dp(12), ui.dp(6), ui.dp(24));
        scroll.addView(article);
        body.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        return article;
    }

    private TextView heading(String title, int size) {
        TextView view = label(this, title, size);
        view.setTypeface(Typeface.SERIF, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        return view;
    }

    private void welcome() {
        pages.clear();
        paper = null;
        folder = null;
        refresh.setVisibility(View.GONE);
        settings.setVisibility(View.GONE);
        tabs.setVisibility(View.GONE);
        status("");
        LinearLayout intro = scroll();
        space(intro, ui.dp(28));
        TextView title = heading("Read papers from alphaXiv", 25);
        title.setCompoundDrawablesWithIntrinsicBounds(R.drawable.desktop_alphaxiv, 0, 0, 0);
        title.setCompoundDrawablePadding(ui.dp(12));
        intro.addView(title);
        space(intro, ui.dp(18));
        intro.addView(label(this, "Browse For You, Hot and your library folders. Save arXiv PDFs to your bookshelf to read and annotate offline.", 17));
        space(intro, ui.dp(28));
        intro.addView(ui.rule());
        space(intro, ui.dp(22));
        intro.addView(heading("Connect your account", 20));
        space(intro, ui.dp(10));
        intro.addView(label(this, "1. Sign in to alphaXiv and open Settings → MCP/API.\n2. Create a key and copy it.\n3. Tap Enter API key and paste it here.", 16));
        space(intro, ui.dp(20));
        LinearLayout actions = row(this);
        actions.addView(button(this, "Open alphaXiv settings", () -> browse(SITE + "/settings")), cell(false));
        actions.addView(primary("Enter API key", this::connection), cell(true));
        intro.addView(actions);
        space(intro, ui.dp(14));
        intro.addView(label(this, "Scriflow encrypts the key on this device and uses it only for read requests to alphaXiv. Public feed IDs go to arXiv for titles and abstracts.", 14));
    }

    private NotebookButton primary(String title, Runnable action) {
        NotebookButton button = button(this, title, action);
        button.setBackground(ui.surface(Color.BLACK, Color.BLACK, 7));
        button.setTextColor(Color.WHITE);
        return button;
    }

    private void connection() {
        if (locked() || dialog != null) return;
        if (request != null) status("");
        cancel();
        boolean connected = preferences.contains("key");
        LinearLayout form = column(this);
        form.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(8));
        TextView info = label(this, "Paste a key from alphaXiv → Settings → MCP/API." +
            (connected ? " Removing or replacing it keeps your local PDF notebooks." : ""), 15);
        form.addView(info);
        space(form, ui.dp(12));
        EditText field = input(this, connected ? "Replacement API key" : "alphaXiv API key", "");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setSaveEnabled(false);
        field(field);
        form.addView(field);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle("Connection settings")
            .setView(form).setNegativeButton("Cancel", null).setPositiveButton("Connect", null);
        if (connected) builder.setNeutralButton("Remove key", (ignored, which) -> {
            cancel();
            preferences.edit().remove("key").apply();
            welcome();
        });
        AlertDialog alert = dialog = builder.create();
        alert.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        alert.setOnDismissListener(ignored -> {
            dialog = null;
            field.setText("");
            if (request != null) cancel();
            if (preferences.contains("key") && !pages.containsKey(tab)) select(tab, false);
        });
        alert.setOnShowListener(ignored -> alert.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (request != null) return;
            String replacement = field.getText().toString().trim();
            NotebookFloatingKeyboard.hide(field);
            info.setText(R.string.alphaxiv_checking_key);
            field.setEnabled(false);
            run(() -> {
                client.initialize(replacement);
                return KEYS.encrypt("mcp", replacement);
            }, encrypted -> {
                preferences.edit().putString("key", encrypted).apply();
                pages.clear();
                tab = Tab.FOR_YOU;
                alert.dismiss();
            }, message -> { field.setEnabled(true); info.setText(message); });
        }));
        NotebookUi.show(alert);
    }

    private String key() throws GeneralSecurityException, IOException {
        return KEYS.decrypt("mcp", preferences.getString("key", ""));
    }

    private void select(Tab next, boolean reload) {
        if (locked()) return;
        cancel();
        tab = next;
        folder = null;
        paper = null;
        folderPosition = listPosition = 0;
        refresh.setVisibility(View.VISIBLE);
        settings.setVisibility(View.VISIBLE);
        tabs.setVisibility(View.VISIBLE);
        for (int i = 0; i < tabs.getChildCount(); i++) {
            TextView button = (TextView) tabs.getChildAt(i);
            boolean selected = i == tab.ordinal();
            button.setSelected(selected);
            button.setTextColor(selected ? Color.WHITE : Color.BLACK);
            button.setBackground(ui.surface(selected ? Color.BLACK : Color.WHITE, Color.BLACK, 7));
        }
        if (pages.containsKey(tab)) showList();
        else body.removeAllViews();
        if (!reload && pages.containsKey(tab)) return;
        status("Loading " + tab.title + "…");
        run(() -> client.load(key(), next), result -> {
            pages.put(next, result);
            showList();
        }, message -> {
            status(message);
            if (!pages.containsKey(next)) {
                body.addView(button(this, "Try again", () -> select(next, true)), new LinearLayout.LayoutParams(-1, ui.dp(48)));
                space(body, ui.dp(12));
                body.addView(button(this, "Open alphaXiv", () -> browse(SITE + (tab == Tab.LIBRARY ? "/bookmarks" : ""))),
                    new LinearLayout.LayoutParams(-1, ui.dp(48)));
            }
        });
    }

    private void showList() {
        body.removeAllViews();
        Page page = pages.get(tab);
        boolean folders = tab == Tab.LIBRARY && folder == null;
        List<Paper> papers = folder == null ? page.papers : folder.papers;
        int count = folders ? page.folders.size() : papers.size();
        String note;
        if (folders) note = count == 0 ? "No folders in your library." : count + (count == 1 ? " folder" : " folders");
        else if (folder != null && folder.truncated) note = "Showing the newest " + count + " of " + folder.total + " papers.";
        else note = count == 0 ? "No papers here yet." : count + (count == 1 ? " paper" : " papers");
        if (page.incomplete) note += "  ·  Some arXiv details are unavailable. Refresh to retry.";
        if (page.skipped > 0) note += "  ·  " + page.skipped + " unsupported entries";
        status(note);
        if (tab == Tab.LIBRARY) {
            LinearLayout bar = row(this);
            if (folder != null) bar.addView(icon(this, Icon.PREVIOUS, "All folders", this::onBackPressed));
            TextView path = heading(folder == null ? "Folders" : folder.name, 18);
            path.setSingleLine(true);
            path.setEllipsize(TextUtils.TruncateAt.END);
            bar.addView(path, cell(folder != null));
            bar.addView(button(this, "Full library ↗", () -> browse(SITE + "/bookmarks")), beside(this, -2, 42));
            body.addView(bar);
            space(body, ui.dp(10));
        }
        ListView list = new ListView(this);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setDivider(new android.graphics.drawable.ColorDrawable(0xff888888));
        list.setDividerHeight(ui.dp(1));
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return count; }
            public Object getItem(int at) { return folders ? page.folders.get(at) : papers.get(at); }
            public long getItemId(int at) { return at; }
            public View getView(int at, View recycled, ViewGroup parent) {
                if (folders) {
                    Folder f = page.folders.get(at);
                    LinearLayout line = row(NotebookAlphaXivActivity.this);
                    TextView name = ui.text(f.name, 17);
                    name.setCompoundDrawablesRelative(ui.symbol(Icon.FOLDER, 22), null, null, null);
                    name.setCompoundDrawablePadding(ui.dp(12));
                    line.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
                    line.addView(ui.text("  " + f.total + "   ›", 16));
                    line.setMinimumHeight(ui.dp(62));
                    return line;
                }
                return paperRow(papers.get(at));
            }
        });
        list.setOnItemClickListener((parent, view, at, id) -> {
            if (locked()) return;
            cancel();
            if (folders) {
                folderPosition = list.getFirstVisiblePosition();
                folder = page.folders.get(at);
                listPosition = 0;
                showList();
            } else {
                listPosition = list.getFirstVisiblePosition();
                showPaper(papers.get(at));
            }
        });
        body.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setSelection(folders ? folderPosition : listPosition);
    }

    private View paperRow(Paper item) {
        LinearLayout entry = column(this);
        entry.setPadding(ui.dp(4), ui.dp(14), ui.dp(4), ui.dp(14));
        entry.addView(heading(item.label(), 18));
        TextView subtitle = label(this, item.reference() + (item.authors.isEmpty() ? "" : "  ·  " + item.authors), 14);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        subtitle.setTextColor(NotebookDesktopUi.MUTED);
        entry.addView(subtitle);
        if (!item.summary.isEmpty()) {
            space(entry, ui.dp(6));
            TextView preview = label(this, item.summary, 15);
            preview.setMaxLines(2);
            preview.setEllipsize(TextUtils.TruncateAt.END);
            entry.addView(preview);
        }
        return entry;
    }

    private void showPaper(Paper item) {
        paper = item;
        status("");
        LinearLayout article = scroll();
        LinearLayout line = row(this);
        line.addView(icon(this, Icon.PREVIOUS, "Back to papers", this::onBackPressed));
        line.addView(label(this, item.reference(), 14), cell(true));
        article.addView(line);
        space(article, ui.dp(12));
        article.addView(heading(item.label(), 23));
        space(article, ui.dp(16));
        LinearLayout actions = row(this);
        if (item.arxiv()) actions.addView(primary("Read PDF", () -> {
            if (locked()) return;
            cancel();
            openPdf(item);
        }), cell(false));
        Runnable read = () -> {
            if (locked()) return;
            cancel();
            status("Requesting full text…");
            run(() -> client.read(key(), item), text -> showText(item, text), this::status);
        };
        actions.addView(item.arxiv() ? button(this, "Read text", read) : primary("Read text", read), cell(item.arxiv()));
        actions.addView(button(this, "Open on alphaXiv ↗", () -> browse(item.url())), cell(true));
        article.addView(actions);
        space(article, ui.dp(10));
        article.addView(label(this, item.arxiv() ? "Read PDF saves a notebook and reopens it on later visits. Read text shows the extracted paper without saving it."
            : "Read extracted text when available, or sign in on the website for the original.", 14));
        space(article, ui.dp(18));
        article.addView(ui.rule());
        space(article, ui.dp(16));
        if (!item.summary.isEmpty()) {
            article.addView(label(this, item.authors, 15));
            space(article, ui.dp(18));
            article.addView(heading("Abstract", 18));
            space(article, ui.dp(8));
            TextView summary = label(this, item.summary, 17);
            summary.setLineSpacing(0, 1.2f);
            article.addView(summary);
        } else if (item.arxiv()) {
            article.addView(button(this, "Load abstract from arXiv", () -> {
                if (locked() || request != null) return;
                status("Looking up the abstract…");
                Paper copy = new Paper(item);
                run(() -> {
                    client.describe(Collections.singletonList(copy));
                    return copy;
                }, result -> {
                    if (result.summary.isEmpty()) status("No abstract available.");
                    else {
                        item.copyDetails(result);
                        showPaper(item);
                    }
                }, this::status);
            }), new LinearLayout.LayoutParams(-1, ui.dp(46)));
        }
    }

    private void showText(Paper item, String text) {
        status("Extracted text from alphaXiv");
        LinearLayout article = scroll();
        article.addView(button(this, "Back to paper", () -> showPaper(item)), new LinearLayout.LayoutParams(-1, ui.dp(44)));
        space(article, ui.dp(16));
        TextView content = label(this, text, 17);
        content.setLineSpacing(0, 1.2f);
        article.addView(content);
    }

    private void browse(String url) {
        if (locked()) return;
        startActivity(new Intent(this, NotebookBrowserActivity.class).putExtra(NotebookBrowserActivity.INITIAL_URL, url));
        overridePendingTransition(0, 0);
    }

    private void openPdf(Paper item) {
        opening = true;
        status("Checking the bookshelf…");
        session.list((page, error) -> {
            opening = false;
            if (isFinishing() || isDestroyed()) return;
            if (error != null) { status("Couldn’t load the bookshelf. Please retry."); return; }
            for (NotebookCatalog.Entry entry : session.entries()) {
                long identity = session.notebookGeneration(entry.id);
                if (identity == 0 || !preferences.getString("copy." + entry.id, "").equals(identity + ":" + item.id)) continue;
                if (entry.status == NotebookCatalog.TRASH) {
                    status("Your copy is in Trash. Restore it from the bookshelf to keep your annotations.");
                    return;
                }
                if (entry.status != NotebookCatalog.ACTIVE) continue;
                opening = true;
                session.openNotebook(entry.id, identity, (note, problem) -> {
                    opening = false;
                    if (problem != null) status("Couldn’t open the saved PDF. Check your bookshelf.");
                    else launch(entry.id, identity);
                });
                return;
            }
            download(item);
        });
    }

    private void download(Paper item) {
        status("Downloading PDF from arXiv…");
        int ticket = generation;
        run(() -> {
            File file = File.createTempFile("alphaxiv-", ".pdf", getCacheDir());
            try {
                client.download(item, file, (bytes, total) -> runOnUiThread(() -> {
                    if (ticket == generation) status("Downloading PDF… " + ((bytes + 1048575) / 1048576) + " MiB");
                }));
                return file;
            } catch (Exception | Error failure) { file.delete(); throw failure; }
        }, file -> {
            importing = new NotebookPdfImport(this);
            importing.flow.beginPicker();
            importing.importGeneratedPdf(file, item.label());
            importing.observe(() -> {
                status(importing.message);
                if (importing.flow.phase() == NotebookPdfImportFlow.Phase.ERROR) {
                    importing.detach();
                    importing = null;
                } else if (importing.flow.beginOpen()) {
                    int id = importing.flow.notebookId();
                    long identity = importing.notebookGeneration;
                    importing.detach();
                    importing = null;
                    preferences.edit().putString("copy." + id, identity + ":" + item.id).apply();
                    launch(id, identity);
                }
            });
        }, this::status);
    }

    private void launch(int id, long identity) {
        if (!resumed) { ready = id; readyGeneration = identity; return; }
        ready = 0;
        if (session.notebookId() != id || session.notebookGeneration(id) != identity) {
            status("The active notebook changed. Tap Read PDF to reopen the paper.");
            return;
        }
        status("");
        startActivity(new Intent(this, NotebookActivity.class)
            .putExtra(NotebookDesktopTasks.SHELF_PARENT, getComponentName().getClassName()));
        overridePendingTransition(0, 0);
    }

    private boolean locked() { return opening || importing != null; }

    private <T> void run(Callable<T> work, Consumer<T> done, Consumer<String> failed) {
        int ticket = generation;
        request = worker.submit(() -> {
            try {
                T value = work.call();
                runOnUiThread(() -> {
                    if (ticket != generation || isFinishing() || isDestroyed()) {
                        if (value instanceof File) ((File) value).delete();
                        return;
                    }
                    request = null;
                    done.accept(value);
                });
            } catch (Exception | OutOfMemoryError error) {
                String message = error instanceof GeneralSecurityException ? "Can’t unlock this key. Enter it again in Connection settings."
                    : error instanceof JSONException ? "Unexpected alphaXiv response. Try the website or refresh."
                    : error instanceof OutOfMemoryError ? "Not enough memory. Try opening the website."
                    : error.getClass() == IOException.class && error.getMessage() != null ? error.getMessage()
                    : "Couldn’t connect. Check your network and try again.";
                runOnUiThread(() -> {
                    if (ticket != generation || isFinishing() || isDestroyed()) return;
                    request = null;
                    failed.accept(message);
                });
            }
        });
    }

    private void cancel() {
        ++generation;
        if (request != null) {
            request.cancel(true);
            client.disconnect();
        }
        request = null;
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (ready != 0) launch(ready, readyGeneration);
    }

    @Override protected void onPause() { resumed = false; super.onPause(); }

    @Override public void onBackPressed() {
        if (NotebookFloatingKeyboard.dismiss(this) || locked()) return;
        cancel();
        if (paper != null) { paper = null; showList(); }
        else if (folder != null) { folder = null; showList(); }
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        cancel();
        if (dialog != null) { dialog.setOnDismissListener(null); dialog.dismiss(); }
        if (importing != null) importing.detach();
        worker.shutdownNow();
        super.onDestroy();
    }
}
