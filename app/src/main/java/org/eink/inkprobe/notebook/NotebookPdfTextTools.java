package org.eink.inkprobe.notebook;

import android.content.*;
import java.util.UUID;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Page-local word range with two finger handles and explicit Copy and Eudic actions. */
final class NotebookPdfTextTools {
    interface Lookup{void open(String text);}
    private final View anchor;private final Lookup lookup;private final PopupWindow popup;private final Runnable boundsChanged;
    private final Rect bounds=new Rect();
    private final RectF area=new RectF(),visible=new RectF();
    private final Paint handle=new Paint(Paint.ANTI_ALIAS_FLAG);
    private NotebookPdfText source;
    private int fixed,moving;
    private float left,top,width,height,scale,offsetX,offsetY,lastX,lastY;
    private boolean dragging,discard;
    private int handleSide; // -1 start, +1 end, 0 initial hold
    private final PointF start=new PointF(),end=new PointF();
    private final float pixelsPerMm;
    // 15% black gives #D9D9D9 on white paper and leaves black text intact.
    private final Paint highlight=new Paint();
    private UUID pageId;
    private final Runnable redraw;
    NotebookPdfTextTools(View anchor,Lookup lookup,Runnable boundsChanged,Runnable redraw){
        android.util.DisplayMetrics metrics=anchor.getResources().getDisplayMetrics();
        pixelsPerMm=(metrics.xdpi>=80&&metrics.xdpi<=1000?metrics.xdpi:160*metrics.density)/25.4f;
        this.redraw=redraw;highlight.setColor(0x26000000);
        this.anchor=anchor;this.lookup=lookup;this.boundsChanged=boundsChanged;Context context=anchor.getContext();
        LinearLayout bar=new LinearLayout(context);bar.setOrientation(LinearLayout.HORIZONTAL);bar.setPadding(dp(3),dp(2),dp(3),dp(2));
        GradientDrawable background=new GradientDrawable();background.setColor(Color.WHITE);background.setStroke(dp(1),Color.BLACK);background.setCornerRadius(dp(36)/2f);bar.setBackground(background);
        NotebookIconButton copy=new NotebookIconButton(context,NotebookIconDrawable.Icon.COPY,"Copy PDF text");
        copy.setCircleVisible(false);
        copy.setOnClickListener(v->{if(source==null)return;((ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("PDF text",text()));Toast.makeText(context,"Text copied",Toast.LENGTH_SHORT).show();});
        NotebookIconButton dictionary=new NotebookIconButton(context,NotebookIconDrawable.Icon.DICTIONARY,"Look up in Eudic");
        dictionary.setCircleVisible(false);
        dictionary.setOnClickListener(v->{if(source!=null)lookup.open(text());});
        bar.addView(copy,new LinearLayout.LayoutParams(dp(32),dp(32)));bar.addView(dictionary,new LinearLayout.LayoutParams(dp(32),dp(32)));
        popup=new PopupWindow(bar,dp(70),dp(36),false);popup.setBackgroundDrawable(null);popup.setTouchable(true);popup.setOutsideTouchable(false);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);popup.setClippingEnabled(true);popup.setIsLaidOutInScreen(true);
        popup.setAnimationStyle(0);popup.setElevation(0);popup.setEnterTransition(null);popup.setExitTransition(null);
    }
    private int first(){return Math.min(fixed,moving);}
    private int last(){return Math.max(fixed,moving);}
    private String text(){return source.range(first(),last());}

    // Extraction may finish after MOVE or even UP. Keep the latest endpoint.
    void begin(float x,float y){
        dragging=true;handleSide=0;offsetX=offsetY=0;lastX=x;lastY=y;
    }
    void show(NotebookPage page,NotebookPdfText data,NotebookPdfText.Word word,float x,float y,float zoom){
        visible.set(x,y,x+page.width*zoom,y+page.height*zoom);
        if(!visible.intersect(0,0,anchor.getWidth(),anchor.getHeight()))return;
        source=data;pageId=page.id;left=x;top=y;scale=zoom;width=page.width*zoom;height=page.height*zoom;
        fixed=moving=data.words.indexOf(word);
        if(fixed<0){hide();return;}
        move(lastX,lastY);
        if(!dragging)showActions();
    }

