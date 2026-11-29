package org.eink.inkprobe.notebook;

import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** IO-thread-owned PDF spool for the trusted, offline DjVu reader. */
final class NotebookDjvuExport {
    private static final int CHUNK_LIMIT = 192 * 1024;
    private final File cache;
    private File file;
    private FileOutputStream output;
    private long written;

    NotebookDjvuExport(File cache) { this.cache = cache; }

    void append(String data) throws IOException {
        if (data.isEmpty() || data.length() > CHUNK_LIMIT * 4 / 3) throw new IOException("Invalid DjVu PDF chunk.");
        byte[] bytes = Base64.decode(data, Base64.NO_WRAP);
        if (bytes.length == 0 || bytes.length > CHUNK_LIMIT || written > NotebookPdfCopy.MAX_BYTES - bytes.length)
            throw new IOException("The converted DjVu exceeds the 2 GiB PDF import limit.");
        if (file == null) {
            if (bytes.length < 8 || !"%PDF-1.4".equals(new String(bytes, 0, 8, StandardCharsets.US_ASCII)))
                throw new IOException("Invalid DjVu PDF header.");
            file = File.createTempFile("djvu-notebook-", ".pdf", cache);
            output = new FileOutputStream(file);
        }
        output.write(bytes);
        written += bytes.length;
    }

    File finish() throws IOException {
        if (output == null) throw new IOException("The DjVu pages were not converted.");
        output.getFD().sync();
        output.close();
        File complete = file;
        output = null;
        file = null;
        return complete;
    }

    void discard() {
        if (output != null) try { output.close(); } catch (IOException ignored) { }
        if (file != null) file.delete();
        output = null;
        file = null;
    }
}
