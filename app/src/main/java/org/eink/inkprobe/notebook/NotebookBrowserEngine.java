package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.os.Bundle;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A page surface independent of the browser's floating controls and archive catalog. */
abstract class NotebookBrowserEngine extends FrameLayout {
    interface Listener {
        boolean overrideNavigation(NotebookBrowserEngine view, String url, boolean mainFrame, boolean gesture);
        void onPageStarted(NotebookBrowserEngine view, String url);
        void onPageFinished(NotebookBrowserEngine view, String url);
        default void onPageProgress(NotebookBrowserEngine view, int percent) { }
        void onHistoryChanged(NotebookBrowserEngine view, String url);
        void onTitle(NotebookBrowserEngine view, String title);
        void onError(NotebookBrowserEngine view, String message);
        void onRendererGone(NotebookBrowserEngine view);
        void onDownload(NotebookBrowserEngine view, java.io.InputStream body, String url, java.util.Map<String,String> headers, int status);
        default void onNewTab(NotebookBrowserEngine view, String url) { view.loadUrl(url); }
        default NotebookBrowserEngine onNewWindow(NotebookBrowserEngine view, String url) { return null; }
        default void onWindowClose(NotebookBrowserEngine view) { }
        default void onDataCleared(NotebookBrowserEngine view) { }
        default void onDocumentReady(NotebookBrowserEngine view, String url) { }
        default void onScrollChanged(NotebookBrowserEngine view, int x, int y) { }
        default void onUserInteraction(NotebookBrowserEngine view) { }
    }
    final Listener listener;
    NotebookBrowserEngine(Context context, Listener listener) { super(context); this.listener = listener; }
    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event) {
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) listener.onUserInteraction(this);
        return super.onInterceptTouchEvent(event);
    }
    private int percent = 100;
    private boolean followPageSize;
    void followPageSize(){
        followPageSize=true;
        contentSize(NotebookBrowserDisplay.size(getContext(),false));
    }
    private float contrast = 1;
    private final SharedPreferences.OnSharedPreferenceChangeListener displayChanged = (prefs, name) -> {
        if (name == null || NotebookBrowserDisplay.CONTRAST.equals(name)) updateContrast(prefs);
        if (name == null || NotebookBrowserFont.KEY.equals(name) || NotebookBrowserFont.CHINESE.equals(name)) updateFont();
        if (followPageSize && (name == null || NotebookBrowserDisplay.sizeKey(false).equals(name))) followPageSize();
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        SharedPreferences prefs = NotebookBrowserDisplay.preferences(getContext());
        prefs.registerOnSharedPreferenceChangeListener(displayChanged);
        updateContrast(prefs);
        if(followPageSize)followPageSize();
        updateFont();
    }

    @Override protected void onDetachedFromWindow() {
        NotebookBrowserDisplay.preferences(getContext()).unregisterOnSharedPreferenceChangeListener(displayChanged);
        super.onDetachedFromWindow();
    }

    void prepareForFilter() { }
    void updateFont() { }
    private void updateContrast(SharedPreferences prefs) {
        float factor = NotebookBrowserDisplay.contrast(prefs);
        if (contrast == factor) return;
        contrast = factor;
        if (factor == 1) {
            setLayerType(LAYER_TYPE_NONE, null);
            return;
        }
        prepareForFilter();
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(NotebookBrowserDisplay.matrix(factor)));
        setLayerType(LAYER_TYPE_HARDWARE, paint);
    }

    // Render a wider logical viewport at small sizes. Android maps pointer events
    // through the inverse child transform, including links and text selection.
    void contentSize(int value) {
        if (value == percent) return;
        percent = value;
        if (getChildCount() != 0) {
            android.view.View page = getChildAt(0);
            page.setPivotX(0); page.setPivotY(0);
            page.setScaleX(percent / 100f); page.setScaleY(percent / 100f);
        }
        requestLayout();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        if (percent == 100 || getChildCount() == 0 || MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY
                || MeasureSpec.getMode(heightSpec) != MeasureSpec.EXACTLY) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        float factor = percent / 100f;
        getChildAt(0).measure(MeasureSpec.makeMeasureSpec(Math.round(width / factor), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(Math.round(height / factor), MeasureSpec.EXACTLY));
    }

    abstract String getUrl();
    abstract String getTitle();
    abstract void loadUrl(String url);
    abstract void reload();
    abstract boolean canGoBack();
    abstract boolean canGoForward();
    abstract void goBack();
    abstract void goForward();
    abstract void clearHistory();
    abstract History copyBackForwardList();
    abstract History restoreState(Bundle saved);
    abstract void saveState(Bundle saved);
    abstract void saveWebArchive(String path, boolean automatic, Consumer<String> callback);
    abstract void cancelCapture();
    abstract void stopLoading();
    abstract void onResume();
    abstract void onPause();
    void onWindowPause() { }
    void capturePreview(Consumer<android.graphics.Bitmap> callback) { callback.accept(null); }
    String captureError() { return "The page could not be captured. Please retry."; }
    abstract void destroy();
    boolean htmlCapture() { return true; }
    int captureWarnings() { return 0; }
    String captureTitle() { return ""; }
    String captureExcerpt() { return ""; }
    int pageScrollX() { return 0; }
    int pageScrollY() { return 0; }
    void scrollPageTo(int x, int y) { }

    static final class History {
        private final List<String> urls;
        private final int index;
        History(List<String> urls, int index) { this.urls = new ArrayList<>(urls); this.index = index; }
        int getSize() { return urls.size(); }
        int getCurrentIndex() { return index; }
        Item getItemAtIndex(int position) { return new Item(urls.get(position)); }
        void save(Bundle saved) { saved.putStringArrayList("urls", new ArrayList<>(urls)); saved.putInt("index", index); }
        static History restore(Bundle saved) {
            ArrayList<String> urls = saved.getStringArrayList("urls");
            return urls == null ? null : new History(urls, saved.getInt("index", -1));
        }
    }
    static final class Item {
        private final String url;
        Item(String url) { this.url = url; }
        String getUrl() { return url; }
    }
}
