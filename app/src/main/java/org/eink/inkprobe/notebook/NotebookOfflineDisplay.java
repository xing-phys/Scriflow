package org.eink.inkprobe.notebook;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/** Stable local URL for Gecko history. All disk work runs on the serial website worker. */
final class NotebookOfflineDisplay {
    private static final Map<File,Integer> readers = new HashMap<>();
    private static boolean cleaned;
    private final File source, file;
    final String url;
    private boolean retained;

    NotebookOfflineDisplay(Context context, String archive) {
        source = new File(Uri.parse(archive).getPath());
        // Each saved website has its own private ID directory.
        file = new File(context.getCacheDir(), "reading-" + source.getParentFile().getName() + ".html");
        url = Uri.fromFile(file).toString();
    }

    boolean prepare(Context app, String english, String chinese) throws IOException {
        File cache = file.getParentFile();
        if (!cleaned) {
            cleaned = true;
            File[] stale = cache.listFiles((dir, name) -> name.startsWith("reading-")
                && (name.endsWith(".html") || name.endsWith(".part")));
            if (stale != null) for (File old : stale) old.delete();
        }
        if (!retained) {
            retained = true;
            readers.merge(file, 1, Integer::sum);
        }
        File stage = File.createTempFile("reading-", ".part", cache);
        try {
            boolean original = "site".equals(english) && "site".equals(chinese);
            boolean applied = original;
            if (!original) {
                try {
                    NotebookMhtmlDisplay.writeHtml(source, stage, english, NotebookBrowserFont.selectedFile(app, english),
                        chinese, NotebookBrowserFont.selectedFile(app, chinese));
                    applied = true;
                } catch (IOException unavailable) {
                    // A changed or missing font must never prevent reading the archive.
                }
            }
            if (original || !applied) Files.copy(source.toPath(), stage.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.move(stage.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return applied;
        } finally {
            stage.delete();
        }
    }

    void close() {
        NotebookWebsiteTasks.run(() -> {
            if (retained && readers.merge(file, -1, Integer::sum) == 0) {
                readers.remove(file);
                file.delete();
            }
            retained = false;
            return null;
        }, (ignored, error) -> {});
    }
}
