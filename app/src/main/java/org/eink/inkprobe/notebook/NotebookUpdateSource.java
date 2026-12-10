package org.eink.inkprobe.notebook;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/** Restrict update metadata to this project's release assets and HTTPS CDN redirects. */
final class NotebookUpdateSource {
    private static final String GITHUB = "https://github.com";
    private static final String RELEASE_PATH = "/xing-phys/Scriflow/releases";
    private static final String RELEASES = GITHUB + RELEASE_PATH;
    static final String STABLE = RELEASES + "/latest", FEED = RELEASES + ".atom";
    private static final String ATOM = "http://www.w3.org/2005/Atom";
    private static final Pattern CHECKSUM = Pattern.compile("(?i)^([0-9a-f]{64})[ \\t]+\\*?([^\\r\\n]+)[\\r\\n]*$");
    private NotebookUpdateSource() { }

    enum Apk {
        UNIVERSAL(""), ARM64("-arm64-v8a");

        private final String suffix;

        Apk(String suffix) { this.suffix = suffix; }

        String fileName(String version) { return "scriflow-" + version + suffix + ".apk"; }

        private String path(String version, boolean checksum) {
            return RELEASE_PATH + "/download/v" + version + "/" + fileName(version) + (checksum ? ".sha256" : "");
        }

        String asset(NotebookReleaseVersion version, boolean checksum) {
            return GITHUB + path(version.value, checksum);
        }

        String checksum(String text, NotebookReleaseVersion version) {
            if (text == null || text.length() > 1024) return null;
            Matcher match = CHECKSUM.matcher(text);
            return match.matches() && match.group(2).equals(fileName(version.value))
                ? match.group(1).toLowerCase(Locale.ROOT) : null;
        }
    }

    static Apk[] apkChoices(String[] supportedAbis) {
        for (String abi : supportedAbis) {
            if ("arm64-v8a".equals(abi)) return new Apk[]{Apk.ARM64, Apk.UNIVERSAL};
        }
        return new Apk[]{Apk.UNIVERSAL};
    }
    static NotebookReleaseVersion tag(String url) {
        if (url == null) return null;
        try {
            URI uri = new URI(url);
            if (!trustedHttps(url) || !"github.com".equalsIgnoreCase(uri.getHost()) || uri.getQuery() != null) return null;
            String prefix = RELEASE_PATH + "/tag/v", path = uri.getRawPath();
            return path.startsWith(prefix) ? NotebookReleaseVersion.parse(path.substring(prefix.length())) : null;
        } catch (java.net.URISyntaxException invalid) { return null; }
    }
    static List<NotebookReleaseVersion> feed(String xml) throws IOException {
        if (xml.contains("<!DOCTYPE")) throw new IOException("Could not read the GitHub release feed.");
        List<NotebookReleaseVersion> releases = new ArrayList<>();
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            XMLReader parser = factory.newSAXParser().getXMLReader();
            parser.setEntityResolver((id, resource) -> { throw new SAXException("External XML resource"); });
            parser.setContentHandler(new DefaultHandler() {
                int depth;
                boolean feed, entry;
                @Override public void startElement(String namespace, String name, String qualified, Attributes attributes) {
                    depth++;
                    if (depth == 1) feed = ATOM.equals(namespace) && name.equals("feed");
                    if (depth == 2) entry = feed && ATOM.equals(namespace) && name.equals("entry");
                    if (entry && depth == 3 && ATOM.equals(namespace) && name.equals("link")
                            && "alternate".equals(attributes.getValue("rel"))) {
                        NotebookReleaseVersion release = tag(attributes.getValue("href"));
                        if (release != null) releases.add(release);
                    }
                }
                @Override public void endElement(String namespace, String name, String qualified) { depth--; }
                @Override public void endDocument() throws SAXException {
                    if (!feed) throw new SAXException("Missing Atom release feed");
                }
            });
            parser.parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException error) {
            throw new IOException("Could not read the GitHub release feed.", error);
        }
        return releases;
    }
    static boolean releaseAsset(String url, String version, Apk apk, boolean checksum) {
        if (NotebookReleaseVersion.parse(version)==null) return false;
        String expected=apk.path(version, checksum);
        try {
            URI uri=new URI(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && "github.com".equalsIgnoreCase(uri.getHost())
                && (uri.getPort()==-1||uri.getPort()==443) && uri.getUserInfo()==null && uri.getQuery()==null
                && uri.getFragment()==null && expected.equals(uri.getRawPath());
        } catch(Exception invalid){return false;}
    }
    static boolean trustedHttps(String url) {
        try {
            URI uri=new URI(url); String host=uri.getHost(); if(host==null)return false;
            host=host.toLowerCase(Locale.ROOT);
            return "https".equalsIgnoreCase(uri.getScheme()) && (uri.getPort()==-1||uri.getPort()==443)
                && uri.getUserInfo()==null && uri.getFragment()==null
                && (host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com"));
        } catch(Exception invalid){return false;}
    }
}
