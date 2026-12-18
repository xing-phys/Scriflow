package org.eink.inkprobe.notebook;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;

/** One worker at a time. The bearer header is confined to the fixed, sessionless MCP endpoint. */
final class NotebookAlphaXivClient {
    static final String ENDPOINT = "https://api.alphaxiv.org/mcp/v1";
    private static final String PROTOCOL = "2025-11-25";
    private static final int MAX_RESPONSE = 4 * 1024 * 1024;
    private static long nextQuery;
    interface Connections { HttpURLConnection open(URL url) throws IOException; }
    private final Connections connections;
    private final String version;
    private volatile HttpURLConnection current;
    private boolean initialized;
    private int serial;

    NotebookAlphaXivClient(String version) { this(version, url -> (HttpURLConnection) url.openConnection()); }
    NotebookAlphaXivClient(String version, Connections connections) {
        this.version = version;
        this.connections = connections;
    }

    void initialize(String key) throws IOException, JSONException {
        if (key.isEmpty() || key.length() > 4096 || !key.matches("[!-~]+"))
            throw new IOException("Enter the alphaXiv key alone, without spaces or a Bearer prefix.");
        JSONObject params = new JSONObject().put("protocolVersion", PROTOCOL).put("capabilities", new JSONObject())
            .put("clientInfo", new JSONObject().put("name", "Scriflow").put("version", version));
        JSONObject hello = rpc(key, "initialize", params, ++serial);
        if (!PROTOCOL.equals(hello.getString("protocolVersion"))) throw new IOException("Unsupported alphaXiv MCP version.");
        rpc(key, "notifications/initialized", new JSONObject(), 0);
        initialized = true;
    }

    Page load(String key, Tab tab) throws IOException, JSONException {
        JSONObject arguments = new JSONObject();
        if (tab == Tab.LIBRARY) arguments.put("include_papers", true);
        else arguments.put("limit", 30);
        JSONObject result = tool(key, tab.tool, arguments);
        Object data = result.optJSONObject("structuredContent");
        if (data == null) data = new JSONTokener(text(result)).nextValue();
        if (!(data instanceof JSONObject || tab == Tab.LIBRARY && data instanceof JSONArray))
            throw new JSONException("Unexpected list");
        Page page = new Page(tab, data);
        if (tab != Tab.LIBRARY) {
            try { describe(page.papers); }
            catch (IOException unavailable) { check(); page.incomplete = true; }
            for (Paper paper : page.papers) if (paper.arxiv() && paper.title.isEmpty()) page.incomplete = true;
        }
        return page;
    }

    String read(String key, Paper paper) throws IOException, JSONException {
        return text(tool(key, "get_paper_content", new JSONObject().put("url", paper.url()).put("fullText", true)));
    }

    Page discover(String key, String question, String keywords, String priority) throws IOException, JSONException {
        JSONArray terms = new JSONArray();
        for (String term : keywords.split(",")) if (!term.trim().isEmpty()) terms.put(term.trim());
        if (terms.length() == 0) terms.put(question);
        JSONObject args = new JSONObject().put("keywords", terms).put("question", question)
            .put("difficulty", 4).put("prioritize", priority);
        return NotebookAlphaXivResults.discoveries(response(tool(key, "discover_papers", args)));
    }

    NotebookAlphaXivResults.Matches searchPdf(String key, Paper paper, String query) throws IOException, JSONException {
        JSONArray questions = new JSONArray();
        for (String line : query.split("\n")) if (!line.trim().isEmpty()) questions.put(line.trim());
        return NotebookAlphaXivResults.matches(text(tool(key, "answer_pdf_queries",
            new JSONObject().put("paper", paper.id).put("queries", questions))));
    }

    List<NotebookAlphaXivResults.Person> researchers(String key, String query, boolean topic) throws IOException, JSONException {
        JSONObject args = new JSONObject();
        if (query != null) {
            if (topic) args.put("topic", query).put("topic_authors", "any");
            else args.put("query", query);
        }
        return NotebookAlphaXivResults.people(response(tool(key,
            query == null ? "list_followed_researchers" : "find_researchers", args)));
    }

    void follow(String key, String slug, boolean follow) throws IOException, JSONException {
        tool(key, follow ? "follow_researcher" : "unfollow_researcher", new JSONObject().put("slug", slug));
    }

