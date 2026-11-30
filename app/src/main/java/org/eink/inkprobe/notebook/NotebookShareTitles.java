package org.eink.inkprobe.notebook;

import java.io.IOException;
import java.io.Reader;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Read public page titles without executing the page or sharing the tablet's browser cookies. */
final class NotebookShareTitles {
    private static final int HEAD_LIMIT = 96 * 1024;
    private final OkHttpClient http = new OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        .dns(NotebookShareTitles::publicAddresses).followRedirects(false).followSslRedirects(false)
        .callTimeout(5, TimeUnit.SECONDS).connectTimeout(2500, TimeUnit.MILLISECONDS).build();

    String lookup(String address) {
        try {
            HttpUrl url = HttpUrl.get(address);
            for (int redirects = 0; redirects <= 3 && !Thread.currentThread().isInterrupted(); redirects++) {
                if (!url.username().isEmpty() || !url.password().isEmpty() || url.port() != (url.isHttps() ? 443 : 80)) return "";
                String host = url.host();
                if ((host.indexOf(':') >= 0 || host.matches("[0-9.]+")) && !publicAddress(InetAddress.getByName(host))) return "";
                Request request = new Request.Builder().url(url.newBuilder().fragment(null).build())
                    .header("Accept", "text/html, application/xhtml+xml").header("User-Agent", "Scriflow").build();
                try (Response response = http.newCall(request).execute()) {
                    if (response.isRedirect()) {
                        String location = response.header("Location");
                        HttpUrl target = location == null ? null : url.resolve(location);
                        if (target == null || url.isHttps() && !target.isHttps()) return "";
                        url = target;
                        continue;
                    }
                    if (!response.isSuccessful() || response.body().contentType() == null) return "";
                    String type = response.body().contentType().subtype();
                    if (!"html".equalsIgnoreCase(type) && !"xhtml+xml".equalsIgnoreCase(type)) return "";
                    try (Reader body = response.body().charStream()) {
                        return readTitle(body);
                    }
                }
            }
        } catch (IOException | IllegalArgumentException unavailable) { /* The original link stays available. */ }
        return "";
    }

    private static String readTitle(Reader body) throws IOException {
        StringBuilder head = new StringBuilder();
        char[] buffer = new char[4096];
        for (int size; head.length() < HEAD_LIMIT
                && (size = body.read(buffer, 0, Math.min(buffer.length, HEAD_LIMIT - head.length()))) > 0; ) {
            head.append(buffer, 0, size);
            String copy = head.toString();
            String title = NotebookWebsiteTitle.fromHtml(copy);
            if (!title.isEmpty()) return title;
            if (copy.toLowerCase(java.util.Locale.ROOT).contains("</head>")) break;
        }
        return "";
    }

    private static List<InetAddress> publicAddresses(String host) throws UnknownHostException {
        List<InetAddress> addresses = new ArrayList<>();
        for (InetAddress address : Dns.SYSTEM.lookup(host)) if (publicAddress(address)) addresses.add(address);
        if (addresses.isEmpty()) throw new UnknownHostException("No public address");
        return addresses;
    }

    private static boolean publicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) return false;
        byte[] bytes = address.getAddress();
        int a = bytes[0] & 255, b = bytes[1] & 255;
        if (bytes.length == 16) {
            boolean relay = a == 0x20 && (b == 0x02 || b == 0x01 && bytes[2] == 0 && bytes[3] == 0);
            return (a & 0xe0) == 0x20 && !relay;
        }
        return a != 0 && a < 224 && !(a == 100 && b >= 64 && b <= 127)
            && !(a == 198 && (b == 18 || b == 19));
    }
}
