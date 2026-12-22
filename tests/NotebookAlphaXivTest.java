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
                assert url.getHost().equals("arxiv.org") || url.getHost().equals("export.arxiv.org")
                    || url.getHost().equals("thumbnails.assets.alphaxiv.org");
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
            assert !expected.toString().contains("fake-key");
        }
    }

    private static void researchAndLibrary(Paper paper, Folder reading) throws Exception {
        Reply search = event(12, "1. [ID=quant-ph/9705052] **Stabilizer codes** (https://www.alphaxiv.org/abs/quant-ph/9705052)\n"
            + "A quantum code\n2. [ID=1706.03762] **Another paper**\n3. [ID=../../bad] **Untrusted**");
        Page discoveries = client.discover("fake-key", "Find stabilizer codes", "stabilizer, codes", "historical");
        assert discoveries.papers.size() == 2 && discoveries.skipped == 1;
        assert discoveries.papers.get(0).title.equals("Stabilizer codes");
        assert discoveries.papers.get(0).summary.equals("A quantum code");
        JSONObject terms = arguments(search, "discover_papers");
        assert terms.getJSONArray("keywords").getString(1).equals("codes") && terms.getInt("difficulty") == 4;
        assert terms.getString("prioritize").equals("historical");
        assert NotebookAlphaXivResults.discoveries("No results").message.equals("No results");
        assert NotebookAlphaXivResults.discoveries("{\"papers\":[{\"id\":\"1706.03762\"}]}").papers.get(0).arxiv();

        Reply answer = event(13, "<paper id=\"quant-ph/9705052\"><notice>Version 2</notice>"
            + "<page num=\"8\">X &amp; Y</page><page num=\"23\">Error models</page></paper>");
        NotebookAlphaXivResults.Matches matches = client.searchPdf("fake-key", paper, "errors\n\nsyndrome");
        assert matches.pages.size() == 2 && matches.pages.get(1).page == 23;
        assert matches.pages.get(0).text.equals("X & Y") && matches.notice.equals("Version 2");
        JSONObject query = arguments(answer, "answer_pdf_queries");
        assert query.length() == 2 && query.getString("paper").equals(paper.id) && query.getJSONArray("queries").length() == 2;
        assert NotebookAlphaXivResults.matches("<paper><no_relevant_pages/></paper>").pages.isEmpty();
        reject(() -> NotebookAlphaXivResults.matches("<!DOCTYPE test><paper/>"));
        reject(() -> NotebookAlphaXivResults.matches("<paper><page num=\"not-a-number\"/></paper>"));

        Reply person = event(14, "[SLUG=d-g] **D G**\nQuantum information");
        NotebookAlphaXivResults.Person found = client.researchers("fake-key", "codes", true).get(0);
        assert found.slug.equals("d-g") && found.name.equals("D G");
        assert arguments(person, "find_researchers").getString("topic_authors").equals("any");
        Reply follow = event(15, "Followed");
        client.follow("fake-key", found.slug, true);
        assert arguments(follow, "follow_researcher").getString("slug").equals("d-g");
        Reply list = event(16, "{\"researchers\":[{\"slug\":\"d-g\",\"name\":\"D G\"}]}");
        assert client.researchers("fake-key", null, false).get(0).slug.equals("d-g");
        assert arguments(list, "list_followed_researchers").length() == 0;
        Reply unfollow = event(17, "Unfollowed");
        client.follow("fake-key", found.slug, false);
        assert arguments(unfollow, "unfollow_researcher").getString("slug").equals("d-g");

        Page library = new Page();
        library.folders.add(reading);
        Folder folder = new Folder(new JSONObject("{\"name\":\"Codes\",\"type\":\"custom\",\"folder_id\":\"b\",\"parent_id\":\"a\",\"papers\":[]}"));
        library.folders.add(folder);
        assert library.path(folder).equals("Reading / Codes");
        Paper versioned = new Paper(paper.id + "v2", "Another version");
        assert library.bookmarkLabel(paper).isEmpty();
        folder.setMember(paper, true);
        assert library.bookmarkLabel(versioned).equals("Codes");
        reading.setMember(versioned, true);
        assert library.bookmarkLabel(paper).equals("2 folders");
        folder.setMember(versioned, false);
        assert library.bookmarkLabel(paper).equals("Reading");
        reading.setMember(paper, false);
        assert library.bookmarkLabel(versioned).isEmpty();
        Reply create = event(18, "{\"folder_id\":\"b\"}");
        client.createFolder("fake-key", "Codes", reading);
        assert arguments(create, "create_folder").getString("parent_folder_id").equals("a");
        Reply rename = event(19, "Renamed");
        client.renameFolder("fake-key", folder, "QEC");
        assert arguments(rename, "rename_folder").getString("name").equals("QEC");
        Reply save = event(20, "{\"added\":[\"quant-ph/9705052\"],\"not_found\":[]}");
        client.membership("fake-key", paper, null, folder);
        assert arguments(save, "save_papers_to_folder").getString("folder_id").equals("b");
        Reply move = event(21, "Moved");
        client.membership("fake-key", paper, folder, reading);
        JSONObject moved = arguments(move, "move_papers_between_folders");
        assert moved.getString("from_folder_id").equals("b") && moved.getString("to_folder_id").equals("a");
        assert moved.getJSONArray("paper_ids_or_urls").getString(0).equals(paper.id);
        Reply remove = event(22, "Removed");
        client.membership("fake-key", paper, reading, null);
        assert arguments(remove, "remove_papers_from_folder").getString("folder_id").equals("a");
        Reply delete = event(23, "Deleted");
        client.deleteFolder("fake-key", folder);
        assert arguments(delete, "delete_folder").getString("folder_id").equals("b");
        event(24, "{\"status\":\"not_found\"}");
        reject(() -> client.membership("fake-key", paper, null, folder));
        queue(new Reply("{\"jsonrpc\":\"2.0\",\"id\":25,\"result\":{\"isError\":true}}"));
        reject(() -> client.deleteFolder("fake-key", folder));
        event(26, "{\"added\":1,\"not_found\":0}");
        client.membership("fake-key", paper, null, folder);
    }

    private static JSONObject arguments(Reply reply, String name) throws Exception {
        assert reply.params().getString("name").equals(name);
        return reply.params().getJSONObject("arguments");
    }

    private static void localCopy(Paper paper, Paper upload) throws Exception {
        File stage = Files.createTempDirectory("alphaxiv-local").toFile();
        File metadata = new File(stage, "alphaxiv.id");
        try {
            reject(() -> NotebookAlphaXivStore.stage(stage, upload));
            NotebookAlphaXivStore.stage(stage, paper);
            NotebookAlphaXivStore.Copy saved = NotebookAlphaXivStore.read(stage, 2, 7, Long.MAX_VALUE);
            assert saved.book == 2 && saved.generation == 7 && saved.opened == Long.MAX_VALUE;
            assert saved.paper.id.equals(paper.id) && saved.paper.title.equals(paper.title);
            assert NotebookAlphaXivStore.read(stage, 2, 7, 0).opened == metadata.lastModified();
            Files.write(metadata.toPath(), new byte[]{1});
            reject(() -> NotebookAlphaXivStore.read(stage, 2, 7, 0));
        } finally {
            Files.deleteIfExists(metadata.toPath());
            Files.deleteIfExists(stage.toPath());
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
        assert paper.thumbnailUrl().equals("https://thumbnails.assets.alphaxiv.org/quant-ph/9705052v1.png");
        assert page.papers.get(1).thumbnailUrl().equals("https://thumbnails.assets.alphaxiv.org/1706.03762v7.png");
        assert page.papers.get(2).thumbnailUrl().isEmpty();
        Reply preview = queue(new Reply(new byte[]{1, 2, 3}));
        assert client.thumbnail(paper).length == 3 && preview.closed;
        assert preview.getURL().toString().equals(paper.thumbnailUrl());
        Reply redirect = queue(new Reply("")); redirect.code = 302;
        reject(() -> client.thumbnail(paper));
        assert redirect.closed;
        queue(new Reply(new byte[1024 * 1024 + 1]));
        reject(() -> client.thumbnail(paper));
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
        Paper flagged = new Paper(new JSONObject("{\"id\":\"1706.03762\"}"), true);
        flagged.copyDetails(page.papers.get(1));
        assert flagged.thumbnailUrl().isEmpty();
        reject(() -> client.thumbnail(flagged));
        assert reading.papers.get(0).thumbnailUrl().endsWith("/1706.03762v1.png");
        Folder archive = new Folder(new JSONObject("{\"name\":\"Archive\",\"papers\":["
            + "{\"id\":\"1706.03762v1\",\"added_at\":\"2026-12-17\"},"
            + "{\"id\":\"2501.12345\",\"added_at\":\"2026-12-18\",\"publication_date\":\"2025-01-02\"}]}"));
        LibraryPapers grid = new LibraryPapers(java.util.Arrays.asList(reading, archive), Sort.ADDED);
        assert grid.papers.size() == 2;
        assert grid.papers.get(0).thumbnailUrl().endsWith("/2501.12345v1.png");
        grid = new LibraryPapers(java.util.Arrays.asList(reading, archive, saved.folders.get(1)), Sort.ADDED);
        assert grid.papers.get(0).id.equals("2501.12345") && grid.papers.get(2) == upload;
        Folder shelf = new Folder(new JSONObject("{\"name\":\"Tests\",\"papers\":["
            + "{\"id\":\"1706.03762\",\"title\":\"zeta\",\"added_at\":\"2026-01-03\",\"published\":\"2017-06-10\"},"
            + "{\"id\":\"2501.12345\",\"title\":\"Beta\",\"added_at\":\"2026-01-02\",\"published\":\"2025-01-04\"},"
            + "{\"id\":\"2401.12345\",\"title\":\"alpha\"}]}"));
        for (Sort sort : Sort.values()) {
            grid = new LibraryPapers(Collections.singletonList(shelf), sort);
            assert grid.papers.get(0).title.equals(sort == Sort.ADDED ? "zeta" : sort == Sort.TITLE ? "alpha" : "Beta");
        }
        Paper version = reading.papers.get(0);
        assert shelf.membership(version) == shelf.papers.get(0);
        shelf.setMember(version, false);
        assert shelf.membership(version) == null && shelf.total == 2 && reading.membership(version) != null;
        shelf.setMember(version, true);
        shelf.setMember(version, true);
        assert shelf.total == 3 && !shelf.membership(version).added.isEmpty() && version.added.isEmpty();
        assert columns(300) == 1 && columns(400) == 2 && columns(610) == 3;
        assert columns(798) == 4 && columns(1300) == 4;
        assert upload.thumbnailUrl().isEmpty();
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

        researchAndLibrary(paper, reading);
        localCopy(paper, upload);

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
        System.out.println("alphaXiv: MCP handshake, SSE/JSON, feed order, private entries, discovery, semantic pages, follows, folder edits and PDF storage checks passed.");
    }
}
