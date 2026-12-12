package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Event-driven status, with a small seconds clock only while Zen mode is visible. */
final class NotebookDeviceStatus extends View {
    private static final int INACTIVE = 0xff999999;
    private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint detail = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path lightning = new Path();
    private final BooleanSupplier idle;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final NotebookDeviceStatusState state;
    private NotebookDeviceStatusState.Snapshot shown;
    private final Map<Network, NetworkCapabilities> wifiNetworks = new LinkedHashMap<>();
    private final ConnectivityManager connectivity;
    private final WifiManager wifiManager;
    private final int batteryWidth, batteryHeight;
    private final float batteryTextSize;
    private boolean started, networkRegistered, zenMode, writing;
    private Runnable clockListener;
    private final Runnable secondTick = this::tickSeconds;
    private int networkEpoch;
    private ConnectivityManager.NetworkCallback network;

    NotebookDeviceStatus(Context context, BooleanSupplier idle) {
        super(context, null, 0);
        this.idle = idle;
        setBackground(null);
        setStateListAnimator(null);
        setDefaultFocusHighlightEnabled(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        paint.setColor(Color.BLACK);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        paint.setFontFeatureSettings("tnum");
        detail.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        detail.setFontFeatureSettings("tnum");
        batteryTextSize = 12 * getResources().getDisplayMetrics().scaledDensity;
        detail.setTextSize(batteryTextSize);
        batteryWidth = Math.max(dp(38), (int) Math.ceil(detail.measureText("100")) + dp(18));
        batteryHeight = Math.max(dp(17), (int) Math.ceil(detail.descent() - detail.ascent()) + dp(4));
        lightning.moveTo(5, 0);
        lightning.lineTo(1, 5.8f);
        lightning.lineTo(3.8f, 5.8f);
        lightning.lineTo(2.6f, 10);
        lightning.lineTo(7, 4.2f);
        lightning.lineTo(4.1f, 4.2f);
        lightning.close();
        state = new NotebookDeviceStatusState(clock());
        shown = state.publish(true); // Initial drawing precedes native pen enablement.
        connectivity = context.getSystemService(ConnectivityManager.class);
        wifiManager = context.getApplicationContext().getSystemService(WifiManager.class);
        updateDescription();
        if (context instanceof Activity) {
            setOnClickListener(view -> ((Activity) context).onBackPressed());
            NotebookSystemShade.attach(this, NotebookSystemShade.Panel.QUICK_SETTINGS);
        }
        setFocusable(true);
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!started) return;
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                boolean present = intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true);
                int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
                boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL && intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                state.battery(present ? intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1,
                    intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1), charging);
            } else if (WifiManager.RSSI_CHANGED_ACTION.equals(intent.getAction())) {
                if (networkRegistered) publishWifi();
                return;
            } else if (clockListener != null) clockListener.run();
            refresh();
            scheduleSeconds();
        }
    };

    void setClockListener(Runnable listener) { clockListener = listener; }

    private ConnectivityManager.NetworkCallback networkCallback(final int epoch) {
        return new ConnectivityManager.NetworkCallback() {
            @Override public void onLost(Network value) {
                if (!started || epoch != networkEpoch) return;
                wifiNetworks.remove(value); publishWifi();
            }
            @Override public void onCapabilitiesChanged(Network value, NetworkCapabilities capabilities) {
                if (!started || epoch != networkEpoch) return;
                if (physicalWifi(capabilities)) wifiNetworks.put(value, capabilities);
                else wifiNetworks.remove(value);
                publishWifi();
            }
        };
    }

    private static boolean physicalWifi(NetworkCapabilities capabilities) {
        return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            && !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }

    void start() {
        if (started) return;
        started = true;
        network = networkCallback(++networkEpoch);
        state.clock(clock());
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(WifiManager.RSSI_CHANGED_ACTION);
        getContext().registerReceiver(receiver, filter);
        wifiNetworks.clear();
        try {
            if (connectivity == null) throw new IllegalStateException("No connectivity service");
            NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
            // Passive registration observes Wi-Fi even while a VPN is the default network.
            connectivity.registerNetworkCallback(request, network, main);
            networkRegistered = true;
            for (Network value : connectivity.getAllNetworks()) {
                NetworkCapabilities capabilities = connectivity.getNetworkCapabilities(value);
                if (physicalWifi(capabilities))
                    wifiNetworks.put(value, capabilities);
            }
            publishWifi();
        } catch (RuntimeException unavailable) {
            state.wifi(-1, 0, null, false);
        }
        refresh();
        scheduleSeconds();
    }

    void stop() {
        main.removeCallbacks(secondTick);
        writing = false;
        if (!started) return;
        started = false;
        ++networkEpoch;
        getContext().unregisterReceiver(receiver);
        if (networkRegistered) {
            try { connectivity.unregisterNetworkCallback(network); }
            catch (RuntimeException ignored) { /* Already removed by the system. */ }
            networkRegistered = false;
        }
        wifiNetworks.clear();
    }

    /** All status, including Zen seconds, waits for a complete writing burst to settle. */
    void refresh() {
        if (!started) return;
        boolean ready = !writing && idle.getAsBoolean();
        if (ready) state.clock(clock());
        NotebookDeviceStatusState.Snapshot next = state.publish(ready);
        if (next == null) return;
        boolean clockChanged = !next.clock.equals(shown.clock);
        shown = next;
        updateDescription();
        if (zenMode && !clockChanged) return; // Hidden battery/Wi-Fi events need no repaint.
        invalidate();
    }

    void setWriting(boolean value) {
        if (writing == value) return;
        writing = value;
        if (value) main.removeCallbacks(secondTick);
        else { refresh(); scheduleSeconds(); }
    }

    void setZenMode(boolean value) {
        if (zenMode == value) return;
        zenMode = value;
        paint.setTextSize((value ? 10 : 12) * getResources().getDisplayMetrics().scaledDensity);
        state.clock(clock());
        NotebookDeviceStatusState.Snapshot next = state.publish(true);
        if (next != null) shown = next;
        updateDescription(); requestLayout(); invalidate(); scheduleSeconds();
    }

    private void tickSeconds() {
        if (!started || !zenMode || writing) return;
        state.clock(clock()); refresh(); scheduleSeconds();
    }

    private void scheduleSeconds() {
        main.removeCallbacks(secondTick);
        if (started && zenMode && !writing)
            main.postDelayed(secondTick, 1000 - Math.floorMod(System.currentTimeMillis(), 1000));
    }

    @SuppressWarnings("deprecation") // Android 10 provides RSSI through WifiManager.
    private void publishWifi() {
        NetworkCapabilities selected = null;
        for (NetworkCapabilities wifi : wifiNetworks.values()) {
            if (selected == null || wifi.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) selected = wifi;
        }
        if (selected == null) state.wifi(0, 0, null, false);
        else {
            WifiInfo info = selected.getTransportInfo() instanceof WifiInfo ? (WifiInfo) selected.getTransportInfo() : null;
            if (info == null && wifiManager != null) {
                try { info = wifiManager.getConnectionInfo(); }
                catch (RuntimeException unavailable) { /* Basic connectivity is still known. */ }
            }
            int signal = info == null ? 3 : WifiManager.calculateSignalLevel(info.getRssi(), 4);
            state.wifi(1, signal, generation(info), !selected.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED));
        }
        refresh();
    }

    private static String generation(WifiInfo info) {
        if (info == null || Build.VERSION.SDK_INT < 30) return null;
        switch (info.getWifiStandard()) {
            case ScanResult.WIFI_STANDARD_11N: return "4";
            case ScanResult.WIFI_STANDARD_11AC: return "5";
            case ScanResult.WIFI_STANDARD_11AX: return info.getFrequency() >= 5925 ? "6E" : "6";
            case ScanResult.WIFI_STANDARD_11AD: return "AD";
            case ScanResult.WIFI_STANDARD_11BE: return "7";
            default: return null;
        }
    }

    private void updateDescription() {
        if (zenMode) { setContentDescription(shown.clock + ", Back"); return; }
        String wifi = shown.wifi < 0 ? "Wi-Fi status unavailable" : shown.wifi == 0 ? "Wi-Fi disconnected"
            : (shown.metered ? "Metered Wi-Fi" : "Wi-Fi") + (shown.generation == null ? "" : " " + shown.generation) + " connected";
        setContentDescription(shown.clock + ", battery " + (shown.battery < 0 ? "unavailable" : shown.battery + " percent")
            + (shown.charging ? ", charging" : "") + ", " + wifi + ", Back");
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = (int) Math.ceil(paint.measureText(zenMode ? "00:00:00" : "00:00"));
        if (!zenMode) width += batteryWidth + dp(28 + 8 + 9);
        int height = Math.max(dp(zenMode ? 18 : 24), (int) Math.ceil(paint.descent() - paint.ascent()) + dp(4));
        if (!zenMode) height = Math.max(height, batteryHeight + dp(4));
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        float center = getHeight() / 2f;
        float clockLeft = getWidth() - paint.measureText(shown.clock);
        canvas.drawText(shown.clock, clockLeft, baseline(paint, center), paint);
        if (zenMode) return;
        float left = clockLeft - dp(9) - batteryWidth;
        drawBattery(canvas, left, center);
        drawWifi(canvas, left - dp(8 + 28), center);
    }

    private void drawBattery(Canvas canvas, float x, float y) {
        float end = x + batteryWidth - dp(3), top = y - batteryHeight / 2f, bottom = y + batteryHeight / 2f;
        detail.setColor(Color.BLACK);
        detail.setStyle(Paint.Style.STROKE);
        detail.setStrokeWidth(Math.max(1, dp(1)));
        canvas.drawRoundRect(x, top, end, bottom, dp(3), dp(3), detail);
        detail.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(end + dp(1), y - dp(2), end + dp(3), y + dp(2), dp(1), dp(1), detail);
        detail.setTextSize(batteryTextSize);
        String level = shown.battery < 0 ? "—" : Integer.toString(shown.battery);
        float labelX = (x + end - detail.measureText(level) - (shown.charging ? dp(8) : 0)) / 2;
        float innerLeft = x + dp(2), innerRight = end - dp(2);
        float fill = innerLeft + (innerRight - innerLeft) * Math.max(0, shown.battery) / 100f;
        batteryLabel(canvas, level, labelX, y);
        if (fill <= innerLeft) return;
        int saved = canvas.save();
        // Paint the same glyphs in white only where the battery fill covers them.
        canvas.clipRect(innerLeft, top + dp(2), fill, bottom - dp(2));
        canvas.drawRoundRect(innerLeft, top + dp(2), innerRight, bottom - dp(2), dp(1), dp(1), detail);
        detail.setColor(Color.WHITE);
        batteryLabel(canvas, level, labelX, y);
        canvas.restoreToCount(saved);
    }

    private void batteryLabel(Canvas canvas, String level, float x, float y) {
        canvas.drawText(level, x, baseline(detail, y), detail);
        if (shown.charging) {
            int saved = canvas.save();
            canvas.translate(x + detail.measureText(level) + dp(1), y - dp(5));
            float density = getResources().getDisplayMetrics().density;
            canvas.scale(density, density);
            canvas.drawPath(lightning, detail);
            canvas.restoreToCount(saved);
        }
    }

    private void drawWifi(Canvas canvas, float x, float y) {
        int saved = canvas.save();
        boolean badge = shown.generation != null && !shown.metered;
        canvas.translate(x + dp(badge ? 10 : 14), y);
        float density = getResources().getDisplayMetrics().density;
        canvas.scale(density, density);
        detail.setStyle(Paint.Style.STROKE);
        detail.setStrokeWidth(1.55f);
        detail.setStrokeCap(Paint.Cap.ROUND);
        if (shown.metered) {
            // Linked loops distinguish metered connections, including personal hotspots reported as metered.
            detail.setColor(Color.BLACK);
            canvas.rotate(-32);
            canvas.drawRoundRect(-9, -3.25f, 1, 3.25f, 3.25f, 3.25f, detail);
            canvas.drawRoundRect(-1, -3.25f, 9, 3.25f, 3.25f, 3.25f, detail);
        } else {
            for (int level = 3; level >= 1; level--) {
                float radius = level * 3.4f + 1;
                detail.setColor(shown.signal >= level ? Color.BLACK : INACTIVE);
                canvas.drawArc(-radius, 5 - radius, radius, 5 + radius, 224, 92, false, detail);
            }
            detail.setStyle(Paint.Style.FILL);
            detail.setColor(shown.wifi == 1 ? Color.BLACK : INACTIVE);
            canvas.drawCircle(0, 5, 1.35f, detail);
            if (badge) {
                detail.setTextSize(shown.generation.length() == 1 ? 8 : 6.5f);
                canvas.drawText(shown.generation, 8, 7, detail);
            }
            if (shown.wifi == 0) {
                detail.setColor(Color.BLACK);
                detail.setStrokeWidth(1.45f);
                canvas.drawLine(-7, -7, 7, 7, detail);
            }
        }
        canvas.restoreToCount(saved);
    }

    private String clock() { return LocalTime.now().format(zenMode ? SECONDS : MINUTES); }
    private static float baseline(Paint paint, float center) { return center - (paint.ascent() + paint.descent()) / 2; }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
