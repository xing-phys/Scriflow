package org.eink.inkprobe.notebook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Queue;
import org.json.JSONException;
import org.json.JSONObject;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;

/** Replay MCP and Atom responses without an account, quota or network access. */
public final class NotebookAlphaXivTest {
    private static class Reply extends HttpURLConnection {
        final ByteArrayOutputStream request = new ByteArrayOutputStream();
        final byte[] bytes;
        int code = 200;
        String type = "application/json";
        boolean closed;
        Reply(byte[] content) { super(null); bytes = content; }
        Reply(String content) { this(content.getBytes(StandardCharsets.UTF_8)); }
        public void connect() { }
        public void disconnect() { closed = true; }
        public boolean usingProxy() { return false; }
        public OutputStream getOutputStream() { return request; }
        public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        void urlForTest(URL endpoint) { url = endpoint; }
        public int getResponseCode() { check(); return code; }
        public long getContentLengthLong() { return bytes.length; }
        public String getContentType() { return type; }
        JSONObject sent() throws Exception { return new JSONObject(request.toString("UTF-8")); }
        JSONObject params() throws Exception { return sent().getJSONObject("params"); }
        void check() {
            assert !getInstanceFollowRedirects();
            assert getConnectTimeout() > 0 && getReadTimeout() > 0;
            if (url.toString().equals(NotebookAlphaXivClient.ENDPOINT)) {
                assert "Bearer fake-key".equals(getRequestProperty("Authorization"));
                assert getRequestProperty("Accept").contains("text/event-stream");
                assert "POST".equals(getRequestMethod());
            } else {
                assert url.getHost().equals("arxiv.org") || url.getHost().equals("export.arxiv.org");
                assert getRequestProperty("Authorization") == null;
                assert request.size() == 0;
            }
        }
    }

    private static final Queue<Reply> replies = new ArrayDeque<>();
    private static final NotebookAlphaXivClient client = new NotebookAlphaXivClient("test", url -> {
        Reply reply = replies.remove();
        reply.urlForTest(url);
        return reply;
    });

    private static Reply queue(Reply reply) { replies.add(reply); return reply; }

    private static Reply event(int id, String text) throws Exception {
        String result = "{\"content\":[{\"type\":\"text\",\"text\":" + JSONObject.quote(text) + "}]}";
        Reply reply = new Reply(": keepalive\r\n\r\nevent: message\ndata: {\"method\":\"notifications/progress\"}\n\n"
            + "event: message\r\ndata: {\"jsonrpc\":\"2.0\",\r\ndata: \"id\":" + id + ",\"result\":" + result + "}\r\n\r\n"
            + "data: invalid trailing event\n\n");
        reply.type = "text/event-stream; charset=utf-8";
        return queue(reply);
    }

    private interface Action { void run() throws Exception; }
    private static void reject(Action action) throws Exception {
        try { action.run(); throw new AssertionError("Invalid input accepted"); }
        catch (IOException | JSONException expected) {
            assert !expected.getMessage().contains("fake-key");
        }
    }

