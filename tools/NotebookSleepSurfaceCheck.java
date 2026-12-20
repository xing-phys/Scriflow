package org.eink.inkprobe.notebook;

import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.test.mock.MockContentProvider;
import android.test.mock.MockContentResolver;
import android.view.Display;
import android.view.PixelCopy;
import android.view.SurfaceControlViewHost;
import android.view.WindowManager;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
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

    public static void main(String[] args) throws Exception {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            error.printStackTrace(System.err);
            System.exit(1);
        });
        Looper.prepareMainLooper();
        new NotebookSleepSurfaceCheck().run(args[0].equals("live"));
        Looper.loop();
    }

    private void run(boolean live) throws Exception {
        this.live = live;
        Context shell = shellContext();
        Display display = shell.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Context context = shell.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        Context resources = clockResources(context);
        if (live) {
            power = context.getSystemService(PowerManager.class);
            require(!power.isInteractive(), "Put the disposable emulator to sleep before --live");
            PendingIntent minute = PendingIntent.getBroadcast(context, 47,
                new Intent("org.eink.inkprobe.test.CLOCK").setPackage(context.getPackageName())
                    .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY), PendingIntent.FLAG_IMMUTABLE);
            wakeups = new NotebookSleepWakeups(context, minute, this::onAlarm,
                () -> { throw new AssertionError("No direct alarm by the backup deadline"); });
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
                ticker.refresh(System.currentTimeMillis(), false);
                capture();
            } else simulate();
        }, live && untilMinute < 7000 ? untilMinute + 500 : 500);
        main.postDelayed(() -> { throw new AssertionError("Clock stalled"); }, live ? 200000 : 15000);
    }

    private void onAlarm() {
        require(!power.isInteractive(), "Emulator woke up");
        ticker.refresh(System.currentTimeMillis(), true);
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
            try (FileOutputStream out = new FileOutputStream("frame-" + index + ".png")) {
                frame.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (IOException error) { throw new AssertionError(error); }
            System.out.println(view.lastTime + " frame " + index);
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
            if (++index == (live ? 4 : MINUTES.length)) {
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
                System.exit(0);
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

    // app_process has no Application. Bootstrap the shell's own context and fonts
    // on this test image. No test hooks or framework reflection in the sleep service.
    private static Context shellContext() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object thread = at.getMethod("systemMain").invoke(null);
        Context system = (Context) at.getMethod("getSystemContext").invoke(thread);
        Class<?> compat = Class.forName("android.content.res.CompatibilityInfo");
        Object pkg = at.getMethod("getPackageInfoNoCheck", ApplicationInfo.class, compat)
            .invoke(thread, system.getPackageManager().getApplicationInfo("com.android.shell", 0),
                    compat.getField("DEFAULT_COMPATIBILITY_INFO").get(null));
        Method create = Class.forName("android.app.ContextImpl")
            .getDeclaredMethod("createAppContext", at, Class.forName("android.app.LoadedApk"));
        create.setAccessible(true);
        Typeface.class.getDeclaredMethod("loadPreinstalledSystemFontMap").invoke(null);
        return (Context) create.invoke(null, thread, pkg);
    }

    // Use packaged artwork and fonts with default preferences and a 24-hour clock.
    private static Context clockResources(Context context) throws Exception {
        Resources app = context.createPackageContext("org.eink.inkprobe", 0).getResources();
        MockContentResolver resolver = new MockContentResolver(context);
        resolver.addProvider("settings", new MockContentProvider(context) {
            @Override public Bundle call(String method, String arg, Bundle extras) {
                Bundle reply = new Bundle();
                reply.putString("value", "time_12_24".equals(arg) ? "24" : null);
                return reply;
            }
        });
        return new ContextWrapper(context) {
            @Override public ContentResolver getContentResolver() { return resolver; }
            @Override public Resources getResources() { return app; }
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return (SharedPreferences) Proxy.newProxyInstance(getClassLoader(),
                    new Class[]{SharedPreferences.class}, (p, m, a) -> a[1]);
            }
        };
    }
}
