package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.Locale;
import java.util.function.IntConsumer;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;

/** Size belongs to a window. Reading preferences apply to every browser page. */
final class NotebookBrowserDisplay {
    private static final int[] SIZES = {50, 65, 80, 90, 100, 110, 125, 150};
    static final String CONTRAST = "contrast";
    private static final int NORMAL = 16;
    static String sizeKey(boolean companion) { return companion ? "windowScale" : "pageScale"; }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("browser-ui", Context.MODE_PRIVATE);
    }
    static int size(Context context, boolean companion) {
        return preferences(context).getInt(sizeKey(companion), companion ? 80 : 100);
    }
    static float contrast(SharedPreferences prefs) {
        return factor(prefs.getInt(CONTRAST, NORMAL));
    }
    static float factor(int step) {
        return (Math.max(0, Math.min(56, step)) + 4) / 20f;
    }
    static float[] matrix(float factor) {
        // Match PDF gamma at mid-gray and white in one hardware color matrix.
        // Darker grays clip to black as contrast increases.
        float gain = (float)(2 * (1 - Math.pow(.5, factor)));
        float bias = 255 * (1 - gain);
        return new float[]{gain,0,0,0,bias, 0,gain,0,0,bias, 0,0,gain,0,bias, 0,0,0,1,0};
    }
    private static String contrastLabel(float factor) {
        return String.format(Locale.ROOT, "Contrast · %.2f×", factor);
    }

    static AlertDialog dialog(NotebookActivity host, boolean companion, int current, IntConsumer apply) {
        SharedPreferences prefs = preferences(host);
        LinearLayout content = column(host);
        int inset = dp(host, 16);
        content.setPadding(inset, dp(host, 8), inset, dp(host, 8));
        ScrollView scroll = new ScrollView(host);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle("Browser display")
            .setView(scroll).create();
        dialog.setCanceledOnTouchOutside(true);

        content.addView(label(host, "Content size", 14));
        NotebookButton[] choices=new NotebookButton[SIZES.length];
        for (int i = 0; i < SIZES.length; i += 4) {
            LinearLayout sizes = row(host);
            for (int n = i; n < i + 4; n++) {
                int percent = SIZES[n];
                NotebookButton choice = button(host, percent + "%", () -> {
                    prefs.edit().putInt(sizeKey(companion), percent).apply();
                    apply.accept(percent);
                    for(int k=0;k<SIZES.length;k++)NotebookUi.choice(choices[k],SIZES[k]==percent);
                });
                choices[n]=choice;
                NotebookUi.choice(choice, current == percent);
                choice.setPadding(0, 0, 0, 0);
                sizes.addView(choice, new LinearLayout.LayoutParams(0, dp(host, 44), 1));
            }
            content.addView(sizes);
        }
        space(content, dp(host, 12));
        LinearLayout heading = row(host);
        SeekBar slider = new SeekBar(host);
        slider.setMax(56);
        slider.setProgress(prefs.getInt(CONTRAST, NORMAL));
        slider.setContentDescription("Browser contrast");
        NotebookUi.styleSlider(slider);
        TextView value = label(host, contrastLabel(contrast(prefs)), 14);
        heading.addView(value, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(button(host, "Reset contrast", () -> slider.setProgress(NORMAL)),
            new LinearLayout.LayoutParams(-2, dp(host, 38)));
        content.addView(heading);
        content.addView(slider, new LinearLayout.LayoutParams(-1, dp(host, 44)));
        content.addView(label(host, "Higher contrast darkens text and images in all browser windows.", 12));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) { }
            public void onProgressChanged(SeekBar bar, int step, boolean user) {
                value.setText(contrastLabel(factor(step)));
                prefs.edit().putInt(CONTRAST, step).apply();
            }
        });
        NotebookBrowserFont.controls(host, dialog, content);
        return dialog;
    }
    private NotebookBrowserDisplay() { }
}
