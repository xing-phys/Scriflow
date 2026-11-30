package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads one shared link at a time and publishes it through the normal Saved websites store. */
final class NotebookOfflineBatch {
    private final Activity activity;
    private final FrameLayout browserHost;
    private final List<String> links;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable clearBrowserData = this::cancel;
    final Map<String, String> failures = new LinkedHashMap<>();
    final int total;
    private Runnable changed;
    private Capture current;
    int processed, saved, partial;
    boolean running, stopped;

    NotebookOfflineBatch(Activity activity, FrameLayout browserHost, List<String> links, Runnable changed) {
        this.activity = activity;
        this.browserHost = browserHost;
        this.links = new ArrayList<>(links);
        this.total = links.size();
        this.changed = changed;
    }

    void start() {
        running = true;
        NotebookBrowserData.owner(clearBrowserData);
        next();
    }

    String detail() {
        if (running && current != null)
            return (current.writing ? "Saving " : "Loading ") + (processed + 1) + " of " + total + "\n" + current.link;
        return "";
    }

    int progress() {
        if (total == 0) return 0;
        int stage = current == null ? 0 : current.writing ? 80 : current.loadPercent * 7 / 10;
        return (processed * 100 + stage) / total;
    }

    void cancel() {
        if (!running || stopped) return;
        stopped = true;
        if (current != null && current.publishing) return; // A verified archive is already being committed.
        if (current != null) {
            Capture abandon = current;
            current = null;
            abandon.retire();
            discard(abandon.pending);
        }
        finish();
    }

    void dispose() {
        changed = null;
        cancel();
    }

    private void next() {
        if (stopped || processed >= total || NotebookBrowserData.clearing()) { finish(); return; }
        Capture capture = new Capture(links.get(processed));
        current = capture;
        notifyChanged();
        capture.start();
    }

    private void completed(Capture capture, NotebookWebsites.Saved result, String error) {
        if (current != capture) return;
        current = null;
        capture.retire();
        if (result == null) {
            failures.put(capture.link, error);
            discard(capture.pending);
        } else {
            saved++;
            if (result.missing != 0) partial++;
        }
        processed++;
        next();
    }

    private void finish() {
        running = false;
        NotebookBrowserData.removeOwner(clearBrowserData);
        notifyChanged();
    }

    private void notifyChanged() { if (changed != null) changed.run(); }

    private void discard(NotebookWebsites.Pending pending) {
        if (pending == null) return;
        NotebookWebsiteTasks.run(() -> { new NotebookWebsites(activity.getFilesDir()).abandon(pending); return null; },
            (unused, error) -> { });
    }

    private final class Capture implements NotebookBrowserEngine.Listener {
        final String link;
        private final Runnable timedOut = this::timeout;
        private final Runnable begin = this::capture;
        private NotebookGeckoPage page;
        private NotebookWebsites.Pending pending;
        private int loadPercent;
        private boolean writing, publishing;
        private boolean readable, loaded;

        Capture(String link) { this.link = link; }

        void start() {
            try {
                page = NotebookGeckoPage.forOfflineCapture(activity, this);
                browserHost.addView(page, new FrameLayout.LayoutParams(-1, -1));
                page.onResume();
                page.loadUrl(link);
                main.postDelayed(timedOut, 45000);
            } catch (RuntimeException error) {
                fail("Could not open the page in the browser.");
            }
        }

        void retire() {
            main.removeCallbacks(timedOut);
            main.removeCallbacks(begin);
            if (page == null) return;
            NotebookGeckoPage retired = page;
            page = null;
            retired.destroy();
            browserHost.removeView(retired);
        }

        private void capture() {
            if (current != this || writing || page == null) return;
            String url = page.getUrl();
            if (!NotebookBrowserAddress.isWebUrl(url)) { fail("This link did not open a web page."); return; }
            writing = true;
            main.removeCallbacks(timedOut);
            main.postDelayed(timedOut, 90000);
            notifyChanged();
            NotebookWebsiteTasks.run(() -> new NotebookWebsites(activity.getFilesDir()).begin(NotebookWebsites.Format.HTML),
                (stage, error) -> {
                    if (current != this) { discard(stage); return; }
                    if (error != null) { fail(error.getMessage()); return; }
                    pending = stage;
                    if (page == null || !url.equals(page.getUrl())) { fail("The page changed before it could be saved."); return; }
                    try {
                        page.saveWebArchive(stage.archive.getAbsolutePath(), false, path -> {
                            if (current != this) return;
                            if (page == null || !stage.archive.getAbsolutePath().equals(path) || !url.equals(page.getUrl())) {
                                fail(page == null ? "The page closed during saving." : page.captureError());
                                return;
                            }
                            publishing = true;
                            main.removeCallbacks(timedOut);
                            NotebookBrowserPreviews.finishArchive(activity, page, stage, url, page.getTitle(),
                                () -> current == this,
                                (result, failure) -> completed(this, result, failure == null ? null : failure.getMessage()));
                        });
                    } catch (RuntimeException failure) { fail("Could not capture this page."); }
                });
        }

        private void fail(String error) {
            if (!publishing) completed(this, null, error);
        }
        private void timeout() {
            fail(writing ? "Saving timed out." : "The page took too long to load.");
        }

        @Override public boolean overrideNavigation(NotebookBrowserEngine view, String url, boolean mainFrame, boolean gesture) {
            return mainFrame && (writing || !NotebookBrowserAddress.isWebUrl(url));
        }
        @Override public void onPageStarted(NotebookBrowserEngine view, String url) {
            if (current != this) return;
            readable = loaded = false;
            main.removeCallbacks(begin);
        }
        @Override public void onDocumentReady(NotebookBrowserEngine view, String url) {
            if (current != this || writing) return;
            readable = true;
            main.removeCallbacks(begin);
            main.postDelayed(begin, loaded ? 180 : 4000);
        }
        @Override public void onPageFinished(NotebookBrowserEngine view, String url) {
            if (current != this || writing) return;
            loaded = true;
            if (readable) {
                main.removeCallbacks(begin);
                main.postDelayed(begin, 180);
            }
        }
        @Override public void onHistoryChanged(NotebookBrowserEngine view, String url) { }
        @Override public void onTitle(NotebookBrowserEngine view, String title) { }
        @Override public void onPageProgress(NotebookBrowserEngine view, int value) {
            if (current == this && !writing && value / 5 * 5 > loadPercent) {
                loadPercent = value / 5 * 5;
                notifyChanged();
            }
        }
        @Override public void onError(NotebookBrowserEngine view, String error) {
            // Close on the next turn so a Gecko callback never destroys its own current stack.
            main.post(() -> fail(error));
        }
        @Override public void onRendererGone(NotebookBrowserEngine view) { onError(view, "The website renderer stopped."); }
        @Override public void onDownload(NotebookBrowserEngine view, InputStream body, String url, Map<String,String> headers, int status) {
            if (body != null) try { body.close(); } catch (IOException ignored) { }
            onError(view, "This link downloads a file instead of opening a page.");
        }
    }
}
