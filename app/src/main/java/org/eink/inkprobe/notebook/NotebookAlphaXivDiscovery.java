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
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** Search in place. Switching feeds or returning from a paper never spends assistant quota. */
final class NotebookAlphaXivDiscovery {
    private static final String[] LABELS = {"Relevance", "Newest", "Seminal", "Popular"};
    private static final String[] PRIORITIES = {"default", "recency", "historical", "popular"};
    private final NotebookAlphaXivActivity host;
    private String question = "", keywords = "", query = "";
    private boolean following, topic;
    private int priority;
    private List<Person> people = Collections.emptyList(), followed = Collections.emptyList();

    NotebookAlphaXivDiscovery(NotebookAlphaXivActivity host) { this.host = host; }

    void reset() {
        question = keywords = query = "";
        people = followed = Collections.emptyList();
        following = topic = false;
        priority = 0;
    }

    void explore(LinearLayout header, Tab tab) {
        NotebookAlphaXivUi ui = host.ui;
        boolean results = tab == Tab.DISCOVER;
        EditText field = input(host, searchHint(), results ? question : "");
        field.setCompoundDrawablesRelative(ui.symbol(Icon.SPARKLES, 21), null, null, null);
        field.setCompoundDrawablePadding(ui.dp(12));
        header.addView(ui.searchBox(field, "Find papers", () -> {
            String text = field.getText().toString().trim();
            if (text.isEmpty()) { field.setError("Enter a question or topic"); return; }
            ui.hideKeyboard(field);
            String ranking = PRIORITIES[priority];
            String words = keywords;
            host.query("Searching the literature with alphaXiv…", (api, key) -> api.discover(key, text, words, ranking),
                result -> { question = text; host.discover(result); });
        }));
        space(header, ui.dp(9));
        LinearLayout tools = row(host);
        View filter = ui.round(Icon.FILTERS, "AI search options", () -> options(field));
        tools.addView(filter);
        if (results) {
            tools.addView(host.heading("Search results", 18), beside(host, -2, 46));
        } else {
            LinearLayout feeds = ui.switcher();
            ui.option(feeds, Tab.FOR_YOU.title, tab == Tab.FOR_YOU, () -> host.select(Tab.FOR_YOU, false));
            ui.option(feeds, Tab.HOT.title, tab == Tab.HOT, () -> host.select(Tab.HOT, false));
            tools.addView(feeds, beside(host, -2, -2));
        }
        ui.grow(tools);
        if (results) tools.addView(ui.action(Icon.CLOSE, "Clear search", host::onBackPressed));
        else tools.addView(ui.action(Icon.RETRY, "Refresh papers", () -> host.select(tab, true)));
        header.addView(tools);
    }

    private String searchHint() {
        return priority == 0 && keywords.isEmpty() ? "Search papers with alphaXiv AI"
            : "Search with AI  ·  " + LABELS[priority] + (keywords.isEmpty() ? "" : "  ·  " + keywords);
    }

    private void options(EditText search) {
        if (host.locked()) return;
        host.ui.hideKeyboard(search);
        LinearLayout form = column(host);
        int gap = dp(host, 18);
        form.setPadding(gap, gap, gap, gap);
        EditText terms = input(host, "Keywords, separated by commas", keywords);
        field(terms);
        form.addView(terms);
        space(form, gap);
        form.addView(label(host, "Rank results by", 15));
        android.widget.RadioGroup choices = new android.widget.RadioGroup(host);
        for (int i = 0; i < LABELS.length; i++) {
            android.widget.RadioButton choice = new android.widget.RadioButton(host);
            choice.setText(LABELS[i]);
            choice.setId(View.generateViewId());
            choices.addView(choice, -1, dp(host, 45));
            if (priority == i) choices.check(choice.getId());
        }
        form.addView(choices);
        space(form, gap);
        form.addView(host.ui.muted("AI searches use your alphaXiv assistant quota."));
        android.widget.ScrollView scroll = new android.widget.ScrollView(host);
        scroll.addView(form);
        NotebookUi.show(new AlertDialog.Builder(host).setTitle("AI search options").setView(scroll)
            .setNegativeButton("Cancel", null).setPositiveButton("Apply", (dialog, which) -> {
                keywords = terms.getText().toString().trim();
                priority = Math.max(0, choices.indexOfChild(choices.findViewById(choices.getCheckedRadioButtonId())));
                search.setHint(searchHint());
            }).create());
    }

    private void switchTo(boolean following) {
        if (host.locked()) return;
        this.following = following;
        host.redrawDiscovery();
        if (following) searchPeople();
    }

