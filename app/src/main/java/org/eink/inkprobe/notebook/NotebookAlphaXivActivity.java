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
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.eink.inkprobe.notebook.NotebookAlphaXivStore.Copy;
import org.json.JSONException;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;
import org.eink.inkprobe.R;

/** Home's research shelf. Recent comes only from the local paper catalog. */
public final class NotebookAlphaXivActivity extends NotebookDisplayActivity {
    private static final NotebookCredentials KEYS = new NotebookCredentials("scriflow-alphaxiv-v1");
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "alphaxiv"));
    private final EnumMap<Tab, Page> pages = new EnumMap<>(Tab.class);
    private final Map<String, Copy> downloads = new LinkedHashMap<>();
    private final NotebookAlphaXivDiscovery discovery = new NotebookAlphaXivDiscovery(this);
    private final NotebookAlphaXivLibrary library = new NotebookAlphaXivLibrary(this);
    private NotebookAlphaXivClient client;
    private NotebookSession session;
    private SharedPreferences preferences;
    NotebookAlphaXivUi ui;
    private NotebookAlphaXivPreviews previews;
    private final NotebookAlphaXivMath math = new NotebookAlphaXivMath(this);
    private LinearLayout body, sidebar, explore, authors;
    private View divider;
    private boolean expanded, hideShelves;
    private Tab feed = Tab.FOR_YOU;
    private TextView status;
    private AlertDialog dialog;
    private Tab tab = Tab.FOR_YOU;
    private Folder folder;
    private Paper paper;
    private int listPosition, folderPosition;
    private Future<?> request;
    private int generation;
    private NotebookPdfImport importing;
    private boolean opening, resumed, writing, returning, readingText;
    private int targetPage, targetNote;
    private int ready;
    private long readyGeneration;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setWindowAnimations(0);
        ui = new NotebookAlphaXivUi(this);
        preferences = getSharedPreferences("alphaXiv", MODE_PRIVATE);
        expanded = preferences.getBoolean("expanded", false);
        session = NotebookSession.papers(this);
        String version = NotebookUpdates.get(this).currentVersion();
        client = new NotebookAlphaXivClient(version);
        previews = new NotebookAlphaXivPreviews(version);
        LinearLayout root = column(this);
        TextView brand = desktopTitle(this, "");
        brand.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.alphaxiv_wordmark, 0, 0, 0);
        brand.setContentDescription("alphaXiv");
        brand.setOnClickListener(v -> select(Tab.FOR_YOU, false));
        LinearLayout header = desktopHeader(this, brand, () -> NotebookDesktopTasks.returnHome(this));
        addDesktopStatus(header);
        root.addView(header);

        LinearLayout workspace = row(this);
        root.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));
        sidebar = column(this);
        sidebar.setPadding(ui.dp(10), ui.dp(7), ui.dp(10), ui.dp(12));
        workspace.addView(sidebar, new LinearLayout.LayoutParams(ui.dp(68), -1));
        divider = new View(this);
        divider.setBackgroundColor(NotebookAlphaXivUi.BORDER);
        workspace.addView(divider, new LinearLayout.LayoutParams(ui.dp(1), -1));
        LinearLayout content = column(this);
        int margin = ui.dp(compact(this) ? 10 : 20);
        content.setPadding(margin, ui.dp(8), margin, 0);
        workspace.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
        authors = column(this);
        authors.setVisibility(View.GONE);
        authors.setPadding(0, ui.dp(8), ui.dp(18), 0);
        workspace.addView(authors, new LinearLayout.LayoutParams(ui.dp(256), -1));
        explore = column(this);
        content.addView(explore);
        status = label(this, "", 14);
        status.setPadding(0, ui.dp(12), 0, ui.dp(12));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status);
        body = column(this);
        content.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        loadDownloads(this::startPage);
    }

    private void startPage() {
        Page recent = pages.get(Tab.RECENT);
        if (connected()) select(Tab.FOR_YOU, false);
        else if (!downloads.isEmpty() || recent != null && recent.skipped > 0) select(Tab.RECENT, false);
        else welcome();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (NotebookDesktopTasks.fromHome(this) && !locked() && dialog == null) startPage();
    }

    private boolean isFeed() {
        return tab == Tab.FOR_YOU || tab == Tab.HOT || tab == Tab.DISCOVER;
    }

    private void navigation() {
        boolean wide = expanded && !compact(this);
        sidebar.setVisibility(View.VISIBLE);
        divider.setVisibility(View.VISIBLE);
        sidebar.removeAllViews();
        sidebar.getLayoutParams().width = ui.dp(wide ? 192 : 68);
        if (!compact(this)) {
            View toggle = ui.action(Icon.SIDEBAR, wide ? "Collapse sidebar" : "Expand sidebar", () -> {
                expanded = !expanded;
                preferences.edit().putBoolean("expanded", expanded).apply();
                navigation();
                resizeLibrary();
            });
            toggle.setScaleX(wide ? 1 : -1);
            sidebar.addView(toggle);
            space(sidebar, ui.dp(12));
        }
        sidebar.addView(ui.navigation(Icon.COMPASS, "Explore", wide, isFeed(), () -> select(Tab.FOR_YOU, false)));
        sidebar.addView(ui.navigation(Icon.RIBBON, "My library", wide, tab == Tab.LIBRARY, () -> select(Tab.LIBRARY, false)));
        sidebar.addView(ui.navigation(Icon.PEOPLE, "Researchers", wide, tab == Tab.RESEARCHERS, () -> select(Tab.RESEARCHERS, false)));
        sidebar.addView(ui.navigation(Icon.HISTORY, "Recent", wide, tab == Tab.RECENT, () -> select(Tab.RECENT, true)));
        sidebar.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        sidebar.addView(ui.navigation(Icon.SETTINGS, "Settings", wide, false, this::connection));
        updateAuthors();
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (sidebar != null && sidebar.getVisibility() == View.VISIBLE) {
            navigation();
            resizeLibrary();
        }
    }

    private void resizeLibrary() {
        if (tab == Tab.LIBRARY && paper == null && pages.containsKey(tab) && !locked() && request == null)
            showList();
    }

    private void updateAuthors() {
        authors.removeAllViews();
        int available = getResources().getConfiguration().screenWidthDp - (expanded ? 192 : 68);
        if (available >= 825 && paper == null && (tab == Tab.FOR_YOU || tab == Tab.HOT) && pages.containsKey(tab))
            discovery.authors(authors, pages.get(tab));
        authors.setVisibility(authors.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private void feedHeader() {
        explore.setVisibility(isFeed() ? View.VISIBLE : View.GONE);
        if (isFeed() && explore.getTag() != tab) {
            explore.removeAllViews();
            discovery.explore(explore, tab);
            space(explore, ui.dp(12));
            explore.setTag(tab);
        }
    }

    LinearLayout.LayoutParams cell(boolean gap) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, ui.dp(46), 1);
        if (gap) size.setMarginStart(ui.dp(10));
        return size;
    }

    void status(String message) {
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

    TextView heading(String title, int size) {
        TextView view = label(this, title, size);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        math.typeset(view);
        return view;
    }

    private void welcome() {
        pages.clear();
        explore.setTag(null);
        discovery.reset();
        paper = null;
        folder = null;
        sidebar.setVisibility(View.GONE);
        authors.setVisibility(View.GONE);
        divider.setVisibility(View.GONE);
        explore.setVisibility(View.GONE);
        status("");
        LinearLayout intro = scroll();
        space(intro, ui.dp(58));
        TextView title = heading("Connect to alphaXiv", 26);
        intro.addView(title);
        space(intro, ui.dp(12));
        intro.addView(label(this, "Get your recommendations, search papers with AI and read offline.", 17));
        space(intro, ui.dp(28));
        intro.addView(label(this, "Sign in to alphaXiv, open Settings → MCP/API and create a key. Copy it and return here.", 16));
        space(intro, ui.dp(20));
        LinearLayout actions = row(this);
        NotebookButton website = button(this, "Open alphaXiv settings", () -> browse(SITE + "/settings"));
        website.setBackground(ui.surface(Color.WHITE, Color.BLACK, 24));
        actions.addView(website, cell(false));
        actions.addView(primary("Enter API key", this::connection), cell(true));
        intro.addView(actions);
        space(intro, ui.dp(14));
        intro.addView(label(this, "Scriflow encrypts the key on this device. Searches go to alphaXiv. Public feed IDs go to arXiv for titles and abstracts. You confirm changes to your account.", 14));
    }

    NotebookButton primary(String title, Runnable action) {
        NotebookButton button = button(this, title, action);
        button.setBackground(ui.surface(Color.WHITE, Color.BLACK, 24));
        button.setTextColor(Color.BLACK);
        return button;
    }

    void connection() {
        if (locked() || dialog != null) return;
        if (request != null) status("");
        cancel();
        boolean connected = preferences.contains("key");
        LinearLayout form = column(this);
        form.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(8));
        TextView info = label(this, "Paste a key from alphaXiv → Settings → MCP/API." +
            (connected ? " Removing or replacing it keeps downloads in Recent." : ""), 15);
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
            pages.clear();
            explore.setTag(null);
            discovery.reset();
            if (downloads.isEmpty()) welcome();
            else select(Tab.RECENT, false);
        });
        AlertDialog alert = dialog = builder.create();
        alert.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        alert.setOnDismissListener(ignored -> {
            dialog = null;
            field.setText("");
            if (request != null) cancel();
            if (connected() && tab.tool != null && !pages.containsKey(tab)) select(tab, false);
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
                explore.setTag(null);
                discovery.reset();
                tab = Tab.FOR_YOU;
                alert.dismiss();
            }, message -> { field.setEnabled(true); info.setText(message); });
        }));
        NotebookUi.show(alert);
    }

    boolean connected() { return preferences.contains("key"); }

    static String accountKey(android.content.Context context) throws GeneralSecurityException, IOException {
        String encrypted = context.getSharedPreferences("alphaXiv", MODE_PRIVATE).getString("key", "");
        if (encrypted.isEmpty()) throw new IOException("Connect your account in alphaXiv settings first.");
        return KEYS.decrypt("mcp", encrypted);
    }

    private String key() throws GeneralSecurityException, IOException { return accountKey(this); }

    interface Operation<T> { T call(NotebookAlphaXivClient client, String key) throws Exception; }

    <T> void query(String message, Operation<T> work, Consumer<T> done) {
        if (locked()) return;
        if (!connected()) { connection(); return; }
        cancel();
        status(message);
        run(() -> work.call(client, key()), done, this::status);
    }

    interface Change { void call(NotebookAlphaXivClient client, String key) throws Exception; }

    void loadFolders(Consumer<Page> done, Consumer<String> failed) {
        if (pages.containsKey(Tab.LIBRARY)) { done.accept(pages.get(Tab.LIBRARY)); return; }
        cancel();
        run(() -> client.load(key(), Tab.LIBRARY), page -> {
            pages.put(Tab.LIBRARY, page);
            done.accept(page);
        }, failed);
    }

    void write(Change work, Runnable done) {
        if (locked()) return;
        status("Updating your alphaXiv account…");
        write(work, done, this::status);
    }

    void write(Change work, Runnable done, Consumer<String> failed) {
        if (locked()) return;
        cancel();
        writing = true;
        run(() -> { work.call(client, key()); return null; }, ignored -> {
            writing = false;
            if (tab != Tab.FOR_YOU) pages.remove(Tab.FOR_YOU);
            Toast.makeText(this, "alphaXiv account updated", Toast.LENGTH_SHORT).show();
            done.run();
        }, message -> {
            writing = false;
            failed.accept(message + " Check your account before retrying.");
        });
    }

    void confirm(String title, String message, String action, Runnable confirmed) {
        if (locked()) return;
        NotebookUi.show(new AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setNegativeButton("Cancel", null).setPositiveButton(action, (dialog, which) -> confirmed.run()).create());
    }

    void libraryChanged() {
        String current = folder == null ? "" : folder.id;
        pages.remove(Tab.LIBRARY);
        if (tab == Tab.LIBRARY) {
            paper = null;
            folder = null;
            body.removeAllViews();
            status("Refreshing My library…");
            loadFolders(page -> {
                if (!current.isEmpty()) for (Folder f : page.folders) if (f.id.equals(current)) folder = f;
                showList();
            }, message -> {
                status(message);
                body.addView(button(this, "Try again", () -> select(Tab.LIBRARY, true)));
            });
        }
        else status("Library updated on alphaXiv.");
    }

    Sort librarySort() { return Sort.valueOf(preferences.getString("librarySort", Sort.ADDED.name())); }
    boolean libraryList() { return preferences.getBoolean("libraryList", false); }

    void libraryView(Sort sort, boolean list) {
        preferences.edit().putString("librarySort", sort.name()).putBoolean("libraryList", list).apply();
        listPosition = folderPosition = 0;
        showList();
    }

    void redrawDiscovery() {
        cancel();
        showList();
    }

    void discover(Page result) {
        pages.put(Tab.DISCOVER, result);
        explore.setTag(null);
        select(Tab.DISCOVER, false);
    }

    void select(Tab next, boolean reload) {
        if (locked()) return;
        if (next != Tab.RECENT && !connected()) { connection(); return; }
        NotebookFloatingKeyboard.dismiss(this);
        cancel();
        readingText = false;
        tab = next;
        if (next == Tab.FOR_YOU || next == Tab.HOT) feed = next;
        folder = null;
        paper = null;
        folderPosition = listPosition = 0;
        if (reload) previews.retryUnavailable();
        navigation();
        feedHeader();
        if (tab == Tab.RESEARCHERS || tab == Tab.DISCOVER) {
            showList();
            return;
        }
        if (tab == Tab.RECENT) {
            if (reload || !pages.containsKey(tab)) {
                body.removeAllViews();
                loadDownloads(this::showList);
            }
            else showList();
            return;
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
        updateAuthors();
        feedHeader();
        status("");
        if (tab == Tab.RESEARCHERS) { discovery.researchers(body); return; }
        Page page = pages.get(tab);
        if (tab == Tab.LIBRARY) {
            new NotebookAlphaXivShelf(this, library, page, folder).show(body, hideShelves, expanded,
                folder == null ? folderPosition : listPosition);
            return;
        }
        boolean recent = tab == Tab.RECENT;
        List<Paper> papers = page.papers;
        int count = papers.size();
        String note = "";
        if (count == 0) {
            if (tab == Tab.RECENT) note = "Download a PDF in Explore to read it here offline.";
            else if (tab == Tab.DISCOVER) note = page.message.isEmpty() ? "No matching papers." : page.message;
            else note = "No papers here yet.";
        }
        if (page.incomplete) note += " Some arXiv details are unavailable. Refresh to retry.";
        if (page.skipped > 0) note += " " + page.skipped + (tab == Tab.RECENT ? " unreadable downloads" : " unsupported entries");
        status(note.trim());
        if (tab == Tab.RECENT) {
            LinearLayout bar = row(this);
            TextView path = heading(tab.title, 17);
            path.setSingleLine(true);
            path.setEllipsize(TextUtils.TruncateAt.END);
            bar.addView(path, new LinearLayout.LayoutParams(0, -2, 1));
            if (count > 0) bar.addView(ui.muted(count + (count == 1 ? " download" : " downloads")));
            bar.addView(ui.action(Icon.RETRY, "Refresh", () -> select(tab, true)));
            body.addView(bar);
            space(body, ui.dp(4));
        }
        ListView list = new ListView(this);
        NotebookBrowserUi.list(list);
        list.setDividerHeight(ui.dp(8));
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {
                if (state != SCROLL_STATE_IDLE || !view.isAttachedToWindow()) return;
                listPosition = view.getFirstVisiblePosition();
            }
            @Override public void onScroll(android.widget.AbsListView view, int first, int count, int total) {}
        });
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return count; }
            public Object getItem(int at) { return papers.get(at); }
            public long getItemId(int at) { return at; }
            public View getView(int at, View recycled, ViewGroup parent) {
                Paper item = papers.get(at);
                View row = recent ? recentRow(item) : paperRow(item);
                row.setOnClickListener(v -> {
                    if (locked()) return;
                    cancel();
                    listPosition = list.getFirstVisiblePosition();
                    if (recent) openPdf(item, 0);
                    else showPaper(item);
                });
                return row;
            }
        });
        body.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setSelection(listPosition);
    }

    void shelfPosition(int position) {
        if (folder == null) folderPosition = position;
        else listPosition = position;
    }

    void openShelf(Folder target) {
        if (locked()) return;
        cancel();
        folder = target;
        listPosition = 0;
        showList();
    }

    void toggleShelves() {
        hideShelves = !hideShelves;
        showList();
    }

    void libraryPaper(Paper item) {
        if (locked()) return;
        cancel();
        showPaper(item);
    }

    View libraryCover(Paper item) {
        Copy local = item.arxiv() ? downloads.get(item.id) : null;
        return local == null && item.thumbnailUrl().isEmpty() ? null : cover(item, local);
    }

    private View cover(Paper item, Copy copy) {
        View cover = previews.new Cover(this, item, copy);
        int inset = ui.dp(1);
        cover.setPadding(inset, inset, inset, inset);
        cover.setBackground(ui.surface(Color.WHITE, Color.TRANSPARENT, 9));
        cover.setForeground(ui.surface(Color.TRANSPARENT, NotebookAlphaXivUi.BORDER, 9));
        cover.setClipToOutline(true);
        return cover;
    }

    private void byline(LinearLayout parent, Paper item, int lines) {
        if (item.authors.isEmpty()) return;
        space(parent, ui.dp(5));
        TextView authors = label(this, item.authors, 13);
        authors.setTextColor(0xff333333);
        authors.setTypeface(NotebookAlphaXivUi.MEDIUM);
        authors.setMaxLines(lines);
        authors.setEllipsize(TextUtils.TruncateAt.END);
        parent.addView(authors);
    }

    private View paperRow(Paper item) {
        LinearLayout entry = ui.card();
        Copy copy = item.arxiv() ? downloads.get(item.id) : null;
        LinearLayout line = ui.row();
        LinearLayout details = ui.column();
        line.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        if (!compact(this) && (copy != null || !item.thumbnailUrl().isEmpty())) {
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ui.dp(86), ui.dp(108));
            size.setMarginStart(ui.dp(12));
            line.addView(cover(item, copy), size);
        }
        entry.addView(line);
        TextView title = heading(item.label(), 16);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(title);
        byline(details, item, 1);
        if (!item.summary.isEmpty()) {
            space(details, ui.dp(6));
            TextView preview = label(this, item.summary, 14);
            preview.setLineSpacing(0, 1.09f);
            preview.setMaxLines(3);
            preview.setEllipsize(TextUtils.TruncateAt.END);
            math.typeset(preview);
            details.addView(preview);
        }
        space(entry, ui.dp(4));
        LinearLayout actions = ui.row();
        if (item.arxiv()) actions.addView(ui.round(copy == null ? Icon.DOWNLOAD : Icon.OPEN_EBOOK,
            copy == null ? "Download and read PDF" : "Read downloaded PDF", () -> openPdf(item, 0)));
        library.bookmark(actions, item);
        actions.addView(ui.round(Icon.SEARCH, "Search PDF with AI", () -> searchPdf(item)));
        TextView ref = ui.muted(copy != null ? "Downloaded" : item.date.isEmpty() ? item.reference() : item.date);
        ref.setPaddingRelative(ui.dp(10), 0, ui.dp(4), 0);
        actions.addView(ref, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(ui.action(Icon.MORE_VERTICAL, "Paper details and actions", () -> {
            if (!locked()) { cancel(); showPaper(item); }
        }));
        entry.addView(actions);
        return entry;
    }

    private void searchPdf(Paper item) {
        if (locked()) return;
        if (!connected()) { connection(); return; }
        cancel();
        NotebookAlphaXivSearch.show(this, client, () -> item, item.arxiv() ? page -> openPdf(item, page) : null, () -> {});
    }

    private void showPaper(Paper item) {
        paper = item;
        authors.setVisibility(View.GONE);
        readingText = false;
        explore.setVisibility(View.GONE);
        status("");
        LinearLayout article = scroll();
        LinearLayout line = row(this);
        line.addView(ui.action(Icon.PREVIOUS, "Back to papers", this::onBackPressed));
        line.addView(ui.muted(item.reference()), new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(ui.action(Icon.OPEN_FILE, "Open on alphaXiv", () -> browse(item.url())));
        article.addView(line);
        space(article, ui.dp(12));
        article.addView(heading(item.label(), 19));
        byline(article, item, Integer.MAX_VALUE);
        space(article, ui.dp(10));
        LinearLayout actions = ui.row();
        if (item.arxiv()) {
            NotebookButton read = primary("Read PDF", () -> openPdf(item, 0));
            NotebookIconDrawable glyph = ui.symbol(downloads.containsKey(item.id) ? Icon.OPEN_EBOOK : Icon.DOWNLOAD, 19);
            read.setCompoundDrawablesRelative(glyph, null, null, null);
            read.setCompoundDrawablePadding(ui.dp(8));
            read.setPaddingRelative(ui.dp(18), 0, ui.dp(18), 0);
            actions.addView(read, new LinearLayout.LayoutParams(-2, ui.dp(44)));
        }
        actions.addView(ui.round(Icon.PAPER_LINED, "Read text", () ->
            query("Requesting full text…", (api, key) -> api.read(key, item), text -> showText(item, text))));
        actions.addView(ui.round(Icon.SEARCH, "Search PDF with AI", () -> searchPdf(item)));
        library.paperActions(actions, item, folder, pages.get(Tab.LIBRARY));
        android.widget.HorizontalScrollView tools = new android.widget.HorizontalScrollView(this);
        tools.setHorizontalScrollBarEnabled(false);
        tools.addView(actions);
        article.addView(tools);
        space(article, ui.dp(12));
        if (!item.summary.isEmpty()) {
            article.addView(heading("Abstract", 16));
            space(article, ui.dp(10));
            TextView summary = label(this, item.summary, 15);
            summary.setLineSpacing(0, 1.24f);
            math.typeset(summary);
            article.addView(summary);
        } else if (item.arxiv()) {
            article.addView(button(this, "Load abstract from arXiv", () -> {
                if (locked()) return;
                cancel();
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
        Copy saved = item.arxiv() ? downloads.get(item.id) : null;
        if (saved != null || !item.thumbnailUrl().isEmpty()) {
            space(article, ui.dp(10));
            View page = cover(item, saved);
            page.setOnClickListener(v -> openPdf(item, 0));
            page.setContentDescription("Read PDF");
            page.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            article.addView(page, new LinearLayout.LayoutParams(-1, ui.dp(164)));
        }
    }

    private void showText(Paper item, String text) {
        readingText = true;
        status("Extracted text from alphaXiv");
        LinearLayout article = scroll();
        article.addView(ui.action(Icon.PREVIOUS, "Back to paper", () -> showPaper(item)));
        space(article, ui.dp(16));
        TextView content = label(this, text, 15);
        content.setLineSpacing(0, 1.2f);
        math.typeset(content);
        article.addView(content);
    }

    void browse(String url) {
        if (locked()) return;
        NotebookWebLinkActivity.open(this, url);
        overridePendingTransition(0, 0);
    }

    private View recentRow(Paper item) {
        Copy copy = downloads.get(item.id);
        LinearLayout line = ui.row();
        line.setBackground(ui.surface(Color.WHITE, NotebookAlphaXivUi.BORDER, 12));
        line.setPadding(ui.dp(9), ui.dp(7), ui.dp(6), ui.dp(7));
        if (!compact(this)) line.addView(cover(item, copy), new LinearLayout.LayoutParams(ui.dp(48), ui.dp(62)));
        LinearLayout title = ui.column();
        title.setPaddingRelative(ui.dp(10), 0, ui.dp(4), 0);
        TextView name = heading(item.label(), 15);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        title.addView(name);
        space(title, ui.dp(3));
        title.addView(ui.muted(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
            java.text.DateFormat.SHORT).format(new java.util.Date(copy.opened))));
        if (!copy.notes.isEmpty()) {
            android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
            LinearLayout notes = ui.row();
            scroll.addView(notes);
            for (Map.Entry<Integer, String> note : copy.notes.entrySet()) {
                TextView chip = ui.text(note.getValue(), 13);
                chip.setSingleLine(true);
                chip.setMaxWidth(ui.dp(184));
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setBackground(ui.surface(NotebookAlphaXivUi.TINT, NotebookAlphaXivUi.BORDER, 10));
                chip.setCompoundDrawablesRelative(ui.symbol(Icon.NOTES, 16), null, null, null);
                chip.setCompoundDrawablePadding(ui.dp(6));
                chip.setPaddingRelative(ui.dp(10), 0, ui.dp(10), 0);
                chip.setContentDescription("Open floating note " + note.getValue());
                chip.setTooltipText(note.getValue());
                chip.setOnClickListener(v -> openPdf(item, 0, note.getKey()));
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, ui.dp(36));
                size.setMarginEnd(ui.dp(6));
                notes.addView(chip, size);
            }
            space(title, ui.dp(4));
            title.addView(scroll);
        }
        line.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(ui.action(Icon.INFORMATION, "Paper details and search", () -> {
            if (!locked()) { cancel(); showPaper(item); }
        }));
        line.addView(ui.action(Icon.DELETE, "Delete local PDF", () ->
            confirm("Delete this download?", "“" + item.label()
                + "”, its annotations and all attached notes will be permanently deleted from this device. Your alphaXiv library will stay unchanged.",
                "Delete locally", () -> {
                    opening = true;
                    status("Deleting local PDF…");
                    session.deleteDownload(copy, (page, error) -> {
                        opening = false;
                        if (error == null) { previews.forget(copy); select(Tab.RECENT, true); }
                        else status("Couldn’t delete the download. Refresh Recent to check.");
                    });
                })));
        return line;
    }

    private void loadDownloads(Runnable done) {
        opening = true;
        session.listDownloads((copies, error) -> {
            opening = false;
            if (isFinishing() || isDestroyed()) return;
            if (error != null) {
                body.removeAllViews();
                status("Couldn’t load saved papers.");
                body.addView(button(this, "Retry", () -> loadDownloads(done)));
                return;
            }
            downloads.clear();
            Page local = new Page();
            for (Copy copy : copies) {
                if (copy.paper == null) { local.skipped++; continue; }
                downloads.put(copy.paper.id, copy);
                local.papers.add(copy.paper);
            }
            pages.put(Tab.RECENT, local);
            done.run();
        });
    }

    private void openPdf(Paper item, int sourcePage) {
        openPdf(item, sourcePage, 0);
    }

    private void openPdf(Paper item, int sourcePage, int noteId) {
        if (locked() || !item.arxiv()) return;
        cancel();
        targetPage = sourcePage;
        targetNote = noteId;
        Copy copy = downloads.get(item.id);
        if (copy == null) { download(item); return; }
        opening = true;
        status("Opening saved PDF…");
        session.openNotebook(copy.book, copy.generation, (note, problem) -> {
            opening = false;
            if (isFinishing() || isDestroyed()) return;
            if (problem != null) status("Couldn’t open this download. Refresh Recent to check.");
            else launch(copy.book, copy.generation);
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
            importing = new NotebookPdfImport(this, item);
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
                    session.markOpened(id);
                    launch(id, identity);
                }
            });
        }, this::status);
    }

    private void launch(int id, long identity) {
        if (!resumed) { ready = id; readyGeneration = identity; return; }
        ready = 0;
        if (session.notebookId() != id || session.notebookGeneration(id) != identity) {
            status("The active paper changed. Tap Read PDF to reopen it.");
            return;
        }
        status("");
        returning = true;
        Intent reader = new Intent(this, NotebookAlphaXivReaderActivity.class)
            .putExtra(NotebookDesktopTasks.SHELF_PARENT, getComponentName().getClassName());
        if (targetNote > 0) reader.putExtra(NotebookAlphaXivReaderActivity.NOTE_ID, targetNote);
        if (targetPage > 0) reader.putExtra(NotebookAlphaXivReaderActivity.PDF_PAGE, targetPage);
        startActivity(reader);
        overridePendingTransition(0, 0);
    }

    boolean locked() { return opening || importing != null || writing || ready != 0; }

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
        else if (returning) {
            returning = false;
            loadDownloads(() -> {
                if (paper != null) showPaper(paper);
                else showList();
            });
        }
    }

    @Override protected void onPause() { resumed = false; super.onPause(); }

    @Override public void onBackPressed() {
        if (NotebookFloatingKeyboard.dismiss(this) || locked()) return;
        cancel();
        if (readingText) showPaper(paper);
        else if (paper != null) { paper = null; showList(); }
        else if (folder != null) { folder = null; showList(); }
        else if (tab == Tab.DISCOVER) select(feed, false);
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        library.dismiss();
        cancel();
        if (dialog != null) { dialog.setOnDismissListener(null); dialog.dismiss(); }
        if (importing != null) importing.detach();
        math.close();
        previews.close();
        worker.shutdownNow();
        super.onDestroy();
    }
}