    boolean touch(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            discard=false;
            if(source==null||event.getToolType(0)!=MotionEvent.TOOL_TYPE_FINGER
                    ||NotebookPalmGuard.broadContact(event.getTouchMajor(0),pixelsPerMm))return false;
            float x=event.getX(),y=event.getY();
            double a=Math.hypot(x-start.x,y-start.y),b=Math.hypot(x-end.x,y-end.y);
            if(Math.min(a,b)>dp(21))return false;
            int lo=first(),hi=last();
            fixed=a<b?hi:lo;moving=a<b?lo:hi;
            NotebookPdfText.Word edge=source.words.get(moving);
            begin(x,y);handleSide=a<b?-1:1;
            offsetX=left+(a<b?edge.left*width+1:edge.right*width-1)-x;
            offsetY=top+(edge.top+edge.bottom)*height/2-y;
            dismissActions();
            return true;
        }
        if(discard){
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)discard=false;
            return true;
        }
        if(!dragging)return false;
        if(action==MotionEvent.ACTION_CANCEL||event.getPointerCount()!=1){
            discard=action!=MotionEvent.ACTION_CANCEL;dragging=false;
            if(source!=null)showActions();
            return true;
        }
        if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){
            lastX=event.getX()+offsetX;lastY=event.getY()+offsetY;
            if(source!=null)move(lastX,lastY);
            if(action==MotionEvent.ACTION_UP){
                dragging=false;
                if(source!=null)showActions();
            }
        }
        return true;
    }

    private void move(float x,float y){
        x=Math.max(visible.left,Math.min(x,visible.right));
        y=Math.max(visible.top,Math.min(y,visible.bottom));
        int index=source.nearest((x-left)/width,(y-top)/height,width,height,fixed);
        if(handleSide<0)index=Math.min(index,fixed);
        if(handleSide>0)index=Math.max(index,fixed);
        if(index==moving&&!area.isEmpty())return;
        moving=index;
        NotebookPdfText.Word a=source.words.get(first()),b=source.words.get(last());
        position(start,left+a.left*width,top+a.top*height,-1);
        position(end,left+b.right*width,top+b.bottom*height,1);
        area.set(left+a.left*width,top+a.top*height,left+a.right*width,top+a.bottom*height);
        for(int i=first()+1;i<=last();i++){
            NotebookPdfText.Word word=source.words.get(i);
            area.union(left+word.left*width,top+word.top*height,left+word.right*width,top+word.bottom*height);
        }
        redraw.run();
    }
    private void position(PointF point,float x,float y,int direction){
        float r=dp(7);
        point.set(Math.max(visible.left+r,Math.min(visible.right-r,x+direction*r)),
            Math.max(visible.top+r,Math.min(visible.bottom-r,y+direction*r)));
    }
    private void showActions(){
        if(popup.isShowing())return;
        int[] point=new int[2];anchor.getLocationOnScreen(point);
        int x=Math.max(dp(4),Math.min(anchor.getWidth()-dp(74),Math.round(area.centerX()-dp(35))));
        int y=area.top>dp(60)?Math.round(area.top)-dp(56):Math.min(anchor.getHeight()-dp(40),Math.round(area.bottom)+dp(20));
        int screenY=point[1]+Math.max(0,y),screenX=point[0]+x;
        if(NotebookPopupHost.show(popup,anchor,Gravity.TOP|Gravity.LEFT,screenX,screenY)){
            bounds.set(screenX,screenY,screenX+dp(70),screenY+dp(36));boundsChanged.run();
        }
    }
    // Draw one continuous band per line under the annotations.
    void draw(Canvas canvas,NotebookPage page){
        if(source==null||!page.id.equals(pageId))return;
        RectF band=new RectF();
        for(int i=first();i<=last();i++){
            NotebookPdfText.Word w=source.words.get(i);
            if(i>first()&&!NotebookPdfText.sameLine(source.words.get(i-1),w)){
                canvas.drawRect(band,highlight);band.setEmpty();
            }
            band.union(w.left*page.width,w.top*page.height,w.right*page.width,w.bottom*page.height);
        }
        canvas.drawRect(band,highlight);
        knob(canvas,start,-1);
        knob(canvas,end,1);
    }
    private void knob(Canvas canvas,PointF point,int direction){
        float r=dp(7)/scale,cx=(point.x-left)/scale,cy=(point.y-top)/scale;
        float x=cx-direction*r,y=cy-direction*r;
        canvas.drawCircle(cx,cy,r,handle);
        canvas.drawRect(Math.min(cx,x),Math.min(cy,y),Math.max(cx,x),Math.max(cy,y),handle);
    }
    Rect bounds(){return new Rect(bounds);}
    private void dismissActions(){
        if(popup.isShowing())popup.dismiss();
        if(!bounds.isEmpty()){bounds.setEmpty();boundsChanged.run();}
    }
    void hide(){
        dragging=false;area.setEmpty();
        if(source!=null){source=null;pageId=null;redraw.run();}
        dismissActions();
    }
    private int dp(int value){return Math.round(value*anchor.getResources().getDisplayMetrics().density);}
}