    void createFolder(String key, String name, Folder parent) throws IOException, JSONException {
        JSONObject args = new JSONObject().put("name", name);
        if (parent != null) args.put("parent_folder_id", parent.id);
        tool(key, "create_folder", args);
    }

    void renameFolder(String key, Folder folder, String name) throws IOException, JSONException {
        tool(key, "rename_folder", new JSONObject().put("folder_id", folder.id).put("name", name));
    }

    void deleteFolder(String key, Folder folder) throws IOException, JSONException {
        tool(key, "delete_folder", new JSONObject().put("folder_id", folder.id));
    }

    void membership(String key, Paper paper, Folder from, Folder to) throws IOException, JSONException {
        JSONObject args = new JSONObject().put("paper_ids_or_urls", new JSONArray().put(paper.id));
        String name;
        if (from != null && to != null) {
            name = "move_papers_between_folders";
            args.put("from_folder_id", from.id).put("to_folder_id", to.id);
        } else {
            name = from == null ? "save_papers_to_folder" : "remove_papers_from_folder";
            args.put("folder_id", (from == null ? to : from).id);
        }
        // A successful tool call can still report an unresolved ID for an individual paper.
        String report = response(tool(key, name, args)).toLowerCase(java.util.Locale.ROOT);
        if (report.contains("not_found") && !report.matches("(?s).*\"not_found\"\\s*:\\s*(?:\\[\\s*\\]|0\\b|false\\b).*")
                || report.contains("not found") || report.contains("could not be found"))
            throw new IOException("alphaXiv couldn’t find this paper. Refresh My library to check.");
    }

    private static String response(JSONObject result) throws JSONException {
        JSONObject structured = result.optJSONObject("structuredContent");
        return structured == null ? text(result) : structured.toString();
    }

    private JSONObject tool(String key, String name, JSONObject arguments) throws IOException, JSONException {
        if (!initialized) initialize(key);
        JSONObject result = rpc(key, "tools/call", new JSONObject().put("name", name).put("arguments", arguments), ++serial);
        if (result.optBoolean("isError")) throw new IOException("alphaXiv couldn’t complete this request. Try again or open the website.");
        return result;
    }

    private static String text(JSONObject result) throws JSONException {
        StringBuilder value = new StringBuilder();
        JSONArray content = result.getJSONArray("content");
        for (int i = 0; i < content.length(); i++) {
            JSONObject item = content.getJSONObject(i);
            if ("text".equals(item.optString("type"))) value.append(item.getString("text")).append('\n');
        }
        if (value.length() == 0) throw new JSONException("Missing text");
        return value.toString().trim();
    }

