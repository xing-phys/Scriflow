package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.eink.inkprobe.R;

/** Only opened from the MatePad Paper lock screen preference. */
final class NotebookSleepSettings extends AlertDialog {
    private final Activity owner;
    private final TextView status, report;
    private final NotebookButton battery;

    NotebookSleepSettings(Activity owner) {
        super(owner);
        this.owner = owner;
        setTitle(R.string.sleep_clock_title);
        ScrollView scroll = new ScrollView(owner);
        LinearLayout body = new LinearLayout(owner);
        body.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(20 * owner.getResources().getDisplayMetrics().density);
        body.setPadding(inset, 0, inset, 0);
        scroll.addView(body);
        setView(scroll);
        paragraph(body, inset).setText(R.string.sleep_clock_setup);
        status = paragraph(body, inset);
        battery = new NotebookButton(owner);
        NotebookUi.action(battery, null);
        battery.setGravity(Gravity.CENTER);
        battery.setTextSize(14);
        battery.setMinHeight(2 * inset);
        battery.setOnClickListener(v -> openBatterySettings());
        body.addView(battery);
        report = paragraph(body, inset);
        setButton(BUTTON_POSITIVE, owner.getString(R.string.sleep_clock_accessibility), (dialog, which) -> {
            if (!open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                Toast.makeText(owner, R.string.sleep_clock_setup, Toast.LENGTH_LONG).show();
        });
        setButton(BUTTON_NEUTRAL, owner.getString(R.string.sleep_clock_preview), (dialog, which) -> preview());
        setButton(BUTTON_NEGATIVE, owner.getString(android.R.string.cancel), (OnClickListener) null);
        refresh();
    }

    private TextView paragraph(LinearLayout body, int inset) {
        TextView label = new TextView(owner);
        label.setTextColor(Color.BLACK);
        label.setTextSize(14);
        label.setPadding(0, inset / 2, 0, inset / 2);
        body.addView(label);
        return label;
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        // Android's battery settings may return without an activity result.
        if (focused) refresh();
    }

    private boolean exempt() {
        return owner.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(owner.getPackageName());
    }

    private void refresh() {
        boolean allowed = exempt();
        status.setText(allowed ? R.string.sleep_clock_allowed : R.string.sleep_clock_limited);
        battery.setText(allowed ? R.string.sleep_clock_battery : R.string.sleep_clock_allow);
        report.setText(NotebookSleepService.lastSleep(owner));
    }

    private void openBatterySettings() {
        Uri app = Uri.fromParts("package", owner.getPackageName(), null);
        boolean allowed = exempt();
        if (!allowed && open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app))) return;
        if (!open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app));
        if (!allowed) Toast.makeText(owner, R.string.sleep_clock_manual, Toast.LENGTH_LONG).show();
    }

    private boolean open(Intent intent) {
        try { owner.startActivity(intent); return true; }
        catch (ActivityNotFoundException | SecurityException unavailable) { return false; }
    }

    private void preview() {
        Dialog preview = new Dialog(owner, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen);
        NotebookSleepView sample = new NotebookSleepView(owner, owner.getWindowManager().getDefaultDisplay().getRotation());
        sample.setContentDescription(owner.getString(R.string.sleep_clock_dismiss));
        sample.setOnClickListener(view -> preview.dismiss());
        sample.startPreview(preview);
        preview.setContentView(sample);
        preview.show();
    }
}
