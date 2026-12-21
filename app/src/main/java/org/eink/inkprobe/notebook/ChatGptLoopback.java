package org.eink.inkprobe.notebook;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** One authorization attempt. The browser only returns a code to a local, ephemeral listener. */
final class ChatGptLoopback implements Closeable {
    private static final String PATH = "/auth/callback";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ServerSocket socket;
    private final String authority;
    private final String state = random();
    final String nonce = random(), verifier = random(), redirect;
    final String client;

    ChatGptLoopback(String registeredClient) throws IOException {
        client = registeredClient;
        socket = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
        authority = "127.0.0.1:" + socket.getLocalPort();
        redirect = "http://" + authority + PATH;
        socket.setSoTimeout(400);
    }

    private static String random() {
        byte[] value = new byte[32];
        RANDOM.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    static String form(String... pairs) throws IOException {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            if (i > 0) result.append('&');
            result.append(pairs[i]).append('=').append(URLEncoder.encode(pairs[i+1], "UTF-8"));
        }
        return result.toString();
    }

    String authorize(String host, boolean consent) throws IOException {
        String challenge;
        try {
            challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
        return ChatGptHttp.AUTH + "/api/accounts/authorize?" + form(
            "client_id", client.isEmpty() ? "dynamic_agent_client" : client,
            "ext_agent_host_id", host, "response_type", "code", "redirect_uri", redirect,
            "scope", "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct",
            "resource", ChatGptHttp.API, "state", state, "nonce", nonce,
            "code_challenge_method", "S256", "code_challenge", challenge)
            + (client.isEmpty() ? "&agent_name_hint=Scriflow" : consent ? "&prompt=consent" : "");
    }

    static final class Grant {
        final String client, code;
        Grant(String client, String code) { this.client = client; this.code = code; }
    }

    Grant await(NotebookAiClient.Cancellation cancel) throws IOException {
        long until = System.nanoTime() + TimeUnit.MINUTES.toNanos(10);
        while (System.nanoTime() < until) {
            cancel.check();
            Map<String,String> values;
            try (Socket browser = socket.accept()) {
                browser.setSoTimeout(1500);
                values = read(browser.getInputStream(), cancel);
                boolean accepted = values != null && !values.containsKey("error");
                String message = accepted ? "Return to Scriflow to finish connecting your ChatGPT account."
                    : "Sign-in did not finish. Return to Scriflow to try again.";
                String response = "HTTP/1.1 " + (accepted ? "200 OK" : "400 Bad Request")
                    + "\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\n"
                    + "Content-Security-Policy: default-src 'none'\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
                    + "<!doctype html><meta name=viewport content='width=device-width'><title>Scriflow</title><h1>Scriflow</h1><p>" + message + "</p>";
                try { browser.getOutputStream().write(response.getBytes(StandardCharsets.UTF_8)); }
                catch (IOException ignored) { /* Closing the tab does not invalidate a received code. */ }
            } catch (SocketTimeoutException | SocketException ignored) { continue; }
            if (values == null) continue;
            if (values.containsKey("error")) throw new IOException("ChatGPT sign-in was declined or interrupted.");
            close();
            return new Grant(values.get("client_id"), values.get("code"));
        }
        throw new IOException("ChatGPT sign-in timed out. Start again.");
    }

    private Map<String,String> read(InputStream input, NotebookAiClient.Cancellation cancel) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int tail = 0;
        long start = System.nanoTime();
        while (bytes.size() < 16384 && System.nanoTime()-start < TimeUnit.SECONDS.toNanos(4)) {
            cancel.check();
            int next = input.read();
            if (next < 0) return null;
            bytes.write(next);
            tail = tail << 8 | next;
            if (tail == 0x0d0a0d0a) break;
        }
        if (tail != 0x0d0a0d0a) return null;
        String[] lines = bytes.toString("US-ASCII").split("\r\n");
        if (lines.length == 0) return null;
        String[] request = lines[0].split(" ");
        if (request.length != 3 || !"GET".equals(request[0]) || !request[1].startsWith(PATH+"?")) return null;
        boolean host = false;
        for (int i=1; i<lines.length; i++) {
            if (!lines[i].regionMatches(true, 0, "Host:", 0, 5)) continue;
            if (host || !authority.equals(lines[i].substring(5).trim())) return null;
            host = true;
        }
        if (!host) return null;
        Map<String,String> values = new HashMap<>();
        try {
            for (String pair : request[1].substring(PATH.length()+1).split("&")) {
                int split = pair.indexOf('=');
                if (split <= 0 || values.put(URLDecoder.decode(pair.substring(0,split),"UTF-8"),
                        URLDecoder.decode(pair.substring(split+1),"UTF-8")) != null) return null;
            }
        } catch (IllegalArgumentException invalid) { return null; }
        if (!state.equals(values.get("state")) || !ChatGptHttp.AUTH.equals(values.getOrDefault("iss", ChatGptHttp.AUTH))) return null;
        if (values.containsKey("error")) return values;
        String returned = values.getOrDefault("client_id", client);
        if (returned.isEmpty() || returned.equals("dynamic_agent_client") || !returned.matches("[a-zA-Z0-9._~-]{1,256}")
                || !client.isEmpty() && !returned.equals(client) || values.getOrDefault("code","").isEmpty()) return null;
        values.put("client_id", returned);
        return values;
    }

    @Override public void close() throws IOException { socket.close(); }
}
