package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Typeface;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.OrientationEventListener;
import android.view.Display;
import android.view.WindowManager;
import android.view.Gravity;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.view.View;

/** Foreground-only sensor rotation shared by all production notebook screens. */
public abstract class NotebookDisplayActivity extends Activity implements NotebookDisplayState.Target {
    private static NotebookDisplayState sharedDisplay;
    private NotebookDisplayState displayState;
    private final Handler rotationHandler = new Handler(Looper.getMainLooper());
    private final NotebookSensorRotation rotation = new NotebookSensorRotation();
    private OrientationEventListener orientationSensor;
    private boolean displayResumed, naturalLandscape;
    private NotebookDeviceStatus headerStatus;
    private LinearLayout headerIsland;
    private final Runnable rotateWhenSettled = () -> {
        if (!displayResumed || NotebookSettings.orientation(this) != NotebookSettings.Orientation.SENSOR) return;
        int angle = rotation.ready(SystemClock.uptimeMillis());
        if (angle >= 0) shareFacing(NotebookSensorRotation.facing(angle, naturalLandscape));
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!(this instanceof NotebookDesktopActivity)) {
            NotebookUpdates.get(this); // Recover interrupted downloads when opening the tools.
            if ((getIntent().getFlags() & Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS) == 0
                    && isTaskRoot() && NotebookSettings.hideFromRecents(this))
                NotebookDesktopTasks.updateRecents(this, false);
        }
        Display display = getWindowManager().getDefaultDisplay();
        int displayRotation = display.getRotation();
        Point physicalSize = new Point(); display.getRealSize(physicalSize);
        // A background Activity's resource configuration may already reflect a requested
        // direction while the physical display still belongs to a different foreground UI.
        naturalLandscape = NotebookSensorRotation.naturalLandscape(displayRotation, physicalSize.x, physicalSize.y);
        if (sharedDisplay == null) {
            int angle = (360 - displayRotation * 90) % 360;
            sharedDisplay = new NotebookDisplayState(NotebookSettings.displayFacing(this,
                NotebookSensorRotation.facing(angle, naturalLandscape)));
        }
        displayState = sharedDisplay;
        orientationSensor = new OrientationEventListener(this, SensorManager.SENSOR_DELAY_NORMAL) {
            @Override public void onOrientationChanged(int angle) {
                if (!displayResumed) return;
                rotation.sample(angle, SystemClock.uptimeMillis());
                scheduleRotation();
            }
        };
        applyDisplayPreference();
        displayState.attach(this);
    }

    @Override protected void onResume() {
        super.onResume();
        displayState.attach(this);
        displayResumed = true; refreshDisplayOrientation();
        refreshScreenOn();
        if (headerStatus != null) headerStatus.start();
        NotebookCastController.resumed(this);
    }

    @Override protected void onPause() {
        NotebookCastController.paused(this);
        displayResumed = false;
        refreshScreenOn();
        if (headerStatus != null) headerStatus.stop();
        orientationSensor.disable(); rotationHandler.removeCallbacks(rotateWhenSettled); rotation.reset();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        NotebookCastController.focusChanged(this);
        if (focused && (this instanceof NotebookActivity || this instanceof NotebookLibraryActivity)) {
            NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
            if (service != null) service.workspaceFocused(this);
        }
    }

    protected boolean allowScreenCast() { return true; }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) clearOptionalImages();
    }
    @Override public void onLowMemory() { super.onLowMemory(); clearOptionalImages(); }

    private static void clearOptionalImages() {
        NotebookImages.clearCache();
        NotebookPdfBackgrounds.forgetVisible();
    }

    @Override protected void onDestroy() {
        if (displayState != null) displayState.detach(this);
        super.onDestroy();
    }

    protected final void refreshDisplayOrientation() {
        orientationSensor.disable(); rotationHandler.removeCallbacks(rotateWhenSettled); rotation.reset();
        applyDisplayPreference();
        if (displayResumed && NotebookSettings.orientation(this) == NotebookSettings.Orientation.SENSOR
                && orientationSensor.canDetectOrientation()) orientationSensor.enable();
    }

    protected final boolean canUseOrientationSensor() { return orientationSensor.canDetectOrientation(); }

    protected final NotebookDeviceStatus deviceStatusButton() {
        if (headerStatus == null) headerStatus = new NotebookDeviceStatus(this, () -> true);
        return headerStatus;
    }

    protected final LinearLayout deviceStatusIsland() {
        LinearLayout island = NotebookUi.statusIsland(this); headerIsland = island;
        int height = Math.round(24 * getResources().getDisplayMetrics().density);
        island.addView(deviceStatusButton(), new LinearLayout.LayoutParams(-2, height));
        return island;
    }

    private static final int DESKTOP_HEADER_HEIGHT = 50, DESKTOP_HEADER_TOP_INSET = 8;

    protected final void addWorkspaceHeader(LinearLayout root, View pageControls) {
        NotebookDesktopUi ui = new NotebookDesktopUi(this);
        LinearLayout header = desktopHeaderRow(ui);
        FrameLayout title = new FrameLayout(this);
        View artwork = NotebookDesktopArtwork.headerTitle(this);
        artwork.setOnClickListener(view -> NotebookDesktopTasks.returnHome(this));
        NotebookSystemShade.attach(artwork, NotebookSystemShade.Panel.NOTIFICATIONS);
        int referenceHeight = ui.dp(NotebookDesktopArtwork.HEADER_ART_HEIGHT);
        int wordmarkHeight = NotebookDesktopArtwork.wordmarkHeight(referenceHeight);
        int referenceTop = (ui.dp(DESKTOP_HEADER_HEIGHT) - header.getPaddingTop() - referenceHeight) / 2;
        FrameLayout.LayoutParams artworkParams = new FrameLayout.LayoutParams(-2, wordmarkHeight, Gravity.START | Gravity.TOP);
        // Keep the capital S at the same origin as the standalone Home mark.
        artworkParams.topMargin = referenceTop;
        title.addView(artwork, artworkParams);
        header.getLayoutParams().height = Math.max(header.getLayoutParams().height,
            header.getPaddingTop() + referenceTop + wordmarkHeight);
        header.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        header.addView(pageControls, new LinearLayout.LayoutParams(-2, -1));
        addDesktopStatus(header);
        root.addView(header);
    }

    protected final void addDesktopStatus(LinearLayout header) {
        header.addView(deviceStatusIsland(), new LinearLayout.LayoutParams(-2, new NotebookDesktopUi(this).dp(32)));
    }

    static TextView desktopTitle(Context context, CharSequence text) {
        TextView title = new TextView(context);
        title.setText(text);
        title.setTextColor(Color.BLACK);
        title.setTypeface(Typeface.create("serif", Typeface.BOLD));
        title.setTextSize(20);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setAccessibilityHeading(true);
        return title;
    }

    static LinearLayout desktopHeader(Context context, TextView title, Runnable openHome) {
        NotebookDesktopUi ui = new NotebookDesktopUi(context);
        LinearLayout header = desktopHeaderRow(ui);
        FrameLayout home = NotebookDesktopArtwork.homeMark(context, openHome);
        header.addView(home, new LinearLayout.LayoutParams(ui.dp(NotebookDesktopArtwork.HOME_WIDTH),
            ui.dp(NotebookDesktopArtwork.HEADER_ART_HEIGHT)));
        header.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        return header;
    }

    private static LinearLayout desktopHeaderRow(NotebookDesktopUi ui) {
        LinearLayout header = ui.row();
        header.setLayoutParams(new LinearLayout.LayoutParams(-1, ui.dp(DESKTOP_HEADER_HEIGHT)));
        header.setPaddingRelative(ui.dp(NotebookDesktopArtwork.HEADER_INSET), ui.dp(DESKTOP_HEADER_TOP_INSET), ui.dp(8), 0);
        return header;
    }

    @Override public void onBackPressed() {
        if (isTaskRoot() && NotebookDesktopTasks.fromHome(this)) {
            NotebookDesktopTasks.returnHome(this);
            finish();
        } else super.onBackPressed();
    }

    protected final void addScreenHeader(LinearLayout root, TextView title) {
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        int height = Math.round(36 * getResources().getDisplayMetrics().density);
        title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(title, new LinearLayout.LayoutParams(0, height, 1));
        header.addView(deviceStatusIsland(), new LinearLayout.LayoutParams(-2, Math.round(32 * getResources().getDisplayMetrics().density)));
        root.addView(header);
    }

    @Override public void setContentView(View view) {
        super.setContentView(headerIsland == null ? view : NotebookUi.pinStatus(view, headerIsland));
    }

    protected void openAppSettings() {
        if (this instanceof NotebookSettingsActivity) return;
        startActivity(new Intent(this, NotebookSettingsActivity.class)); overridePendingTransition(0, 0);
    }

    protected final void refreshScreenOn() {
        // A window hint only: never acquire a CPU wake lock or override cover/power-button sleep.
        if (displayResumed && NotebookSettings.keepScreenOn(this))
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    protected final void setWritingContact(boolean down) {
        setWritingContact(down, false);
    }

    protected final void setWritingContact(boolean down, boolean protect) {
        rotation.setWriting(down, SystemClock.uptimeMillis()); scheduleRotation();
        NotebookCastController.contact(this, down, protect);
    }

    protected final void castStylusNearby(boolean protectedToolNearby) {
        NotebookCastController.proximity(this, protectedToolNearby);
    }

    protected final void castPrepareTool() {
        NotebookCastController.prepareTool(this);
    }

    private void scheduleRotation() {
        rotationHandler.removeCallbacks(rotateWhenSettled);
        if (!displayResumed) return;
        long delay = rotation.remaining(SystemClock.uptimeMillis());
        if (delay >= 0) rotationHandler.postDelayed(rotateWhenSettled, delay);
    }

    private void applyDisplayPreference() {
        NotebookSettings.Orientation preference = NotebookSettings.orientation(this);
        if (preference == NotebookSettings.Orientation.SENSOR) {
            // Inherit the app's accepted direction, rather than this Activity's old display
            // configuration. Sensor settling is only for a genuinely new physical turn.
            onDisplayFacing(displayState.current());
        } else shareFacing(preference == NotebookSettings.Orientation.LANDSCAPE
            ? NotebookSensorRotation.Facing.LANDSCAPE : NotebookSensorRotation.Facing.PORTRAIT);
    }

    private void shareFacing(NotebookSensorRotation.Facing facing) {
        if (displayState.publish(facing)) NotebookSettings.saveDisplayFacing(this, displayState.current());
        onDisplayFacing(displayState.current());
    }

    @Override public final void onDisplayFacing(NotebookSensorRotation.Facing facing) {
        if (isFinishing() || isDestroyed()) return;
        int requested;
        switch (facing) {
            case LANDSCAPE: requested = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE; break;
            case REVERSE_LANDSCAPE: requested = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE; break;
            case REVERSE_PORTRAIT: requested = ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT; break;
            default: requested = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        }
        if (getRequestedOrientation() != requested) setRequestedOrientation(requested);
    }
}
