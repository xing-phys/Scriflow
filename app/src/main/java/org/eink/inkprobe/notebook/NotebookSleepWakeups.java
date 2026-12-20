package org.eink.inkprobe.notebook;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

/** Main-thread alarm and short CPU holds for the visible sleep window only. */
final class NotebookSleepWakeups {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AlarmManager alarms;
    private final PendingIntent minute;
    private final Runnable delivered, awakeTick;
    private final PowerManager.WakeLock rendering;
    private final Runnable release = this::releaseCpu;
    private boolean broadcastArmed;

    NotebookSleepWakeups(Context context, PendingIntent minute, Runnable delivered, Runnable awakeTick) {
        this.minute = minute;
        this.delivered = delivered;
        this.awakeTick = awakeTick;
        alarms = context.getSystemService(AlarmManager.class);
        PowerManager power = context.getSystemService(PowerManager.class);
        rendering = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Scriflow:SleepClock");
        rendering.setReferenceCounted(false);
    }

    void cancelMinute() {
        main.removeCallbacks(awakeTick);
        if (broadcastArmed) alarms.cancel(minute);
        broadcastArmed = false;
    }

    void onBroadcast() {
        if (!broadcastArmed) return;
        broadcastArmed = false;
        delivered.run();
    }

    void schedule(long at) {
        cancelMinute();
        // A Handler cannot wake the device. This only covers a delayed or lost
        // alarm when the CPU is already running.
        main.postDelayed(awakeTick, Math.max(0, at - System.currentTimeMillis()) + 1000);
        // Idle can begin after we arm the alarm, before another callback reaches
        // this process. Use an idle-capable PendingIntent from the first minute.
        // Android 10 still limits the frequency without the user's battery exception.
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, minute);
        } catch (SecurityException denied) {
            Log.w("ScriflowSleep", "Exact clock alarm unavailable, using inexact delivery", denied);
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, minute);
        }
        broadcastArmed = true;
    }

    void prepareFrame() {
        // Leave time for composition after the buffer is queued. Never request
        // a screen wakeup or keep the CPU running between minutes.
        main.removeCallbacks(release);
        rendering.acquire(1500);
        main.postDelayed(release, 350);
    }

    void releaseCpu() {
        main.removeCallbacks(release);
        if (rendering.isHeld()) rendering.release();
    }
}
