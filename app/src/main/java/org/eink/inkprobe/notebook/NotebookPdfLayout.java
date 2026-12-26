package org.eink.inkprobe.notebook;

import java.util.*;
import org.eink.inkprobe.notebook.NotebookPdfText.Word;
import org.eink.inkprobe.notebook.NotebookPdfText.Column;

/** Infer reading order from the text layer. Distances below are upright PDF points. */
final class NotebookPdfLayout {
    private static final class Box {
        final Word word;
        final float x,end,size;
        float y,sortX;
        Box(Word w,float width,float height,int rotation) {
            word=w;
            float l=w.left*width,r=w.right*width,t=w.top*height,b=w.bottom*height;
            switch(rotation) {
                case 90: x=t;end=b;y=width-(l+r)/2;size=r-l;break;
                case 180: x=width-r;end=width-l;y=height-(t+b)/2;size=b-t;break;
                case 270: x=height-b;end=height-t;y=(l+r)/2;size=r-l;break;
                default: x=l;end=r;y=(t+b)/2;size=b-t;
            }
            sortX=x;
        }
    }
    private static final class Fragment {
        final List<Box> boxes=new ArrayList<>();
        final float x,y;
        float end;
        Fragment(Box first,float y){x=first.x;this.y=y;}
        void add(Box b){boxes.add(b);end=Math.max(end,b.end);}
    }

    private final List<Word> result=new ArrayList<>();
    private final float em;
    private final boolean vertical;
    private int line;
    private NotebookPdfLayout(float em,boolean vertical){this.em=em;this.vertical=vertical;}

    static NotebookPdfText order(List<Word> words,float width,float height,int rotation){
        if(words.size()<2)return new NotebookPdfText(words);
        List<Box> boxes=new ArrayList<>();
        for(Word w:words)boxes.add(new Box(w,width,height,rotation));
        boxes.sort(Comparator.comparingDouble(b->b.size));
        float em=Math.max(.1f,boxes.get(boxes.size()/2).size);
        NotebookPdfLayout layout=new NotebookPdfLayout(em,rotation==90||rotation==270);
        List<Fragment> runs=layout.rows(boxes,.78f*em);
        // Running heads and folios may be aligned with either column. Keep
        // isolated margin material before/after the body regardless of x.
        float pageHeight=rotation==90||rotation==270?width:height;
        int from=0,to=runs.size();
        for(int i=1;i<runs.size();i++){
            Fragment prev=runs.get(i-1),next=runs.get(i);
            if(next.y-prev.y<2.1f*em)continue;
            if(prev.y<.13f*pageHeight)from=i;
            else if(next.y>.87f*pageHeight){to=i;break;}
        }
        layout.read(runs.subList(0,from),0);
        layout.read(runs.subList(from,to),0);
        layout.read(runs.subList(to,runs.size()),0);
        return new NotebookPdfText(layout.result);
    }

    private List<Fragment> rows(List<Box> boxes,float gap){
        boxes.sort(Comparator.comparingDouble(b->b.y));
        List<Fragment> runs=new ArrayList<>();
        // A superscript or tall integral must not bridge adjacent baselines.
        for(int i=0,j;i<boxes.size();i=j){
            Box first=boxes.get(i);
            j=i+1;
            float rowSize=first.size;
            while(j<boxes.size()){
                Box next=boxes.get(j);
                float tolerance=Math.min(.68f*em,.55f*Math.max(rowSize,next.size));
                if(next.y-first.y>tolerance)break;
                rowSize=Math.max(rowSize,next.size);
                j++;
            }
            List<Box> row=boxes.subList(i,j);
            row.sort(Comparator.comparingDouble(b->b.x));
            Fragment run=null;
            for(Box box:row){
                if(run==null||box.x-run.end>gap){
                    run=new Fragment(box,first.y);
                    runs.add(run);
                }
                run.add(box);
            }
        }
        return runs;
    }

