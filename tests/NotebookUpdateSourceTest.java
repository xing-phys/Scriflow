package org.eink.inkprobe.notebook;

public final class NotebookUpdateSourceTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        String v="0.49.0-rc.1",name=NotebookUpdateSource.apkName(v),url="https://github.com/xing-phys/Scriflow/releases/download/v"+v+"/"+name;
        check(NotebookUpdateSource.releaseAsset(url,v,false),"exact project APK");
        check(NotebookUpdateSource.releaseAsset(url+".sha256",v,true),"exact checksum asset");
        for(String bad:new String[]{url+"?token=x",url+"#x",url.replace("https:","http:"),url.replace("github.com","github.com.evil.test"),url.replace("Scriflow","other"),url.replace("/v0.49", "/v0.48"),url.replace("github.com/","user@github.com/")})
            check(!NotebookUpdateSource.releaseAsset(bad,v,false),"reject unrelated asset");
        check(NotebookUpdateSource.trustedHttps("https://release-assets.githubusercontent.com/a?sig=x"),"release CDN accepts signed queries");
        check(!NotebookUpdateSource.trustedHttps("https://release-assets.githubusercontent.com.evil.test/a"),"lookalike CDN rejected");
        check(!NotebookUpdateSource.trustedHttps("http://github.com/a"),"cleartext rejected");
        check(!NotebookUpdateSource.trustedHttps("https://api.github.com/repos/xing-phys/Scriflow/releases"),
            "Update discovery does not fall back to the REST API");
        String tag = "https://github.com/xing-phys/Scriflow/releases/tag/v";
        check(NotebookUpdateSource.tag(tag + "0.33.2").value.equals("0.33.2"), "Public stable redirect identifies the version");
        check(NotebookUpdateSource.asset(NotebookUpdateSource.tag(tag + v), true).equals(url + ".sha256"),
            "The checksum URL is derived from the trusted release tag");
        for (String bad : new String[]{tag + v + "?x=y", tag + v + "/extra", tag + "main", tag.replace("Scriflow", "other") + v})
            check(NotebookUpdateSource.tag(bad) == null, "Foreign or malformed tag URLs are ignored");
        String feed = "<feed xmlns='http://www.w3.org/2005/Atom'>"
            + "<link rel='alternate' href='" + tag + "9.9.9'/>"
            + "<entry><link rel='alternate' href='" + tag + "0.50.0-rc.2'/></entry>"
            + "<entry><link rel='alternate' href='" + tag + "0.49.0'/><content><link rel='alternate' href='" + tag + "9.9.9'/></content></entry>"
            + "<entry><link rel='alternate' href='https://example.com/xing-phys/Scriflow/releases/tag/v9.9.9'/></entry>"
            + "</feed>";
        java.util.List<NotebookReleaseVersion> entries = NotebookUpdateSource.feed(feed);
        check(entries.size() == 2 && entries.get(0).preview && !entries.get(1).preview, "Atom discovery includes stable and preview entries only");
        try {
            NotebookUpdateSource.feed("<!DOCTYPE feed SYSTEM 'http://example.com/feed.dtd'>" + feed);
            throw new AssertionError("Feeds with DTDs must be rejected");
        } catch (java.io.IOException expected) { check(true, "XML declarations cannot add external update inputs"); }
        String hash="0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        check(hash.equals(NotebookUpdateSource.checksum(hash+"  "+name+"\n",v)),"matching checksum");
        check(NotebookUpdateSource.checksum(hash+"  other.apk\n",v)==null,"checksum names its APK");
        check(NotebookUpdateSource.checksum(hash+"  "+name+"\n"+hash+"  extra.apk\n",v)==null,"extra checksum lines rejected");
        System.out.println("NotebookUpdateSource: "+checks+" assertions passed.");
    }
}
