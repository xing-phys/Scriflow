package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Issues the reorder from inside the workspace task, as Android 10 requires. */
public final class NotebookDesktopToolLaunchActivity extends Activity {
    private static final String TOOL = "tool";

    static Intent prepare(Context context, Intent tool) {
        Intent launch = new Intent(context, NotebookDesktopToolLaunchActivity.class).putExtra(TOOL, tool)
            .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (NotebookSettings.hideFromRecents(context)) launch.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        return launch;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Intent tool = getIntent().getParcelableExtra(TOOL);
        if (tool != null) startActivity(tool);
        finish();
        overridePendingTransition(0, 0);
    }
}
