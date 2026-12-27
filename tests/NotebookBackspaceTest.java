package org.eink.inkprobe.notebook;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;

public final class NotebookBackspaceTest {
    public static void main(String[] args)throws Exception{
        String source=new String(Files.readAllBytes(Paths.get(
            "app/src/main/java/org/eink/inkprobe/notebook/NotebookKeyboardPanel.java")),StandardCharsets.UTF_8);
        String fixture=String.join("\n",
            "package org.eink.inkprobe.notebook;public class DeleteFixture{",
            "static class LinearLayout{} static class MotionEvent{static int ACTION_MOVE=2;int action;int getPointerCount(){return 1;}int getActionMasked(){return action;}}",
            "interface Hold{boolean start(Button b);}interface Touch{boolean call(Button b,MotionEvent e);}",
            "static class Button{boolean pressed,attached=true;Runnable pending,click;Hold hold;Touch touch;",
            "boolean isPressed(){return pressed;}boolean isAttachedToWindow(){return attached;}boolean isShown(){return true;}",
            "int interval;void postDelayed(Runnable r,int delay){if(delay<16||delay>40)throw new AssertionError();interval=delay;pending=r;}",
            "void removeCallbacks(Runnable r){if(pending==r)pending=null;}void setOnTouchListener(Touch t){touch=t;}void setOnLongClickListener(Hold h){hold=h;}}",
            "int n;void backspace(){n++;}final DeleteFixture actions=this;final Button key=new Button();",
            "Button key(LinearLayout row,String label,String name,float w,Runnable click,boolean a){key.click=click;return key;}",
            NotebookWorkspaceActivationTest.method(source,"private void backspace("),
            "public static void run(){DeleteFixture f=new DeleteFixture();f.backspace(null);Button b=f.key;b.click.run();if(f.n!=1||b.pending!=null)throw new AssertionError();",
            "for(int end:new int[]{1,3}){b.pressed=true;int start=f.n;if(!b.hold.start(b))throw new AssertionError();int initial=b.interval;",
            "for(int i=0;i<12;i++)b.pending.run();if(b.interval>=initial)throw new AssertionError(\"hold should accelerate, then reset on the next press\");",
            "MotionEvent e=new MotionEvent();e.action=end;b.touch.call(b,e);if(f.n!=start+13||b.pending!=null)throw new AssertionError();}",
            "b.hold.start(b);int n=f.n;b.attached=false;b.pending.run();if(f.n!=n)throw new AssertionError();}}");
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.DeleteFixture",fixture);
        String keyboard=new String(Files.readAllBytes(Paths.get(
            "app/src/main/java/org/eink/inkprobe/notebook/NotebookFloatingKeyboard.java")),StandardCharsets.UTF_8);
        String selection=String.join("\n",
            "package org.eink.inkprobe.notebook; public class SelectionFixture {",
            "static class android{static class R{static class id{static int copy=1,cut=2;}}}",
            "boolean password;String text=\"字😀\";int action; Runnable pending;",
            "void operate(java.util.function.Consumer<SelectionFixture> task){pending=()->task.accept(this);}",
            "boolean allowHistory=true;Object target=new Object();static class EditText{}static class NotebookClipboard{static String saved;static void rememberText(String s){saved=s;}}",
            "SelectionFixture MAIN=this;void post(Runnable r){r.run();}",
            "String getSelectedText(int flags){return text;}boolean performContextMenuAction(int id){action=id;return true;}",
            NotebookWorkspaceActivationTest.method(keyboard,"public void copySelection("),
            "public static void run(){SelectionFixture f=new SelectionFixture();f.copySelection(false);f.pending.run();if(f.action!=1||!f.text.equals(NotebookClipboard.saved))throw new AssertionError();",
            "f.copySelection(true);f.text=\"\";f.pending.run();if(f.action!=1)throw new AssertionError(\"stale cut\");",
            "f.text=\"字😀\";f.copySelection(true);f.pending.run();if(f.action!=2)throw new AssertionError();",
            "f.allowHistory=false;f.text=\"private\";f.copySelection(false);f.pending.run();if(f.action!=1||f.text.equals(NotebookClipboard.saved))throw new AssertionError();",
            "f.pending=null;f.password=true;f.copySelection(false);if(f.pending!=null)throw new AssertionError();}}");
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.SelectionFixture",selection);
        String clipboard=new String(Files.readAllBytes(Paths.get(
            "app/src/main/java/org/eink/inkprobe/notebook/NotebookClipboard.java")),StandardCharsets.UTF_8);
        String recents=String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class HistoryFixture {",
            "static class NotebookAiAttachment {} static class Uri {} static class Bitmap {}",
            "static class InputType {static int TYPE_MASK_CLASS=15,TYPE_MASK_VARIATION=4080,TYPE_CLASS_TEXT=1,TYPE_CLASS_NUMBER=2,TYPE_TEXT_VARIATION_PASSWORD=128,TYPE_TEXT_VARIATION_WEB_PASSWORD=224,TYPE_TEXT_VARIATION_VISIBLE_PASSWORD=144,TYPE_NUMBER_VARIATION_PASSWORD=16;}",
            "static long cleared; static int LIMIT=12; static ArrayList<Entry> recent=new ArrayList<>();",
            NotebookWorkspaceActivationTest.method(clipboard,"static final class Entry"),
            NotebookWorkspaceActivationTest.method(clipboard,"static boolean password("),
            NotebookWorkspaceActivationTest.method(clipboard,"static void remember("),
            NotebookWorkspaceActivationTest.method(clipboard,"static void rememberText("),
            NotebookWorkspaceActivationTest.method(clipboard,"static List<Entry> history("),
            NotebookWorkspaceActivationTest.method(clipboard,"static void clearHistory("),
            "public static void run(){for(int i=0;i<15;i++)rememberText(Integer.toString(i));rememberText(\"9\");",
            "for(int type:new int[]{129,225,145,18})if(!password(type|65536))throw new AssertionError();if(password(1)||password(2))throw new AssertionError();",
            "if(history().size()!=12||!history().get(0).text.equals(\"9\")||!history().get(11).text.equals(\"3\"))throw new AssertionError();",
            "Entry image=new Entry(null,new NotebookAiAttachment(),new Uri(),new Bitmap());remember(image);remember(image);",
            "rememberText(\"\");rememberText(new String(new char[150000]));if(history().get(0)!=image||!history().get(1).text.equals(\"9\"))throw new AssertionError();",
            "history().clear();if(history().isEmpty())throw new AssertionError();clearHistory();if(!history().isEmpty()||cleared==0)throw new AssertionError();}}");
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.HistoryFixture",recents);
        System.out.println("Backspace, selection editing, and bounded text/image clipboard history passed.");
    }
}
