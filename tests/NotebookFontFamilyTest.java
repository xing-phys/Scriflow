package org.eink.inkprobe.notebook;

import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class NotebookFontFamilyTest {
    public static void main(String[] args)throws Exception{
        Path file=Files.createTempFile("family",".ttf");
        try{
            NotebookFontFamily regular=font(file,400,false),semi=font(file,600,false),italic=font(file,400,true);
            if(!regular.name.equals("星河")||!semi.name.equals(regular.name)||!italic.name.equals(regular.name)
                    ||regular.rank>=semi.rank||semi.rank>=italic.rank)throw new AssertionError();
            if(!regular.style.equals("Regular")||!semi.style.equals("Semi Bold")||!italic.style.equals("Italic")
                ||!font(file,600,false,"Demi Condensed").style.equals("Demi Condensed")
                ||!font(file,600,false,"Regular").style.equals("Semi Bold"))throw new AssertionError();
            if(!NotebookFontFamily.fallback("sub/Source Sans-SemiBoldItalic.otf").name.equals("Source Sans")
                ||!NotebookFontFamily.fallback("sub/Source Sans-SemiBoldItalic.otf").style.equals("Semi Bold Italic")
                ||!NotebookFontFamily.fallback("sub/Source Sans-ExtraLight.ttf").style.equals("Extra Light")
                ||NotebookFontFamily.fallback("sub/Source Sans-Bold.ttf").rank<=0)throw new AssertionError();
            if(args.length>0)for(String path:args)try(FileInputStream in=new FileInputStream(path)){
                NotebookFontFamily face=NotebookFontFamily.read(in.getChannel(),path);
                System.out.println(path.substring(path.lastIndexOf('/')+1)+" -> "+face.name+" · "+face.style+" ("+face.rank+")");
            }
        }finally{Files.deleteIfExists(file);}
        System.out.println("Font family metadata, weight, italic and filename fallback passed.");
    }
    private static NotebookFontFamily font(Path file,int weight,boolean italic)throws Exception{
        return font(file,weight,italic,null);
    }
    private static NotebookFontFamily font(Path file,int weight,boolean italic,String style)throws Exception{
        ByteBuffer b=ByteBuffer.allocate(256);
        b.putInt(0x10000).putShort((short)2);b.position(12);
        b.putInt(0x6e616d65).putInt(0).putInt(64).putInt(96);
        b.putInt(0x4f532f32).putInt(0).putInt(160).putInt(96);
        b.position(64);b.putShort((short)0).putShort((short)(style==null?2:3)).putShort((short)42);
        for(int id:new int[]{1,16})b.putShort((short)3).putShort((short)1).putShort((short)0x409)
            .putShort((short)id).putShort((short)4).putShort((short)(id==1?0:4));
        if(style!=null)b.putShort((short)3).putShort((short)1).putShort((short)0x409)
            .putShort((short)17).putShort((short)(style.length()*2)).putShort((short)8);
        b.position(106);b.put(("AB星河"+(style==null?"":style)).getBytes(StandardCharsets.UTF_16BE));
        b.putShort(164,(short)weight);b.putShort(222,(short)(italic?1:0));Files.write(file,b.array());
        try(FileInputStream in=new FileInputStream(file.toFile())){return NotebookFontFamily.read(in.getChannel(),"unrelated.ttf");}
    }
}
