package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.Bundle;
import android.view.MotionEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebRequestError;
import org.mozilla.geckoview.WebResponse;
import org.mozilla.geckoview.PanZoomController;
import org.mozilla.geckoview.ScreenLength;

/** Current Firefox engine plus an isolated, app-owned capture extension. */
final class NotebookGeckoPage extends NotebookBrowserEngine {
    private final GeckoRuntime runtime;
    private final GeckoSession session;
    private final GeckoView surface;
    private final NotebookBrowserPrompts prompts;
    private final NotebookBrowserMedia media;
    private final BooleanSupplier foreground;
    private final boolean offline;
    private final boolean popup;
    private final NotebookGeckoPage popupParent;
    private boolean popupNeedsAuthorization;
    private final String archive;
    private WebExtension extension;
    private WebExtension.Port pagePort;
    private WebExtension.Port fontPort;
    private final NotebookOfflineDisplay display;
    private int displayRevision, restoreX, restoreY;
    private boolean prepared, restoreScroll;
    private String pageFont,chineseFont;
    private WebExtension.Port previousDocumentPort;
    private String previousDocumentUrl;
    private boolean previousDocumentPainted, previousDocumentReadable, skipExternalStop;
    private String bootstrap, url, title = "", pendingUrl;
    private GeckoSession.SessionState sessionState, pendingState;
    private History history = new History(new ArrayList<>(), -1);
    private boolean closed, ready, back, forward, fresh = true;
    private boolean startupRetryAvailable = true;
    private Boolean active;
    private int warnings, scrollX, scrollY;
    private String capturedTitle = "", capturedExcerpt = "";
    private Capture capture;
    private String captureFailure = "The capture connection is not available. Please retry.";
    private boolean painted, readable, notified;
    private final Map<String, Consumer<JSONObject>> probes = new HashMap<>();
    private final Map<String, Consumer<Boolean>> popupRequests = new HashMap<>();
    private final Runnable flushState;
    private String pasteRequest;
    private Runnable pasteFallback;

    NotebookGeckoPage(android.app.Activity context, boolean offline, String archive, Listener listener,
                      NotebookMicrophone microphone, BooleanSupplier foreground) {
        this(context,offline,archive,listener,microphone,foreground,null,false,false);
    }