    public static void main(String[] args) throws Exception {
        reject(() -> client.initialize("bad\nkey"));
        for (int code : new int[]{401, 429, 302}) {
            Reply error = queue(new Reply("fake-key"));
            error.code = code;
            reject(() -> client.initialize("fake-key"));
            assert error.closed;
        }
        Reply hello = queue(new Reply("{\"jsonrpc\":\"2.0\",\"id\":4,\"result\":{\"protocolVersion\":\"2025-11-25\"}}"));
        Reply initialized = queue(new Reply(""));
        initialized.code = 202;
        Reply feed = event(5, "{\"papers\":[{\"universal_paper_id\":\"quant-ph/9705052\"},"
            + "{\"universal_paper_id\":\"1706.03762\"},{\"universal_paper_id\":\"2608.link-blog\"},"
            + "{\"universal_paper_id\":\"../bad?url=https://evil.invalid\"}]}");
        String xml = args.length == 0
            ? "<feed xmlns=\"http://www.w3.org/2005/Atom\"><entry><id>http://arxiv.org/abs/1706.03762v7</id>"
              + "<title>Attention Is All You Need</title><author><name>A &amp; B</name></author></entry>"
              + "<entry><id>https://arxiv.org/abs/quant-ph/9705052v1</id><published>1997-05-15T00:00:00Z</published>"
              + "<title>Stabilizer Codes and\n Quantum Error Correction</title><summary>Test abstract.</summary></entry></feed>"
            : new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        Reply metadata = queue(new Reply(xml));
        Page page = client.load("fake-key", Tab.FOR_YOU);
        assert hello.sent().getString("method").equals("initialize");
        assert initialized.sent().getString("method").equals("notifications/initialized") && !initialized.sent().has("id");
        assert feed.params().getString("name").equals("get_for_you_feed");
        assert feed.getRequestProperty("MCP-Protocol-Version").equals("2025-11-25");
        assert hello.closed && initialized.closed && feed.closed && metadata.closed;
        assert page.skipped == 1 && page.papers.size() == 3 && !page.incomplete;
        assert metadata.getURL().getQuery().equals("id_list=quant-ph/9705052,1706.03762&max_results=2");
        Paper paper = page.papers.get(0);
        assert paper.title.equals("Stabilizer Codes and Quantum Error Correction");
        assert paper.date.startsWith("1997-") && !paper.summary.isEmpty();
        assert page.papers.get(1).title.equals("Attention Is All You Need") && !page.papers.get(1).authors.isEmpty();
        assert !page.papers.get(2).arxiv();
        reject(() -> metadata("<!DOCTYPE test><feed/>", page.papers));
        Paper copy = new Paper(paper);
        copy.title = "Cancelled request";
        assert !paper.label().equals(copy.label());

        Reply hot = queue(new Reply("{\"jsonrpc\":\"2.0\",\"id\":6,\"result\":{\"structuredContent\":{\"papers\":[]}}}"));
        assert client.load("fake-key", Tab.HOT).papers.isEmpty();
        assert hot.params().getString("name").equals("get_hot_feed");
        Reply library = event(7, "{\"folders\":[{\"name\":\"Reading\",\"folder_id\":\"a\",\"paper_count\":51,"
            + "\"papers_truncated\":true,\"papers\":[{\"id\":\"1706.03762v1\",\"title\":\"Saved title\"}]},"
            + "{\"name\":\"Private\",\"papers\":[{\"universal_paper_id\":\"2501.09999\",\"is_private\":true}]}]}");
        Page saved = client.load("fake-key", Tab.LIBRARY);
        assert library.params().getString("name").equals("list_library");
        assert library.params().getJSONObject("arguments").getBoolean("include_papers");
        Folder reading = saved.folders.get(0);
        assert reading.truncated && reading.total == 51 && reading.papers.get(0).label().equals("Saved title");
        Page partial = new Page(Tab.LIBRARY, new org.json.JSONArray("[{}, {\"name\":\"Empty\",\"papers\":[]}]"));
        assert partial.skipped == 1 && partial.folders.get(0).papers.isEmpty();
        Paper upload = saved.folders.get(1).papers.get(0);
        assert !upload.arxiv() && metadataUrl(Collections.singletonList(upload)).isEmpty();
        Reply text = event(8, "Extracted paper");
        assert client.read("fake-key", upload).equals("Extracted paper");
        assert text.params().getString("name").equals("get_paper_content");
        assert text.params().getJSONObject("arguments").getBoolean("fullText");
        queue(new Reply("{\"jsonrpc\":\"2.0\",\"id\":9,\"result\":{\"isError\":true}}"));
        reject(() -> client.load("fake-key", Tab.HOT));
        event(10, "unexpected response");
        reject(() -> client.load("fake-key", Tab.LIBRARY));
        queue(new Reply("{\"jsonrpc\":\"2.0\",\"id\":57,\"result\":{}}"));
        reject(() -> client.load("fake-key", Tab.FOR_YOU));

        File destination = File.createTempFile("scriflow-test-", ".pdf");
        try {
            reject(() -> client.download(upload, destination, (n, size) -> {}));
            queue(new Reply("<html>unavailable</html>"));
            reject(() -> client.download(paper, destination, (n, size) -> {}));
            Reply pdf = queue(args.length == 0 ? new Reply("%PDF-1.4\n%%EOF\n") : new Reply(Files.readAllBytes(Paths.get(args[1]))));
            client.download(paper, destination, (n, size) -> { assert n <= size; });
            assert pdf.getURL().toString().equals("https://arxiv.org/pdf/quant-ph/9705052");
            assert pdf.closed && java.util.Arrays.equals(pdf.bytes, Files.readAllBytes(destination.toPath()));
        } finally { Files.deleteIfExists(destination.toPath()); }
        assert replies.isEmpty();
        // A blocked download should release promptly when a different tab is selected.
        java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch stopped = new java.util.concurrent.CountDownLatch(1);
        NotebookAlphaXivClient slow = new NotebookAlphaXivClient("test", url -> new Reply("") {
            @Override public int getResponseCode() {
                started.countDown();
                try { stopped.await(5, java.util.concurrent.TimeUnit.SECONDS); }
                catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
                return 503;
            }
            @Override public void disconnect() { stopped.countDown(); }
        });
        java.util.concurrent.FutureTask<Void> task = new java.util.concurrent.FutureTask<>(() -> {
            reject(() -> slow.download(paper, destination, (n, size) -> {}));
            return null;
        });
        new Thread(task).start();
        assert started.await(2, java.util.concurrent.TimeUnit.SECONDS);
        slow.disconnect();
        task.get(2, java.util.concurrent.TimeUnit.SECONDS);
        System.out.println("alphaXiv: MCP handshake, SSE/JSON, feed order, library, private entries, PDF and error checks passed.");
    }
}