    private JSONObject rpc(String key, String method, JSONObject params, int id) throws IOException, JSONException {
        JSONObject request = new JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params);
        if (id != 0) request.put("id", id);
        byte[] body = request.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = open(ENDPOINT);
        try {
            if ("discover_papers".equals(params.optString("name")) || "answer_pdf_queries".equals(params.optString("name")))
                c.setReadTimeout(120000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(body.length);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "application/json, text/event-stream");
            c.setRequestProperty("Authorization", "Bearer " + key);
            if (!method.equals("initialize")) c.setRequestProperty("MCP-Protocol-Version", PROTOCOL);
            try (OutputStream out = c.getOutputStream()) { out.write(body); }
            requireOk(c, "alphaXiv");
            if (id == 0) return null;
            try (InputStream input = c.getInputStream()) {
                String type = c.getContentType();
                JSONObject response = type != null && type.startsWith("text/event-stream")
                    ? event(input, id) : new JSONObject(body(input));
                if (!"2.0".equals(response.optString("jsonrpc")) || response.optInt("id", -1) != id
                        || response.has("error")) throw new IOException("alphaXiv rejected the request. Try again or check your key.");
                return response.getJSONObject("result");
            }
        } finally { close(c); }
    }

    /** Stop at the matching reply, even if the server keeps the event stream open. */
    private static JSONObject event(InputStream input, int id) throws IOException, JSONException {
        BufferedReader in = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        StringBuilder data = new StringBuilder();
        StringBuilder line = new StringBuilder();
        for (int size = 0; size < MAX_RESPONSE; size++) {
            if ((size & 4095) == 0) check();
            int ch = in.read();
            if (ch == '\r') continue;
            if (ch >= 0 && ch != '\n') { line.append((char) ch); continue; }
            if (line.indexOf("data:") == 0) data.append(line.substring(5)).append('\n');
            if ((line.length() == 0 || ch < 0) && data.length() > 0) {
                JSONObject reply = new JSONObject(data.toString());
                if (reply.optInt("id", -1) == id) return reply;
                data.setLength(0);
            }
            line.setLength(0);
            if (ch < 0) throw new IOException("The alphaXiv response ended early. Refresh to retry.");
        }
        throw new IOException("The alphaXiv response is too large. Open the website to continue.");
    }

    void describe(List<Paper> papers) throws IOException {
        String url = metadataUrl(papers);
        if (url.isEmpty()) return;
        // arXiv requests a three-second gap and a single connection for API queries.
        synchronized (NotebookAlphaXivClient.class) {
            long wait = nextQuery - System.nanoTime();
            if (wait > 0) try { TimeUnit.NANOSECONDS.sleep(wait); }
            catch (InterruptedException stop) { Thread.currentThread().interrupt(); throw new InterruptedIOException(); }
            HttpURLConnection c = open(url);
            try {
                requireOk(c, "arXiv");
                try (InputStream input = c.getInputStream()) { metadata(body(input), papers); }
            } finally {
                nextQuery = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                close(c);
            }
        }
    }

    /** Optional public cover image, without credentials or redirect handling. */
    byte[] thumbnail(Paper paper) throws IOException {
        String url = paper.thumbnailUrl();
        if (url.isEmpty()) throw new IOException("No public preview.");
        HttpURLConnection c = open(url);
        try {
            c.setReadTimeout(8000);
            requireOk(c, "alphaXiv");
            try (InputStream input = c.getInputStream()) {
                return bytes(input, 1024 * 1024).toByteArray();
            }
        } finally { close(c); }
    }

    void download(Paper paper, File file, NotebookPdfCopy.Progress progress) throws IOException {
        if (!paper.arxiv()) throw new IOException("No public arXiv PDF.");
        HttpURLConnection c = open("https://arxiv.org/pdf/" + paper.id);
        try {
            requireOk(c, "arXiv");
            try (BufferedInputStream input = new BufferedInputStream(c.getInputStream())) {
                input.mark(8);
                for (byte b : "%PDF-".getBytes(StandardCharsets.US_ASCII))
                    if (input.read() != b) throw new IOException("arXiv did not return a PDF. Try opening alphaXiv.");
                input.reset();
                long length = c.getContentLengthLong();
                NotebookPdfCopy.copy(input, file, length, progress);
                if (length >= 0 && length != file.length()) throw new IOException("Incomplete PDF. Please retry.");
            }
        } finally { close(c); }
    }

    private HttpURLConnection open(String url) throws IOException {
        check();
        HttpURLConnection c = connections.open(new URL(url));
        c.setConnectTimeout(12000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "Scriflow/" + version + " (+https://github.com/xing-phys/Scriflow)");
        current = c;
        if (Thread.currentThread().isInterrupted()) {
            close(c);
            throw new InterruptedIOException();
        }
        return c;
    }

    /** Future.cancel alone cannot wake a worker blocked on a socket read. */
    void disconnect() {
        HttpURLConnection pending = current;
        if (pending != null) new Thread(pending::disconnect, "alphaxiv-disconnect").start();
    }

    private void close(HttpURLConnection connection) {
        current = null;
        connection.disconnect();
    }

    private static void requireOk(HttpURLConnection c, String site) throws IOException {
        int code = c.getResponseCode();
        if (code >= 200 && code < 300) return;
        if ((code == 401 || code == 403) && site.equals("alphaXiv"))
            throw new IOException("alphaXiv declined access. Check your key in Connection settings.");
        if (code == 429) throw new IOException(site + " is limiting requests. Please try again later.");
        throw new IOException(site + " returned HTTP " + code + ". Please try again later.");
    }

    private static String body(InputStream input) throws IOException {
        return bytes(input, MAX_RESPONSE).toString("UTF-8");
    }

    private static ByteArrayOutputStream bytes(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int size;
        while ((size = input.read(buffer)) != -1) {
            check();
            if (bytes.size() + size > limit) throw new IOException("Response too large. Open the website to continue.");
            bytes.write(buffer, 0, size);
        }
        return bytes;
    }

    private static void check() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }
}
