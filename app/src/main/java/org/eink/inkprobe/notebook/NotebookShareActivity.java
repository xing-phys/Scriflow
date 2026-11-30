package org.eink.inkprobe.notebook;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/** Tablet controls for exchanging selected files and web addresses. */
public final class NotebookShareActivity extends NotebookDisplayActivity {
    static final String LINK_DRAFT = "shareLinkDraft";
    static final String LINK_TITLE = "shareLinkTitle";
    private static final int CHOOSE_FILES = 4303;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable update = new Runnable() {
        @Override public void run() { refresh(); ui.postDelayed(this, 500); }
    };
    private TextView status, address, code, fileStatus;
    private NotebookButton start, choose;
    private EditText link, linkTitle;
    private LinearLayout session, offered, inbox, received, batchPanel;
    private FrameLayout batchBrowser;
    private NotebookShareServer pickerSession, selectionSession;
    private List<NotebookShareServer.Item> shownOffered, shownReceived;
    private final LinkedHashSet<Integer> selection = new LinkedHashSet<>();
    private NotebookButton saveSelected, batchResult;
    private NotebookIconButton stopBatch;
    private TextView batchSummary, batchDetail;
    private NotebookProgressLine batchMeter;
    private NotebookOfflineBatch offlineBatch;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setWindowAnimations(0);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        LinearLayout root = column();
        root.setBackgroundColor(Color.WHITE);
        root.setPadding(dp(16), dp(8), dp(16), dp(8));
        root.setFocusableInTouchMode(true);
        LinearLayout header = row();
        header.addView(heading("Wi-Fi Sharing", 21), new LinearLayout.LayoutParams(0, dp(48), 1));
        header.addView(button("Done", this::finish), new LinearLayout.LayoutParams(dp(76), dp(44)));
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = column();
        body.addView(label("Connect both devices to the same trusted Wi-Fi. The connection uses unencrypted HTTP.", 14));
        status = heading("", 16);
        body.addView(status);
        start = button("Start sharing", () -> { NotebookShareService.start(this); refresh(); });
        body.addView(start, wideAction());

        session = column();
        session.addView(label("Open this address in the other device’s browser.", 14));
        LinearLayout addressRow = row();
        address = label("", 18);
        address.setTextIsSelectable(true);
        addressRow.addView(address, new LinearLayout.LayoutParams(0, -2, 1));
        NotebookButton copy = button("Copy address", this::copyAddress);
        addressRow.addView(copy, new LinearLayout.LayoutParams(dp(112), dp(44)));
        session.addView(addressRow);
        code = heading("", 18);
        code.setTextIsSelectable(true);
        session.addView(code);
        session.addView(button("Stop sharing", () -> {
            NotebookShareService share = NotebookShareService.active();
            if (share != null) share.stop();
            refresh();
        }), wideAction());

