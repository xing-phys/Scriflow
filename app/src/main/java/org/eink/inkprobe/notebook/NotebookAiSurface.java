package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** The bundled chat-demo view has no provider credentials, network access or history store. */
final class NotebookAiSurface {
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final String PAGE = ORIGIN + "/markdown/chat.html";
    private static final String IMAGE_PREFIX = "/markdown/chat-attachment/";
    private static final int MAX_COMMAND = 6 * NotebookAiConversation.MAX_MESSAGE_BYTES + 4096;
    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final NotebookWritingGate writingGate;
    private final Runnable sendAfterWriting = this::publish;
    private final Runnable connectionTimeout = () -> fail("Could not open AI chat. Close the window and reopen it.");
    private final Consumer<JSONObject> commands;
    private final Consumer<String> failure;
    final WebView view;
    private WebMessagePort port;
    private boolean ready, closed, failed;
    private int keyboardRequest;
    private boolean textSelected, composer;

    private final Map<NotebookAiConversation.Message, Integer> turnIds = new WeakHashMap<>();
    private final Map<NotebookAiAttachment, Integer> fileIds = new WeakHashMap<>();
    private volatile Map<Integer, NotebookAiAttachment> previews = Collections.emptyMap();
    private int nextTurnId, nextFileId, pathRevision;
    private List<NotebookAiConversation.Message> visibleTurns = Collections.emptyList();
    private List<NotebookAiConversation> alternatives = Collections.emptyList();
    private List<NotebookAiAttachment> draftFiles = Collections.emptyList();
    private JSONArray branchData = new JSONArray(), activeIds = new JSONArray(), fileData = new JSONArray();
    private NotebookAiConversation pendingChat;
    private JSONObject pendingState;
    private String lastState;

