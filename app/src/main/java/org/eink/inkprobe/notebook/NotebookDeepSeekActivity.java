package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import android.database.Cursor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.ArrayList;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import org.mozilla.geckoview.*;

/** The packaged DeepSeek application has a dedicated origin and one explicit billing profile. */
public final class NotebookDeepSeekActivity extends NotebookDisplayActivity {
    static final String LABEL = "Full AI · DeepSeek";
    private static final String ID = "deepseek@scriflow.local", CHANNEL = "scriflowDeepSeek";
    private static final int PICK = 4021;
    private static final Map<GeckoSession, NotebookDeepSeekActivity> owners = new IdentityHashMap<>();
    private static final WebExtension.MessageDelegate credentials = new WebExtension.MessageDelegate() {
        @Override public GeckoResult<Object> onMessage(String channel, Object request, WebExtension.MessageSender sender) {
            NotebookDeepSeekActivity owner = owners.get(sender.session);
            if (owner == null || !CHANNEL.equals(channel)
                    || !sender.isTopLevel() || !ID.equals(sender.webExtension.id)
                    || sender.environmentType != WebExtension.MessageSender.ENV_TYPE_EXTENSION
                    || owner.page == null || !owner.page.equals(sender.url) || !owner.available()) return GeckoResult.fromValue(null);
            if (request instanceof org.json.JSONObject && owner.foreground) {
                org.json.JSONObject command = (org.json.JSONObject) request;
                String token = command.optString("id");
                switch (command.optString("audio")) {
                    case "start":
                        GeckoResult<Object> started = new GeckoResult<>();
                        owner.microphone.request(ok -> {
                            try { started.complete(ok && owner.foreground ? owner.recorder.start(owner) : null); }
                            catch (RuntimeException error) { started.completeExceptionally(error); }
                        });
                        return started;
                    case "read": return owner.recorder.read(token);
                    case "stop": if (owner.recorder.owns(token)) owner.recorder.stop(); break;
                }
                return GeckoResult.fromValue(null);
            }
            if (!"credential".equals(request)) return GeckoResult.fromValue(null);
            try { return GeckoResult.fromValue(NotebookAiSettings.apiKey(owner, owner.profile)); }
            catch (java.security.GeneralSecurityException | IOException error) {
                return GeckoResult.fromException(new IOException("Re-enter the DeepSeek key in Scriflow settings."));
            }
        }
    };
    private static final ExecutorService files = Executors.newSingleThreadExecutor();
    private static boolean cleanedCache;
    private File staging;
    private NotebookAiSettings.Profile profile;
    private GeckoSession session;
    private GeckoView view;
    private String page;
    private NotebookMicrophone microphone;
    private final NotebookDeepSeekRecorder recorder = new NotebookDeepSeekRecorder();
    private boolean foreground;
    private GeckoSession.PromptDelegate.FilePrompt picker;
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> selection;

