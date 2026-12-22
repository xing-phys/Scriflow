package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Accept a web address only. Never forward caller flags, extras, clip data or URI grants. */
public final class NotebookWebLinkActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent incoming = getIntent();
        if (state == null && Intent.ACTION_VIEW.equals(incoming.getAction()))
            open(this, incoming.getDataString());
        finish();
    }

    static void open(Activity host, String url) {
        if (!NotebookBrowserAddress.isWebUrl(url)) {
            Toast.makeText(host, "Invalid web address", Toast.LENGTH_SHORT).show();
            return;
        }
        host.startActivity(new Intent(host, NotebookBrowserActivity.class)
            .putExtra(NotebookBrowserActivity.INITIAL_URL, NotebookBrowserAddress.normalize(url)));
    }

    /** Explicit external browsing and authorization must not resolve back to this app. */
    static void outside(Activity host, Intent view) {
        ComponentName self = new ComponentName(host, NotebookWebLinkActivity.class);
        host.startActivity(Intent.createChooser(view, "Open in another browser")
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new ComponentName[]{self}));
    }
}
