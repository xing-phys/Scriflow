package org.eink.inkprobe.notebook;

import java.util.Objects;

/** Coalesces system events without publishing display changes while the pen is busy. */
final class NotebookDeviceStatusState {
    static final class Snapshot {
        final String clock;
        final int battery, wifi, signal;
        final boolean charging, metered;
        final String generation;
        Snapshot(String clock, int battery, boolean charging, int wifi, int signal, String generation, boolean metered) {
            this.clock = clock;
            this.battery = battery;
            this.charging = charging;
            this.wifi = wifi;
            this.signal = signal;
            this.generation = generation;
            this.metered = metered;
        }
    }
    private String clock;
    private int battery = -1, wifi = -1, signal;
    private boolean charging, metered;
    private String generation;
    private Snapshot published;

    NotebookDeviceStatusState(String clock) { clock(clock); }
    void clock(String value) { clock = value == null ? "" : value; }
    void battery(int level, int scale, boolean charging) {
        battery = level < 0 || scale <= 0 || level > scale ? -1
            : (int) ((100L * level + scale / 2L) / scale);
        this.charging = battery >= 0 && charging;
    }

    void wifi(int connection, int level, String standard, boolean metered) {
        wifi = connection;
        signal = wifi == 1 ? level : 0;
        generation = wifi == 1 ? standard : null;
        this.metered = wifi == 1 && metered;
    }

    /** Null means that no view should be invalidated. The latest pending state is retained. */
    Snapshot publish(boolean idle) {
        if (!idle) return null;
        if (published != null && published.clock.equals(clock)
                && published.battery == battery && published.charging == charging
                && published.wifi == wifi && published.signal == signal && published.metered == metered
                && Objects.equals(published.generation, generation)) return null;
        published = new Snapshot(clock, battery, charging, wifi, signal, generation, metered);
        return published;
    }
}
