package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.Display;
import android.view.PixelCopy;
import android.view.SurfaceControlViewHost;
import dalvik.system.PathClassLoader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;

/** PixelCopy of the release SurfaceView on an isolated API 34 emulator display host. */
public final class NotebookSleepSurfaceCheck {
    private static final int WIDTH = 1404, HEIGHT = 1872;
    private static final int[] MINUTES = { -2, -1, 0, 1, 11, 12, 13, 14, 15, 16 };
    private final Handler main = new Handler(Looper.getMainLooper());
    private SurfaceControlViewHost host;
    private NotebookSleepView view;
    private NotebookSleepWakeups wakeups;
    private NotebookSleepTicker ticker;
    private PowerManager power;
    private Bitmap previous;
    private int index;
    private long simulatedTime;
    private boolean live;
    private long lastMinute;
    private File output;
    private static final String TAG = "ScriflowClockCheck";
    private static final String ACTION = "org.scriflow.clockcheck.MINUTE";
    private static final int LIVE_FRAMES = 6;

    // Run as an ordinary app. The shell UID is exempt from idle alarm quotas.
    // Load the check and the installed APK in one class loader for package access.
    public static final class Host extends Activity {
        @Override protected void onCreate(Bundle saved) {
            super.onCreate(saved);
            Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
                Log.e(TAG, "FAIL", error);
                System.exit(1);
            });
            try {
                Context apk = createPackageContext("org.eink.inkprobe", 0);
                String path = getPackageCodePath() + File.pathSeparator + apk.getPackageCodePath();
                ClassLoader loader = new PathClassLoader(path, getClassLoader().getParent());
                loader.loadClass(NotebookSleepSurfaceCheck.class.getName())
                    .getMethod("start", Activity.class, Resources.class).invoke(null, this, apk.getResources());
            } catch (Exception error) { throw new AssertionError(error); }
        }
    }

    public static void start(Activity context, Resources app) {
        new NotebookSleepSurfaceCheck().run(context, app);
    }

    private void run(Activity context, Resources app) {
        live = context.getIntent().getBooleanExtra("live", false);
        Display display = context.getDisplay();
        output = context.getFilesDir();
        Context resources = new ContextWrapper(context) {
            @Override public Resources getResources() { return app; }
        };
        if (live) {
            power = context.getSystemService(PowerManager.class);
            require(android.os.Process.myUid() >= 10000, "Need an ordinary app UID");
            require(power.isIgnoringBatteryOptimizations(context.getPackageName()), "Missing battery exception");
            PendingIntent minute = PendingIntent.getBroadcast(context, 47,
                new Intent(ACTION).setPackage(context.getPackageName())
                    .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY | Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE);
            wakeups = new NotebookSleepWakeups(context, minute, this::onAlarm,
                () -> { throw new AssertionError("No alarm by the backup deadline"); });
            // Deliberately ignore TIME_TICK and idle transitions. The very first
            // alarm has to survive entry into deep idle on its own.
            context.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) { wakeups.onBroadcast(); }
            }, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
            view = new NotebookSleepView(resources, display.getRotation(), wakeups::prepareFrame);
            ticker = new NotebookSleepTicker(view::update, wakeups::schedule, wakeups::cancelMinute);
        } else {
            view = new NotebookSleepView(resources, display.getRotation());
        }
        host = new SurfaceControlViewHost(context, display, new Binder());
        host.setView(view, WIDTH, HEIGHT);
        // Leave room for Android's minimum alarm lead time on the first tick.
        long untilMinute = 60000 - System.currentTimeMillis() % 60000;
        main.postDelayed(() -> {
            require(view.frames > 0, "Missing initial frame");
            if (live) {
                long now = System.currentTimeMillis();
                lastMinute = now / 60000;
                ticker.refresh(now, false);
                capture();
            } else simulate();
        }, live && untilMinute < 12000 ? untilMinute + 500 : 500);
        main.postDelayed(() -> { throw new AssertionError("Clock stalled"); }, live ? LIVE_FRAMES * 60000L : 15000);
    }

    private void onAlarm() {
        require(!power.isInteractive(), "Emulator woke up");
        require(power.isDeviceIdleMode(), "Emulator left deep idle");
        long now = System.currentTimeMillis();
        require(now / 60000 == ++lastMinute, "Missed or repeated a minute");
        ticker.refresh(now, true);
        capture();
    }

    private void simulate() {
        long midnight = LocalDate.of(2026, 2, 17).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        simulatedTime = midnight + MINUTES[index] * 60000L;
        int before = view.frames;
        if (index == 4) {
            view.setPaused(true);
            view.update(simulatedTime);
            require(view.frames == before, "Posted while suspended");
            view.setPaused(false);
        }
        view.update(simulatedTime);
        view.update(simulatedTime + 100);
        require(view.frames == before + 1, "Missing or duplicated clock frame");
        capture();
    }

    private void capture() {
        require(view.failures == 0, "Surface post failed");
        Bitmap frame = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        PixelCopy.request(view, frame, result -> {
            require(result == PixelCopy.SUCCESS, "PixelCopy failed " + result);
            try (FileOutputStream out = new FileOutputStream(new File(output, "frame-" + index + ".png"))) {
                frame.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (IOException error) { throw new AssertionError(error); }
            Log.i(TAG, view.lastTime + " frame " + index);
            if (previous != null) {
                require(changed(frame, 80, 530), "Clock hands frozen");
                require(changed(frame, 550, 700), "Digits frozen");
                if (!live) {
                    require(changed(frame, 700, 920) == (index == 2), "Incorrect date or lunar caption");
                    require(changed(frame, 990, 1640) == (index == 2), "Incorrect calendar rollover");
                }
                previous.recycle();
            }
            previous = frame;
            if (++index == (live ? LIVE_FRAMES : MINUTES.length)) {
                if (live) {
                    ticker.stop();
                    wakeups.releaseCpu();
                } else {
                    int before = view.frames;
                    view.setPaused(true);
                    view.setPaused(false);
                    view.update(simulatedTime);
                    require(view.frames == before + 1, "No same-minute repaint after resume");
                }
                host.release();
                Log.i(TAG, "PASS " + index);
                return;
            }
            if (!live) simulate();
        }, main);
    }

    private boolean changed(Bitmap frame, int top, int bottom) {
        int[] a = new int[WIDTH], b = new int[WIDTH];
        int pixels = 0;
        for (int row = top; row < bottom; row++) {
            previous.getPixels(a, 0, WIDTH, 0, row, WIDTH, 1);
            frame.getPixels(b, 0, WIDTH, 0, row, WIDTH, 1);
            for (int x = 0; x < WIDTH; x++) if (a[x] != b[x] && ++pixels > 100) return true;
        }
        return false;
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }
}