        session.addView(heading("Send to other devices", 17));
        choose = button("Choose files…", this::chooseFiles);
        session.addView(choose, wideAction());
        fileStatus = label("", 13);
        session.addView(fileStatus);
        LinearLayout linkRow = row();
        link = new EditText(this);
        link.setSingleLine(true);
        link.setTextSize(15);
        link.setTextColor(Color.BLACK);
        link.setHintTextColor(Color.DKGRAY);
        link.setHint("Paste a web link");
        link.setContentDescription("Web link to send");
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        link.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8192)});
        link.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        link.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEND) return false;
            sendLink();
            return true;
        });
        link.setText(saved != null ? saved.getString(LINK_DRAFT, "") : getIntent().getStringExtra(LINK_DRAFT));
        linkRow.addView(link, new LinearLayout.LayoutParams(0, dp(50), 1));
        linkRow.addView(button("Send link", this::sendLink), new LinearLayout.LayoutParams(dp(94), dp(44)));
        session.addView(linkRow);
        linkTitle = new EditText(this);
        linkTitle.setSingleLine(true);
        linkTitle.setTextSize(14);
        linkTitle.setTextColor(Color.BLACK);
        linkTitle.setHintTextColor(Color.DKGRAY);
        linkTitle.setHint("Page title (optional)");
        linkTitle.setFilters(new InputFilter[]{new InputFilter.LengthFilter(512)});
        linkTitle.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        linkTitle.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEND) return false;
            sendLink();
            return true;
        });
        linkTitle.setText(saved != null ? saved.getString(LINK_TITLE, "") : getIntent().getStringExtra(LINK_TITLE));
        session.addView(linkTitle, new LinearLayout.LayoutParams(-1, dp(44)));
        offered = column();
        session.addView(offered);

        body.addView(session);
        batchPanel = column();
        batchPanel.setPadding(dp(12), dp(8), dp(12), dp(12));
        batchPanel.setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 10));
        LinearLayout batchHeader = NotebookUi.dialogTitle(this, "Offline copies");
        stopBatch = NotebookUi.titleAction(batchHeader, NotebookIconDrawable.Icon.STOP, "Stop saving links",
            () -> { if (offlineBatch != null) offlineBatch.cancel(); });
        batchPanel.addView(batchHeader);
        batchSummary = label("", 14);
        batchPanel.addView(batchSummary);
        batchDetail = label("", 13);
        batchDetail.setMaxLines(3);
        batchDetail.setEllipsize(TextUtils.TruncateAt.END);
        batchPanel.addView(batchDetail);
        batchMeter = new NotebookProgressLine(this, true);
        LinearLayout.LayoutParams meterSpace = new LinearLayout.LayoutParams(-1, dp(6));
        meterSpace.bottomMargin = dp(10);
        batchPanel.addView(batchMeter, meterSpace);
        LinearLayout batchActions = row();
        batchResult = button("View failures", this::showBatchFailures);
        batchActions.addView(batchResult, new LinearLayout.LayoutParams(-2, dp(40)));
        LinearLayout.LayoutParams savedSpace = new LinearLayout.LayoutParams(-2, dp(40));
        savedSpace.setMarginStart(dp(8));
        batchActions.addView(button("Saved websites", () -> startActivity(new Intent(this, NotebookWebsitesActivity.class))), savedSpace);
        batchPanel.addView(batchActions);
        batchPanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams panelSpace = new LinearLayout.LayoutParams(-1, -2);
        panelSpace.topMargin = dp(14);
        body.addView(batchPanel, panelSpace);

        inbox = column();
        inbox.addView(heading("Received on this tablet", 17));
        saveSelected = button("Save selected for offline reading", this::saveSelectedLinks);
        NotebookUi.action(saveSelected, NotebookIconDrawable.Icon.SAVE);
        LinearLayout.LayoutParams saveSpace = wideAction();
        saveSpace.bottomMargin = dp(8);
        inbox.addView(saveSelected, saveSpace);
        received = column();
        inbox.addView(received);
        body.addView(inbox);
        LinearLayout.LayoutParams folderAction = wideAction();
        folderAction.topMargin = dp(14);
        body.addView(button("Open received files in Files", this::openFolder), folderAction);
        FrameLayout centered = new FrameLayout(this);
        centered.addView(body, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(centered);
        scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            int width = Math.min(Math.max(1, r - l), dp(760));
            if (body.getLayoutParams().width != width) {
                body.getLayoutParams().width = width;
                body.requestLayout();
            }
        });
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout layers = new FrameLayout(this);
        batchBrowser = new FrameLayout(this) {
            @Override public boolean dispatchTouchEvent(MotionEvent event) { return false; }
        };
        batchBrowser.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        batchBrowser.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        layers.addView(batchBrowser, new FrameLayout.LayoutParams(-1, -1));
        layers.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(layers);
        root.requestFocus();
        refresh();
    }

    @Override protected boolean allowScreenCast() { return false; }
    @Override protected void onResume() { super.onResume(); ui.post(update); }
    @Override protected void onPause() { ui.removeCallbacks(update); super.onPause(); }
    @Override protected void onDestroy() {
        if (offlineBatch != null) offlineBatch.dispose();
        super.onDestroy();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString(LINK_DRAFT, link.getText().toString());
        state.putString(LINK_TITLE, linkTitle.getText().toString());
        super.onSaveInstanceState(state);
    }

    private void refresh() {
        NotebookShareService share = NotebookShareService.active();
        text(status, NotebookShareService.status());
        start.setVisibility(share == null ? View.VISIBLE : View.GONE);
        start.setAvailable(!NotebookShareService.starting());
        session.setVisibility(share == null ? View.GONE : View.VISIBLE);
        inbox.setVisibility(share == null ? View.GONE : View.VISIBLE);
        NotebookShareServer server = share == null ? null : share.server();
        if (selectionSession != server) {
            selectionSession = server;
            selection.clear();
        }
        if (share == null) {
            text(address, "");
            text(code, "");
            renderItems(null, Collections.emptyList(), Collections.emptyList());
            return;
        }
        text(address, server.address());
        text(code, "Pairing code  " + share.code());
        text(fileStatus, share.fileStatus());
        fileStatus.setVisibility(share.fileStatus().isEmpty() ? View.GONE : View.VISIBLE);
        choose.setAvailable(!share.staging() && pickerSession == null);
        renderItems(share, server.offered(), server.received());
    }

    private void renderItems(NotebookShareService share, List<NotebookShareServer.Item> outgoing,
                             List<NotebookShareServer.Item> incoming) {
        if (outgoing != shownOffered) {
            offered.removeAllViews();
            for (NotebookShareServer.Item item : outgoing) {
                offered.addView(itemRow(item, "Remove", () -> {
                    if (NotebookShareService.active() == share) { share.withdraw(item); refresh(); }
                }));
            }
            shownOffered = outgoing;
        }
        if (incoming != shownReceived) {
            received.removeAllViews();
            LinkedHashSet<Integer> available = new LinkedHashSet<>();
            for (NotebookShareServer.Item item : incoming) if (item.url != null) available.add(item.id);
            selection.retainAll(available);
            if (incoming.isEmpty()) received.addView(label("Files and links from the other browser appear here.", 14));
            for (NotebookShareServer.Item item : incoming) {
                LinearLayout entry = itemRow(item, item.url == null ? "Open file" : "Open link", () -> open(item));
                if (item.url != null) {
                    CheckBox checked = new CheckBox(this);
                    checked.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
                    checked.setContentDescription("Select link " + item.url);
                    checked.setChecked(selection.contains(item.id));
                    checked.setOnCheckedChangeListener((button, value) -> {
                        if (value) selection.add(item.id); else selection.remove(item.id);
                        updateSelection();
                    });
                    entry.addView(checked, 0, new LinearLayout.LayoutParams(dp(44), dp(44)));
                }
                received.addView(entry);
            }
            saveSelected.setVisibility(available.isEmpty() ? View.GONE : View.VISIBLE);
            shownReceived = incoming;
            updateSelection();
        }
    }

    private void updateSelection() {
        boolean idle = offlineBatch == null || !offlineBatch.running;
        saveSelected.setAvailable(idle && !selection.isEmpty());
        text(saveSelected, selection.isEmpty() ? "Save selected for offline reading"
            : "Save selected for offline reading (" + selection.size() + ")");
    }

    private void saveSelectedLinks() {
        if (selectionSession == null || offlineBatch != null && offlineBatch.running) return;
        if (NotebookBrowserData.clearing()) { toast("Wait for browser data clearing to finish."); return; }
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        for (NotebookShareServer.Item item : selectionSession.received()) {
            if (selection.contains(item.id) && NotebookBrowserAddress.isWebUrl(item.url)) urls.add(item.url);
        }
        if (urls.isEmpty()) return;
        offlineBatch = new NotebookOfflineBatch(this, batchBrowser, new ArrayList<>(urls), this::updateBatch);
        selection.clear();
        shownReceived = null;
        refresh();
        offlineBatch.start();
    }

    private void updateBatch() {
        NotebookOfflineBatch batch = offlineBatch;
        batchPanel.setVisibility(View.VISIBLE);
        stopBatch.setVisibility(batch.running && !batch.stopped ? View.VISIBLE : View.GONE);
        int failed = batch.failures.size();
        text(batchSummary, (batch.stopped ? "Stopped · " : "") + batch.saved + " saved of " + batch.total
            + (failed == 0 ? "" : " · " + failed + " failed")
            + (batch.partial == 0 ? "" : " · " + batch.partial + " with missing resources"));
        String detail = batch.detail();
        text(batchDetail, detail);
        batchDetail.setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
        batchMeter.setVisibility(batch.running ? View.VISIBLE : View.GONE);
        batchMeter.setProgress(batch.progress());
        batchResult.setVisibility(!batch.running && failed != 0 ? View.VISIBLE : View.GONE);
        updateSelection();
    }

    private void showBatchFailures() {
        if (offlineBatch == null || offlineBatch.failures.isEmpty()) return;
        StringBuilder details = new StringBuilder();
        offlineBatch.failures.forEach((url, error) -> {
            if (details.length() != 0) details.append("\n\n");
            details.append(url).append('\n').append(error);
        });
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
            .setTitle("Links that couldn’t be saved").setMessage(details).setPositiveButton("Done", null).create();
        NotebookUi.show(dialog);
    }

    private LinearLayout itemRow(NotebookShareServer.Item item, String action, Runnable run) {
        LinearLayout row = row();
        LinearLayout details = column();
        TextView name = label(item.url != null ? item.name : item.name + " · " + Formatter.formatShortFileSize(this, item.size), 14);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(name);
        if (item.url != null && !item.name.equals(item.url)) {
            name.setTypeface(null, Typeface.BOLD);
            name.setPadding(0, dp(5), dp(8), 0);
            TextView url = label(item.url, 12);
            url.setTextColor(Color.DKGRAY);
            url.setTextDirection(View.TEXT_DIRECTION_LTR);
            url.setSingleLine(true);
            url.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            url.setPadding(0, 0, dp(8), dp(6));
            details.addView(url);
        }
        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(button(action, run), new LinearLayout.LayoutParams(dp(88), dp(44)));
        return row;
    }

    private void chooseFiles() {
        NotebookShareService share = NotebookShareService.active();
        if (share == null || share.staging() || pickerSession != null) return;
        pickerSession = share.server();
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(picker, CHOOSE_FILES); }
        catch (ActivityNotFoundException unavailable) { pickerSession = null; toast("Android’s file picker is unavailable."); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != CHOOSE_FILES) return;
        NotebookShareServer selectedFor = pickerSession;
        pickerSession = null;
        if (result != RESULT_OK || data == null) return;
        NotebookShareService share = NotebookShareService.active();
        if (share == null || share.server() != selectedFor) { toast("The sharing session ended. Choose the files again."); return; }
        LinkedHashSet<Uri> uris = new LinkedHashSet<>();
        if (data.getData() != null) uris.add(data.getData());
        ClipData clip = data.getClipData();
        if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) {
            Uri uri = clip.getItemAt(i).getUri();
            if (uri != null) uris.add(uri);
        }
        if (uris.size() > NotebookShareServer.MAX_OFFERED) { toast("Choose up to 32 files at a time."); return; }
        share.stageFiles(new ArrayList<>(uris));
        refresh();
    }

    private void sendLink() {
        NotebookShareService share = NotebookShareService.active();
        if (share == null) return;
        try {
            share.server().offerLink(link.getText().toString(), linkTitle.getText().toString());
            link.setText("");
            linkTitle.setText("");
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(link.getWindowToken(), 0);
            link.clearFocus();
            linkTitle.clearFocus();
            refresh();
        } catch (IllegalArgumentException error) { link.setError(error.getMessage()); }
        catch (IOException error) { toast(error.getMessage()); }
    }

    private void copyAddress() {
        NotebookShareService share = NotebookShareService.active();
        if (share == null) return;
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Scriflow Wi-Fi Sharing", share.server().address()));
        toast("Sharing address copied.");
    }

    private void open(NotebookShareServer.Item item) {
        if (item.url != null) {
            startActivity(new Intent(this, NotebookBrowserActivity.class).putExtra(NotebookBrowserActivity.INITIAL_URL, item.url));
            overridePendingTransition(0, 0);
            return;
        }
        try {
            startActivity(NotebookFileStorage.downloadIntent(this, Uri.parse(item.receivedUri), item.name, null));
        } catch (ActivityNotFoundException | SecurityException error) {
            toast("Could not open this file. Check Downloads in Files.");
        }
    }

    private void openFolder() {
        startActivity(new Intent(this, NotebookFilesActivity.class).putExtra(NotebookFilesActivity.SHOW_SHARED_DOWNLOADS, true));
        overridePendingTransition(0, 0);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private void text(TextView view, String value) { if (!value.contentEquals(view.getText())) view.setText(value); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams wideAction() { return new LinearLayout.LayoutParams(-1, dp(44)); }
    private LinearLayout column() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); return view; }
    private LinearLayout row() { LinearLayout view = new LinearLayout(this); view.setGravity(Gravity.CENTER_VERTICAL); return view; }
    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text); view.setTextSize(size); view.setTextColor(Color.BLACK); view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(0, dp(6), dp(8), dp(6));
        return view;
    }
    private TextView heading(String text, int size) {
        TextView view = label(text, size);
        view.setTypeface(null, Typeface.BOLD);
        return view;
    }
    private NotebookButton button(String text, Runnable action) {
        NotebookButton button = new NotebookButton(this);
        button.setText(text);
        button.setTextSize(14);
        NotebookUi.action(button, null);
        button.setOnClickListener(view -> action.run());
        return button;
    }
}
