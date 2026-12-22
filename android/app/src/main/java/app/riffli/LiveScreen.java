package app.riffli;

import android.content.Intent;
import android.graphics.*;
import android.os.Build;
import android.util.Base64;
import android.view.accessibility.*;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.json.*;

/** A short-lived, single-window snapshot. Never persisted or handed to another app. */
final class LiveScreen {
    final RiffAccessibilityService service;
    final String pkg;
    final int window;
    final Rect bounds = new Rect();
    private final StringBuilder labels = new StringBuilder();
    private final List<Control> controls = new ArrayList<>();
    private int remaining=600;
    private AccessibilityNodeInfo editor;
    private Rect canvas;
    private String editorLabel="";
    private String identity;

    private static final class Control {
        final String name;
        final Rect rect;
        final AccessibilityNodeInfo node;
        Control(String name, Rect rect, AccessibilityNodeInfo node){
            this.name=name;this.rect=rect;this.node=node;
        }
    }

    static LiveScreen read(String pkg){
        RiffAccessibilityService a=RiffAccessibilityService.instance;
        if(a==null || pkg==null || !a.matches(pkg) || LiveRules.restricted(pkg,"")
                || a.checkRestrictedScreen("",pkg)!=null) return null;
        AccessibilityNodeInfo root=a.getRootInActiveWindow();
        if(root==null || !pkg.contentEquals(root.getPackageName()))return null;
        try{return new LiveScreen(a,pkg,root);}catch(RuntimeException unsafe){return null;}
    }

    private LiveScreen(RiffAccessibilityService a,String p,AccessibilityNodeInfo root) {
        service=a;pkg=p;window=root.getWindowId();root.getBoundsInScreen(bounds);
        if(bounds.isEmpty() || bounds.width()<100 || bounds.height()<100)throw new SecurityException();
        scan(root,0);
        String visible=labels.toString();
        if(LiveRules.restricted(pkg,visible)||a.checkRestrictedScreen(visible,pkg)!=null
                || !a.matches(pkg))throw new SecurityException();
        identity=pkg+"|"+window+"|"+bounds+"|"+visible+"|"+map()+"|"+editorLabel+"|"+canvas;
    }

    private void scan(AccessibilityNodeInfo n,int depth){
        if(n==null)return;
        if(--remaining<0 || depth>36 || labels.length()>20000)throw new SecurityException();
        if(!n.isVisibleToUser())return;
        if(RiffAccessibilityService.isSecret(n) || (Build.VERSION.SDK_INT>=34 && n.isAccessibilityDataSensitive()))
            throw new SecurityException();
        if(n.getPackageName()!=null&&!pkg.contentEquals(n.getPackageName())) throw new SecurityException();
        Rect r=new Rect();n.getBoundsInScreen(r);
        String id=String.valueOf(n.getViewIdResourceName());
        String name=RiffAccessibilityService.plain(n);
        String hint=n.getHintText()==null?"":n.getHintText().toString();
        labels.append(name).append(' ').append(hint).append(' ').append(n.getContentDescription()).append('\n');
        if(n.isEnabled()&&!r.isEmpty()&&bounds.contains(r)){
            if(n.isEditable()){
                if(n.isFocused() && (n.isShowingHintText() || n.getText()==null || n.getText().length()==0)
                        && !id.matches("(?i).*(:id/(to|cc|bcc)|recipient|address|pwd|account|amount|card|number|pin|code).*")
                        && (n.getInputType()&android.text.InputType.TYPE_MASK_CLASS)==android.text.InputType.TYPE_CLASS_TEXT){
                    editor=n;editorLabel=id+" "+hint+" "+r;
                }
            } else if(n.isClickable()&&controls.size()<38&&LiveRules.navigation(name,id)){
                controls.add(new Control(name,r,n));
            }
            if ((id+" "+n.getClassName()).toLowerCase(Locale.ROOT).matches(
                    ".*(draw(ing)?_?(view|canvas|surface)|doodle_?(view|canvas)|markup_?(view|canvas)|paint_?(view|canvas)|sketch_?view).*")
                    && r.width()>bounds.width()/3 && r.height()>bounds.height()/4 && !n.isEditable())
                canvas=r;
        }
        for(int i=0;i<n.getChildCount();i++)scan(n.getChild(i),depth+1);
    }

