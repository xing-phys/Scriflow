package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;
import static org.eink.inkprobe.notebook.NotebookAlphaXivResults.Person;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;

/** Literature and researcher queries run only when the user submits a search. */
final class NotebookAlphaXivDiscovery {
    private static final String[] LABELS = {"Relevance", "Newest", "Seminal", "Popular"};
    private static final String[] PRIORITIES = {"default", "recency", "historical", "popular"};
    private final NotebookAlphaXivActivity host;
    private String question = "", keywords = "", query = "";
    private boolean researchers, following, topic;
    private int priority;
    private List<Person> people = Collections.emptyList(), followed = Collections.emptyList();

    NotebookAlphaXivDiscovery(NotebookAlphaXivActivity host) { this.host = host; }

    void reset() {
        question = keywords = query = "";
        people = followed = Collections.emptyList();
        researchers = following = topic = false;
        priority = 0;
    }

    private void switchTo(boolean researchers, boolean following) {
        if (host.locked()) return;
        this.researchers = researchers;
        this.following = following;
        host.redrawDiscovery();
        if (following) searchPeople();
    }

    private NotebookButton mode(String text, boolean selected, Runnable action) {
        return selected ? host.primary(text, action) : button(host, text, action);
    }

    boolean header(LinearLayout body) {
        LinearLayout modes = row(host);
        modes.addView(mode("Papers", !researchers, () -> switchTo(false, false)), host.cell(false));
        modes.addView(mode("Researchers", researchers && !following, () -> switchTo(true, false)), host.cell(true));
        modes.addView(mode("Following", following, () -> switchTo(true, true)), host.cell(true));
        body.addView(modes);
        space(body, dp(host, 14));
        if (following) {
            people(body, followed);
            return true;
        }
        EditText input = input(host, researchers ? "Researcher name or subject" : "What research are you looking for? Ask in English.",
            researchers ? query : question);
        if (researchers) input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
        field(input);
        body.addView(input);
        space(body, dp(host, 8));
        LinearLayout controls = row(host);
        EditText terms = input(host, "Keywords, separated by commas (optional)", keywords);
        if (!researchers) {
            field(terms);
            controls.addView(terms, host.cell(false));
        }
        String[] options = researchers ? new String[]{"Name", "Topic"} : LABELS;
        NotebookButton order = button(host, options[researchers ? (topic ? 1 : 0) : priority], () -> {});
        order.setOnClickListener(v -> NotebookUi.show(new AlertDialog.Builder(host)
            .setTitle(researchers ? "Search by" : "Prioritize")
            .setItems(options, (dialog, index) -> {
                if (researchers) topic = index == 1;
                else priority = index;
                order.setText(options[index]);
            }).create()));
        controls.addView(order, researchers ? host.cell(false) : beside(host, -2, 46));
        controls.addView(host.primary(researchers ? "Find researchers" : "Find papers", () -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) { input.setError("Enter a search first"); return; }
            NotebookFloatingKeyboard.dismiss(host);
            if (researchers) {
                query = text;
                searchPeople();
            } else {
                question = text;
                keywords = terms.getText().toString().trim();
                String ranking = PRIORITIES[priority];
                String words = keywords;
                host.query("Searching the literature with alphaXiv…",
                    (api, key) -> api.discover(key, text, words, ranking), host::discover);
            }
        }), researchers ? host.cell(true) : beside(host, -2, 46));
        body.addView(controls);
        space(body, dp(host, 10));
        body.addView(label(host, "Searches use your alphaXiv assistant quota.", 14));
        space(body, dp(host, 10));
        if (researchers) people(body, people);
        return researchers;
    }

    private void searchPeople() {
        String text = following ? null : query;
        boolean byTopic = topic;
        host.query(following ? "Loading followed researchers…" : "Finding researchers…",
            (api, key) -> api.researchers(key, text, byTopic), result -> {
                if (following) followed = result;
                else people = result;
                host.redrawDiscovery();
            });
    }

    private void people(LinearLayout body, List<Person> list) {
        host.status(list.isEmpty() ? following ? "You aren’t following any researchers yet."
            : query.isEmpty() ? "Search by name or choose Topic to find authors in a field." : "No researchers found." : list.size() + (list.size() == 1 ? " researcher" : " researchers"));
        ListView results = new ListView(host);
        results.setAdapter(new BaseAdapter() {
            public int getCount() { return list.size(); }
            public Object getItem(int at) { return list.get(at); }
            public long getItemId(int at) { return at; }
            public View getView(int at, View recycled, ViewGroup parent) {
                Person person = list.get(at);
                LinearLayout line = row(host), details = column(host);
                int gap = dp(host, 14);
                line.setPadding(0, gap, 0, gap);
                details.addView(host.heading(person.name, 18));
                TextView bio = label(host, "@" + person.slug + (person.details.isEmpty() ? "" : "  ·  " + person.details), 15);
                bio.setMaxLines(4);
                bio.setEllipsize(TextUtils.TruncateAt.END);
                details.addView(bio);
                line.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
                line.addView(button(host, "Profile ↗", () -> host.browse(SITE + "/@" + person.slug)), beside(host, -2, 42));
                String action = following ? "Unfollow" : "Follow";
                line.addView(button(host, action, () -> host.confirm(action + " on alphaXiv?",
                    action + " " + person.name + " (@" + person.slug + ") on your account?", action,
                    () -> host.write((api, key) -> api.follow(key, person.slug, !following),
                        () -> switchTo(true, true)))), beside(host, -2, 42));
                return line;
            }
        });
        body.addView(results, new LinearLayout.LayoutParams(-1, 0, 1));
    }
}
