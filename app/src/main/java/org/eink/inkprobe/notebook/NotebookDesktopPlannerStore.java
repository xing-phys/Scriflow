package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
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
    private final SharedPreferences legacy;
    private final File metadata;

    static final class Item {
        final String id, title, inkId;
        final LocalDate day;
        final int minute, endMinute, inkLines;
        final boolean done, hasInk;

        private Item(String id, String title, LocalDate day, int minute, int endMinute,
                     boolean done, String inkId, int inkLines) {
            this.id = id;
            this.title = title;
            this.day = day;
            this.minute = minute;
            this.endMinute = endMinute;
            this.done = done;
            this.inkId = inkId;
            this.inkLines = inkLines;
            hasInk = inkId != null;
        }
    }

    static final class Update {
        final Item original, replacement;
        final Boolean done;

        Update(Item original, String id, String title, LocalDate day, int minute, int endMinute,
                String inkId, int inkLines, Boolean done) {
            this.original = original;
            replacement = new Item(id, title, day, minute, endMinute, false, inkId, inkLines);
            this.done = done;
        }

        Update(Item remove) {
            original = remove;
            replacement = null;
            done = null;
        }
    }

    NotebookDesktopPlannerStore(Context context) {
        legacy = context.getSharedPreferences("desktop-planner", Context.MODE_PRIVATE);
        metadata = new File(context.getFilesDir(), "desktop-planner/items.json");
    }

    static long revision() { return revision; }

    List<Item> items() {
        synchronized (LOCK) {
            try { return read(); }
            catch (IOException unreadable) { return Collections.emptyList(); }
        }
    }

    List<Item> forEditor(LocalDate day) throws IOException {
        synchronized (LOCK) {
            List<Item> items = read();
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
                result.add(new Item(id, title, day, minute, endMinute, row.optBoolean("done"), inkId, inkLines));
            } catch (DateTimeException malformed) {
                // Ignore an individual record with an invalid date.
            }
        }
        return result;
    }

    /** Publish every entry in the dialog in a single replacement of planner metadata. */
    void save(List<Update> updates) throws IOException {
        synchronized (LOCK) {
            Map<String, Item> items = new LinkedHashMap<>();
            for (Item item : read()) items.put(item.id, item);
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
                Item current = items.get(item.id);
                if (!sameEntry(current, update.original)) throw new IOException("The planner entry changed");
                items.put(item.id, withDone(item, update.done != null ? update.done : current != null && current.done));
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
                        items.set(i, withDone(current, done));
                        write(items);
                    }
                    return;
                }
            }
        }
    }

    private static Item withDone(Item item, boolean done) {
        return new Item(item.id, item.title, item.day, item.minute, item.endMinute, done, item.inkId, item.inkLines);
    }

    private static boolean sameEntry(Item current, Item original) {
        if (current == null || original == null) return current == original;
        return current.id.equals(original.id) && current.title.equals(original.title)
            && Objects.equals(current.day, original.day) && Objects.equals(current.inkId, original.inkId)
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
                if (item.hasInk) row.put("inkId", item.inkId);
                if (item.inkLines > 1) row.put("inkLines", item.inkLines);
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
