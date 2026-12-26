package org.eink.inkprobe.notebook;
import java.io.File;

/** Used by the browser fixture to replay an actual Chromium MHTML capture. */
public final class NotebookMhtmlDisplayFixture {
    public static void main(String[] args)throws Exception{
        NotebookMhtmlDisplay.write(new File(args[0]),new File(args[1]),
            "english",new File(args[2]),"chinese",new File(args[3]));
    }
}
