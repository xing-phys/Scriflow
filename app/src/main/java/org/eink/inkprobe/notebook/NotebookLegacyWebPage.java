package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebBackForwardList;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.File;
import android.net.Uri;
import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Consumer;

/** Read-only compatibility for MHTML copies saved before the bundled engine. Never browses online. */
final class NotebookLegacyWebPage extends NotebookBrowserEngine {
    private final WebView view;
    private static boolean cleanedCache; // only touched on the serial website worker
    private final String archive;
    private volatile String display;
    private File temporary;
    private String typography,pendingUrl;
    private int revision;
    private boolean started,closed,replaceHistory;
    private int restoreX,restoreY;
    NotebookLegacyWebPage(Context context, String archive, Listener listener) {
        super(context, listener); this.archive = NotebookBrowserAddress.withoutFragment(archive);display=this.archive;
        view = new WebView(context); view.setBackgroundColor(Color.WHITE); view.setOverScrollMode(OVER_SCROLL_NEVER);
        view.setOnScrollChangeListener((v, x, y, oldX, oldY) -> listener.onScrollChanged(this, x, y));
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(false); settings.setDomStorageEnabled(false); settings.setBlockNetworkLoads(true);
        settings.setAllowFileAccess(true); settings.setAllowContentAccess(false); settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false); settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setBuiltInZoomControls(true); settings.setDisplayZoomControls(false); settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true); settings.setTextZoom(100); settings.setLayoutAlgorithm(WebSettings.LayoutAlgorithm.NORMAL);
        view.setWebChromeClient(new WebChromeClient() {
            @Override public void onReceivedTitle(WebView v, String title) { listener.onTitle(NotebookLegacyWebPage.this, title); }
        });
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                return listener.overrideNavigation(NotebookLegacyWebPage.this, original(request.getUrl().toString()), request.isForMainFrame(), request.hasGesture());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (NotebookBrowserAddress.isEmbeddedScheme(request.getUrl().getScheme()) || display.equals(NotebookBrowserAddress.withoutFragment(url))) return null;
                return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap icon) { listener.onPageStarted(NotebookLegacyWebPage.this, original(url)); }
            @Override public void onPageFinished(WebView v, String url) {
                if(replaceHistory&&display.equals(NotebookBrowserAddress.withoutFragment(url))){
                    replaceHistory=false;v.clearHistory();v.scrollTo(restoreX,restoreY);
                }
                listener.onPageFinished(NotebookLegacyWebPage.this, original(url));
            }
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) { listener.onHistoryChanged(NotebookLegacyWebPage.this, original(url)); }
            @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) listener.onError(NotebookLegacyWebPage.this, "Couldn’t read this legacy offline copy. Open the original online to save it again.");
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                listener.onRendererGone(NotebookLegacyWebPage.this); return true;
            }
        });
        addView(view, new LayoutParams(-1, -1));
    }
    private String original(String url){
        String base=display;
        return base.equals(NotebookBrowserAddress.withoutFragment(url))?archive+url.substring(base.length()):url;
    }
    @Override void updateFont(){
        if(!started||closed)return;
        Context app=getContext().getApplicationContext();
        String en=NotebookBrowserFont.selection(app,false),zh=NotebookBrowserFont.selection(app,true);
        String key=en+"/"+zh;
        if(key.equals(typography))return;
        typography=key;
        int request=++revision;
        if("site/site".equals(key)){present(null);return;}
        NotebookWebsiteTasks.run(()->{
            File cache=app.getCacheDir();
            if(!cleanedCache){
                cleanedCache=true;
                File[] abandoned=cache.listFiles((dir,name)->name.startsWith("legacy-display-")&&name.endsWith(".mht"));
                if(abandoned!=null)for(File file:abandoned)file.delete();
            }
            File copy=File.createTempFile("legacy-display-",".mht",cache);
            try{
                NotebookMhtmlDisplay.write(new File(Uri.parse(archive).getPath()),copy,en,
                    NotebookBrowserFont.selectedFile(app,en),zh,NotebookBrowserFont.selectedFile(app,zh));
                return copy;
            }catch(Exception failure){copy.delete();throw failure;}
        },(file,error)->{
            if(closed||revision!=request){if(file!=null)file.delete();return;}
            if(error!=null)android.widget.Toast.makeText(app,"This older archive will use its original fonts.",
                android.widget.Toast.LENGTH_SHORT).show();
            present(file);
        });
    }
    private void present(File copy){
        String url=pendingUrl!=null?pendingUrl:getUrl();
        if(!allowed(url))url=archive;
        pendingUrl=null;
        File old=temporary;
        replaceHistory=view.getUrl()!=null;
        restoreX=view.getScrollX();restoreY=view.getScrollY();
        temporary=copy;
        display=copy==null?archive:Uri.fromFile(copy).toString();
        view.loadUrl(display+url.substring(archive.length()));
        if(old!=null)old.delete();
    }
    private boolean allowed(String url) { return archive.equals(NotebookBrowserAddress.withoutFragment(url)); }
    private History history(WebBackForwardList list) {
        if (list == null) return null;
        ArrayList<String> urls = new ArrayList<>();
        for (int i = 0; i < list.getSize(); i++) urls.add(original(list.getItemAtIndex(i).getUrl()));
        return new History(urls, list.getCurrentIndex());
    }
    @Override String getUrl() { return original(view.getUrl()); }
    @Override String getTitle() { return view.getTitle(); }
    @Override void loadUrl(String url) {
        if(!allowed(url))return;
        if(!started){started=true;pendingUrl=url;updateFont();}
        else if(pendingUrl!=null)pendingUrl=url;
        else view.loadUrl(display+url.substring(archive.length()));
    }
    @Override void reload() { view.reload(); }
    @Override boolean canGoBack() { return view.canGoBack(); }
    @Override boolean canGoForward() { return view.canGoForward(); }
    @Override void goBack() { view.goBack(); }
    @Override void goForward() { view.goForward(); }
    @Override void clearHistory() { view.clearHistory(); }
    @Override History copyBackForwardList() { return history(view.copyBackForwardList()); }
    @Override History restoreState(Bundle saved) {
        // A temporary rendering is never a durable navigation destination.
        if(!"legacy".equals(saved.getString("engine"))||!"site".equals(NotebookBrowserFont.selection(getContext(),false))
                ||!"site".equals(NotebookBrowserFont.selection(getContext(),true)))return null;
        History restored=history(view.restoreState(saved));
        if(restored!=null){started=true;typography="site/site";}
        return restored;
    }
    @Override void saveState(Bundle saved) { if(temporary==null&&!replaceHistory){view.saveState(saved); saved.putString("engine", "legacy");} }
    @Override void saveWebArchive(String path, boolean automatic, Consumer<String> callback) { callback.accept(null); }
    @Override void cancelCapture() { }
    @Override void stopLoading() { view.stopLoading(); }
    @Override void onResume() { view.onResume(); }
    @Override void onPause() { view.onPause(); }
    @Override void destroy() {
        closed=true;removeView(view);view.stopLoading();view.destroy();
        if(temporary!=null)temporary.delete();
    }
    @Override boolean htmlCapture() { return false; }
    @Override int pageScrollX() { return view.getScrollX(); }
    @Override int pageScrollY() { return view.getScrollY(); }
    @Override void scrollPageTo(int x, int y) { view.scrollTo(x, y); }
}
