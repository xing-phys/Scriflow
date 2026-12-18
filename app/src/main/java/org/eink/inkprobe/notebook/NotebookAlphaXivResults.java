package org.eink.inkprobe.notebook;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.SAXParserFactory;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;

/** MCP search tools return ranked Markdown with explicit handles, or structured records. */
final class NotebookAlphaXivResults {
    private static final Pattern PAPER = Pattern.compile("\\[ID=([^]\\s]{1,512})\\]");
    private static final String SLUG = "[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,199}";
    private static final Pattern RESEARCHER = Pattern.compile("\\[SLUG=@?(" + SLUG + ")\\]");
    private static final Pattern PROFILE = Pattern.compile("(?:^|\\s|\\(|alphaxiv\\.org/)@(" + SLUG + ")");
    private static final Pattern BOLD = Pattern.compile("\\*\\*([^*\\n]+)\\*\\*");

    private static JSONArray records(String raw, String... names) throws JSONException {
        if (raw.startsWith("{") || raw.matches("(?s)\\[\\s*[\\]\\{].*")) {
            Object data = new JSONTokener(raw).nextValue();
            if (data instanceof JSONArray) return (JSONArray) data;
            if (data instanceof JSONObject) {
                JSONObject object = (JSONObject) data;
                for (String name : names) if (object.has(name)) return object.getJSONArray(name);
                if (object.has("slug")) return new JSONArray().put(object);
            }
        }
        return null;
    }

    private static String cleaned(String line) {
        return line.replaceAll("\\(?https://www\\.alphaxiv\\.org/\\S+", "")
            .replace("*", "").replace("[", "").replace("]", "").replaceFirst("^\\s*[#> -]*(?:\\d+[.)]\\s+)?", "").trim();
    }

    private static String title(String line, String handle) {
        Matcher bold = BOLD.matcher(line.replace(handle, ""));
        return cleaned(bold.find() ? bold.group(1) : line.replace(handle, ""));
    }

    static Page discoveries(String raw) throws JSONException {
        JSONArray data = records(raw, "papers", "results");
        if (data != null) return new Page(Tab.DISCOVER, new JSONObject().put("papers", data));
        Page page = new Page();
        Paper previous = null;
        for (String line : raw.split("\n")) {
            Matcher handle = PAPER.matcher(line);
            if (handle.find()) {
                try {
                    previous = new Paper(handle.group(1), title(line, handle.group()));
                    page.papers.add(previous);
                } catch (IOException badId) { previous = null; page.skipped++; }
            } else if (previous != null && previous.summary.length() < 4096 && !line.trim().isEmpty()) {
                if (previous.title.isEmpty()) previous.title = title(line, "");
                else previous.summary = (previous.summary + " " + cleaned(line)).trim();
            }
        }
        if (page.papers.isEmpty()) page.message = raw.substring(0, Math.min(raw.length(), 500));
        return page;
    }

    static final class Person {
        final String slug, name;
        String details;
        Person(String slug, String name, String details) {
            this.slug = slug;
            this.name = name.isEmpty() ? "@" + slug : name;
            this.details = details;
        }
    }

    static List<Person> people(String raw) throws JSONException {
        List<Person> list = new ArrayList<>();
        JSONArray data = records(raw, "researchers", "followed_researchers", "following", "results");
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject o = data.getJSONObject(i);
                String slug = field(o, "slug", "researcher_slug").replaceFirst("^@", "");
                if (!slug.matches(SLUG)) continue;
                list.add(new Person(slug, field(o, "name", "full_name", "display_name"),
                    field(o, "headline", "position", "affiliation")));
            }
            return list;
        }
        Person previous = null;
        for (String line : raw.split("\n")) {
            Matcher handle = RESEARCHER.matcher(line);
            if (!handle.find()) {
                handle = PROFILE.matcher(line);
                if (!handle.find()) {
                    if (previous != null && previous.details.length() < 1024)
                        previous.details = (previous.details + " " + cleaned(line)).trim();
                    continue;
                }
            }
            previous = new Person(handle.group(1), title(line, handle.group()), "");
            list.add(previous);
        }
        return list;
    }

    static final class Match {
        final int page;
        final String text;
        Match(int page, String text) { this.page = page; this.text = text; }
    }

    static final class Matches {
        final List<Match> pages = new ArrayList<>();
        String notice = "";
    }

    static Matches matches(String xml) throws IOException {
        if (xml.contains("<!DOCTYPE")) throw new IOException("Unexpected PDF search response.");
        Matches result = new Matches();
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.newSAXParser().parse(new org.xml.sax.InputSource(new StringReader(xml)), new DefaultHandler() {
                final StringBuilder text = new StringBuilder();
                int page;
                @Override public void startElement(String ns, String name, String tag, Attributes attrs) {
                    if ("page".equals(name)) page = Integer.parseInt(attrs.getValue("num"));
                    if ("page".equals(name) || "notice".equals(name)) text.setLength(0);
                }
                @Override public void characters(char[] chars, int start, int length) { text.append(chars, start, length); }
                @Override public void endElement(String ns, String name, String tag) {
                    if ("notice".equals(name)) result.notice = text.toString().trim();
                    if ("page".equals(name) && page > 0) result.pages.add(new Match(page, text.toString().trim()));
                }
            });
            return result;
        } catch (Exception invalid) { throw new IOException("Couldn’t read the page matches from alphaXiv.", invalid); }
    }
}
