package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import java.io.IOException;

/** Use Scriflow's registered Android browser without a chooser or external fallback. */
final class NotebookChatGptBrowser {
    private NotebookChatGptBrowser() { }
    static void open(Activity activity, String url) throws IOException {
        Intent intent = new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        intent.setClass(activity, NotebookWebLinkActivity.class);
        try { activity.startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException failure) {
            throw new IOException("Could not open Scriflow Browser for ChatGPT sign-in.");
        }
    }

    static void usage(Activity activity) {
        NotebookWebLinkActivity.open(activity, "https://chatgpt.com/settings/usage");
    }
}
