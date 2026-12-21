package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_DATE_CHANGED);
        ContextCompat.registerReceiver(this, timeChanged, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        refresh();
    }

    @Override protected void onPause() {
        main.removeCallbacks(minute);
        unregisterReceiver(timeChanged);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onPause();
    }

    private void refresh() {
        main.removeCallbacks(minute);
        long now = System.currentTimeMillis();
        main.postDelayed(minute, NotebookDeskClock.untilNextMinute(now));
        clock.update(now);
    }
}
