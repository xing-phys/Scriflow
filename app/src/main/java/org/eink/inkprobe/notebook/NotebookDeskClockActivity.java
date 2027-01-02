package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import androidx.core.content.ContextCompat;

/** A foreground clock. Opening it pauses Home and its seconds timer. */
public final class NotebookDeskClockActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable minute = this::refresh;
    private NotebookDeskClockView clock;
    private boolean monitoringPower;
    private final BroadcastReceiver powerChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (monitoringPower) applyPower(intent);
        }
    };
    private final BroadcastReceiver timeChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setWindowAnimations(0);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN);
        clock = new NotebookDeskClockView(this);
        clock.setOnClickListener(v -> finish());
        setContentView(clock);
    }

    @Override protected void onResume() {
        super.onResume();
        monitoringPower = !NotebookSettings.keepDeskClockOnBattery(this);
        if (monitoringPower) {
            // The sticky broadcast covers both initial power and unplugging during a session.
            Intent battery = ContextCompat.registerReceiver(this, powerChanged,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED);
            applyPower(battery);
        } else {
            setKeepAwake(true);
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_DATE_CHANGED);
        ContextCompat.registerReceiver(this, timeChanged, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        refresh();
    }

    @Override protected void onPause() {
        main.removeCallbacks(minute);
        unregisterReceiver(timeChanged);
        if (monitoringPower) {
            monitoringPower = false;
            unregisterReceiver(powerChanged);
        }
        setKeepAwake(false);
        super.onPause();
    }

    private void applyPower(Intent battery) {
        setKeepAwake(battery != null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) > 0);
    }

    private void setKeepAwake(boolean keep) {
        int flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if (((getWindow().getAttributes().flags & flag) != 0) == keep) return;
        if (keep) getWindow().addFlags(flag);
        else getWindow().clearFlags(flag);
    }

    private void refresh() {
        main.removeCallbacks(minute);
        long now = System.currentTimeMillis();
        main.postDelayed(minute, NotebookDeskClock.untilNextMinute(now));
        clock.update(now);
    }
}
