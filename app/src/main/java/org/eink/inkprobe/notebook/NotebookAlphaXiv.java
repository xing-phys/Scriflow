package org.eink.inkprobe.notebook;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.xml.parsers.SAXParserFactory;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

/** Typed views of alphaXiv's feed and library results. Never follow links supplied by a tool. */
final class NotebookAlphaXiv {
    enum Tab {
        FOR_YOU("For You", "get_for_you_feed"), HOT("Trending", "get_hot_feed"), LIBRARY("My library", "list_library"),
        RECENT("Recent", null), RESEARCHERS("Researchers", null), DISCOVER("Search results", null);
        final String title, tool;
        Tab(String title, String tool) { this.title = title; this.tool = tool; }
    }

    static final String SITE = "https://www.alphaxiv.org";
    private static final Pattern ARXIV = Pattern.compile(
        "(?:[0-9]{4}\\.[0-9]{4,5}|[a-zA-Z][a-zA-Z.-]{0,30}/[0-9]{7})(?:v[1-9][0-9]*)?");
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,199}(?:/[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,199})*");

    static final class Paper {
        final String id;
        final boolean upload;
        String added = "";
        String title, date, authors = "", summary = "";
        private String thumbnailId;

        Paper(JSONObject item, boolean privateFolder) throws JSONException {
            id = field(item, "universal_paper_id", "paper_id", "id");
            if (id.length() > 512 || !ID.matcher(id).matches()) throw new JSONException("Invalid paper ID");
            title = field(item, "title");
            added = field(item, "added_at", "saved_at", "bookmarked_at");
            date = field(item, "publication_date", "published_at", "published").split("T", 2)[0];
            String kind = field(item, "type", "paper_type", "source");
            upload = privateFolder || item.optBoolean("is_private") || item.optBoolean("is_upload")
                || item.optBoolean("is_uploaded") || item.optBoolean("is_user_uploaded") || !item.optBoolean("is_public", true)
                || "private".equalsIgnoreCase(kind) || "upload".equalsIgnoreCase(kind);
        }

        Paper(String id, String title) throws IOException {
            if (id.length() > 512 || !ID.matcher(id).matches()) throw new IOException("Invalid paper ID");
            this.id = id;
            this.title = title;
            upload = false;
            date = "";
        }

        Paper(Paper source) {
            id = source.id;
            upload = source.upload;
            copyDetails(source);
        }

        void copyDetails(Paper source) {
            title = source.title;
            date = source.date;
            added = source.added;
            authors = source.authors;
            summary = source.summary;
            thumbnailId = source.thumbnailId;
        }

        boolean arxiv() { return !upload && ARXIV.matcher(id).matches(); }
        String libraryId() { return arxiv() ? id.replaceFirst("v[0-9]+$", "") : id; }
        // Library cards can preview the first edition without querying arXiv for a reading list.
        void libraryPreview() {
            if (arxiv()) thumbnailId = id.matches(".*v[0-9]+") ? id : id + "v1";
        }
        String thumbnailUrl() {
            if (!arxiv() || thumbnailId == null || !ARXIV.matcher(thumbnailId).matches()) return "";
            return "https://thumbnails.assets.alphaxiv.org/" + thumbnailId + ".png";
        }

        String label() { return title.isEmpty() ? id : title; }
        String url() { return SITE + "/abs/" + id; }
        String reference() {
            return (upload ? "Private upload" : arxiv() ? "arXiv " + id : "alphaXiv")
                + (date.isEmpty() ? "" : "  ·  " + date);
        }
    }

    static final class Folder {
        final String id, parent, name, type;
        final List<Paper> papers;
        int total;
        final boolean truncated;

        Folder(JSONObject item) throws JSONException {
            name = item.getString("name");
            id = field(item, "folder_id", "id");
            parent = field(item, "parent_id", "parent_folder_id");
            type = field(item, "type", "folder_type");
            papers = papers(item.getJSONArray("papers"),
                type.equalsIgnoreCase("private_papers") || type.equalsIgnoreCase("private-papers"));
            for (Paper paper : papers) paper.libraryPreview();
            total = item.optInt("paper_count", papers.size());
            truncated = item.optBoolean("papers_truncated") || total > papers.size();
        }

        boolean editable() {
            String kind = type.replace('_', '-');
            return !id.isEmpty() && !kind.equalsIgnoreCase("publications") && !kind.equalsIgnoreCase("private-papers");
        }

        Paper membership(Paper item) {
            String id = item.libraryId();
            for (Paper paper : papers) if (paper.libraryId().equals(id)) return paper;
            return null;
        }

        // Apply a confirmed change to the open menu and cached shelf together.
        void setMember(Paper item, boolean member) {
            Paper existing = membership(item);
            if (member && existing == null) {
                Paper saved = new Paper(item);
                saved.added = java.time.Instant.now().toString();
                saved.libraryPreview();
                papers.add(0, saved);
                total++;
            } else if (!member && existing != null) {
                papers.remove(existing);
                total = Math.max(papers.size(), total - 1);
            }
        }
    }

    enum Sort {
        ADDED("Date added"), TITLE("Title"), PUBLISHED("Published");
        final String label;
        Sort(String label) { this.label = label; }
    }

    static int columns(int widthDp) {
        return Math.max(1, Math.min(4, (widthDp + 12) / (180 + 12)));
    }

    static final class LibraryPapers {
        final List<Paper> papers;

        LibraryPapers(List<Folder> folders, Sort sort) {
            Map<String, Paper> unique = new LinkedHashMap<>();
            for (Folder folder : folders) for (Paper paper : folder.papers) {
                String key = paper.libraryId();
                Paper previous = unique.get(key);
                if (previous == null || paper.added.compareTo(previous.added) > 0)
                    unique.put(key, paper);
            }
            papers = new ArrayList<>(unique.values());
            // Missing dates go last in server order. A publication date is never a save date.
            switch (sort) {
                case TITLE: papers.sort((a, b) -> a.label().compareToIgnoreCase(b.label())); break;
                case PUBLISHED: papers.sort((a, b) -> b.date.compareTo(a.date)); break;
                case ADDED: papers.sort((a, b) -> b.added.compareTo(a.added)); break;
            }
        }
    }

    static final class Page {
        final List<Folder> folders = new ArrayList<>();
        final List<Paper> papers = new ArrayList<>();
        int skipped;
        boolean incomplete;
        String message = "";

        Page() {}

        /** Match the folders offered by the bookmark menu, including nested folders. */
        String bookmarkLabel(Paper paper) {
            int count = 0;
            String name = "";
            for (Folder folder : folders) {
                if (!folder.editable() || folder.membership(paper) == null) continue;
                count++;
                name = folder.name;
            }
            return count > 1 ? count + " folders" : name;
        }

        String path(Folder folder) {
            String path = folder.name;
            java.util.Set<String> seen = new java.util.HashSet<>();
            String parent = folder.parent;
            while (!parent.isEmpty() && seen.add(parent)) {
                String next = "";
                for (Folder f : folders) if (f.id.equals(parent)) {
                    path = f.name + " / " + path;
                    next = f.parent;
                    break;
                }
                parent = next;
            }
            return path;
        }

        Page(Tab tab, Object data) throws JSONException {
            if (tab == Tab.LIBRARY) {
                JSONArray items = data instanceof JSONArray ? (JSONArray) data : ((JSONObject) data).getJSONArray("folders");
                for (int i = 0; i < items.length(); i++) {
                    try {
                        JSONObject item = items.getJSONObject(i);
                        Folder folder = new Folder(item);
                        folders.add(folder);
                        skipped += item.getJSONArray("papers").length() - folder.papers.size();
                    } catch (JSONException malformed) { skipped++; }
                }
                if (items.length() > 0 && folders.isEmpty()) throw new JSONException("No readable folders");
            } else {
                JSONArray items = ((JSONObject) data).getJSONArray("papers");
                papers.addAll(papers(items, false));
                skipped = items.length() - papers.size();
            }
        }
    }

    private static List<Paper> papers(JSONArray items, boolean privateFolder) throws JSONException {
        List<Paper> papers = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            try { papers.add(new Paper(items.getJSONObject(i), privateFolder)); }
            catch (JSONException invalid) { /* Keep the other papers and report the skipped count. */ }
        }
        if (items.length() > 0 && papers.isEmpty()) throw new JSONException("No readable paper IDs");
        return papers;
    }

    static String field(JSONObject object, String... names) {
        for (String name : names) {
            Object value = object.opt(name);
            if (value instanceof String && !((String) value).trim().isEmpty()) return ((String) value).trim();
        }
        return "";
    }

    /** Query only the public arXiv identifiers in this feed, once and in a single batch. */
    static String metadataUrl(List<Paper> papers) {
        List<String> ids = new ArrayList<>();
        for (Paper paper : papers) if (paper.arxiv()) ids.add(paper.id);
        if (ids.isEmpty()) return "";
        return "https://export.arxiv.org/api/query?id_list=" + String.join(",", ids) + "&max_results=" + ids.size();
    }

    /** The Atom feed may be reordered and normally adds a version suffix to unversioned IDs. */
    static void metadata(String xml, List<Paper> papers) throws IOException {
        if (xml.contains("<!DOCTYPE")) throw new IOException("Unexpected document type");
        Map<String, Paper> requested = new LinkedHashMap<>();
        for (Paper paper : papers) if (paper.arxiv()) requested.put(paper.id, paper);
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.newSAXParser().parse(new org.xml.sax.InputSource(new StringReader(xml)), new DefaultHandler() {
                final StringBuilder text = new StringBuilder();
                String id, title, published, summary;
                final List<String> authors = new ArrayList<>();
                boolean author;

                @Override public void startElement(String ns, String name, String tag, Attributes attrs) {
                    text.setLength(0);
                    if ("entry".equals(name)) {
                        id = title = published = summary = "";
                        authors.clear();
                    } else if ("author".equals(name)) author = true;
                }

                @Override public void characters(char[] chars, int start, int length) { text.append(chars, start, length); }

                @Override public void endElement(String ns, String name, String tag) {
                    if (id == null) return;
                    String value = text.toString().trim().replaceAll("\\s+", " ");
                    switch (name) {
                        case "id": id = value.replaceFirst("^https?://arxiv\\.org/abs/", ""); break;
                        case "title": title = value; break;
                        case "summary": summary = value; break;
                        case "published": published = value.split("T", 2)[0]; break;
                        case "name": if (author) authors.add(value); break;
                        case "author": author = false; break;
                        case "entry":
                            Paper paper = requested.get(id);
                            if (paper == null) paper = requested.get(id.replaceFirst("v[0-9]+$", ""));
                            if (paper != null) {
                                if (!title.isEmpty()) paper.title = title;
                                paper.authors = String.join(", ", authors);
                                paper.date = published;
                                paper.summary = summary;
                                if (id.matches(".+v[1-9][0-9]*")) paper.thumbnailId = id;
                            }
                            id = null;
                            break;
                    }
                }
            });
        } catch (org.xml.sax.SAXException | javax.xml.parsers.ParserConfigurationException error) {
            throw new IOException("Cannot read arXiv metadata", error);
        }
    }

    private NotebookAlphaXiv() { }
}