    boolean same(LiveScreen other){return other!=null&&identity.equals(other.identity);}
    int x(int q){return LiveRules.pixel(q,bounds.left,bounds.width());}
    int y(int q){return LiveRules.pixel(q,bounds.top,bounds.height());}
    int nx(int x){return Math.round((x-bounds.left)*1000f/(bounds.width()-1));}
    int ny(int y){return Math.round((y-bounds.top)*1000f/(bounds.height()-1));}

    // Only public navigation labels and relative locations. No text fields or raw UI tree.
    String map(){
        StringBuilder m=new StringBuilder("Visible navigation in ").append(pkg).append(" (0-1000):");
        for(Control c:controls)m.append('\n').append(c.name).append(" @ ").append(nx(c.rect.centerX())).append(',').append(ny(c.rect.centerY()));
        if(canvas!=null)m.append("\nDrawing area ").append(nx(canvas.left)).append(",").append(ny(canvas.top))
                .append(" to ").append(nx(canvas.right-1)).append(",").append(ny(canvas.bottom-1));
        return m.toString();
    }

    private boolean privateDisplay(){
        // Android 11–13 only supports whole-display capture. Reject IME, split
        // screen, heads-up notifications and other apps on top of this window.
        if(Build.VERSION.SDK_INT>=34)return true;
        boolean found=false;
        for(AccessibilityWindowInfo w:service.getWindows()){
            if(w.getId()==window){found=true;continue;}
            Rect r=new Rect();w.getBoundsInScreen(r);
            if(!Rect.intersects(bounds,r))continue;
            AccessibilityNodeInfo n=w.getRoot();
            if(n!=null&&service.getPackageName().contentEquals(n.getPackageName()))continue;
            if(w.getType()==AccessibilityWindowInfo.TYPE_SYSTEM &&
                (r.bottom<=bounds.top+service.getResources().getDisplayMetrics().density*42
                ||r.top>=bounds.bottom-service.getResources().getDisplayMetrics().density*48))continue;
            return false;
        }
        return found;
    }