    void researchers(LinearLayout body) {
        NotebookAlphaXivUi ui = host.ui;
        LinearLayout modes = row(host);
        modes.addView(host.heading("Researchers", 21), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout group = ui.switcher();
        ui.option(group, "Find", !following, () -> switchTo(false));
        ui.option(group, "Following", following, () -> switchTo(true));
        modes.addView(group);
        body.addView(modes);
        space(body, ui.dp(14));
        if (!following) {
            EditText field = input(host, topic ? "Find researchers by topic" : "Find researchers by name", query);
            field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
            LinearLayout bar = ui.searchBox(field, "Find researchers", () -> {
                String text = field.getText().toString().trim();
                if (text.isEmpty()) { field.setError("Enter a name or topic"); return; }
                ui.hideKeyboard(field);
                query = text;
                searchPeople();
            });
            bar.addView(ui.action(Icon.FILTERS, "Search by name or topic", () -> NotebookUi.show(
                new AlertDialog.Builder(host).setTitle("Search by").setItems(new String[]{"Name", "Topic"}, (dialog, index) -> {
                    topic = index == 1;
                    field.setHint(topic ? "Find researchers by topic" : "Find researchers by name");
                }).create())), 1);
            body.addView(bar);
            space(body, ui.dp(12));
        }
        people(body, following ? followed : people);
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

    /** Use only names already in this feed. Looking up a profile is always a deliberate action. */
    void authors(LinearLayout panel, Page page) {
        NotebookAlphaXivUi ui = host.ui;
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        for (Paper item : page.papers) {
            if (!item.authors.isEmpty()) names.add(item.authors.split(", ", 2)[0]);
            if (names.size() == 4) break;
        }
        if (names.isEmpty()) return;
        LinearLayout card = ui.card();
        LinearLayout title = ui.row();
        title.addView(host.heading("Researchers", 17), new LinearLayout.LayoutParams(0, -2, 1));
        title.addView(ui.action(Icon.NEXT, "Find researchers", () -> host.select(Tab.RESEARCHERS, false)));
        card.addView(title);
        for (String name : names) {
            LinearLayout row = ui.row();
            row.setPadding(0, ui.dp(8), 0, ui.dp(8));
            row.addView(avatar(name, 34));
            TextView author = ui.text(name, 15);
            author.setTypeface(NotebookAlphaXivUi.MEDIUM);
            author.setMaxLines(2);
            author.setEllipsize(TextUtils.TruncateAt.END);
            author.setPaddingRelative(ui.dp(9), 0, 0, 0);
            row.addView(author, new LinearLayout.LayoutParams(0, -2, 1));
            Runnable find = () -> {
                if (host.locked()) return;
                topic = following = false;
                query = name;
                host.select(Tab.RESEARCHERS, false);
                searchPeople();
            };
            row.addView(ui.action(Icon.SEARCH, "Find " + name, find));
            row.setOnClickListener(v -> find.run());
            card.addView(row);
        }
        panel.addView(card);
    }

    private TextView avatar(String name, int size) {
        String[] parts = name.trim().split("\\s+");
        StringBuilder initials = new StringBuilder();
        if (!parts[0].isEmpty()) initials.appendCodePoint(parts[0].codePointAt(0));
        if (parts.length > 1) initials.appendCodePoint(parts[parts.length - 1].codePointAt(0));
        TextView avatar = label(host, initials.toString(), size == 34 ? 12 : 15);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        avatar.setTypeface(NotebookAlphaXivUi.MEDIUM);
        avatar.setGravity(android.view.Gravity.CENTER);
        avatar.setBackground(host.ui.surface(NotebookAlphaXivUi.TINT, android.graphics.Color.TRANSPARENT, 24));
        avatar.setLayoutParams(new LinearLayout.LayoutParams(dp(host, size), dp(host, size)));
        return avatar;
    }

    private void people(LinearLayout body, List<Person> list) {
        NotebookAlphaXivUi ui = host.ui;
        if (list.isEmpty()) {
            String text = following ? "You aren’t following any researchers yet." : query.isEmpty()
                ? "Search by name or use the filter to find authors by topic." : "No researchers found.";
            body.addView(label(host, text, 15));
            return;
        }
        ListView results = new ListView(host);
        results.setAdapter(new BaseAdapter() {
            public int getCount() { return list.size(); }
            public Object getItem(int at) { return list.get(at); }
            public long getItemId(int at) { return at; }
            public View getView(int at, View recycled, ViewGroup parent) {
                Person person = list.get(at);
                LinearLayout line = row(host), details = column(host);
                line.setPadding(0, ui.dp(17), 0, ui.dp(17));
                line.addView(avatar(person.name, 44));
                details.setPadding(ui.dp(14), 0, 0, 0);
                details.addView(host.heading(person.name, 18));
                TextView bio = label(host, "@" + person.slug + (person.details.isEmpty() ? "" : "  ·  " + person.details), 15);
                bio.setMaxLines(4);
                bio.setEllipsize(TextUtils.TruncateAt.END);
                details.addView(bio);
                line.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
                line.addView(ui.action(Icon.OPEN_FILE, "Open profile", () -> host.browse(SITE + "/@" + person.slug)));
                String action = following ? "Unfollow" : "Follow";
                line.addView(ui.round(following ? Icon.FOLLOWING : Icon.FOLLOW, action, () ->
                    host.confirm(action + " on alphaXiv?", action + " " + person.name + " (@" + person.slug + ") on your account?", action,
                        () -> host.write((api, key) -> api.follow(key, person.slug, !following), () -> switchTo(true)))));
                return line;
            }
        });
        body.addView(results, new LinearLayout.LayoutParams(-1, 0, 1));
    }
}
