package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The chat chooser used by the Bookshelf and by the desktop shortcut. */
final class NotebookAiLaunchMenu {
    private final Activity host;
    private AlertDialog chooser;
    private NotebookAiHistoryDialog history;

    NotebookAiLaunchMenu(Activity host) { this.host = host; }

    void show(View anchor, BooleanSupplier available, Consumer<Intent> open) {
        if (!available.getAsBoolean() || chooser != null || history != null) return;
        chooser = new AlertDialog.Builder(host).setTitle("AI chat")
            .setItems(new String[]{"New chat", "Open chat history", NotebookDeepSeekActivity.LABEL}, (dialog, which) -> {
                if (!available.getAsBoolean()) return;
                if (which == 0) open.accept(new Intent(host, NotebookAiActivity.class).putExtra("aiLaunch", "new"));
                else if (which == 2) NotebookDeepSeekActivity.choose(host);
                else showHistory(anchor, available, open);
            }).setNegativeButton(android.R.string.cancel, null).create();
        chooser.setOnDismissListener(dialog -> { if (chooser == dialog) chooser = null; });
        NotebookUi.show(chooser);
    }

    private void showHistory(View anchor, BooleanSupplier available, Consumer<Intent> open) {
        history = new NotebookAiHistoryDialog(host, anchor, NotebookAiSettings.publicConfigs(host),
            new NotebookAiHistoryDialog.Listener() {
                public void open(NotebookAiConfig config, String id, boolean rebind) {
                    if (!available.getAsBoolean()) return;
                    open.accept(new Intent(host, NotebookAiActivity.class)
                        .putExtra("aiLaunch", "selected").putExtra("aiSession", id).putExtra("aiRebind", rebind)
                        .putExtra("aiProvider", config.provider.name()).putExtra("aiProviderId", config.providerId)
                        .putExtra("aiBaseUrl", config.baseUrl).putExtra("aiModel", config.model));
                }
                public void deleted(String id) { }
                public void closed() { history = null; }
            });
        history.show();
    }

    void close() {
        if (chooser != null) {
            chooser.dismiss();
            chooser = null;
        }
        if (history != null) history.close();
    }
}
