package org.eink.inkprobe.notebook;

import java.util.function.LongConsumer;

/** One outstanding wall-clock alarm, owned by one visible sleep window. Main thread only. */
final class NotebookSleepTicker {
    private static final long NONE = Long.MIN_VALUE;
    // RTC alarms can arrive a few milliseconds early. Reading 23:59:59.999
    // would leave the old frame up and spend another wakeup at the same boundary.
    private static final long AFTER_BOUNDARY_MS = 250;
    private final LongConsumer draw, schedule;
    private final Runnable cancel;
    private long pending = NONE;
    private boolean stopped;

    NotebookSleepTicker(LongConsumer draw, LongConsumer schedule, Runnable cancel) {
        this.draw = draw;
        this.schedule = schedule;
        this.cancel = cancel;
    }

    void refresh(long now, boolean reschedule) {
        if (stopped) return;
        // Use the same instant for both operations, even if drawing straddles midnight.
        // After a late delivery, jump straight to the current minute.
        long next = now + (60000L - Math.floorMod(now, 60000L)) + AFTER_BOUNDARY_MS;
        // Replace a consumed alarm even if it was early. Arm the next minute
        // before waiting for the display surface to accept this frame.
        if (reschedule || pending != next) {
            schedule.accept(next);
            pending = next;
        }
        draw.accept(now);
    }

    void stop() {
        stopped = true;
        if (pending != NONE) cancel.run();
        pending = NONE;
    }
}
