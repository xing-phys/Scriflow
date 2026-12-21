package org.eink.inkprobe.notebook;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class NotebookAgendaMarkerTest {
    private static final List<int[]> DAY = Arrays.asList(
        new int[]{-1, -1}, new int[]{480, 540}, new int[]{540, 600}, new int[]{780, 840},
        new int[]{855, -1}, new int[]{960, 1020});

    private static NotebookAgendaMarker at(int now, List<int[]> items) {
        return NotebookAgendaMarker.at(now, items, row -> row[0], row -> row[1]);
    }

    public static void main(String[] args) {
        assert at(-1, DAY).anchor() == -1;
        assert at(0, DAY).gap == 1;
        assert at(480, DAY).active(1);
        assert at(539, DAY).sameAs(at(480, DAY));
        assert !at(540, DAY).active(1) && at(540, DAY).active(2);
        assert at(600, DAY).gap == 3 && at(660, DAY).anchor() == 3;
        assert at(780, DAY).active(3) && at(780, DAY).gap == -1;
        assert at(854, DAY).gap == 4 && at(855, DAY).active(4) && at(856, DAY).gap == 5;
        assert at(1020, DAY).gap == DAY.size();
        assert at(600, DAY.subList(0, 1)).sameAs(NotebookAgendaMarker.NONE);
        assert at(600, Collections.emptyList()).anchor() == -1;
        NotebookAgendaMarker overlap = at(540, Arrays.asList(new int[]{480, 600}, new int[]{540, -1}));
        assert overlap.active(0) && overlap.active(1) && overlap.anchor() == 0 && overlap.gap == -1;
        System.out.println("NotebookAgendaMarker: ranges, single minutes, gaps, overlaps and all-day rows passed.");
    }
}
