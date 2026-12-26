package org.eink.inkprobe.notebook;

import android.graphics.*;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** A single clean paper pass at the current zoom. The PNG encoder owns the result. */
final class NotebookSnapshot {
    private final RectF bounds;
    private final Bitmap bitmap;
    private NotebookSnapshot(RectF bounds,Bitmap bitmap){this.bounds=bounds;this.bitmap=bitmap;}

    static NotebookSnapshot draw(List<NotebookPage.Point> outline,NotebookPage page,NotebookCropBox crop,
                                 float zoom,Consumer<Canvas> render){
        if(outline.size()<3||!NotebookLasso.hasArea(outline))return null;
        Path mask=new Path();
        mask.setFillType(Path.FillType.EVEN_ODD);
        mask.moveTo(outline.get(0).x,outline.get(0).y);
        for(NotebookPage.Point p:outline)mask.lineTo(p.x,p.y);
        mask.close();
        Path paper=new Path();
        paper.addRect(crop.left*page.width,crop.top*page.height,crop.right*page.width,crop.bottom*page.height,Path.Direction.CW);
        if(!mask.op(paper,Path.Op.INTERSECT)||mask.isEmpty())return null;
        RectF bounds=new RectF();
        mask.computeBounds(bounds,true);
        if(bounds.width()*zoom<2||bounds.height()*zoom<2)return null;
        float scale=Math.min(zoom,2048f/Math.max(bounds.width(),bounds.height()));
        int w=Math.max(1,Math.round(bounds.width()*scale)),h=Math.max(1,Math.round(bounds.height()*scale));
        Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas=new Canvas(bitmap);
            canvas.scale(w/bounds.width(),h/bounds.height());
            canvas.translate(-bounds.left,-bounds.top);
            canvas.clipPath(mask);
            render.accept(canvas);
            return new NotebookSnapshot(bounds,bitmap);
        }catch(RuntimeException|Error e){bitmap.recycle();throw e;}
    }

    NotebookFigure encode(){
        try {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out)||out.size()>NotebookFigure.MAX_BYTES)return null;
            return new NotebookFigure(UUID.randomUUID(),bounds.left,bounds.top,bounds.width(),bounds.height(),out.toByteArray());
        }catch(RuntimeException|OutOfMemoryError e){return null;}
        finally{bitmap.recycle();}
    }
}
