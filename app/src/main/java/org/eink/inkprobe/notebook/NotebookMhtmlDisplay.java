package org.eink.inkprobe.notebook;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Stream display-only typography into saved HTML and Chromium MHTML. */
final class NotebookMhtmlDisplay {
    private static final String HAN="U+2E80-9FFF,U+F900-FAFF,U+FE10-FE1F,U+FE30-FE4F,U+FF01-FF60,U+FFE0-FFEE,U+20000-323AF";
    private static final String LATIN="U+0-2E7F,U+A000-F8FF,U+FB00-FE0F,U+FE20-FE2F,U+FE50-FF00,U+FF61-FFDF,U+FFEF-1FFFF,U+323B0-10FFFF";
    private static final String PRESERVE=":is(pre,code,kbd,samp,svg,math,mjx-container,.MathJax,.katex,.math,.mathjax,[role=img],[aria-hidden=true],[class*=icon i],[class*=material-symbol i],.fa,.fas,.far,.fab)";
    private static final String TEXT=":is(body,article,main,section,aside,header,footer,nav,div,p,span,a,h1,h2,h3,h4,h5,h6,blockquote,li,dt,dd,th,td,figure,figcaption,label,strong,b,em,small,summary):not("
        +PRESERVE+","+PRESERVE+" *)";
    private static final String ZH=":is(:lang(zh),:lang(cmn),:lang(yue))";

    static void write(File archive,File destination,String english,File en,String chinese,File zh)throws IOException{
        try(InputStream in=new FileInputStream(archive);
            OutputStream out=new BufferedOutputStream(new FileOutputStream(destination))){
            byte[] header=new byte[128*1024];
            int length=0,n;
            while(length<header.length&&(n=in.read(header,length,header.length-length))>0)length+=n;
            String prefix=new String(header,0,length,StandardCharsets.ISO_8859_1);
            Matcher html=Pattern.compile("(?im)^Content-Type: *text/html\\b").matcher(prefix);
            if(!html.find())throw new IOException("No HTML part");
            int body=prefix.indexOf("\r\n\r\n",html.end());
            if(body<0)throw new IOException("Missing MIME headers");
            String encoding=prefix.substring(html.start(),body).toLowerCase(Locale.ROOT);
            if(encoding.contains("base64"))throw new IOException("Unsupported HTML transfer encoding");
            boolean quoted=encoding.contains("quoted-printable");
            Matcher head=Pattern.compile("(?i)<head(?:\\s[^>]*)?>").matcher(prefix);
            if(!head.find(body))throw new IOException("No HTML head");
            int at=head.end();
            out.write(header,0,at);
            stylesheet(out,quoted,english,en,chinese,zh);
            out.write(header,at,length-at);
            while((n=in.read(header))>0)out.write(header,0,n);
        }
    }

    static void writeHtml(File archive,File destination,String english,File en,String chinese,File zh)throws IOException{
        try(FileInputStream in=new FileInputStream(archive);
            OutputStream out=new BufferedOutputStream(new FileOutputStream(destination))){
            // Capture serializes root.outerHTML. Keep its UTF-8 declaration and CSP first,
            // and put our rules after the website's styles without buffering a large page.
            byte[] buffer=new byte[64*1024];
            long left=Math.max(0,in.getChannel().size()-32);
            while(left>0){
                int count=in.read(buffer,0,(int)Math.min(left,buffer.length));
                if(count<0)throw new EOFException();
                out.write(buffer,0,count);
                left-=count;
            }
            int used=0,n;
            while(used<buffer.length&&(n=in.read(buffer,used,buffer.length-used))>0)used+=n;
            String tail=new String(buffer,0,used,StandardCharsets.ISO_8859_1);
            int at=tail.lastIndexOf("</body>");
            if(at<0)at=used;
            out.write(buffer,0,at);
            stylesheet(out,false,english,en,chinese,zh);
            out.write(buffer,at,used-at);
        }
    }

    private static void stylesheet(OutputStream out,boolean quoted,String english,File en,String chinese,File zh)throws IOException{
        Style style=new Style(out,quoted);
        style.text("<style>");
        boolean shared=english.equals(chinese);
        String fonts="";
        if(en!=null){style.font("ReadingEn",en,shared?"U+0-10FFFF":LATIN);fonts="ReadingEn";}
        if(zh!=null&&!shared){style.font("ReadingZh",zh,HAN);fonts+=fonts.isEmpty()?"ReadingZh":",ReadingZh";}
        style.rule(shared?"":":not("+ZH+")",fonts,english);
        if(!shared)style.rule(ZH,fonts,chinese);
        style.text("</style>");
        style.breakLine();
    }

    // Soft breaks must not split a quoted-printable escape or alter the HTML.
    private static final class Style {
        final OutputStream out;
        final boolean quoted;
        int column;
        Style(OutputStream out,boolean quoted)throws IOException{
            this.out=out;this.quoted=quoted;
            breakLine();
        }
        void breakLine()throws IOException{
            if(quoted){out.write('=');out.write('\r');out.write('\n');column=0;}
        }
        void text(String value)throws IOException{
            if(!quoted){out.write(value.getBytes(StandardCharsets.US_ASCII));return;}
            for(int i=0;i<value.length();i++){
                if(quoted&&column>=68)breakLine();
                char c=value.charAt(i);
                out.write(c);column++;
                if(quoted&&c=='='){out.write('3');out.write('D');column+=2;}
            }
        }
        void font(String family,File source,String range)throws IOException{
            text("@font-face{font-family:"+family+";unicode-range:"+range+";src:url(data:font/ttf;base64,");
            try(InputStream input=new FileInputStream(source)){
                byte[] bytes=new byte[48*1024];int n,used=0;
                while((n=input.read(bytes,used,bytes.length-used))>0){
                    used+=n;
                    if(used==bytes.length){text(Base64.getEncoder().encodeToString(bytes));used=0;}
                }
                if(used>0)text(Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(bytes,used)));
            }
            text(")}");
        }
        void rule(String scope,String fonts,String builtin)throws IOException{
            if("sans-serif".equals(builtin)||"serif".equals(builtin))fonts+=fonts.isEmpty()?builtin:","+builtin;
            if(!fonts.isEmpty())text(TEXT+scope+"{font-family:"+fonts+"!important}");
        }
    }
    private NotebookMhtmlDisplay(){}
}
