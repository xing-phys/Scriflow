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
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int size;
        while ((size = input.read(buffer)) != -1) {
            check();
            if (bytes.size() + size > MAX_RESPONSE) throw new IOException("Response too large. Open the website to continue.");
            bytes.write(buffer, 0, size);
        }
        return bytes.toString("UTF-8");
    }

    private static void check() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }
}
