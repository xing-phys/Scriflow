package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.function.Consumer;
import org.eink.inkprobe.R;

/** Launcher editor whose actions sit above a floating e-ink keyboard. */
final class NotebookDesktopEditor {
    static void show(NotebookDesktopUi ui, int title, int hint, String initial, boolean multiline,
            View accessory, Consumer<String> save, Runnable delete) {
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(14));
        AlertDialog dialog = new AlertDialog.Builder(ui.context).setView(form).create();
        LinearLayout header = ui.row();
        header.addView(ui.title(title), new LinearLayout.LayoutParams(0, -2, 1));

        if (delete != null) {
            NotebookIconButton remove = ui.iconButton(NotebookIconDrawable.Icon.DELETE, R.string.desktop_delete_item, () -> {
                delete.run();
                dialog.dismiss();
            });
            header.addView(remove, new LinearLayout.LayoutParams(ui.dp(42), ui.dp(44)));
        }
        header.addView(ui.iconButton(NotebookIconDrawable.Icon.CLOSE, android.R.string.cancel, dialog::dismiss),
            new LinearLayout.LayoutParams(ui.dp(42), ui.dp(44)));

        EditText input = new EditText(ui.context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        input.setTextColor(Color.BLACK);
        if (hint != 0) input.setHint(hint);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(multiline ? 500 : 160)});
        input.setText(initial);
        input.setSelection(input.length());
        if (multiline) {
            input.setMinLines(3);
            input.setMaxLines(7);
            input.setGravity(Gravity.TOP | Gravity.START);
        } else input.setSingleLine(true);

        NotebookButton submit = ui.action(R.string.desktop_sticky_save, NotebookIconDrawable.Icon.CHECK, () -> {
            String value = input.getText().toString();
            if (!multiline && value.trim().isEmpty()) {
                input.setError(ui.context.getString(hint));
                return;
            }
            save.accept(multiline ? value : value.trim());
            dialog.dismiss();
        });
        header.addView(submit, new LinearLayout.LayoutParams(-2, ui.dp(44)));
        form.addView(header, new LinearLayout.LayoutParams(-1, -2));
        if (accessory != null) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, ui.dp(42));
            params.topMargin = ui.dp(6);
            form.addView(accessory, params);
        }
        form.addView(input, new LinearLayout.LayoutParams(-1, -2));

        input.requestFocus();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            WindowManager.LayoutParams position = window.getAttributes();
            position.y = ui.dp(32);
            window.setAttributes(position);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        NotebookUi.show(dialog);
    }

    private NotebookDesktopEditor() { }
}
