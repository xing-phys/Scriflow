package org.eink.inkprobe.notebook;

import java.util.Base64;
import java.util.Locale;
import java.nio.charset.StandardCharsets;

/** A bounded local copy of an explicitly selected image or document. */
final class NotebookAiAttachment {
    static final int MAX_BYTES=1024*1024,MAX_PDF_BYTES=8*1024*1024,MAX_PER_MESSAGE=4,MAX_TOTAL_BYTES=16*1024*1024;
    final String name;
    private final byte[] data;
    private final String mime;
    final int tokens;
    static boolean pdf(byte[] data){
        return data!=null&&data.length>=16&&data[0]=='%'&&data[1]=='P'&&data[2]=='D'&&data[3]=='F'&&data[4]=='-';
    }
    static String documentType(String name,byte[] data){
        if(name==null||data==null||data.length==0||!name.contains("."))return null;
        String extension=name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
        if(data.length>=4&&data[0]=='P'&&data[1]=='K'&&data[2]==3&&data[3]==4){
            String office="application/vnd.openxmlformats-officedocument.";
            switch(extension){
                case "docx":return office+"wordprocessingml.document";
                case "pptx":return office+"presentationml.presentation";
                case "xlsx":return office+"spreadsheetml.sheet";
            }
        }
        if(data.length>MAX_BYTES||!extension.matches("txt|md|csv|json|tex|jl"))return null;
        for(byte b:data)if(b==0)return null;
        try{StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data));}
        catch(java.nio.charset.CharacterCodingException e){return null;}
        switch(extension){
            case "md":return "text/markdown";
            case "csv":return "text/csv";
            case "json":return "application/json";
            case "tex":return "text/x-tex";
            case "jl":return "text/x-julia";
            default:return "text/plain";
        }
    }
    NotebookAiAttachment(String name,byte[] data) {
        boolean image=data!=null&&data.length>=8&&data.length<=MAX_BYTES
            &&data[0]==(byte)137&&data[1]==80&&data[2]==78&&data[3]==71&&data[4]==13&&data[5]==10&&data[6]==26&&data[7]==10;
        mime=image?"image/png":pdf(data)?"application/pdf":documentType(name,data);
        if (name==null||name.isEmpty()||name.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>120||name.matches("(?s).*\\p{Cntrl}.*")||mime==null||data.length>MAX_PDF_BYTES)
            throw new IllegalArgumentException("Invalid or oversized AI attachment");
        this.name=name; this.data=data.clone();tokens=estimate();
    }
    // Compute only once, on import or archive load. Compressed PDFs can hide page
    // dictionaries, so use a size estimate when no page markers are visible.
    private int estimate(){
        if(isImage()){
            if(data.length<24)return 1024;
            java.nio.ByteBuffer header=java.nio.ByteBuffer.wrap(data);
            long w=header.getInt(16),h=header.getInt(20);
            if(w<=0||h<=0)return 1024;
            return 85+(int)Math.min(2048,((w+31)/32)*((h+31)/32));
        }
        if(isPdf()){
            int pages=0;
            for(int i=0;i+10<data.length;i++){
                if(data[i]!='/'||data[i+1]!='T'||data[i+2]!='y'||data[i+3]!='p'||data[i+4]!='e')continue;
                int j=i+5;
                while(j<data.length&&data[j]>=0&&data[j]<=32)j++;
                if(j+5<data.length&&data[j]=='/'&&data[j+1]=='P'&&data[j+2]=='a'&&data[j+3]=='g'
                    &&data[j+4]=='e'&&data[j+5]!='s')pages++;
            }
            return Math.min(1000000,pages>0?Math.min(pages,500)*2000:Math.max(2000,data.length/128));
        }
        if(mime.startsWith("application/vnd."))return Math.max(500,data.length/2);
        return NotebookAiContext.text(new String(data,StandardCharsets.UTF_8));
    }
    boolean isPdf(){return mime.equals("application/pdf");}
    boolean isImage(){return mime.equals("image/png");}
    boolean isOfficeOrText(){return !isPdf()&&!isImage();}
    String filename(){return isPdf()&&!name.toLowerCase(Locale.ROOT).endsWith(".pdf")?name+".pdf":name;}
    int byteCount() { return data.length; }
    byte[] bytes() { return data.clone(); }
    String base64() { return Base64.getEncoder().encodeToString(data); }
    String dataUrl() { return "data:"+mime+";base64,"+base64(); }
}
