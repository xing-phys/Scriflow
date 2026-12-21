package org.eink.inkprobe.notebook;

import java.util.BitSet;
import java.util.List;
import java.util.function.ToIntFunction;

/** Current rows or one insertion point in today's start-time-ordered agenda. */
final class NotebookAgendaMarker {
    static final NotebookAgendaMarker NONE = new NotebookAgendaMarker(new BitSet(), -1);
    private final BitSet active;
    final int gap;

    private NotebookAgendaMarker(BitSet active, int gap) {
        this.active = active;
        this.gap = gap;
    }

    static <T> NotebookAgendaMarker at(int minute, List<T> rows, ToIntFunction<T> start, ToIntFunction<T> end) {
        if (minute < 0) return NONE;
        BitSet active = new BitSet();
        int gap = -1;
        for (int i = 0; i < rows.size(); i++) {
            T row = rows.get(i);
            int from = start.applyAsInt(row);
            if (from < 0) continue; // All-day entries stay above the timeline.
            if (from > minute) { gap = i; break; }
            int until = end.applyAsInt(row);
            if (until < 0 ? minute == from : minute < until) active.set(i);
            gap = i + 1;
        }
        return new NotebookAgendaMarker(active, active.isEmpty() ? gap : -1);
    }

    boolean active(int index) { return active.get(index); }
    int anchor() { return gap >= 0 ? gap : active.nextSetBit(0); }
    boolean sameAs(NotebookAgendaMarker other) { return gap == other.gap && active.equals(other.active); }
}
