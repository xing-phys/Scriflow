package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.eink.inkprobe.notebook.NotebookPage.Template;

final class NotebookPaperPicker {
    static AlertDialog create(Context context, Template current, Consumer<Template> apply) {
        float density = context.getResources().getDisplayMetrics().density;
        int inset = Math.round(24 * density), row = Math.round(42 * density);
        LinearLayout choices = new LinearLayout(context);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPaddingRelative(inset, 0, inset, 0);
        RadioGroup patterns = new RadioGroup(context);
        patterns.setOrientation(RadioGroup.VERTICAL);
        Map<Integer, Template> patternButtons = new HashMap<>();
        for (Template template : Template.values()) {
            if (template.pattern != template) continue;
            RadioButton button = radio(context, template.label);
            patternButtons.put(button.getId(), template);
            patterns.addView(button, new RadioGroup.LayoutParams(-1, row));
            if (template == current.pattern) patterns.check(button.getId());
        }
        choices.addView(patterns);

        TextView colorLabel = new TextView(context);
        colorLabel.setText("Line color");
        colorLabel.setTextColor(Color.BLACK);
        colorLabel.setPaddingRelative(0, Math.round(8 * density), 0, 0);
        choices.addView(colorLabel);
        RadioGroup colors = new RadioGroup(context);
        colors.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton gray = radio(context, "Gray"), red = radio(context, "Light red");
        colors.addView(gray, new RadioGroup.LayoutParams(-2, row));
        colors.addView(red, new RadioGroup.LayoutParams(-2, row));
        colors.check(current.lightRed ? red.getId() : gray.getId());
        choices.addView(colors);
        Runnable enableColor = () -> {
            boolean enabled = patternButtons.get(patterns.getCheckedRadioButtonId()) != Template.BLANK;
            gray.setEnabled(enabled);
            red.setEnabled(enabled);
        };
        patterns.setOnCheckedChangeListener((group, id) -> enableColor.run());
        enableColor.run();

        ScrollView scroll = new ScrollView(context);
        scroll.addView(choices);
        return new AlertDialog.Builder(context).setTitle("Page background").setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Apply", (dialog, which) -> {
                Template pattern = patternButtons.get(patterns.getCheckedRadioButtonId());
                apply.accept(pattern.withLineColor(colors.getCheckedRadioButtonId() == red.getId()));
            }).create();
    }

    private static RadioButton radio(Context context, String label) {
        RadioButton button = new RadioButton(context);
        button.setId(View.generateViewId());
        button.setText(label);
        button.setTextColor(Color.BLACK);
        button.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
        return button;
    }

    private NotebookPaperPicker() { }
}