    NotebookAiSurface(Activity activity, Consumer<JSONObject> commands, Consumer<NotebookAiAttachment> attach,
                      Consumer<String> failure) {
        this.activity = activity;
        this.commands = commands;
        this.failure = failure;
        writingGate = NotebookWritingGate.from(activity);
        class ChatView extends WebView implements NotebookClipboard.ImageTarget {
            ChatView() { super(activity); }
            @Override public boolean pasteImage(NotebookAiAttachment image, Runnable unsupported) {
                if (!composer || closed || failed) return false;
                attach.accept(image);
                return true;
            }
            @Override public boolean onKeyPreIme(int key, KeyEvent event) {
                return NotebookFloatingKeyboard.back(this, key, event) || super.onKeyPreIme(key, event);
            }
        }
        view = new ChatView();
        view.setBackgroundColor(Color.WHITE);
        view.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        view.setSaveEnabled(false);
        // WebView 74 can lose text and whole tiles in clipped popup windows
        // when GPU rasterization rejects its remote glyph cache.
        PackageInfo webView = WebView.getCurrentWebViewPackage();
        if (webView != null && webView.versionName != null && webView.versionName.matches("[1-6]?[0-9]\\..*|7[0-4]\\..*"))
            view.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setTextZoom(100);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setDomStorageEnabled(false);
        settings.setDatabaseEnabled(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);
        view.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String url, String message, JsResult result) {
                result.cancel();
                return true;
            }
            @Override public boolean onJsConfirm(WebView v, String url, String message, JsResult result) {
                result.cancel();
                return true;
            }
            @Override public boolean onJsPrompt(WebView v, String url, String message, String value, JsPromptResult result) {
                result.cancel();
                return true;
            }
        });
        view.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                return asset(request);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (request.isForMainFrame() && request.hasGesture() && safeSource(uri)) {
                    NotebookWebLinkActivity.open(activity, uri.toString());
                }
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (!closed && !failed && port == null && PAGE.equals(url)) connect();
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) fail("Could not load the offline AI chat display.");
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                fail("AI chat display stopped. Close and reopen the window to restore the conversation.");
                return true;
            }
        });
        main.postDelayed(connectionTimeout, 20000);
        view.loadUrl(PAGE);
    }

    private void connect() {
        WebMessagePort[] channel = view.createWebMessageChannel();
        port = channel[0];
        port.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
            @Override public void onMessage(WebMessagePort source, WebMessage packet) {
                String raw = packet.getData();
                if (closed || failed || source != port || raw == null || raw.length() > MAX_COMMAND) return;
                try {
                    JSONObject command = new JSONObject(raw);
                    if (!ready) {
                        if (!"ready".equals(command.optString("action"))) return;
                        ready = true;
                        main.removeCallbacks(connectionTimeout);
                        publish();
                    } else if ("keyboard".equals(command.optString("action"))) keyboard(command);
                    else if ("selectionCleared".equals(command.optString("action"))) {
                        textSelected = false;
                        NotebookFloatingKeyboard.editorChanged(view, false);
                    }
                    else commands.accept(command);
                } catch (JSONException ignored) { }
            }
        }, main);
        view.postWebMessage(new WebMessage("scriflow-chat", new WebMessagePort[]{channel[1]}), Uri.parse(ORIGIN));
    }

    private static boolean safeSource(Uri uri) {
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
            && !"appassets.androidplatform.net".equalsIgnoreCase(uri.getHost());
    }

    void present(NotebookAiConversation chat, JSONObject state) {
        pendingChat = chat;
        pendingState = state;
        publish();
    }

    private void publish() {
        if (closed || failed || !ready || pendingState == null) return;
        if (writingGate != null && !writingGate.isQuiet()) {
            writingGate.defer(sendAfterWriting);
            return;
        }
        try {
            syncTurns(pendingChat);
            pendingState.put("ids", activeIds).put("branches", branchData).put("pathRevision", pathRevision)
                .put("files", fileData);
            String state = new JSONObject().put("state", pendingState).toString();
            if (!state.equals(lastState)) {
                port.postMessage(new WebMessage(state));
                lastState = state;
            }
        } catch (JSONException | IllegalStateException error) {
            fail("Could not update AI chat. Close and reopen the window to restore the conversation.");
        }
    }

    // Send turn bodies once per visible path. Streaming changes only the
    // in-progress reply. Attachments are served as bounded local PNG resources.
    private void syncTurns(NotebookAiConversation chat) throws JSONException {
        boolean changedPath = !visibleTurns.equals(chat.messages) || !alternatives.equals(chat.alternatives);
        boolean changedFiles = !draftFiles.equals(chat.draftImages);
        if (!changedPath && !changedFiles) return;
        Map<Integer, NotebookAiAttachment> localImages = new HashMap<>();
        if (changedPath) {
            branchData = new JSONArray();
            for (NotebookAiConversation branch : chat.alternatives) {
                branchData.put(new JSONObject().put("ids", ids(branch.messages)));
            }
            activeIds = ids(chat.messages);
            pathRevision++;
        }
        Set<NotebookAiConversation.Message> alreadyVisible = new HashSet<>(visibleTurns);
        for (NotebookAiConversation.Message turn : chat.messages) {
            JSONArray files = attachments(turn.images, localImages);
            if (!alreadyVisible.contains(turn)) {
                JSONObject body = new JSONObject().put("id", turnId(turn)).put("role", turn.role)
                    .put("content", turn.content).put("origin", turn.origin).put("evidence", turn.evidence)
                    .put("files", files);
                NotebookAiUsage usage=turn.usage;
                if(usage.reported())body.put("usage",new JSONObject().put("input",usage.input).put("output",usage.output)
                    .put("cached",usage.cached).put("written",usage.written));
                port.postMessage(new WebMessage(new JSONObject().put("turn", body).toString()));
            }
        }
        fileData = attachments(chat.draftImages, localImages);
        previews = Collections.unmodifiableMap(localImages);
        visibleTurns = chat.messages;
        alternatives = chat.alternatives;
        draftFiles = chat.draftImages;
    }

    private JSONArray ids(List<NotebookAiConversation.Message> messages) {
        JSONArray ids = new JSONArray();
        for (NotebookAiConversation.Message message : messages) ids.put(turnId(message));
        return ids;
    }

    private int turnId(NotebookAiConversation.Message message) {
        return turnIds.computeIfAbsent(message, ignored -> ++nextTurnId);
    }

    private JSONArray attachments(List<NotebookAiAttachment> files, Map<Integer, NotebookAiAttachment> images) throws JSONException {
        JSONArray result = new JSONArray();
        for (NotebookAiAttachment file : files) {
            int id = fileIds.computeIfAbsent(file, ignored -> ++nextFileId);
            if (file.isImage()) images.put(id, file);
            result.put(new JSONObject().put("id", id).put("name", file.name).put("image", file.isImage()).put("document",file.isOfficeOrText()));
        }
        return result;
    }

    boolean currentPath(int revision, NotebookAiConversation chat) {
        return pathRevision == revision && visibleTurns.equals(chat.messages) && alternatives.equals(chat.alternatives);
    }
    int fileIndex(List<NotebookAiAttachment> files, int id) {
        for (int i = 0; i < files.size(); i++) if (Integer.valueOf(id).equals(fileIds.get(files.get(i)))) return i;
        return -1;
    }

    void editorFocus(boolean focus) {
        if (!focus) {
            keyboardRequest++;
            NotebookFloatingKeyboard.hide(view);
        }
        if (ready && !closed && !failed) port.postMessage(new WebMessage(focus ? "{\"focus\":true}" : "{\"focus\":false}"));
    }

    private void keyboard(JSONObject command) {
        int request = ++keyboardRequest;
        textSelected = command.optBoolean("selected");
        composer = command.optBoolean("composer");
        JSONArray bounds = command.optJSONArray("keyboardBounds");
        if (bounds == null) { NotebookFloatingKeyboard.hide(view); return; }
        double viewportWidth = command.optDouble("viewportWidth", 0);
        if (bounds.length() != 4 || viewportWidth <= 0 || view.getWidth() == 0) return;
        double scale = view.getWidth() / viewportWidth;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        Rect field = new Rect((int) Math.round(bounds.optDouble(0) * scale), (int) Math.round(bounds.optDouble(1) * scale),
            (int) Math.round(bounds.optDouble(2) * scale), (int) Math.round(bounds.optDouble(3) * scale));
        field.offset(location[0], location[1]);
        openKeyboard(request, field, 4);
    }

    private void openKeyboard(int request, Rect field, int retries) {
        if (closed || failed || request != keyboardRequest || !view.isAttachedToWindow()) return;
        // Chromium updates the Android editor connection asynchronously after DOM focus.
        if (NotebookFloatingKeyboard.show(view, field)) NotebookFloatingKeyboard.editorChanged(view, textSelected);
        else if (retries > 0)
            main.postDelayed(() -> openKeyboard(request, field, retries - 1), 32);
    }

    private WebResourceResponse asset(WebResourceRequest request) {
        Uri uri = request.getUrl();
        String path = uri.getPath();
        if ("GET".equals(request.getMethod()) && "https".equals(uri.getScheme())
                && "appassets.androidplatform.net".equals(uri.getHost()) && uri.getPort() == -1
                && uri.getUserInfo() == null && uri.getQuery() == null && path != null
                && path.startsWith("/markdown/") && !path.contains("..") && !path.contains("\\")) {
            try {
                if (path.startsWith(IMAGE_PREFIX) && path.endsWith(".png") && !request.isForMainFrame()) {
                    int id = Integer.parseInt(path.substring(IMAGE_PREFIX.length(), path.length() - 4));
                    NotebookAiAttachment image = previews.get(id);
                    if (image != null) {
                        WebResourceResponse result = new WebResourceResponse("image/png", null, new ByteArrayInputStream(image.bytes()));
                        result.setResponseHeaders(Collections.singletonMap("Cache-Control", "no-store"));
                        return result;
                    }
                } else {
                    WebResourceResponse font = NotebookMarkdownFonts.asset(activity, NotebookEbookFonts.Target.CHAT, path);
                    if (font != null) return font;
                    String mime = path.endsWith(".js") ? "text/javascript" : path.endsWith(".css") ? "text/css"
                        : path.endsWith(".html") ? "text/html" : path.endsWith(".ttf") ? "font/ttf"
                        : path.endsWith(".otf") ? "font/otf" : "application/octet-stream";
                    WebResourceResponse result = new WebResourceResponse(mime, mime.startsWith("text/") ? "UTF-8" : null,
                        activity.getAssets().open(path.substring(1)));
                    result.setResponseHeaders(Collections.singletonMap("Cache-Control", "no-store"));
                    return result;
                }
            } catch (IOException | IllegalArgumentException ignored) { }
        }
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not found",
            Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private void fail(String message) {
        if (failed || closed) return;
        failed = true;
        main.post(() -> { if (!closed) failure.accept(message); });
    }
    void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacks(connectionTimeout);
        if (writingGate != null) writingGate.cancel(sendAfterWriting);
        if (port != null) port.close();
        previews = Collections.emptyMap();
        view.destroy();
    }
}