    String jpeg(BooleanSupplier active) {
        if(Build.VERSION.SDK_INT<30 || service.home(pkg) || !active.getAsBoolean() || !privateDisplay())return null;
        Bitmap raw=service.capturePixels(pkg);
        if(raw==null)return null;
        Bitmap small=null;
        try{
            if(!active.getAsBoolean() || !privateDisplay() || !same(read(pkg)))return null;
            Rect source=new Rect(0,0,raw.getWidth(),raw.getHeight());
            if(Build.VERSION.SDK_INT<34){
                if(!source.contains(bounds))return null;
                source.set(bounds);
            } else if(Math.abs(source.width()-bounds.width())>6 || Math.abs(source.height()-bounds.height())>6)return null;
            float scale=Math.min(1f,Math.min(540f/Math.min(source.width(),source.height()),1060f/Math.max(source.width(),source.height())));
            int width=Math.max(1,Math.round(source.width()*scale)), height=Math.max(1,Math.round(source.height()*scale));
            small=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(small);
            c.drawBitmap(raw,source,new Rect(0,0,width,height),new Paint(Paint.FILTER_BITMAP_FLAG));
            if(Build.VERSION.SDK_INT<34){
                Paint ink=new Paint();ink.setColor(Color.BLACK);
                float bar=service.getResources().getDisplayMetrics().density*scale;
                c.drawRect(0,0,width,44*bar,ink);c.drawRect(0,height-52*bar,width,height,ink);
            }
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            for(int quality:new int[]{60,43,30}){
                bytes.reset();
                if(!small.compress(Bitmap.CompressFormat.JPEG,quality,bytes))return null;
                if(bytes.size()<=46000)break;
            }
            if(bytes.size()>74000||!active.getAsBoolean())return null;
            return Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP);
        }finally{raw.recycle();if(small!=null)small.recycle();}
    }

    private Control control(LiveStep s) {
        Control taken=null;
        for(Control c:controls) {
            boolean match=s.kind.equals("click_text") ? c.name.equalsIgnoreCase(s.text)
                : c.rect.contains(x(s.points[0]),y(s.points[1]));
            if(match){
                if(taken!=null)return null;
                taken=c;
            }
        }
        return taken;
    }

    private boolean canvasSafe(LiveStep s){
        if(canvas==null || !pkg.matches("(?i).*(photo|gallery|draw|paint|sketch|markup|doodle|editor|keep).*"))return false;
        Rect inner=new Rect(canvas);inner.inset(6,6);
        for(int i=0;i<s.points.length;i+=2){
            int px=x(s.points[i]),py=y(s.points[i+1]);
            if(!inner.contains(px,py))return false;
            for(Control c:controls)if(c.rect.contains(px,py))return false;
        }
        return true;
    }

    String describe(LiveStep s){
        switch(s.kind){
            case "open_app":return service.livePackage(s.text)!=null ? "Open "+s.text:null;
            case "set_volume":return "Media volume · "+s.text;
            case "press_system":return "Go to "+s.text;
        }
        if(service.home(pkg))return null;
        switch(s.kind){
            case "tap":case "click_text":case "long_press":
                Control c=control(s);
                return c==null?null:(s.kind.equals("long_press")?"Hold ":"Tap ")+c.name;
            case "swipe":
                if(pkg.matches("(?i).*(tinder|bumble|hinge|dating|whatsapp|google.android.gm|telegram|messenger).*"))return null;
                int dx=s.points[2]-s.points[0],dy=s.points[3]-s.points[1];
                return "Swipe "+(Math.abs(dx)>Math.abs(dy)?dx>0?"right":"left":dy>0?"down":"up");
            case "drag":case "draw_path":
                return canvasSafe(s)? (s.kind.equals("drag")?"Drag on canvas":"Draw one stroke on canvas"):null;
            case "type_text":return editor==null?null:"Insert draft · "+s.text;
            default:return null;
        }
    }

    boolean apply(LiveStep s,BooleanSupplier valid) {
        if(!valid.getAsBoolean() || describe(s)==null || !service.matches(pkg))return false;
        switch(s.kind){
            case "open_app":return service.liveLaunch(s.text);
            case "press_system":return s.text.equals("back") ? service.performBack()
                    : s.text.equals("home") ? service.performHome() : service.performRecents();
            case "set_volume":return s.text.equals("mute") ? service.adjustMute(false) : service.adjustVolume(s.text.equals("up"));
            case "type_text":return editor.refresh() && editor.isFocused() && !RiffAccessibilityService.isSecret(editor)
                    && (editor.isShowingHintText()||editor.getText()==null||editor.getText().length()==0)
                    && valid.getAsBoolean() && service.putText(editor,s.text);
            case "tap":case "click_text":case "long_press":
                Control c=control(s);
                if(c==null || !c.node.refresh() || !c.node.isEnabled() || !c.node.isVisibleToUser()
                        || !c.name.equals(RiffAccessibilityService.plain(c.node))
                        || !LiveRules.navigation(c.name,c.node.getViewIdResourceName())
                        || !valid.getAsBoolean())return false;
                boolean hit=c.node.performAction(s.kind.equals("long_press")?
                        AccessibilityNodeInfo.ACTION_LONG_CLICK:AccessibilityNodeInfo.ACTION_CLICK);
                if(hit)service.indicate(c.node);
                return hit;
            case "swipe":case "drag":case "draw_path":
                float[] path=new float[s.points.length];
                for(int i=0;i<s.points.length;i+=2){
                    path[i]=x(s.points[i]);path[i+1]=y(s.points[i+1]);
                }
                return valid.getAsBoolean() && service.livePath(path,s.ms);
            default:return false;
        }
    }
}