    private boolean texture;
    void clipWithWindow() { prepareForFilter(); }
    @Override void prepareForFilter() {
        // A SurfaceView bypasses parent clipping, scaling and color filters.
        if (texture) return;
        surface.setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW);
        texture = true;
    }

    static NotebookGeckoPage forOfflineCapture(android.app.Activity context, Listener listener) {
        return new NotebookGeckoPage(context, false, null, listener, null, () -> false, null, false, true);
    }
    private NotebookGeckoPage(android.app.Activity context, boolean offline, String archive, Listener listener,
                      NotebookMicrophone microphone, BooleanSupplier foreground, NotebookGeckoPage parent,
                     boolean authorizeLater, boolean backgroundCapture) {
        super(context, listener); this.offline = offline; this.archive = archive == null ? "" : NotebookBrowserAddress.withoutFragment(archive);
        display = offline ? new NotebookOfflineDisplay(context, this.archive) : null;
        this.foreground = foreground;
        popupParent=parent;popup=parent!=null;popupNeedsAuthorization=authorizeLater;
        WebExtension inherited=popup?parent.extension:null;
        runtime = NotebookBrowserRuntime.get(context);
        session = new GeckoSession(new GeckoSessionSettings.Builder().allowJavascript(true).suspendMediaWhenInactive(true).build());
        flushState = () -> { if (!closed) session.flushSessionState(); };
        prompts = new NotebookBrowserPrompts(context, () -> url);
        media = new NotebookBrowserMedia(context, microphone,
            () -> !this.offline && !closed && Boolean.TRUE.equals(active) && foreground.getAsBoolean() && getVisibility() == VISIBLE, () -> url);
        if (!offline && !backgroundCapture) session.setPromptDelegate(prompts);
        surface = new NotebookGeckoView(context, session, this::pasteImage); addView(surface, new LayoutParams(-1, -1));
        session.setCompositorScrollDelegate(new GeckoSession.CompositorScrollDelegate() {
            @Override public void onScrollChanged(GeckoSession owner, GeckoSession.ScrollPositionUpdate update) {
                scrollX = Math.max(0, Math.round(update.scrollX)); scrollY = Math.max(0, Math.round(update.scrollY));
                listener.onScrollChanged(NotebookGeckoPage.this, scrollX, scrollY);
            }
        });
        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession owner, LoadRequest request) {
                return navigation(request, true);
            }
            @Override public GeckoResult<AllowOrDeny> onSubframeLoadRequest(GeckoSession owner, LoadRequest request) {
                return navigation(request, false);
            }
            @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession owner, String target) {
                if(closed||offline||!ready||extension==null)return null;
                if(target!=null&&!target.isEmpty()&&!target.equals("about:blank")&&!NotebookBrowserAddress.isWebUrl(target))return null;
                GeckoResult<GeckoSession> result=new GeckoResult<>();
                Consumer<Boolean> create=authorized->{
                    if(!authorized||closed){result.complete(null);return;}
                    NotebookBrowserEngine child=listener.onNewWindow(NotebookGeckoPage.this,target);
                    result.complete(child instanceof NotebookGeckoPage?((NotebookGeckoPage)child).session:null);
                };
                if(NotebookBrowserAddress.isWebUrl(target))authorizePopup(target,create);else create.accept(true);
                return result;
            }
            @Override public void onLocationChange(GeckoSession owner, String value,
                    List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean gesture) {
                if (closed || internal(value)) return;
                if (!NotebookBrowserAddress.origin(value).equals(NotebookBrowserAddress.origin(url))) media.reset();
                url = original(value); listener.onHistoryChanged(NotebookGeckoPage.this, url);
                // Session-store history normally arrives on a delayed timer. Request
                // its current index after each location change, including hash jumps.
                removeCallbacks(flushState); post(flushState);
            }
            @Override public void onCanGoBack(GeckoSession owner, boolean value) { back = value; changed(); }
            @Override public void onCanGoForward(GeckoSession owner, boolean value) { forward = value; changed(); }
            @Override public GeckoResult<String> onLoadError(GeckoSession owner, String value, WebRequestError error) {
                if (!closed && !internal(value)) listener.onError(NotebookGeckoPage.this,
                    error.category == WebRequestError.ERROR_CATEGORY_SECURITY ? "The website’s secure connection could not be verified."
                        : "Couldn’t load this page. Check the address and connection, then tap Reload.");
                return null; // Never install a certificate exception or retry insecurely.
            }
        });
        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override public void onPageStart(GeckoSession owner, String value) {
                if (closed || internal(value)) return;
                skipExternalStop = false;
                pasteRequest = null; pasteFallback = null;
                if (pagePort != null && url != null) {
                    previousDocumentPort = pagePort; previousDocumentUrl = url;
                    previousDocumentPainted = painted; previousDocumentReadable = readable;
                }
                prompts.close(); media.reset(); cancelCapture(); pagePort = fontPort = null; painted = readable = notified = false;
                url = original(value); listener.onPageStarted(NotebookGeckoPage.this, url);
            }
            @Override public void onProgressChange(GeckoSession owner, int progress) {
                if (!closed && url != null && !internal(url)) listener.onPageProgress(NotebookGeckoPage.this, progress);
            }
            @Override public void onPageStop(GeckoSession owner, boolean success) {
                if (closed || url == null || internal(url)) return;
                if (skipExternalStop) { skipExternalStop = false; return; }
                if (fresh) { fresh = false; session.purgeHistory(); back = forward = false; }
                if (offline && restoreScroll) {
                    restoreScroll = false;
                    if (success) scrollPageTo(restoreX, restoreY);
                }
                if (success || painted && pagePort != null) listener.onPageFinished(NotebookGeckoPage.this, url);
                else listener.onError(NotebookGeckoPage.this, "Couldn’t finish loading this page. Tap Reload to retry.");
            }
            @Override public void onSessionStateChange(GeckoSession owner, GeckoSession.SessionState value) { sessionState = value; }
        });
        session.setHistoryDelegate(new GeckoSession.HistoryDelegate() {
            @Override public void onHistoryStateChange(GeckoSession owner, HistoryList values) {
                ArrayList<String> urls = new ArrayList<>();
                for (HistoryItem value : values) urls.add(original(value.getUri()));
                history = new History(urls, values.getCurrentIndex()); changed();
            }
        });
        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onFirstContentfulPaint(GeckoSession owner) { painted = true; documentReady(); }
            @Override public void onTitleChange(GeckoSession owner, String value) {
                if (closed || url == null || internal(url)) return;
                title = value == null ? "" : value; listener.onTitle(NotebookGeckoPage.this, title);
            }
            @Override public void onCrash(GeckoSession owner) { if (!closed) listener.onRendererGone(NotebookGeckoPage.this); }
            @Override public void onKill(GeckoSession owner) { if (!closed) listener.onRendererGone(NotebookGeckoPage.this); }
            @Override public void onCloseRequest(GeckoSession owner) { if(!closed&&popup)listener.onWindowClose(NotebookGeckoPage.this); }
            @Override public void onExternalResponse(GeckoSession owner, WebResponse response) {
                if (closed) { if (response.body != null) try { response.body.close(); } catch (IOException ignored) { } return; }
                if (pagePort == null && previousDocumentPort != null && previousDocumentUrl != null) {
                    url = previousDocumentUrl; pagePort = previousDocumentPort;
                    painted = previousDocumentPainted; readable = previousDocumentReadable; notified = true;
                    previousDocumentPort = null; previousDocumentUrl = null; skipExternalStop = true;
                    updateFont();
                    listener.onPageStarted(NotebookGeckoPage.this, url);
                    listener.onHistoryChanged(NotebookGeckoPage.this, url);
                    listener.onPageFinished(NotebookGeckoPage.this, url);
                    listener.onDocumentReady(NotebookGeckoPage.this, url);
                }
                listener.onDownload(NotebookGeckoPage.this, response.body, response.uri, response.headers, response.statusCode);
            }
        });
        session.setPermissionDelegate(media);
        if(popup){
            extension=inherited;bootstrap=inherited.metaData.optionsPageUrl;ready=true;
            bindExtension(inherited);surface.setSession(session);NotebookBrowserData.register(this);
            return; // Gecko opens this new session with its opener after onNewSession returns.
        }
        session.open(runtime); surface.setSession(session); NotebookBrowserData.register(this);
        NotebookBrowserRuntime.extension(context).accept(value -> {
            if (closed) return;
            extension = value; bootstrap = value.metaData.optionsPageUrl;
            bindExtension(value);
            session.loadUri(bootstrap);
        }, error -> { if (!closed) listener.onError(this, "Could not start the browser’s archive and offline protection component."); });
    }

    private void bindExtension(WebExtension value) {
        NotebookBrowserRuntime.bind(value, session, this::connect);
        session.getWebExtensionController().setMessageDelegate(value, new WebExtension.MessageDelegate() {
            @Override public void onConnect(WebExtension.Port port) { connect(port); }
        }, "scriflow");
    }
    NotebookGeckoPage newPopup(android.app.Activity context, Listener owner, NotebookMicrophone microphone,
            BooleanSupplier foreground, String target) {
        if(closed||offline||!ready||extension==null)return null;
        return new NotebookGeckoPage(context,false,"",owner,microphone,foreground,this,!NotebookBrowserAddress.isWebUrl(target),false);
    }
    private void authorizePopup(String target,Consumer<Boolean> callback) {
        if(closed||offline||pagePort==null||!NotebookBrowserAddress.isWebUrl(target)){callback.accept(false);return;}
        String id=UUID.randomUUID().toString();popupRequests.put(id,callback);
        try{pagePort.postMessage(json("type","authorize-popup","id",id,"url",target));}
        catch(RuntimeException disconnected){popupRequests.remove(id);callback.accept(false);return;}
        postDelayed(()->{Consumer<Boolean> pending=popupRequests.remove(id);if(pending!=null)pending.accept(false);},5000);
    }

    private boolean internal(String value) { return value == null || value.equals("about:blank") || value.equals(bootstrap); }
    private String original(String value) {
        if (offline && display.url.equals(NotebookBrowserAddress.withoutFragment(value)))
            return archive + value.substring(display.url.length());
        return value;
    }

    private boolean allowed(String value, boolean main) {
        Uri uri = Uri.parse(value); String scheme = uri.getScheme();
        if (offline) return archive.equals(NotebookBrowserAddress.withoutFragment(value))
            || !main && NotebookBrowserAddress.isEmbeddedScheme(scheme);
        return NotebookBrowserAddress.isWebUrl(value) || !main && NotebookBrowserAddress.isEmbeddedScheme(scheme);
    }
    private GeckoResult<AllowOrDeny> navigation(GeckoSession.NavigationDelegate.LoadRequest request, boolean main) {
        if (closed) return GeckoResult.deny();
        if (!ready && request.uri.equals(bootstrap)) return GeckoResult.allow();
        if(ready && main && request.uri.equals("about:blank"))return request.target!=GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW||request.hasUserGesture?GeckoResult.allow():GeckoResult.deny();
        // A download attribute can hand Gecko a PDF generated by the current page.
        // Gecko delivers the original bytes and filename through onExternalResponse.
        boolean pageBlob = main && !offline && request.hasUserGesture && !request.isDirectNavigation
            && !request.isRedirect && request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW
            && NotebookBrowserAddress.isSameOriginBlob(request.uri, url)
            && NotebookBrowserAddress.isSameOriginBlob(request.uri, request.triggerUri);
        if (!ready || !(allowed(original(request.uri), main) || pageBlob)) {
            if (ready && main) listener.overrideNavigation(this, request.uri, true, request.hasUserGesture);
            return GeckoResult.deny();
        }
        if (listener.overrideNavigation(this, original(request.uri), main, request.hasUserGesture)) return GeckoResult.deny();
        if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
            return !offline&&request.hasUserGesture?GeckoResult.allow():GeckoResult.deny();
        }
        if(popup&&main&&popupNeedsAuthorization){
            GeckoResult<AllowOrDeny> result=new GeckoResult<>();
            popupParent.authorizePopup(request.uri,allowed->{if(allowed)popupNeedsAuthorization=false;result.complete(allowed&&!closed?AllowOrDeny.ALLOW:AllowOrDeny.DENY);});
            return result;
        }
        if (main && request.hasUserGesture && !request.isRedirect && !request.isDirectNavigation && NotebookBrowserAddress.isWebUrl(request.uri)
                && !NotebookBrowserAddress.withoutFragment(request.uri).equals(NotebookBrowserAddress.withoutFragment(url)))
            startupRetryAvailable = true;
        return GeckoResult.allow();
    }
    private void changed() { if (!closed && url != null) listener.onHistoryChanged(this, url); }

    private void connect(WebExtension.Port port) {
        WebExtension.MessageSender sender = port.sender;
        if (closed || sender.session != session || !sender.isTopLevel()
                || !NotebookBrowserRuntime.EXTENSION_ID.equals(sender.webExtension.id)) { port.disconnect(); return; }
        boolean boot = sender.environmentType == WebExtension.MessageSender.ENV_TYPE_EXTENSION && sender.url.equals(bootstrap);
        if (!boot && (offline || !ready || sender.environmentType != WebExtension.MessageSender.ENV_TYPE_CONTENT_SCRIPT || !allowed(sender.url, true))) {
            port.disconnect(); return;
        }
        port.setDelegate(new WebExtension.PortDelegate() {
            @Override public void onPortMessage(Object value, WebExtension.Port owner) {
                if (closed || !(value instanceof JSONObject)) return;
                JSONObject message = (JSONObject) value;
                if (boot) {
                    if (message.optString("type").equals("configured")) {
                        ready = true; session.getSettings().setAllowJavascript(!offline);
                        if (offline) updateFont();
                        else openPending();
                    } else if (message.optString("type").equals("error")) listener.onError(NotebookGeckoPage.this, "Could not configure offline protection.");
                } else message(owner, message);
            }
            @Override public void onDisconnect(WebExtension.Port owner) {
                if (previousDocumentPort == owner) { previousDocumentPort = null; previousDocumentUrl = null; }
                if (pagePort == owner) {
                    pagePort = fontPort = null; cancelCapture();
                    for(Consumer<Boolean> callback:new ArrayList<>(popupRequests.values()))callback.accept(false);popupRequests.clear();
                    for (Consumer<JSONObject> callback : probes.values()) callback.accept(null);
                    probes.clear();
                }
            }
        });
        if (boot) {
            port.postMessage(json("type", "configure", "offline", offline, "archive", offline ? display.url : archive));
        }
        // A port becomes the capture owner only after its document identifies itself.
    }

    // Web chat applications read files from a paste event. Only a keyboard tap can
    // initiate this transfer, and only the current top-level document receives it.
    private boolean pasteImage(NotebookAiAttachment image, Runnable fallback) {
        if (closed || offline || !Boolean.TRUE.equals(active) || !foreground.getAsBoolean()
                || pagePort == null || !NotebookBrowserAddress.isWebUrl(url)) return false;
        WebExtension.Port owner = pagePort;
        String id = UUID.randomUUID().toString();
        pasteRequest = id;
        pasteFallback = fallback;
        String data = image.base64();
        try {
            for (int offset = 0; offset < data.length(); offset += 262144) {
                int end = Math.min(data.length(), offset + 262144);
                owner.postMessage(json("type", "paste-image", "id", id, "url", url, "offset", offset,
                    "data", data.substring(offset, end), "last", end == data.length()));
            }
        } catch (RuntimeException disconnected) {
            pasteRequest = null; pasteFallback = null;
            return false;
        }
        postDelayed(() -> {
            if (id.equals(pasteRequest)) { pasteRequest = null; pasteFallback = null; }
        }, 5000);
        return true;
    }

    private void documentReady() {
        if (!closed && !notified && pagePort != null && (painted || readable) && url != null && allowed(url, true)) { notified = true; listener.onDocumentReady(this, url); }
    }

    private void message(WebExtension.Port port, JSONObject message) {
        if (message.optString("type").equals("document")) {
            String source = message.optString("url");
            if (!allowed(source, true) || url == null || !NotebookBrowserAddress.withoutFragment(source).equals(NotebookBrowserAddress.withoutFragment(url))) return;
            if (pagePort != port) { cancelCapture(); notified = false; port.postMessage(json("type", "hello")); }
            pagePort = port; previousDocumentPort = null; previousDocumentUrl = null;
            if (message.optBoolean("startupModuleFailure") && recoverFailedStartup(source)) return;
            updateFont();
            readable = message.optBoolean("readable"); documentReady(); return;
        }
        if (port != pagePort) return;
        String type = message.optString("type"), id = message.optString("id");
        if (type.equals("paste-result")) {
            if (!id.equals(pasteRequest)) return;
            Runnable fallback = pasteFallback;
            pasteRequest = null; pasteFallback = null;
            if (message.optBoolean("canceled")) {
                android.widget.Toast.makeText(getContext(), "Tap an editable message field to paste the image.",
                    android.widget.Toast.LENGTH_SHORT).show();
            } else if (!message.optBoolean("handled") && Boolean.TRUE.equals(active) && foreground.getAsBoolean())
                fallback.run();
            return;
        }
        if (type.equals("font-read")) {
            readFont(port, id, message.optInt("offset", -1));
            return;
        }
        if (type.equals("font-error")) {
            if (port == fontPort && selectedFont(id)) fontError();
            return;
        }
        if(type.equals("popup-authorized")){Consumer<Boolean> callback=popupRequests.remove(id);if(callback!=null)callback.accept(message.optBoolean("ok"));return;}
        if (type.equals("stats")) { Consumer<JSONObject> callback = probes.remove(id); if (callback != null) callback.accept(message); return; }
        Capture job = capture;
        if (job == null || !job.id.equals(id)) return;
        if (type.equals("chunk")) {
            String text = message.optString("text"); int sequence = message.optInt("sequence", -1);
            if (sequence != job.sequence || text.length() > 65536 || text.isEmpty()) { cancelCapture(); return; }
            job.sequence++;
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8); job.bytes += bytes.length;
            if (job.bytes > 64L * 1024 * 1024) { captureFailure = "This page is larger than the 64 MB offline capture limit."; cancelCapture(); return; }
            NotebookWebsiteTasks.run(() -> { if (job.output == null) throw new IOException("Capture writer is closed"); job.output.write(bytes); return null; }, (value, error) -> {
                if (job != capture || closed) return;
                if (error != null) { captureFailure = "Could not write the offline copy. Check available storage and retry."; cancelCapture(); }
                else port.postMessage(json("type", "ack", "id", job.id, "sequence", sequence));
            });
        } else if (type.equals("complete")) {
            if (message.optInt("chunks", -1) != job.sequence || !job.url.equals(message.optString("url")) || !job.url.equals(url)) { cancelCapture(); return; }
            warnings = Math.min(65535, Math.max(0, message.optInt("missing")));
            capturedTitle = NotebookWebsiteTitle.clean(message.optString("title"), 1024);
            capturedExcerpt = NotebookWebsiteTitle.clean(message.optString("excerpt"), 700);
            NotebookWebsiteTasks.run(() -> { job.output.getFD().sync(); job.output.close(); job.output = null; return job.path; }, (path, error) -> {
                if (job != capture) return;
                capture = null; job.callback.accept(error == null && !closed ? path : null);
            });
        } else if (type.equals("error")) {
            String code = message.optString("code");
            captureFailure = code.equals("size") ? "This page is larger than the 64 MB offline capture limit."
                : code.equals("changed") ? "The page changed during saving. Please retry."
                : "The page could not be captured. Try Reload, then Save again.";
            cancelCapture();
        }
    }

    @Override void saveWebArchive(String path, boolean automatic, Consumer<String> callback) {
        cancelCapture(); warnings = 0; captureFailure = "The page capture connection is unavailable. Reload the page and retry.";
        capturedTitle = capturedExcerpt = "";
        if (offline || closed || url == null) { callback.accept(null); return; }
        Capture job = new Capture(path, url, callback); capture = job;
        NotebookWebsiteTasks.run(() -> {
            File destination = new File(path).getAbsoluteFile();
            File root = new File(getContext().getFilesDir(), "websites").getCanonicalFile();
            File parent = destination.getParentFile();
            if (!destination.equals(destination.getCanonicalFile()) || parent == null || !root.equals(parent.getParentFile())
                    || !parent.getName().matches("\\.saving-[a-f0-9-]{36}") || !destination.getName().equals("page.html"))
                throw new IOException("Invalid capture destination");
            job.output = new FileOutputStream(destination); return null;
        }, (value, error) -> {
            if (capture != job || closed) { close(job); return; }
            if (error != null) { captureFailure = "Could not create the offline copy. Check available storage and retry."; cancelCapture(); }
            else beginCapture(job, 50);
        });
    }
    private void beginCapture(Capture job, int remaining) {
        if (closed || capture != job) return;
        if (pagePort != null) {
            try { pagePort.postMessage(json("type", "capture", "id", job.id)); }
            catch (RuntimeException disconnected) { cancelCapture(); }
        }
        else if (remaining == 0) cancelCapture();
        else postDelayed(() -> beginCapture(job, remaining - 1), 100);
    }
    private void close(Capture job) {
        NotebookWebsiteTasks.run(() -> { if (job.output != null) { job.output.close(); job.output = null; } return null; }, (value, error) -> { });
    }
    @Override void cancelCapture() {
        Capture job = capture; capture = null;
        if (job == null) return;
        if (pagePort != null) {
            try { pagePort.postMessage(json("type", "cancel", "id", job.id)); }
            catch (RuntimeException disconnected) { /* Still retire the local writer. */ }
        }
        close(job); job.callback.accept(null);
    }

    /** Used only by the debug-only on-device fixture; no page receives an app API. */
    void probe(Consumer<JSONObject> callback) {
        if ((getContext().getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0 || pagePort == null || closed) { callback.accept(null); return; }
        String id = UUID.randomUUID().toString(); probes.put(id, callback); pagePort.postMessage(json("type", "stats", "id", id));
        postDelayed(() -> { Consumer<JSONObject> waiting = probes.remove(id); if (waiting != null) waiting.accept(null); }, 10000);
    }
    @Override String getUrl() { return url; }
    @Override String getTitle() { return title; }
    @Override void contentSize(int value) {
        if (value != 100) prepareForFilter();
        super.contentSize(value);
    }

    private boolean recoverFailedStartup(String source) {
        if (closed || offline || !startupRetryAvailable || !Boolean.TRUE.equals(active)
                || !foreground.getAsBoolean() || capture != null || !NotebookBrowserAddress.isWebUrl(source)) return false;
        startupRetryAvailable = false;
        // Use a fresh GET for the current address and replace its failed history entry.
        session.load(new GeckoSession.Loader().uri(source)
            .flags(GeckoSession.LOAD_FLAGS_BYPASS_CACHE | GeckoSession.LOAD_FLAGS_REPLACE_HISTORY));
        return true;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        // Once the reader starts interacting, let them choose whether to refresh.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) startupRetryAvailable = false;
        return super.onInterceptTouchEvent(event);
    }

    private void openPending() {
        if (!ready || offline && !prepared) return;
        if (pendingState != null) {
            fresh = false;
            session.restoreState(pendingState);
            pendingState = null;
        } else if (pendingUrl != null) {
            String target = pendingUrl;
            pendingUrl = null;
            session.loadUri(offline ? display.url + target.substring(archive.length()) : target);
        }
    }

    @Override void loadUrl(String value) {
        if (closed || offline && !allowed(value, true)) return;
        startupRetryAvailable = true;
        pendingUrl = value;
        openPending();
    }
    @Override void reload() {
        if (closed || !ready) return;
        startupRetryAvailable = false;
        if (offline) { pageFont = null; updateFont(); }
        else session.reload(GeckoSession.LOAD_FLAGS_BYPASS_CACHE);
    }
    @Override boolean canGoBack() { return ready && !fresh && back; }
    @Override boolean canGoForward() { return ready && !fresh && forward; }
    @Override void goBack() { if (!closed && canGoBack()) { startupRetryAvailable = true; session.goBack(); } }
    @Override void goForward() { if (!closed && canGoForward()) { startupRetryAvailable = true; session.goForward(); } }
    @Override void clearHistory() { session.purgeHistory(); back = forward = false; }
    @Override History copyBackForwardList() { return history; }
    @Override History restoreState(Bundle saved) {
        if (!"gecko".equals(saved.getString("engine"))) return null;
        if (offline && !display.url.equals(saved.getString("display"))) return null;
        GeckoSession.SessionState restored = GeckoSession.SessionState.fromString(saved.getString("state"));
        History values = History.restore(saved);
        if (restored == null || values == null || values.getSize() == 0 || values.getCurrentIndex() < 0
                || values.getCurrentIndex() >= values.getSize()) return null;
        for (int i = 0; i < values.getSize(); i++) if (!allowed(values.getItemAtIndex(i).getUrl(), true)) return null;
        history = values; fresh = false; url = values.getItemAtIndex(values.getCurrentIndex()).getUrl();
        pendingState = restored; openPending();
        return values;
    }
    @Override void saveState(Bundle saved) {
        if (sessionState == null) return;
        String state = sessionState.toString(); if (state == null || state.length() > 256 * 1024) return;
        if (offline) saved.putString("display", display.url);
        saved.putString("engine", "gecko"); saved.putString("state", state); history.save(saved);
    }
    @Override void stopLoading() { if (!closed) session.stop(); }
    private void prepareOffline(String english, String chinese) {
        if (english.equals(pageFont) && chinese.equals(chineseFont)) return;
        pageFont = english;
        chineseFont = chinese;
        prepared = false;
        int request = ++displayRevision;
        Context app = getContext().getApplicationContext();
        NotebookWebsiteTasks.run(() -> display.prepare(app, english, chinese), (applied, error) -> {
            if (closed || request != displayRevision) return;
            if (error != null) {
                pageFont = null;
                listener.onError(this, "Could not prepare the saved page. Check available storage and reload.");
                return;
            }
            if (!applied) fontError();
            prepared = true;
            if (pendingUrl != null || pendingState != null) openPending();
            else if (url != null) {
                restoreX = scrollX;
                restoreY = scrollY;
                restoreScroll = true;
                session.reload(GeckoSession.LOAD_FLAGS_BYPASS_CACHE);
            }
        });
    }

    private boolean selectedFont(String id){return id.equals(pageFont)||id.equals(chineseFont);}
    @Override void updateFont() {
        if (closed || !ready || !offline && (!Boolean.TRUE.equals(active) || pagePort == null)) return;
        String selected = NotebookBrowserFont.selection(getContext(),false);
        String chinese = NotebookBrowserFont.selection(getContext(),true);
        if (offline) { prepareOffline(selected, chinese); return; }
        WebExtension.Port target = pagePort;
        if (fontPort == target && selected.equals(pageFont) && chinese.equals(chineseFont)) return;
        try {
            target.postMessage(json("type", "font", "id", selected, "chinese", chinese));
            fontPort = target;
            pageFont = selected;chineseFont = chinese;
        } catch (RuntimeException disconnected) { fontPort = null; }
    }
    private void readFont(WebExtension.Port owner, String id, int offset) {
        if (owner != fontPort || !selectedFont(id) || !NotebookBrowserFont.custom(id)) return;
        NotebookWebsiteTasks.run(() -> NotebookBrowserFont.read(getContext(), id, offset), (chunk, error) -> {
            if (closed || owner != fontPort || owner != pagePort || !selectedFont(id)) return;
            try {
                if (error != null) {
                    owner.postMessage(json("type", "font-data", "id", id, "offset", offset, "size", 0));
                } else owner.postMessage(json("type", "font-data", "id", id, "offset", offset, "size", chunk.size, "data", chunk.data));
            } catch (RuntimeException disconnected) { fontPort = null; }
        });
    }
    private void fontError() {
        android.widget.Toast.makeText(getContext(), "Could not use this font. Choose another in Browser display.",
            android.widget.Toast.LENGTH_LONG).show();
    }
    @Override void onResume() {
        if (!closed && !Boolean.TRUE.equals(active)) {
            active = true; session.setActive(true); runtime.getWebExtensionController().setTabActive(session, true);
            updateFont();
        }
    }
    @Override void onWindowPause() { if (!closed) { prompts.close(); media.cancelPrompt(); removeCallbacks(flushState); session.flushSessionState(); } }
    @Override void onPause() { if (!closed && !Boolean.FALSE.equals(active)) { active = false; prompts.close(); media.cancelPrompt(); removeCallbacks(flushState); session.flushSessionState(); session.setActive(false); runtime.getWebExtensionController().setTabActive(session, false); } }
    @Override void destroy() {
        if (closed) return; prompts.close(); media.reset(); removeCallbacks(flushState); cancelCapture(); closed = true;
        if (offline) display.close();
        fontPort = pagePort = null;
        for (Consumer<JSONObject> callback : probes.values()) callback.accept(null); probes.clear();
        for(Consumer<Boolean> callback:new ArrayList<>(popupRequests.values()))callback.accept(false);popupRequests.clear();
        NotebookBrowserData.unregister(this); NotebookBrowserRuntime.unbind(session); surface.releaseSession(); session.close(); removeView(surface);
    }
    void retireForDataClear() { if (closed) return; destroy(); listener.onDataCleared(this); }
    @Override int captureWarnings() { return warnings; }
    @Override String captureTitle() { return capturedTitle; }
    @Override String captureExcerpt() { return capturedExcerpt; }
    @Override String captureError() { return captureFailure; }
    @Override void capturePreview(Consumer<android.graphics.Bitmap> callback) {
        if (closed || !painted || getVisibility() != VISIBLE) { callback.accept(null); return; }
        surface.capturePixels().accept(callback::accept, error -> callback.accept(null));
    }
    @Override int pageScrollX() { return scrollX; }
    @Override int pageScrollY() { return scrollY; }
    @Override void scrollPageTo(int x, int y) {
        if (!closed && ready) session.getPanZoomController().scrollTo(ScreenLength.fromPixels(Math.max(0, x)),
            ScreenLength.fromPixels(Math.max(0, y)), PanZoomController.SCROLL_BEHAVIOR_AUTO);
    }
    private static JSONObject json(Object... pairs) {
        JSONObject result = new JSONObject();
        try { for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]); }
        catch (JSONException error) { throw new IllegalArgumentException(error); }
        return result;
    }
    private static final class Capture {
        final String id = UUID.randomUUID().toString(), path, url;
        final Consumer<String> callback;
        FileOutputStream output;
        int sequence;
        long bytes;
        Capture(String path, String url, Consumer<String> callback) { this.path = path; this.url = url; this.callback = callback; }
    }
}
