package org.eink.inkprobe.notebook;

import java.util.Arrays;
import org.eink.inkprobe.notebook.NotebookUpdateSource.Apk;

public final class NotebookUpdateSourceTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        String v="0.49.0-rc.1",name="scriflow-"+v+".apk",url="https://github.com/xing-phys/Scriflow/releases/download/v"+v+"/"+name;
        check(NotebookUpdateSource.releaseAsset(url,v,Apk.UNIVERSAL,false),"exact project APK");
        check(NotebookUpdateSource.releaseAsset(url+".sha256",v,Apk.UNIVERSAL,true),"exact checksum asset");
        for(String bad:new String[]{url+"?token=x",url+"#x",url.replace("https:","http:"),url.replace("github.com","github.com.evil.test"),url.replace("Scriflow","other"),url.replace("/v0.49", "/v0.48"),url.replace("github.com/","user@github.com/")})
            check(!NotebookUpdateSource.releaseAsset(bad,v,Apk.UNIVERSAL,false),"reject unrelated asset");
        check(NotebookUpdateSource.trustedHttps("https://release-assets.githubusercontent.com/a?sig=x"),"release CDN accepts signed queries");
        check(!NotebookUpdateSource.trustedHttps("https://release-assets.githubusercontent.com.evil.test/a"),"lookalike CDN rejected");
        check(!NotebookUpdateSource.trustedHttps("http://github.com/a"),"cleartext rejected");
        check(!NotebookUpdateSource.trustedHttps("https://api.github.com/repos/xing-phys/Scriflow/releases"),
            "Update discovery does not fall back to the REST API");
        String tag = "https://github.com/xing-phys/Scriflow/releases/tag/v";
        check(NotebookUpdateSource.tag(tag + "0.33.2").value.equals("0.33.2"), "Public stable redirect identifies the version");
        NotebookReleaseVersion version = NotebookUpdateSource.tag(tag + v);
        check(Apk.UNIVERSAL.asset(version, true).equals(url + ".sha256"),
            "The checksum URL is derived from the trusted release tag");
        String arm64Name = "scriflow-" + v + "-arm64-v8a.apk";
        String arm64Url = url.replace(name, arm64Name);
        check(Apk.ARM64.asset(version, false).equals(arm64Url), "ARM64 uses its own APK URL");
        check(Apk.ARM64.asset(version, true).equals(arm64Url + ".sha256"), "ARM64 uses its own checksum URL");
        check(NotebookUpdateSource.releaseAsset(arm64Url, v, Apk.ARM64, false), "Exact ARM64 APK");
        check(!NotebookUpdateSource.releaseAsset(arm64Url, v, Apk.UNIVERSAL, false), "ARM64 APK is not universal");
        check(Arrays.equals(NotebookUpdateSource.apkChoices(new String[]{"arm64-v8a", "armeabi-v7a"}),
                new Apk[]{Apk.ARM64, Apk.UNIVERSAL}), "ARM64 devices prefer the companion with a universal fallback");
        check(Arrays.equals(NotebookUpdateSource.apkChoices(new String[]{"armeabi-v7a", "armeabi"}),
                new Apk[]{Apk.UNIVERSAL}), "32-bit devices use the universal APK only");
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
        check(hash.equals(Apk.UNIVERSAL.checksum(hash+"  "+name+"\n",version)),"matching checksum");
        check(Apk.UNIVERSAL.checksum(hash+"  other.apk\n",version)==null,"checksum names its APK");
        check(Apk.UNIVERSAL.checksum(hash+"  "+name+"\n"+hash+"  extra.apk\n",version)==null,"extra checksum lines rejected");
        check(hash.equals(Apk.ARM64.checksum(hash + "  " + arm64Name + "\n", version)), "ARM64 checksum matches its APK");
        check(Apk.ARM64.checksum(hash + "  " + name + "\n", version) == null
            && Apk.UNIVERSAL.checksum(hash + "  " + arm64Name + "\n", version) == null,
            "Checksums cannot be swapped between the two packages");
        System.out.println("NotebookUpdateSource: "+checks+" assertions passed.");
    }
}
