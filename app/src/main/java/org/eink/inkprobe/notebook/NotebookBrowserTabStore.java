package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

/** Browser surfaces share the saved tab list and choose their own visible tab. Runs on the UI thread. */
final class NotebookBrowserTabStore {
    private static NotebookBrowserTabStore instance;
    private final SharedPreferences preferences;
    private final NotebookBrowserTabs shared = new NotebookBrowserTabs();
    private final Set<Runnable> observers = new LinkedHashSet<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable notifyObservers = () -> {
        for (Runnable observer : new ArrayList<>(observers)) observer.run();
    };
    private String saved;

    private NotebookBrowserTabStore(Context context) {
        preferences = context.getSharedPreferences("browser-tabs", Context.MODE_PRIVATE);
        saved = preferences.getString("tabs", null);
        shared.restore(saved);
    }

    static NotebookBrowserTabStore get(Context context) {
        if (instance == null) instance = new NotebookBrowserTabStore(context.getApplicationContext());
        return instance;
    }

    static void clear() {
        if (instance == null) return;
        instance.shared.clear();
        instance.saved = null;
        instance.changed();
    }

    NotebookBrowserTabs open() { return shared.fork(); }
    void observe(Runnable listener) { observers.add(listener); }
    void remove(Runnable listener) { observers.remove(listener); }

    void save(NotebookBrowserTabs view) {
        if (NotebookBrowserData.clearing()) return;
        String value = view.encode();
        if (value.equals(saved)) return;
        shared.select(view.current().id);
        saved = value;
        preferences.edit().putString("tabs", value).apply();
        changed();
    }

    private void changed() {
        main.removeCallbacks(notifyObservers);
        main.post(notifyObservers);
    }
}
