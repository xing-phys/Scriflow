package org.eink.inkprobe.notebook;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small, plain-text document titles for offline archives and the sharing inbox. */
final class NotebookWebsiteTitle {
    private static final Pattern HEAD_TOKEN = Pattern.compile("<!--|<(script|style|title|body)(?:\\s[^<>]*)?>|</head\\s*>",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern SCRIPT_END = Pattern.compile("</script\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern STYLE_END = Pattern.compile("</style\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE_END = Pattern.compile("</title\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z]{2,12});");

    static String fromHtml(String html) {
        Matcher tokens = HEAD_TOKEN.matcher(html);
        int offset = 0;
        while (tokens.find(offset)) {
            String tag = tokens.group(1);
            if (tag == null) {
                if (!tokens.group().equals("<!--")) return "";
                int end = html.indexOf("-->", tokens.end());
                if (end < 0) return "";
                offset = end + 3;
                continue;
            }
            if (tag.equalsIgnoreCase("body")) return "";
            Pattern close = tag.equalsIgnoreCase("title") ? TITLE_END : tag.equalsIgnoreCase("script") ? SCRIPT_END : STYLE_END;
            Matcher end = close.matcher(html);
            if (!end.find(tokens.end())) return "";
            if (close == TITLE_END) {
                String title = html.substring(tokens.end(), end.start());
                Matcher entities = ENTITY.matcher(title);
                StringBuffer decoded = new StringBuffer();
                while (entities.find()) entities.appendReplacement(decoded, Matcher.quoteReplacement(entity(entities.group(1))));
                entities.appendTail(decoded);
                return clean(decoded.toString(), 1024);
            }
            offset = end.end();
        }
        return "";
    }

    static String clean(String text, int limit) {
        if (text == null) return "";
        StringBuilder title = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < text.length(); ) {
            int ch = text.codePointAt(i);
            i += Character.charCount(ch);
            if (Character.isWhitespace(ch) || Character.isSpaceChar(ch)) { space = title.length() != 0; continue; }
            if (Character.isISOControl(ch) || ch >= 0x202a && ch <= 0x202e || ch >= 0x2066 && ch <= 0x2069
                    || ch >= 0xd800 && ch <= 0xdfff) continue;
            if (title.length() + (space ? 1 : 0) + Character.charCount(ch) > limit) break;
            if (space) { title.append(' '); space = false; }
            title.appendCodePoint(ch);
        }
        return title.toString();
    }

    private static String entity(String name) {
        if (name.charAt(0) == '#') {
            int cp = name.startsWith("#x") ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
            return Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : "\ufffd";
        }
        switch (name) {
            case "amp": return "&";
            case "lt": return "<";
            case "gt": return ">";
            case "quot": return "\"";
            case "apos": return "'";
            case "nbsp": return " ";
            case "ndash": return "–";
            case "mdash": return "—";
            case "hellip": return "…";
            case "middot": return "·";
            case "lsquo": return "‘";
            case "rsquo": return "’";
            case "ldquo": return "“";
            case "rdquo": return "”";
            default: return "&" + name + ";";
        }
    }

    private NotebookWebsiteTitle() { }
}
