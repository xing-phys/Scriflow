package org.eink.inkprobe.notebook;

import java.util.function.LongConsumer;

/** One outstanding wall-clock alarm, owned by one visible sleep window. Main thread only. */
final class NotebookSleepTicker {
    private static final long NONE = Long.MIN_VALUE;
    private final LongConsumer draw, schedule;
    private final Runnable cancel;
    private long pending = NONE;
    private boolean stopped;

    NotebookSleepTicker(LongConsumer draw, LongConsumer schedule, Runnable cancel) {
        this.draw = draw;
        this.schedule = schedule;
        this.cancel = cancel;
    }

    void refresh(long now, boolean alarmDelivered) {
        if (stopped) return;
        // Use the same instant for both operations, even if drawing straddles midnight.
        // After a late delivery, jump straight to the current minute.
        draw.accept(now);
        long next = now + (60000L - Math.floorMod(now, 60000L));
        if (!alarmDelivered && pending == next) return;
        schedule.accept(next);
        pending = next;
    }

    void stop() {
        stopped = true;
        if (pending != NONE) cancel.run();
        pending = NONE;
    }
}