    static void choose(Activity host) {
        List<NotebookAiSettings.Profile> choices = new ArrayList<>();
        for (NotebookAiSettings.Profile profile : NotebookAiSettings.profiles(host))
            if (NotebookAiSettings.fullAiAvailable(host, profile)) choices.add(profile);
        if (choices.isEmpty()) {
            NotebookUi.show(new AlertDialog.Builder(host).setTitle(LABEL)
                .setMessage("Save an official DeepSeek API key in Settings → AI chat to use voice, web search and file uploads.")
                .setPositiveButton("Settings", (d,w) -> host.startActivity(new Intent(host, NotebookSettingsActivity.class)))
                .setNegativeButton("Cancel", null).create());
        } else if (choices.size() == 1) launch(host, choices.get(0));
        else NotebookUi.show(new AlertDialog.Builder(host).setTitle("Choose the DeepSeek account to charge")
            .setItems(choices.stream().map(p -> p.name).toArray(String[]::new), (d,w) -> launch(host, choices.get(w)))
            .setNegativeButton("Cancel", null).create());
    }
    private static void launch(Activity host, NotebookAiSettings.Profile profile) {
        host.startActivity(new Intent(host, NotebookDeepSeekActivity.class).putExtra("profile", profile.id));
    }
    private boolean available() { return NotebookAiSettings.fullAiAvailable(this, profile); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        profile = NotebookAiSettings.profile(this, getIntent().getStringExtra("profile"));
        if (!available()) { finish(); return; }
        File cache = new File(getCacheDir(), "deepseek-input");
        if (!cleanedCache) {
            files.execute(() -> NotebookBackup.deleteTree(cache));
            cleanedCache = true;
        }
        staging = new File(cache, UUID.randomUUID().toString());
        microphone = new NotebookMicrophone(this);
        GeckoRuntime runtime = NotebookBrowserRuntime.get(this);
        session = new GeckoSession(new GeckoSessionSettings.Builder().contextId("deepseek-" + profile.id)
            .suspendMediaWhenInactive(true).build());
        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession owner, LoadRequest r) {
                if (r.uri.equals(page)) return GeckoResult.allow();
                if (page != null && r.uri.startsWith("blob:moz-extension://" + Uri.parse(page).getAuthority() + "/"))
                    return GeckoResult.allow();
                if (r.hasUserGesture && NotebookBrowserAddress.isWebUrl(r.uri)) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.uri))); }
                    catch (ActivityNotFoundException e) { toast("No browser is available to open this source."); }
                }
                return GeckoResult.deny();
            }
            @Override public GeckoResult<AllowOrDeny> onSubframeLoadRequest(GeckoSession owner, LoadRequest r) {
                return GeckoResult.deny();
            }
        });
        session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession owner, ContentPermission permission) {
                return GeckoResult.fromValue(foreground && permission.permission == PERMISSION_AUTOPLAY_AUDIBLE
                    ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY);
            }
        });
        session.setPromptDelegate(new GeckoSession.PromptDelegate() {
            @Override public GeckoResult<PromptResponse> onFilePrompt(GeckoSession owner, FilePrompt prompt) {
                if (picker != null) return GeckoResult.fromValue(prompt.dismiss());
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, prompt.type == FilePrompt.Type.MULTIPLE);
                try { startActivityForResult(pick, PICK); }
                catch (ActivityNotFoundException error) { toast("File picker unavailable."); return GeckoResult.fromValue(prompt.dismiss()); }
                picker = prompt;
                selection = new GeckoResult<>();
                return selection;
            }
        });
        session.setProgressDelegate(new GeckoSession.ProgressDelegate() { });
        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onExternalResponse(GeckoSession owner, WebResponse response) {
                try { String name = NotebookDownloads.get(NotebookDeepSeekActivity.this)
                    .start(response.body, response.uri, response.headers, response.statusCode);
                    toast("Saving " + name + " to Downloads"); }
                catch (IOException error) { toast(error.getMessage()); }
            }
            @Override public void onCrash(GeckoSession owner) { toast("Reopen Full AI to resume."); finish(); }
        });
        view = new GeckoView(this);
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout title = NotebookUi.dialogTitle(this, "Full AI · " + profile.name);
        NotebookUi.titleAction(title, NotebookIconDrawable.Icon.CLOSE, "Close Full AI", this::finish);
        layout.addView(title);
        layout.addView(view, new android.widget.LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(layout);
        session.open(runtime);
        view.setSession(session);
        owners.put(session, this);
        runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/deepseek-extension/", ID)
            .accept(extension -> {
                if (isFinishing() || isDestroyed()) return;
                page = extension.metaData.optionsPageUrl;
                extension.setMessageDelegate(credentials, CHANNEL);
                session.getWebExtensionController().setMessageDelegate(extension, credentials, CHANNEL);
                session.loadUri(page);
            }, error -> { if (!isDestroyed()) { toast("Could not load DeepSeek Full AI."); finish(); } });
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || picker == null) return;
        List<Uri> uris = new ArrayList<>();
        if (result == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
            } else if (data.getData() != null) uris.add(data.getData());
        }
        uris.removeIf(uri -> uri == null || !"content".equals(uri.getScheme()));
        if (uris.isEmpty()) { finishSelection(null); return; }
        // Gecko needs local paths. SAF document providers can expose only content streams.
        files.execute(() -> {
            Uri[] local = new Uri[uris.size()];
            try {
                Files.createDirectories(staging.toPath());
                for (int i = 0; i < local.length; i++) local[i] = stage(uris.get(i));
                runOnUiThread(() -> finishSelection(local));
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> {
                    if (!isDestroyed()) { toast("Could not read the selected file. Check its availability and free space."); finishSelection(null); }
                });
            }
        });
    }
    private Uri stage(Uri uri) throws IOException {
        String name = "attachment";
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = NotebookDownloadName.clean(cursor.getString(0));
        }
        File directory = Files.createTempDirectory(staging.toPath(), "file-").toFile();
        File target = new File(directory, name);
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("Empty file stream");
            Files.copy(input, target.toPath());
        }
        return Uri.fromFile(target);
    }
    private void finishSelection(Uri[] local) {
        if (picker != null && !picker.isComplete()) selection.complete(local == null ? picker.dismiss() : picker.confirm(this, local));
        picker = null;
        selection = null;
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (microphone != null) microphone.permissionResult(code);
    }
    @Override protected void onResume() {
        super.onResume();
        if (!available()) { finish(); return; }
        foreground = true;
        microphone.resumed(true);
        session.setActive(true);
    }
    @Override protected void onPause() {
        foreground = false;
        recorder.stop();
        if (microphone != null) microphone.resumed(false);
        if (session != null) session.setActive(false);
        super.onPause();
    }
    @Override protected void onDestroy() {
        recorder.close();
        finishSelection(null);
        if (staging != null) files.execute(() -> NotebookBackup.deleteTree(staging));
        if (microphone != null) microphone.close();
        if (session != null) { owners.remove(session); view.releaseSession(); session.close(); }
        super.onDestroy();
    }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}