    // Find a persistent vertical gap. Allow some spanning titles, equations and
    // captions, and bound the search even on pages with thousands of labels.
    private float gutter(List<Fragment> runs){
        float left=Float.MAX_VALUE,right=0;
        for(Fragment f:runs){left=Math.min(left,f.x);right=Math.max(right,f.end);}
        if(right-left<5*em)return Float.NaN;
        int n=512;
        int[] starts=new int[n+1],ends=new int[n+1];
        float step=(right-left)/n;
        for(Fragment f:runs){
            starts[Math.min(n,(int)((f.x-left)/step))]++;
            ends[Math.min(n,(int)Math.ceil((f.end-left)/step))]++;
        }
        for(int i=1;i<=n;i++){starts[i]+=starts[i-1];ends[i]+=ends[i-1];}
        int margin=Math.max(1,Math.round(.33f*em/step));
        float best=1,cut=Float.NaN;
        for(int i=margin;i+margin<n;i++){
            // Repeated short line endings or equation numbers at the edge
            // of a text block are too narrow to constitute a new column.
            if(Math.min(i,n-i)*step<3*em)continue;
            int l=ends[i-margin],r=runs.size()-starts[i+margin];
            if(Math.min(l,r)<2)continue;
            int crossing=runs.size()-l-r;
            // Occasional large inter-word spaces in justified text do not
            // form another column inside an otherwise continuous paragraph.
            float score=Math.min(l,r)-.85f*crossing;
            if(score<=0)continue;
            // Prefer a cut near the next column's aligned left margin.
            score+=.25f*(starts[i+margin+1]-starts[i+margin]);
            if(score>best){best=score;cut=left+i*step;}
        }
        return cut;
    }

    private void read(List<Fragment> runs,int depth){
        if(runs.isEmpty())return;
        float cut=depth<4?gutter(runs):Float.NaN;
        if(Float.isNaN(cut)){
            Column column=new Column(vertical);
            // Rebuild rows within this column. Offsets in the neighbouring
            // column must not pull a superscript onto a different line.
            List<Box> words=new ArrayList<>();
            for(Fragment f:runs)words.addAll(f.boxes);
            alignOperators(words);
            for(Fragment f:rows(words,1.9f*em))emit(f,column);
            return;
        }
        List<Fragment> left=new ArrayList<>(),right=new ArrayList<>();
        for(Fragment f:runs){
            if(f.end<=cut)left.add(f);
            else if(f.x>=cut)right.add(f);
            else {
                columns(left,right,depth);
                emit(f,new Column(vertical));
            }
        }
        columns(left,right,depth);
    }

    private void columns(List<Fragment> left,List<Fragment> right,int depth){
        if(!left.isEmpty()&&!right.isEmpty()&&
                (right.get(right.size()-1).y<left.get(0).y-.5f*em ||
                 left.get(left.size()-1).y<right.get(0).y-.5f*em)){
            // A heading or indented paragraph, rather than parallel columns.
            left.addAll(right);
            left.sort(Comparator.comparingDouble(f->f.y));
            for(Fragment f:left)emit(f,new Column(vertical));
        }else{
            read(left,depth+1);read(right,depth+1);
        }
        left.clear();right.clear();
    }

    // Some math fonts position a large operator from its top edge. Find
    // the adjacent full-size operands and group compact limits with it.
    private void alignOperators(List<Box> boxes){
        boxes.sort(Comparator.comparingDouble(b->b.y));
        for(int i=0;i<boxes.size();i++){
            Box op=boxes.get(i);
            if(op.size<1.5f*em||!"∑∏∫∬∭∮⋂⋃".contains(op.word.text))continue;
            int start=Math.max(0,i-96),end=Math.min(boxes.size(),i+97);
            float distance=Float.MAX_VALUE,baseline=op.y;
            for(int j=start;j<end;j++){
                Box b=boxes.get(j);
                if(b==op||b.size<.82f*em||b.size>1.4f*em)continue;
                float dx=Math.max(op.x-b.end,b.x-op.end),dy=Math.abs(b.y-op.y);
                if(dx<-.1f*em||dx>em||dy>op.size*.7f)continue;
                if(dx+dy<distance){distance=dx+dy;baseline=b.y;}
            }
            if(distance==Float.MAX_VALUE)continue;
            op.y=baseline;
            for(int j=start;j<end;j++){
                Box b=boxes.get(j);
                if(b.size>.82f*em||Math.abs(b.y-baseline)>1.65f*em
                        ||b.x<op.x-.35f*em||b.end>op.end+.35f*em)continue;
                b.sortX=op.x+(b.y<baseline?.1f:.5f)*em+.01f*(b.x-op.x);
                b.y=baseline;
            }
        }
    }

    private void emit(Fragment f,Column column){
        line++;
        f.boxes.sort(Comparator.comparingDouble(b->b.sortX));
        for(Box b:f.boxes){
            Word w=b.word;
            result.add(new Word(w.text,w.left,w.top,w.right,w.bottom,w.before,w.after,line,column));
            column.include(w);
        }
    }
}
