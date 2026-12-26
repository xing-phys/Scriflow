package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** A browser start page and its selected tab, presented inside a document window. */
final class NotebookWebWindow implements NotebookDocumentWindows.Document, NotebookBrowserEngine.Listener {
    private final NotebookActivity host;
    private final LinearLayout column;
    private final FrameLayout content;
    private final NotebookBrowserHome startPage;
    private final TextView status;
    private final EditText address;
    private final NotebookIconButton homeButton, back, forward, reload, size;
    private final Consumer<Intent> picker;
    private final Runnable closeWindow;
    private final NotebookBrowserTabStore tabStore;
    private final NotebookBrowserTabs tabs;
    private final Map<String, Bundle> histories = new HashMap<>();
    private final Runnable tabsChanged = this::refreshTabs;
    private NotebookBrowserEngine page;
    private NotebookWebsites.Saved archive;
    private NotebookWebsites.Position restorePosition;
    private AlertDialog dialog;
    private String tabId, url, title, savedId, archiveUrl;
    private int percent, loadRequest;
    private boolean home = true, active, closed, archiveReady;
    private final Runnable checkpoint = this::saveReadingPosition;

    NotebookWebWindow(NotebookActivity host, Bundle state, NotebookWindowControls window, Consumer<Intent> picker,
                      Runnable closeWindow) {
        this.host = host;
        this.picker = picker;
        this.closeWindow = closeWindow;
        percent = state.getInt("scale", NotebookBrowserDisplay.size(host, true));
        tabStore = NotebookBrowserTabStore.get(host);
        tabs = tabStore.open();
        column = NotebookBrowserUi.column(host);
        column.setFocusableInTouchMode(true);
        content = new FrameLayout(host);
        column.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        startPage = new NotebookBrowserHome(host, true, new NotebookBrowserHome.Actions() {
            public void open(String value) { browse(value); }
            public void add() { bookmark("", true); }
            public void manage(NotebookBrowserLibrary.Link link) {
                show(startPage.pinMenu(link, () -> bookmark(link.url, false),
                    NotebookWebWindow.this::refreshHome, NotebookWebWindow.this::notice));
            }
            public void bookmarks() { picker.accept(new Intent(host, NotebookBrowserBookmarksActivity.class)); }
            public void history() { picker.accept(new Intent(host, NotebookBrowserHistoryActivity.class)); }
            public void downloads() { show(new NotebookDownloadDialog(host).show()); }
            public void settings() { host.startActivity(new Intent(host, NotebookBrowserDataActivity.class).putExtra("host", url)); }
            public void tabs() { startPage.focusTabs(); }
            public void newTab() { NotebookWebWindow.this.newTab(null); }
            public void savedWebsites() {
                picker.accept(new Intent(host, NotebookWebsitesActivity.class).putExtra(NotebookWebsitesActivity.PICK, true));
            }
            public void openSaved(String id) { NotebookWebWindow.this.openSaved(id); }
            public void exitToHome() { showHome(); }
            public void openTab(String id) { selectTab(id); }
            public void closeTab(String id) {
                tabs.close(id);
                if (id.equals(tabId)) { retirePage(false); tabId = null; }
                tabStore.save(tabs); refreshTabs();
            }
        });
        content.addView(startPage, new FrameLayout.LayoutParams(-1, -1));
        status = NotebookBrowserUi.label(host, "", 13);
        status.setGravity(Gravity.CENTER); status.setPadding(dp(10), 0, dp(10), 0);
        status.setVisibility(View.GONE);
        content.addView(status, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout row = NotebookBrowserUi.row(host);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        column.addView(row, new LinearLayout.LayoutParams(-1, dp(34)));
        window.menu.setCircleVisible(false);
        attach(row, window.menu);
        homeButton = button(row, NotebookIconDrawable.Icon.HOME, "Browser start page", this::showHome);
        back = button(row, NotebookIconDrawable.Icon.PREVIOUS, "Back", () -> history(false));
        forward = button(row, NotebookIconDrawable.Icon.NEXT, "Forward", () -> history(true));
        address = new NotebookEditText(host);
        address.setTextColor(Color.BLACK);
        address.setTextSize(12);
        address.setSingleLine(true);
        address.setIncludeFontPadding(false);
        address.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        address.setPadding(dp(5), 0, dp(5), 0);
        address.setBackground(null);
        address.setSelectAllOnFocus(true);
        address.setEllipsize(TextUtils.TruncateAt.END);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setHint("Website address");
        address.setHintTextColor(Color.BLACK);
        address.setContentDescription("Website address");
        address.setOnFocusChangeListener((view, focused) -> { if (!focused) setAddress(); });
        address.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            browse(address.getText().toString()); return true;
        });
        row.addView(address, new LinearLayout.LayoutParams(0, -1, 1));
        reload = button(row, NotebookIconDrawable.Icon.RETRY, "Reload", this::reloadPage);
        size = button(row, NotebookIconDrawable.Icon.FONT_SIZE, "Browser content size", this::resize);
        // Keep the size button clear of the floating frame's resize edges.
        row.setPadding(0,0,dp(NotebookWindowControls.EDGE_LENGTH),0);
        row.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) updateTools(); });

        tabStore.observe(tabsChanged);
        String restoredTab = state.getString("tab");
        Bundle history = state.getBundle("history");
        if (tabs.find(restoredTab) != null) {
            tabId = restoredTab;
            if (history != null) histories.put(restoredTab, history);
        }
        String savedPage = state.getString("savedPage");
        if (savedPage != null) openSaved(savedPage);
        else if (state.getBoolean("home", !NotebookBrowserAddress.isWebUrl(state.getString("url")))) showHome();
        else if (tabId != null) selectTab(tabId);
        else if (restoredTab == null) {
            // Windows saved before browser tabs were shared only carried a URL.
            if (NotebookBrowserAddress.isWebUrl(state.getString("url"))) navigate(state.getString("url"));
        }
        updateTools();
    }

    private int dp(int value) { return NotebookBrowserUi.dp(host, value); }

    private void attach(LinearLayout row, NotebookIconButton button) {
        button.setSymbolSize(17);
        row.addView(button, new LinearLayout.LayoutParams(dp(28), -1));
    }

    private NotebookIconButton button(LinearLayout row, NotebookIconDrawable.Icon icon, String label, Runnable action) {
        NotebookIconButton button = new NotebookIconButton(host, icon, label);
        button.setCircleVisible(false); button.setTooltipText(label); button.setOnClickListener(v -> action.run());
        attach(row, button);
        return button;
    }

    private void updateTools() {
        int width = column.getWidth();
        homeButton.setVisibility(home ? View.GONE : View.VISIBLE);
        address.setVisibility(home ? View.INVISIBLE : View.VISIBLE);
        back.setVisibility(!home && width >= dp(160) ? View.VISIBLE : View.GONE);
        forward.setVisibility(!home && width >= dp(192) ? View.VISIBLE : View.GONE);
        reload.setVisibility(!home && width >= dp(224) ? View.VISIBLE : View.GONE);
        size.setVisibility(!home && width >= dp(256) ? View.VISIBLE : View.GONE);
        back.setAvailable(page != null && page.canGoBack());
        forward.setAvailable(page != null && page.canGoForward());
        reload.setAvailable(page != null);
        address.setEnabled(savedId == null);
    }

    void openSelection(String selectedUrl, String savedPage) {
        if (NotebookBrowserAddress.isWebUrl(selectedUrl)) navigate(selectedUrl);
        else if (savedPage != null) openSaved(savedPage);
    }

    private void browse(String input) {
        try {
            String destination = NotebookBrowserAddress.destination(input,
                host.getSharedPreferences("browser-data", 0).getInt("search", 0));
            View focused = column.findFocus();
            if (focused != null) {
                NotebookFloatingKeyboard.hide(focused);
                focused.clearFocus();
            }
            navigate(destination);
        } catch (IllegalArgumentException error) {
            if (address.hasFocus()) address.setError(error.getMessage()); else notice(error.getMessage());
        }
    }

    private void bookmark(String link, boolean pin) {
        Intent intent = new Intent(host, NotebookBrowserBookmarksActivity.class).putExtra("edit", true)
            .putExtra("addUrl", link).putExtra("addTitle", link.equals(url) ? title() : "").putExtra("pin", pin);
        picker.accept(intent);
    }

    private void show(AlertDialog value) {
        if (dialog != null && dialog != value) dialog.dismiss();
        dialog = value;
        if (!value.isShowing()) NotebookUi.show(value);
    }

    private void showHome() {
        if (!home) saveReadingPosition();
        home = true;
        startPage.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        if (page != null) { page.onPause(); page.setVisibility(View.GONE); }
        updateTools();
        if (active) refreshHome();
    }

    private void refreshHome() {
        if (!closed) startPage.refresh(() -> !closed, this::notice);
        refreshTabs();
    }

    private void refreshTabs() {
        if (closed) return;
        histories.keySet().removeIf(id -> tabs.find(id) == null);
        if (tabId != null && tabs.find(tabId) == null) {
            if (savedId == null) {
                retirePage(false);
                url = title = null;
                tabId = null;
                if (!home) { showHome(); return; }
            } else tabId = null;
        }
        if (home) startPage.showTabs(tabs.items, tabId);
    }

    private void newTab(String nextUrl) {
        try {
            NotebookBrowserTabs.Tab tab = tabs.add();
            selectTab(tab.id);
            if (nextUrl != null) navigate(nextUrl);
        } catch (IllegalStateException error) { notice(error.getMessage()); }
    }

    private void selectTab(String id) {
        NotebookBrowserTabs.Tab tab = tabs.find(id);
        if (tab == null) return;
        if (savedId != null || !id.equals(tabId)) retirePage(true);
        tabId = id; tabs.select(id); tabStore.save(tabs);
        url = tab.url; title = tab.title;
        if (!NotebookBrowserAddress.isWebUrl(url)) { showHome(); return; }
        showContent();
        boolean existing = page != null;
        if (!existing && !createEngine()) return;
        if (url.equals(page.getUrl())) return;
        Bundle history = histories.remove(id);
        if (existing || history == null || !url.equals(history.getString("url")) || page.restoreState(history) == null)
            page.loadUrl(url);
    }

    private void navigate(String value) {
        if (closed || !NotebookBrowserAddress.isWebUrl(value) || NotebookBrowserData.clearing()) return;
        NotebookBrowserTabs.Tab tab = tabs.find(tabId);
        if (tab == null || savedId != null) {
            retirePage(true);
            try {
                tab = tabs.items.stream().filter(item -> item.url.isEmpty()).findFirst().orElse(null);
                if (tab == null) tab = tabs.add();
            } catch (IllegalStateException error) { showHome(); notice(error.getMessage()); return; }
            tabId = tab.id; tabs.select(tabId);
        }
        tab.home = false;
        if (!value.equals(tab.url)) tab.title = value;
        url = tab.url = value;
        title = tab.title;
        tabStore.save(tabs);
        showContent();
        if (page != null || createEngine()) page.loadUrl(value);
    }

    private void showContent() {
        home = false;
        startPage.setVisibility(View.GONE); status.setVisibility(View.GONE);
        if (page != null) { page.setVisibility(View.VISIBLE); if (active) page.onResume(); }
        setAddress(); updateTools();
    }

    private boolean createEngine() {
        try {
            page = archive != null && archive.format == NotebookWebsites.Format.MHTML
                ? new NotebookLegacyWebPage(host, archiveUrl, this)
                : new NotebookGeckoPage(host, archive != null, archiveUrl, this,
                    host.windowMicrophone(), () -> active && column.hasWindowFocus());
            if (page instanceof NotebookGeckoPage) ((NotebookGeckoPage) page).clipWithWindow();
            page.contentSize(percent);
            content.addView(page, 0, new FrameLayout.LayoutParams(-1, -1));
            page.setVisibility(home ? View.GONE : View.VISIBLE);
            if (active && !home) page.onResume();
            updateTools();
            return true;
        } catch (RuntimeException error) { showHome(); notice("Could not start the browser engine."); return false; }
    }

    private void openSaved(String id) {
        retirePage(true);
        savedId = id;
        url = null; title = "Saved website";
        showContent();
        status.setText("Opening offline copy…"); status.setVisibility(View.VISIBLE);
        int request = ++loadRequest;
        NotebookWebsiteTasks.run(() -> {
            NotebookWebsites store = new NotebookWebsites(host.getFilesDir());
            NotebookWebsites.Saved entry = store.get(id);
            return new Object[]{entry, Uri.fromFile(store.archive(entry)).toString(), store.position(entry)};
        }, (result, error) -> {
            if (closed || request != loadRequest) return;
            status.setVisibility(View.GONE);
            if (error != null) { savedId = null; showHome(); notice(error.getMessage()); return; }
            archive = (NotebookWebsites.Saved) result[0]; archiveUrl = (String) result[1];
            restorePosition = (NotebookWebsites.Position) result[2];
            url = archive.url; title = archive.title; setAddress();
            if (createEngine()) page.loadUrl(archiveUrl);
        });
    }

    private void saveReadingPosition() {
        column.removeCallbacks(checkpoint);
        if (!archiveReady || restorePosition != null || archive == null || page == null) return;
        NotebookWebsites.Saved saved = archive;
        int x = page.pageScrollX(), y = page.pageScrollY();
        NotebookWebsiteTasks.run(() -> { new NotebookWebsites(host.getFilesDir()).position(saved, x, y); return null; }, (value, error) -> {});
    }

    private void restoreReadingPosition(NotebookBrowserEngine view, int attempt) {
        if (view != page || restorePosition == null) return;
        if (attempt == 8 || attempt > 0 && Math.abs((long) view.pageScrollX() - restorePosition.x) <= 2
                && Math.abs((long) view.pageScrollY() - restorePosition.y) <= 2) {
            restorePosition = null;
            return;
        }
        view.scrollPageTo(restorePosition.x, restorePosition.y);
        column.postDelayed(() -> restoreReadingPosition(view, attempt + 1), 150);
    }

    private void retirePage(boolean remember) {
        ++loadRequest; saveReadingPosition();
        if (page != null) {
            if (remember && savedId == null && tabId != null && tabs.find(tabId) != null) {
                Bundle state = new Bundle();
                page.saveState(state);
                state.putString("url", page.getUrl());
                histories.put(tabId, state);
            }
            NotebookBrowserEngine old = page;
            page = null; content.removeView(old); old.destroy();
        }
        archive = null; savedId = archiveUrl = null; archiveReady = false; restorePosition = null;
    }

    private void setAddress() {
        if (!address.hasFocus()) address.setText(url);
        address.setTooltipText(url);
    }

    private void history(boolean next) {
        if (page == null) return;
        if (next && page.canGoForward()) page.goForward();
        else if (!next && page.canGoBack()) page.goBack();
    }

    private void reloadPage() {
        if (page != null) page.reload();
    }

    private void resize() {
        show(NotebookBrowserDisplay.dialog(host, true, percent, value -> {
            percent = value;
            if (page != null) page.contentSize(value);
        }));
    }

    void menu() {
        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        names.add("Browser start page"); actions.add(this::showHome);
        if (!home && page != null) {
            if (page.canGoBack()) { names.add("Back"); actions.add(() -> history(false)); }
            if (page.canGoForward()) { names.add("Forward"); actions.add(() -> history(true)); }
            names.add("Reload"); actions.add(this::reloadPage);
            if (archive != null) {
                names.add("Open online"); actions.add(() -> navigate(url));
            } else if (NotebookBrowserAddress.isWebUrl(url)) {
                names.add("Bookmark this page"); actions.add(() -> bookmark(url, false));
                names.add("Pin this page"); actions.add(() -> bookmark(url, true));
            }
        }
        names.add("Browser display"); actions.add(this::resize);
        show(new AlertDialog.Builder(host).setTitle("Browser controls")
            .setItems(names.toArray(new String[0]), (d, i) -> actions.get(i).run()).setNegativeButton("Cancel", null).create());
    }

    public View view() { return column; }
    void appendDebug(org.json.JSONObject detail) throws org.json.JSONException {
        detail.put("home", home).put("offline", archiveReady).put("url", url);
    }
    public String title() {
        if (home) return "Browser start page";
        return TextUtils.isEmpty(title) ? TextUtils.isEmpty(url) ? "Browser" : url : title;
    }
    public void active(boolean value) {
        active = value;
        if (value) {
            if (home) refreshHome();
            else if (page != null) page.onResume();
        } else {
            if (dialog != null) { dialog.dismiss(); dialog = null; }
            saveReadingPosition();
            if (page != null) page.onPause();
        }
    }
    public void close() { closed = true; tabStore.remove(tabsChanged); retirePage(false); }
    public void save(Bundle state) {
        state.putBoolean("home", home); state.putString("url", url); state.putString("title", title()); state.putInt("scale", percent);
        state.putString("tab", tabId);
        state.putString("savedPage", home ? null : savedId);
        Bundle history = tabId == null ? null : histories.get(tabId);
        if (page != null && savedId == null) {
            history = new Bundle(); page.saveState(history); history.putString("url", page.getUrl());
        }
        state.putBundle("history", history);
    }

    public boolean overrideNavigation(NotebookBrowserEngine view, String value, boolean main, boolean gesture) {
        String scheme = Uri.parse(value).getScheme();
        if (!main && NotebookBrowserAddress.isEmbeddedScheme(scheme)) return false;
        if (archive == null) return !NotebookBrowserAddress.isWebUrl(value);
        if (!main && ("http".equals(scheme) || "https".equals(scheme))) return false;
        if (archiveUrl.equals(NotebookBrowserAddress.withoutFragment(value))) return false;
        String target = NotebookBrowserAddress.offlineTarget(archiveUrl, archive.url, value);
        if (main && target != null) view.loadUrl(target);
        else if (main && gesture && active && NotebookBrowserAddress.isWebUrl(value)) {
            show(new AlertDialog.Builder(host).setTitle("Open link online?")
                .setMessage("This link is outside the saved page and needs an internet connection.")
                .setNegativeButton("Stay offline", null).setPositiveButton("Open online", (d, i) -> navigate(value)).create());
        }
        return true;
    }
    public void onPageStarted(NotebookBrowserEngine view, String value) {
        if (view != page) return;
        NotebookBrowserPreviews.documentStarted(view);
        onHistoryChanged(view, value);
    }
    public void onPageFinished(NotebookBrowserEngine view, String value) {
        if (view != page) return;
        onHistoryChanged(view, value);
        if (savedId != null) {
            archiveReady = true;
            restoreReadingPosition(view, 0);
        } else if (NotebookBrowserAddress.isWebUrl(value)) {
            String name = title;
            NotebookWebsiteTasks.run(() -> { new NotebookBrowserLibrary(host.getFilesDir()).visit(name, value); return null; }, (v, e) -> {});
            if (active && !home) column.postDelayed(() -> {
                if (view == page && active && !home) NotebookBrowserPreviews.remember(host, view);
            }, 1500);
        }
    }
    public void onTitle(NotebookBrowserEngine view, String name) {
        if (view != page || savedId != null || TextUtils.isEmpty(name)) return;
        title = name.substring(0, Math.min(1024, name.length()));
        NotebookBrowserTabs.Tab tab = tabs.find(tabId);
        if (tab != null) { tab.title = title; tabStore.save(tabs); }
    }
    public void onHistoryChanged(NotebookBrowserEngine view, String value) {
        if (view != page) return;
        NotebookBrowserTabs.Tab tab = tabs.find(tabId);
        if (tab != null && savedId == null && NotebookBrowserAddress.isWebUrl(value)) {
            tab.url = url = value; tab.home = false;
            setAddress(); tabStore.save(tabs);
        }
        updateTools();
    }
    public void onScrollChanged(NotebookBrowserEngine view, int x, int y) {
        if (view != page || !active || home || !archiveReady || restorePosition != null) return;
        column.removeCallbacks(checkpoint);
        column.postDelayed(checkpoint, 450);
    }
    public void onUserInteraction(NotebookBrowserEngine view) {
        if (view == page && archiveReady) restorePosition = null;
    }
    public void onNewTab(NotebookBrowserEngine view, String value) {
        if (view == page && savedId == null && NotebookBrowserAddress.isWebUrl(value)) newTab(value);
    }
    public void onError(NotebookBrowserEngine view, String message) { if (view == page) notice(message); }
    public void onRendererGone(NotebookBrowserEngine view) {
        onError(view, "Browser window closed. Reopen the website to retry.");
        if (view == page) host.runOnUiThread(closeWindow);
    }
    public void onDataCleared(NotebookBrowserEngine view) { closeWindow.run(); }
    public void onDownload(NotebookBrowserEngine view, InputStream body, String source, Map<String, String> headers, int statusCode) {
        if (view != page || savedId != null) { if (body != null) try { body.close(); } catch (IOException ignored) { } return; }
        try {
            String name = NotebookDownloads.get(host).start(body, source, headers == null ? Collections.emptyMap() : headers, statusCode);
            notice("Downloading " + name);
        } catch (IOException error) { notice(error.getMessage()); }
    }
    private void notice(String message) {
        if (active && !closed && message != null) Toast.makeText(host, message, Toast.LENGTH_LONG).show();
    }
}
