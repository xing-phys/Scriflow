package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Local checklist and agenda entries. Task and date edits share one atomic preference value. */
final class NotebookDesktopPlannerStore {
    static final int ALL_DAY = -1;
    private static final long NO_DATE = Long.MIN_VALUE;
    private final SharedPreferences preferences;

    static final class Item {
        final String id, title;
        final LocalDate day;
        final int minute;
        final boolean done;

        Item(String id, String title, LocalDate day, int minute, boolean done) {
            this.id = id;
            this.title = title;
            this.day = day;
            this.minute = minute;
            this.done = done;
        }
    }

    NotebookDesktopPlannerStore(Context context) {
        preferences = context.getSharedPreferences("desktop-planner", Context.MODE_PRIVATE);
    }

    List<Item> items() {
        List<Item> result = new ArrayList<>();
        final JSONArray rows;
        try { rows = new JSONArray(preferences.getString("items", "[]")); }
        catch (JSONException malformed) { return result; }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String id = row.optString("id"), title = row.optString("title");
            if (id.isEmpty() || title.isEmpty()) continue;
            long epochDay = row.optLong("date", NO_DATE);
            int minute = row.optInt("minute", ALL_DAY);
            if (minute < ALL_DAY || minute >= 24 * 60) minute = ALL_DAY;
            try {
                LocalDate day = epochDay == NO_DATE ? null : LocalDate.ofEpochDay(epochDay);
                result.add(new Item(id, title, day, minute, row.optBoolean("done")));
            } catch (DateTimeException malformed) {
                // Ignore an individual record with an invalid date.
            }
        }
        return result;
    }

    void save(Item previous, String title, LocalDate day, int minute) {
        List<Item> items = items();
        if (previous == null) items.add(new Item(UUID.randomUUID().toString(), title, day, minute, false));
        else {
            for (int i = 0; i < items.size(); i++) {
                Item current = items.get(i);
                if (current.id.equals(previous.id)) {
                    items.set(i, new Item(current.id, title, day, minute, current.done));
                    break;
                }
            }
        }
        write(items);
    }

    void check(Item item, boolean done) {
        List<Item> items = items();
        for (int i = 0; i < items.size(); i++) {
            Item current = items.get(i);
            if (current.id.equals(item.id)) {
                items.set(i, new Item(current.id, current.title, current.day, current.minute, done));
                write(items);
                return;
            }
        }
    }

    void remove(Item item) {
        List<Item> items = items();
        if (items.removeIf(current -> current.id.equals(item.id))) write(items);
    }

    private void write(List<Item> items) {
        JSONArray rows = new JSONArray();
        for (Item item : items) {
            JSONObject row = new JSONObject();
            try {
                row.put("id", item.id);
                row.put("title", item.title);
                if (item.day != null) row.put("date", item.day.toEpochDay());
                if (item.minute != ALL_DAY) row.put("minute", item.minute);
                if (item.done) row.put("done", true);
            } catch (JSONException invalid) {
                throw new IllegalStateException("Invalid launcher planner item", invalid);
            }
            rows.put(row);
        }
        preferences.edit().putString("items", rows.toString()).apply();
    }
}
