package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Atomically publishes planner metadata after the editor has written any new ink revision. */
final class NotebookDesktopPlannerStore {
    static final int ALL_DAY = -1;
    static final int NO_END = -1;
    // A recreated editor reads after the old instance's queued draft snapshot.
    static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> new Thread(r, "planner-storage"));
    private static final long NO_DATE = Long.MIN_VALUE;
    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final Object LOCK = new Object();
    private static volatile long revision;
    private final Context context;
    private final SharedPreferences legacy;
    private final File metadata;
    private long cachedRevision = -1;
    private List<Item> cachedItems;

    static final class Item {
        final String id, title, inkId, timeInkId;
        final LocalDate day;
        final int minute, endMinute, inkLines;
        final boolean done, hasInk;
        final long completedAt;

        private Item(String id, String title, LocalDate day, int minute, int endMinute,
                     boolean done, long completedAt, String inkId, int inkLines, String timeInkId) {
            this.id = id;
            this.title = title;
            this.day = day;
            this.minute = minute;
            this.endMinute = endMinute;
            this.done = done;
            this.completedAt = completedAt;
            this.inkId = inkId;
            this.inkLines = inkLines;
            this.timeInkId = timeInkId;
            hasInk = inkId != null;
        }
    }

    static final class Update {
        final Item original, replacement;
        final Boolean done;

        Update(Item original, String id, String title, LocalDate day, int minute, int endMinute,
                String inkId, int inkLines, String timeInkId, Boolean done) {
            this.original = original;
            replacement = new Item(id, title, day, minute, endMinute, false, 0, inkId, inkLines, timeInkId);
            this.done = done;
        }

        Update(Item remove) {
            original = remove;
            replacement = null;
            done = null;
        }
    }

    NotebookDesktopPlannerStore(Context context) {
        this.context = context.getApplicationContext();
        legacy = context.getSharedPreferences("desktop-planner", Context.MODE_PRIVATE);
        metadata = new File(context.getFilesDir(), "desktop-planner/items.json");
    }

    static long revision() { return revision; }

    List<Item> items() {
        synchronized (LOCK) {
            // Still run retention checks on each minute and after queued editor
            // writes. Reuse the immutable rows until a successful write changes them.
            try {
                if (cachedRevision != revision) cachedItems = read();
                cachedItems = cleanCompleted(cachedItems);
                cachedRevision = revision;
                return cachedItems;
            }
            catch (IOException unreadable) { return Collections.emptyList(); }
        }
    }

    List<Item> forEditor(LocalDate day) throws IOException {
        synchronized (LOCK) {
            List<Item> items = read();
            if (day == null) items = cleanCompleted(items);
            items.removeIf(item -> !Objects.equals(day, item.day));
            items.sort(displayOrder(day != null));
            return items;
        }
    }

    static Comparator<Item> displayOrder(boolean agenda) {
        return agenda ? Comparator.comparingInt(item -> item.minute) : Comparator.comparing(item -> item.done);
    }

    private List<Item> read() throws IOException {
        // Older releases stored the same metadata in a single preference value. Leave it intact
        // until a full replacement has been published, and always prefer the new file thereafter.
        String encoded = metadata.exists()
            ? new String(Files.readAllBytes(metadata.toPath()), StandardCharsets.UTF_8)
            : legacy.getString("items", "[]");
        List<Item> result = new ArrayList<>();
        final JSONArray rows;
        try { rows = new JSONArray(encoded); }
        catch (JSONException malformed) { throw new IOException("Cannot read saved planner entries", malformed); }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String id = row.optString("id"), title = row.optString("title");
            String inkId = row.optString("inkId");
            if (!isRevisionId(inkId)) inkId = null;
            if (id.isEmpty() || (title.isEmpty() && inkId == null)) continue;
            long epochDay = row.optLong("date", NO_DATE);
            try {
                LocalDate day = epochDay == NO_DATE ? null : LocalDate.ofEpochDay(epochDay);
                int minute = day == null ? ALL_DAY : row.optInt("minute", ALL_DAY);
                if (minute < ALL_DAY || minute >= MINUTES_PER_DAY) minute = ALL_DAY;
                int endMinute = row.optInt("endMinute", NO_END);
                if (!validRange(day, minute, endMinute)) endMinute = NO_END;
                int inkLines = inkId == null ? 0 : Math.max(1, row.optInt("inkLines", 1));
                String timeInkId = row.optString("timeInkId");
                if (minute == ALL_DAY || !isRevisionId(timeInkId)) timeInkId = null;
                boolean done = row.optBoolean("done");
                long completedAt = done && day == null ? Math.max(0, row.optLong("completedAt", 0)) : 0;
                result.add(new Item(id, title, day, minute, endMinute, done, completedAt, inkId, inkLines, timeInkId));
            } catch (DateTimeException malformed) {
                // Ignore an individual record with an invalid date.
            }
        }
        return result;
    }

    private List<Item> cleanCompleted(List<Item> items) {
        int days = NotebookSettings.todoRetention(context).days;
        if (days == 0) return items;
        long now = System.currentTimeMillis();
        long cutoff = now - TimeUnit.DAYS.toMillis(days);
        boolean due = false;
        for (Item item : items) {
            if (item.day == null && item.done && (item.completedAt == 0 || item.completedAt <= cutoff)) {
                due = true;
                break;
            }
        }
        if (!due) return items;
        List<Item> kept = new ArrayList<>(items.size());
        List<String> expiredInk = new ArrayList<>();
        for (Item item : items) {
            if (item.day != null || !item.done) {
                kept.add(item);
            } else if (item.completedAt == 0) {
                // Legacy checkmarks have no date, so give them the full retention period.
                kept.add(withDone(item, true, now));
            } else if (item.completedAt <= cutoff) {
                if (item.hasInk) expiredInk.add(item.inkId);
            } else kept.add(item);
        }
        try { write(kept); }
        catch (IOException failure) {
            Log.w("NotebookPlannerStore", "Could not update completed tasks", failure);
            return items;
        }
        for (String inkId : expiredInk) {
            try { NotebookDesktopInkFiles.delete(context, inkId); }
            catch (RuntimeException failure) { Log.w("NotebookPlannerStore", "Could not remove expired task ink", failure); }
        }
        return kept;
    }

    /** Publish every entry in the dialog in a single replacement of planner metadata. */
    void save(List<Update> updates) throws IOException {
        synchronized (LOCK) {
            Map<String, Item> items = new LinkedHashMap<>();
            for (Item item : read()) items.put(item.id, item);
            long now = System.currentTimeMillis();
            for (Update update : updates) {
                Item item = update.replacement;
                if (item == null) {
                    if (!sameEntry(items.get(update.original.id), update.original))
                        throw new IOException("The planner entry changed");
                    items.remove(update.original.id);
                    continue;
                }
                if (item.id == null || item.id.isEmpty() || item.title == null
                        || (item.title.isEmpty() && !item.hasInk)
                        || (item.hasInk ? !isRevisionId(item.inkId) || item.inkLines < 1 : item.inkLines != 0)) {
                    throw new IOException("Invalid planner entry content");
                }
                if (!validRange(item.day, item.minute, item.endMinute)) throw new IOException("Invalid agenda time");
                if (item.timeInkId != null && (item.minute == ALL_DAY || !isRevisionId(item.timeInkId)))
                    throw new IOException("Invalid agenda time ink");
                Item current = items.get(item.id);
                if (!sameEntry(current, update.original)) throw new IOException("The planner entry changed");
                boolean done = update.done != null ? update.done : current != null && current.done;
                long completedAt = current != null && current.done ? current.completedAt : now;
                items.put(item.id, withDone(item, done, completedAt));
            }
            write(new ArrayList<>(items.values()));
        }
    }

    void check(Item item, boolean done) throws IOException {
        synchronized (LOCK) {
            List<Item> items = read();
            for (int i = 0; i < items.size(); i++) {
                Item current = items.get(i);
                if (current.id.equals(item.id)) {
                    if (current.done != done) {
                        items.set(i, withDone(current, done, System.currentTimeMillis()));
                        write(items);
                    }
                    return;
                }
            }
        }
    }

    private static Item withDone(Item item, boolean done, long completedAt) {
        return new Item(item.id, item.title, item.day, item.minute, item.endMinute,
            done, done && item.day == null ? completedAt : 0, item.inkId, item.inkLines, item.timeInkId);
    }

    private static boolean sameEntry(Item current, Item original) {
        if (current == null || original == null) return current == original;
        return current.id.equals(original.id) && current.title.equals(original.title)
            && Objects.equals(current.day, original.day) && Objects.equals(current.inkId, original.inkId)
            && Objects.equals(current.timeInkId, original.timeInkId)
            && current.minute == original.minute && current.endMinute == original.endMinute;
    }

    private static boolean validRange(LocalDate day, int minute, int endMinute) {
        if (minute == ALL_DAY) return endMinute == NO_END;
        return day != null && minute >= 0 && minute < MINUTES_PER_DAY
            && (endMinute == NO_END || (endMinute > minute && endMinute < MINUTES_PER_DAY));
    }

    private static boolean isRevisionId(String id) {
        if (id.length() != 36) return false;
        try { return UUID.fromString(id).toString().equals(id); }
        catch (IllegalArgumentException malformed) { return false; }
    }

    private void write(List<Item> items) throws IOException {
        JSONArray rows = new JSONArray();
        for (Item item : items) {
            JSONObject row = new JSONObject();
            try {
                row.put("id", item.id);
                row.put("title", item.title);
                if (item.day != null) row.put("date", item.day.toEpochDay());
                if (item.minute != ALL_DAY) row.put("minute", item.minute);
                if (item.endMinute != NO_END) row.put("endMinute", item.endMinute);
                if (item.done) row.put("done", true);
                if (item.completedAt > 0) row.put("completedAt", item.completedAt);
                if (item.hasInk) row.put("inkId", item.inkId);
                if (item.inkLines > 1) row.put("inkLines", item.inkLines);
                if (item.timeInkId != null) row.put("timeInkId", item.timeInkId);
            } catch (JSONException invalid) {
                throw new IOException("Cannot encode planner entries", invalid);
            }
            rows.put(row);
        }
        File directory = metadata.getParentFile();
        Files.createDirectories(directory.toPath());
        File pending = new File(directory, "items.tmp");
        try {
            try (FileOutputStream output = new FileOutputStream(pending)) {
                output.write(rows.toString().getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            Files.move(pending.toPath(), metadata.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
            revision++;
        } finally {
            if (pending.exists()) pending.delete();
        }
    }
}
