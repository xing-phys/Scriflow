package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import java.util.function.IntConsumer;

/** Separate remembered sizes for the full browser and new companion windows. */
final class NotebookBrowserSize {
    private static final int[] SIZES = {50, 65, 80, 90, 100, 110, 125, 150};
    private static String key(boolean companion) { return companion ? "windowScale" : "pageScale"; }

    static int read(Context context, boolean companion) {
        return context.getSharedPreferences("browser-ui", Context.MODE_PRIVATE)
            .getInt(key(companion), companion ? 80 : 100);
    }

    static void choose(Activity host, boolean companion, IntConsumer apply) {
        choose(host, companion, read(host, companion), apply);
    }

    static void choose(Activity host, boolean companion, int current, IntConsumer apply) {
        String[] labels = new String[SIZES.length];
        int selected = -1;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = SIZES[i] + "%";
            if (current == SIZES[i]) selected = i;
        }
        NotebookUi.show(new AlertDialog.Builder(host).setTitle("Browser content size")
            .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                int size = SIZES[index];
                host.getSharedPreferences("browser-ui", Context.MODE_PRIVATE).edit()
                    .putInt(key(companion), size).apply();
                apply.accept(size);
                dialog.dismiss();
            }).setNegativeButton("Cancel", null).create());
    }
}
