package org.eink.inkprobe.notebook;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/** Small, bounded reads of OpenType name and OS/2 tables. No font rasterization during discovery. */
final class NotebookFontFamily {
    private static final Pattern STYLE=Pattern.compile(
        "(?i)(?:[ _-]+(?:(?:extra|ultra|semi|demi)[ _-]*)?(?:thin|hairline|light|book|regular|normal|medium|bold|black|heavy|italic|oblique|roman)(?:italic|oblique)?)+$");
    final String name, style;
    final int rank;
    private NotebookFontFamily(String family,String subfamily,String filename,int weight,boolean italic){
        String base=new File(filename).getName().replaceFirst("(?i)\\.(?:ttf|otf)$","");
        String stripped=STYLE.matcher(base).replaceFirst("");
        name=family!=null?family:stripped.isEmpty()?base:stripped;
        String suffix=base.substring(stripped.length()).toLowerCase(Locale.ROOT).replaceAll("[ _-]","");
        if(weight<=0||weight>1000){
            italic|=suffix.contains("italic")||suffix.contains("oblique");
            weight=suffix.matches(".*(extra|ultra)light.*")?200:suffix.matches(".*(extra|ultra)bold.*")?800:
                suffix.matches(".*(semi|demi)bold.*")?600:suffix.contains("bold")?700:suffix.contains("medium")?500:
                suffix.contains("light")?300:suffix.matches(".*(thin|hairline).*")?100:suffix.matches(".*(black|heavy).*")?900:400;
        }
        // A legacy "Regular" subfamily can belong to a weight-specific family.
        if(subfamily==null||subfamily.matches("(?i)regular|normal|roman|italic|oblique")){
            String[] weights={"","Thin","Extra Light","Light","Regular","Medium","Semi Bold","Bold","Extra Bold","Black"};
            String label=weight%100==0&&weight<=900?weights[weight/100]:"Weight "+weight;
            String slant="Oblique".equalsIgnoreCase(subfamily)||suffix.contains("oblique")?"Oblique":"Italic";
            style=italic||subfamily!=null&&subfamily.matches("(?i)italic|oblique") ? weight==400?slant:label+" "+slant : label;
        }else style=subfamily;
        rank=(italic?2000:0)+Math.abs(weight-400);
    }
    static NotebookFontFamily fallback(String path){return new NotebookFontFamily(null,null,path,0,false);}

    static NotebookFontFamily read(FileChannel file,String path)throws IOException{
        int count=u16(block(file,0,12),4);
        if(count==0||count>256)return fallback(path);
        ByteBuffer tables=block(file,12,count*16);
        String family=null,style=null;
        int weight=0;
        boolean italic=false;
        for(int i=0;i<count;i++){
            int p=i*16,tag=tables.getInt(p),offset=tables.getInt(p+8),length=tables.getInt(p+12);
            if(offset<0||length<0||(long)offset+length>file.size())continue;
            if(tag==0x6e616d65 && length>=6 && length<=256*1024){ // name
                ByteBuffer names=block(file,offset,length);
                family=label(names,16,1);
                style=label(names,17,2);
            }else if(tag==0x4f532f32 && length>=64){ // OS/2
                ByteBuffer os=block(file,offset,64);
                weight=u16(os,4);
                italic=(u16(os,62)&0x201)!=0;
            }
        }
        return new NotebookFontFamily(family,style,path,weight,italic);
    }

    private static String label(ByteBuffer names,int typographic,int legacy){
        int count=u16(names,2),base=u16(names,4),best=0;
        String found=null;
        for(int i=0;i<count&&i<4096;i++){
            int p=6+i*12;
            if(p+12>names.limit())break;
            int platform=u16(names,p),lang=u16(names,p+4),id=u16(names,p+6);
            if((platform!=3&&platform!=0)||(id!=typographic&&id!=legacy))continue;
            // Prefer typographic family/subfamily (16/17) over legacy names (1/2).
            int score=(id==typographic?10:1)+(lang==0x409?2:0)+(platform==3?1:0);
            int size=u16(names,p+8),start=base+u16(names,p+10);
            if(score<=best||size==0||size>512||size%2!=0||start+size>names.limit())continue;
            String label=new String(names.array(),start,size,StandardCharsets.UTF_16BE).trim();
            if(id==1)label=STYLE.matcher(label).replaceFirst("");
            if(label.isEmpty()||label.matches(".*[\\p{Cntrl}�].*"))continue;
            best=score;found=label;
        }
        return found;
    }
    private static int u16(ByteBuffer data,int at){return data.getShort(at)&0xffff;}
    private static ByteBuffer block(FileChannel file,long at,int size)throws IOException{
        ByteBuffer bytes=ByteBuffer.allocate(size);
        while(bytes.hasRemaining())if(file.read(bytes,at+bytes.position())<=0)throw new IOException("Incomplete font metadata");
        return bytes;
    }
}
