package org.eink.inkprobe.notebook;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.system.ErrnoException;
import android.system.Os;
import android.system.StructStat;
import android.util.AtomicFile;
import android.util.LruCache;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Reuses first-page previews across shelf instances and app restarts. */
final class NotebookShelfPreviews {
    private static final class Preview {
        final long identity;
        final String stamp;
        final Bitmap image;
        Preview(long identity, String stamp, Bitmap image) {
            this.identity = identity; this.stamp = stamp; this.image = image;
        }
    }

    private final File directory;
    private final LruCache<Integer, Preview> memory = new LruCache<>(48);

    NotebookShelfPreviews(File cache) { directory = new File(cache, "shelf-previews-v1"); }

    Bitmap peek(int id, long identity) {
        Preview found = memory.get(id);
        return found != null && found.identity == identity ? found.image : null;
    }

    Bitmap get(int id, String stamp) {
        Preview found = memory.get(id);
        return found != null && found.stamp.equals(stamp) ? found.image : null;
    }

    Bitmap load(int id, long identity, String stamp) {
        try (DataInputStream input = new DataInputStream(file(id).openRead())) {
            if (!stamp.equals(input.readUTF())) return null;
            Bitmap image = BitmapFactory.decodeStream(input);
            if (image != null) memory.put(id, new Preview(identity, stamp, image));
            return image;
        } catch (IOException | RuntimeException unavailable) { return null; }
    }

    void remember(int id, long identity, String stamp, Bitmap image) {
        memory.put(id, new Preview(identity, stamp, image));
        if (!directory.isDirectory() && !directory.mkdirs()) return;
        AtomicFile target = file(id);
        FileOutputStream output = null;
        try {
            output = target.startWrite();
            new DataOutputStream(output).writeUTF(stamp);
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new IOException("Could not encode preview");
            target.finishWrite(output);
        } catch (IOException | RuntimeException unavailable) {
            if (output != null) target.failWrite(output);
        }
    }

    private AtomicFile file(int id) { return new AtomicFile(new File(directory, id + ".cache")); }

    static String stamp(long identity, File firstPage, File pdf) {
        String value = identity + "/" + firstPage.getPath();
        for (String name : new String[]{"page.nbk", "page.nbk.bak", "page.nbk.tmp"})
            value += "/" + stamp(new File(firstPage, name));
        return value + "/" + stamp(pdf);
    }

    private static String stamp(File file) {
        try {
            StructStat stat = Os.stat(file.getPath());
            return stat.st_ino + ":" + stat.st_size + ":" + file.lastModified();
        } catch (ErrnoException unavailable) { return "-"; }
    }
}
