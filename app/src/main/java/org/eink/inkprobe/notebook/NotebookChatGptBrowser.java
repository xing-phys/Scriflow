package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import java.io.IOException;

/** Keep authorization outside the app. Account usage is an ordinary website. */
final class NotebookChatGptBrowser {
    private NotebookChatGptBrowser() { }
    static void open(Activity activity, String url) throws IOException {
        Intent intent = new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        // Request a Custom Tab on supporting browsers. Other browsers handle a normal VIEW.
        Bundle options = new Bundle();
        options.putBinder("android.support.customtabs.extra.SESSION",null);
        intent.putExtras(options);
        try { NotebookWebLinkActivity.outside(activity, intent); }
        catch (ActivityNotFoundException | SecurityException failure) {
            throw new IOException("Install or enable a system browser to open ChatGPT.");
        }
    }

    static void usage(Activity activity) {
        NotebookWebLinkActivity.open(activity, "https://chatgpt.com/settings/usage");
    }
}
