package org.eink.inkprobe.notebook;

/** Status changes coalesce while pen input owns the display. */
public final class NotebookDeviceStatusStateTest {
    private static int assertions;
    public static void main(String[] args) {
        NotebookDeviceStatusState state = new NotebookDeviceStatusState("12:59");
        check(state.publish(false) == null, "no initial invalidation while busy");
        NotebookDeviceStatusState.Snapshot initial = state.publish(true);
        check(initial.clock.equals("12:59") && initial.battery == -1 && initial.wifi == -1, "unknown state is explicit");
        check(state.publish(true) == null, "unchanged status never redraws");
        state.battery(78, 100, false); state.wifi(1, 3, "6", false);
        check(state.publish(false) == null, "battery and Wi-Fi wait during writing");
        state.clock("13:00"); state.battery(77, 100, true); state.wifi(0, 0, null, false);
        check(state.publish(false) == null, "minute change does not disturb a long stroke");
        state.clock("13:01"); state.wifi(1, 2, "6E", true);
        NotebookDeviceStatusState.Snapshot latest = state.publish(true);
        check(latest.clock.equals("13:01") && latest.battery == 77 && latest.charging && latest.wifi == 1
            && latest.signal == 2 && "6E".equals(latest.generation) && latest.metered, "pen idle publishes latest state once");
        check(initial.clock.equals("12:59") && initial.battery == -1, "previous displayed snapshot stays immutable");
        check(state.publish(true) == null, "queued intermediate events are not replayed");
        for (int i = 0; i < 100; i++) {
            state.battery(154, 200, true); state.wifi(1, 2, "6E", true); state.clock("13:01");
            check(state.publish(true) == null, "irrelevant system broadcasts cannot cause repeated redraws");
        }
        state.battery(77, 100, false);
        check(!state.publish(true).charging, "unplugging redraws without a percent change");
        state.wifi(1, 1, "6E", true);
        check(state.publish(true).signal == 1, "a signal change redraws without reconnecting");
        state.battery(1, 2, false);
        check(state.publish(true).battery == 50, "battery scale normalized");
        state.battery(2, 3, false);
        check(state.publish(true).battery == 67, "fractional percent rounds");
        state.battery(Integer.MAX_VALUE, Integer.MAX_VALUE, false);
        check(state.publish(true).battery == 100, "large scale does not overflow");
        state.battery(0, 100, false);
        check(state.publish(true).battery == 0, "empty battery remains distinct from unknown");
        for (int[] invalid : new int[][]{{-1, 100}, {10, 0}, {10, -1}, {101, 100}}) {
            state.battery(50, 100, true); state.publish(true);
            state.battery(invalid[0], invalid[1], true);
            check(state.publish(true).battery == -1, "invalid battery data is unavailable");
        }
        state.wifi(-1, 3, "7", true);
        NotebookDeviceStatusState.Snapshot unknown = state.publish(true);
        check(unknown.wifi == -1 && unknown.generation == null && !unknown.metered,
            "unavailable connectivity clears network details");
        state.wifi(0, 0, null, false);
        check(state.publish(true).wifi == 0, "disconnected indicator updates");
        state.clock("13:02");
        check(state.publish(true).clock.equals("13:02"), "24-hour afternoon time retained");
        state.clock("09:02");
        check(state.publish(true).clock.equals("09:02"), "time-zone/manual time correction publishes");
        System.out.println("NotebookDeviceStatusState: " + assertions + " assertions passed (idle-only system status).");
    }
    private static void check(boolean condition, String detail) { assertions++; if (!condition) throw new AssertionError(detail); }
}
