package org.eink.inkprobe.notebook;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** One live browsing session, with a compact address and navigation strip. */
final class NotebookWebWindow implements NotebookDocumentWindows.Document, NotebookBrowserEngine.Listener {
    private final NotebookActivity host;
    private final LinearLayout column;
    private final NotebookGeckoPage page;
    private final NotebookButton address;
    private final NotebookIconButton back, forward;
    private final Runnable close;
    private String url, title;
    private int percent;
    private boolean active;

    NotebookWebWindow(NotebookActivity host, Bundle state, BiConsumer<String,Consumer<String>> editAddress, Runnable close) {
        this.host = host;
        this.close = close;
        url = state.getString("url");
        title = state.getString("title",url);
        percent = state.getInt("scale",NotebookBrowserSize.read(host,true));
        column = new LinearLayout(host); column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(host); column.addView(row,-1,-2);
        back = button(row,NotebookIconDrawable.Icon.PREVIOUS,"Back",() -> history(false));
        forward = button(row,NotebookIconDrawable.Icon.NEXT,"Forward",() -> history(true));
        address = new NotebookButton(host); address.setTextSize(12); address.setSingleLine(true);
        address.setEllipsize(android.text.TextUtils.TruncateAt.END);
        address.setText(url); address.setTooltipText(url); address.setContentDescription("Change website address");
        address.setOnClickListener(v -> editAddress.accept(url,this::navigate));
        row.addView(address,new LinearLayout.LayoutParams(0,dp(34),1));
        button(row,NotebookIconDrawable.Icon.RETRY,"Reload",this::reload);
        button(row,NotebookIconDrawable.Icon.FONT_SIZE,"Browser content size",this::resize);
        page = new NotebookGeckoPage(host,false,null,this,host.windowMicrophone(),() -> active && column.hasWindowFocus());
        page.contentSize(percent);
        column.addView(page,new LinearLayout.LayoutParams(-1,0,1));
        navigate(url);
    }
    private int dp(int value) { return Math.round(host.getResources().getDisplayMetrics().density * value); }
    private NotebookIconButton button(LinearLayout row, NotebookIconDrawable.Icon icon, String label, Runnable action) {
        NotebookIconButton button = new NotebookIconButton(host,icon,label);
        button.setCircleVisible(false); button.setTooltipText(label); button.setOnClickListener(v -> action.run());
        row.addView(button,new LinearLayout.LayoutParams(dp(32),dp(34))); return button;
    }
    private void history(boolean next) { if (next && page.canGoForward()) page.goForward(); else if (!next && page.canGoBack()) page.goBack(); }
    private void reload() { page.reload(); }
    private void resize() { NotebookBrowserSize.choose(host,true,percent,n -> { percent = n; page.contentSize(n); }); }
    private void navigate(String value) {
        if (NotebookBrowserAddress.isWebUrl(value)) { url = value; page.loadUrl(value); }
    }
    public View view() { return column; }
    public String title() { return title == null || title.isEmpty() ? url : title; }
    public void active(boolean value) { active = value; if (value) page.onResume(); else page.onPause(); }
    public void close() { page.destroy(); }
    public void save(Bundle state) { state.putString("url",url); state.putString("title",title()); state.putInt("scale",percent); }
    public boolean overrideNavigation(NotebookBrowserEngine view,String value,boolean main,boolean gesture) {
        return main && !NotebookBrowserAddress.isWebUrl(value);
    }
    public void onPageStarted(NotebookBrowserEngine view,String value) { onHistoryChanged(view,value); }
    public void onPageFinished(NotebookBrowserEngine view,String value) {
        onHistoryChanged(view,value);
        if (NotebookBrowserAddress.isWebUrl(value)) {
            String name = title();
            NotebookWebsiteTasks.run(() -> { new NotebookBrowserLibrary(host.getFilesDir()).visit(name,value); return null; }, (v,e) -> {});
        }
    }
    public void onTitle(NotebookBrowserEngine view,String name) { title = name == null ? null : name.substring(0,Math.min(1024,name.length())); }
    public void onHistoryChanged(NotebookBrowserEngine view,String value) {
        if (NotebookBrowserAddress.isWebUrl(value)) { url = value; address.setText(value); address.setTooltipText(value); }
        back.setAvailable(view.canGoBack()); forward.setAvailable(view.canGoForward());
    }
    public void onError(NotebookBrowserEngine view,String message) { if (active) Toast.makeText(host,message,Toast.LENGTH_LONG).show(); }
    public void onRendererGone(NotebookBrowserEngine view) { onError(view,"Browser window closed. Reopen the website to retry."); host.runOnUiThread(close); }
    public void onDataCleared(NotebookBrowserEngine view) { close.run(); }
    public void onDownload(NotebookBrowserEngine view,InputStream body,String source,Map<String,String> headers,int status) {
        try {
            String name = NotebookDownloads.get(host).start(body,source,headers == null ? java.util.Collections.emptyMap() : headers,status);
            if (active) Toast.makeText(host,"Downloading " + name,Toast.LENGTH_SHORT).show();
        } catch (IOException error) { onError(view,error.getMessage()); }
    }
}
