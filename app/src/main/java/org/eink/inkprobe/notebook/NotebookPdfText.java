package org.eink.inkprobe.notebook;

import java.text.BreakIterator;
import java.text.Normalizer;
import java.util.*;

/** Embedded PDF text in normalized, rotated source-page coordinates. No OCR or source edits. */
final class NotebookPdfText {
    static final class Glyph {
        final String text; final float left,top,right,bottom;
        Glyph(String text,float left,float top,float right,float bottom){
            this.text=Normalizer.normalize(text,Normalizer.Form.NFKC);
            this.left=left;this.top=top;this.right=right;this.bottom=bottom;
        }
    }
    static final class Word {
        final String text;final float left,top,right,bottom;
        // Preserve punctuation between selectable words without making it a hit target.
        final String before,after;
        final int line;
        Word(String text,float left,float top,float right,float bottom){this(text,left,top,right,bottom," ","");}
        Word(String text,float left,float top,float right,float bottom,String before,String after){
            this(text,left,top,right,bottom,before,after,-1);
        }
        Word(String text,float left,float top,float right,float bottom,String before,String after,int line){
            this.line=line;
            this.before=before;this.after=after;this.text=text;this.left=left;this.top=top;this.right=right;this.bottom=bottom;}
        boolean contains(float x,float y){return x>=left&&x<=right&&y>=top&&y<=bottom;}
    }
    final List<Word> words;
    NotebookPdfText(List<Word> words){this.words=Collections.unmodifiableList(new ArrayList<>(words));}
    Word at(float x,float y){
        Word best=null;float area=Float.MAX_VALUE;
        for(Word word:words)if(word.contains(x,y)){
            float a=(word.right-word.left)*(word.bottom-word.top);
            if(a<area){best=word;area=a;}
        }
        return best;
    }
    int nearest(float x,float y,float width,float height){
        int best=-1;
        float distance=Float.POSITIVE_INFINITY;
        for(int i=0;i<words.size();i++){
            Word word=words.get(i);
            float dx=Math.max(0,Math.max(word.left-x,x-word.right))*width;
            float dy=Math.max(0,Math.max(word.top-y,y-word.bottom))*height;
            float score=dx*dx+dy*dy;
            if(score<distance){distance=score;best=i;if(score==0)break;}
        }
        return best;
    }
    static boolean sameLine(Word a,Word b){
        if(a.line>=0&&b.line>=0)return a.line==b.line;
        float overlap=Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top);
        return overlap>.45f*Math.min(a.bottom-a.top,b.bottom-b.top)&&b.right>=a.left;
    }
    String range(int first,int last){
        StringBuilder result=new StringBuilder(words.get(first).text);
        for(int i=first+1;i<=last;i++){
            Word previous=words.get(i-1),next=words.get(i);
            result.append(previous.after);
            if(sameLine(previous,next))result.append(next.before);
            else result.append('\n').append(next.before.trim());
            result.append(next.text);
        }
        return result.toString();
    }
    static void append(List<Word> result,List<Glyph> glyphs){
        StringBuilder text=new StringBuilder();List<Integer> ends=new ArrayList<>();
        for(Glyph glyph:glyphs){text.append(glyph.text);ends.add(text.length());}
        BreakIterator iterator=BreakIterator.getWordInstance(Locale.getDefault());iterator.setText(text.toString());
        int start=iterator.first(),firstGlyph=0,previousEnd=0,initial=result.size();
        for(int end=iterator.next();end!=BreakIterator.DONE;start=end,end=iterator.next()){
            String word=text.substring(start,end);boolean letters=false;
            for(int i=0;i<word.length();){int code=word.codePointAt(i);letters|=Character.isLetterOrDigit(code)||Character.getType(code)==Character.MATH_SYMBOL;i+=Character.charCount(code);}
            if(!letters)continue;
            while(firstGlyph<ends.size()&&ends.get(firstGlyph)<=start)firstGlyph++;
            float l=1,t=1,r=0,b=0;int previous=firstGlyph==0?0:ends.get(firstGlyph-1);
            for(int i=firstGlyph;i<glyphs.size()&&previous<end;i++){
                int next=ends.get(i);Glyph g=glyphs.get(i);
                if(next>start&&previous<end){l=Math.min(l,g.left);t=Math.min(t,g.top);r=Math.max(r,g.right);b=Math.max(b,g.bottom);}
                previous=next;
            }
            l=Math.max(0,l);t=Math.max(0,t);r=Math.min(1,r);b=Math.min(1,b);
            if(r>l&&b>t){
                String gap=text.substring(previousEnd,start);
                // PDFBox supplies separate writeString runs for words divided by inferred spaces.
                if(result.size()==initial&&initial>0&&!gap.startsWith(" ")&&!result.get(initial-1).after.endsWith(" "))
                    gap=" "+gap;
                result.add(new Word(word,l,t,r,b,gap,""));
                previousEnd=end;
            }
        }
        if(result.size()>initial&&previousEnd<text.length()){
            Word last=result.get(result.size()-1);
            result.set(result.size()-1,new Word(last.text,last.left,last.top,last.right,last.bottom,last.before,text.substring(previousEnd)));
        }
    }
}
