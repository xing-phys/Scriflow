package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.Locale;

/** User-defined, device-local expansions used in either keyboard language. */
final class NotebookKeyboardShortcuts {
    private static final int MAX_EXPANSION = 2048;

    private NotebookKeyboardShortcuts() { }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("keyboard-shortcuts", Context.MODE_PRIVATE);
    }

    static String expansion(SharedPreferences prefs, String typed) {
        return prefs.getString(typed.toLowerCase(Locale.ROOT), null);
    }

    static void show(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        SharedPreferences prefs = preferences(activity);
        String[] triggers = prefs.getAll().keySet().stream().sorted().toArray(String[]::new);
        AlertDialog.Builder list = new AlertDialog.Builder(activity)
            .setTitle("Text shortcuts")
            .setPositiveButton("Add shortcut", (dialog, which) -> edit(activity, prefs, null))
            .setNegativeButton("Close", null);
        if (triggers.length == 0) list.setMessage("Save a short trigger for text you type often.");
        else list.setItems(triggers, (dialog, which) -> edit(activity, prefs, triggers[which]));
        showPrivate(list.create());
    }

    private static void edit(Activity activity, SharedPreferences prefs, String original) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int margin = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(margin, 0, margin, 0);

        NotebookEditText trigger = new NotebookEditText(activity);
        trigger.setSingleLine(true);
        trigger.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        trigger.setHint("Trigger (1–24 letters)");
        trigger.setContentDescription("Shortcut trigger");
        if (original != null) trigger.setText(original);
        form.addView(trigger);

        NotebookEditText text = new NotebookEditText(activity);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setHint("Text to insert");
        text.setContentDescription("Shortcut expansion");
        text.setMinLines(2);
        text.setMaxLines(6);
        text.setGravity(Gravity.TOP | Gravity.START);
        if (original != null) text.setText(prefs.getString(original, ""));
        form.addView(text);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity).setView(scroll)
            .setTitle(original == null ? "Add text shortcut" : "Edit text shortcut")
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null);
        if (original != null)
            builder.setNeutralButton("Delete", (dialog, which) -> prefs.edit().remove(original).apply());
        AlertDialog dialog = builder.create();
        dialog.setOnDismissListener(closed -> show(activity));
        showPrivate(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String key = trigger.getText().toString().trim().toLowerCase(Locale.ROOT);
            String value = text.getText().toString();
            if (!key.matches("[a-z]{1,24}")) {
                trigger.setError("Enter 1–24 English letters");
            } else if (!key.equals(original) && prefs.contains(key)) {
                trigger.setError("This trigger is already in use");
            } else if (value.trim().isEmpty() || value.length() > MAX_EXPANSION) {
                text.setError("Enter text up to 2,048 characters");
            } else {
                SharedPreferences.Editor changes = prefs.edit();
                if (original != null && !original.equals(key)) changes.remove(original);
                changes.putString(key, value).apply();
                dialog.dismiss();
            }
        });
    }

    private static void showPrivate(AlertDialog dialog) {
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        NotebookUi.show(dialog);
    }
}
