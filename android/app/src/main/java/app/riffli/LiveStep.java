package app.riffli;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Locale;

/** Decode one proposal. Unknown functions and ambiguous arguments never reach Accessibility. */
final class LiveStep {
    final String id,kind,text;
    final int[] points;
    final int ms;

    private static int number(JSONObject obj,String key) {
        Object value=obj.opt(key);
        if(!(value instanceof Number))throw new IllegalArgumentException();
        double v=((Number)value).doubleValue();
        if(!Double.isFinite(v)||v<0||v>1500||Math.floor(v)!=v)throw new IllegalArgumentException();
        return (int)v;
    }
    private static String string(JSONObject obj,String key,int max){
        Object v=obj.opt(key);
        if(!(v instanceof String))throw new IllegalArgumentException();
        String s=((String)v).trim();
        if(s.isEmpty()||s.length()>max||s.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))throw new IllegalArgumentException();
        return s;
    }
    private static void require(boolean b){if(!b)throw new IllegalArgumentException();}
    LiveStep(JSONObject call){
        id=string(call,"id",180);
        kind=string(call,"name",40);
        JSONObject a=call.optJSONObject("args");
        if(a==null){
            require(!call.has("args"));
            a=new JSONObject();
        }
        String value="";
        int[] p={};
        int duration=500;
        switch(kind){
            case "inspect_screen":case "stop_session":require(a.length()==0);break;
            case "ask_user":case "task_done":
                require(a.length()==1);value=string(a,kind.equals("ask_user")?"question":"summary",360);break;
            case "wait":duration=number(a,"ms");require(a.length()==1&&duration>=100);break;
            case "click_text":
                value=string(a,"label",55);require(a.length()==1&&LiveRules.navigation(value,null));break;
            case "open_app":
                value=string(a,"name",48).toLowerCase(Locale.ROOT);
                require(a.length()==1&&value.matches("[a-z0-9. ]{1,48}")&&!LiveRules.restricted(value,""));break;
            case "type_text":
                value=string(a,"text",240);
                require(a.length()==2 && Boolean.FALSE.equals(a.opt("submit"))&&LiveRules.safeText(value));break;
            case "tap":case "long_press":
                require(a.length()==2);p=new int[]{number(a,"x"),number(a,"y")};break;
            case "press_system":value=string(a,"key",8);require(a.length()==1&&value.matches("back|home|recents"));break;
            case "set_volume":value=string(a,"direction",5);require(a.length()==1&&value.matches("up|down|mute"));break;
            case "drag":case "swipe":
                p=new int[]{number(a,"x1"),number(a,"y1"),number(a,"x2"),number(a,"y2")};
                if(kind.equals("swipe")){
                    duration=number(a,"duration_ms");
                    require(a.length()==5&&LiveRules.scroll(p[0],p[1],p[2],p[3],duration));
                }else require(a.length()==4);
                break;
            case "draw_path":
                JSONArray path=a.optJSONArray("points");
                require(a.length()==1 && path!=null && path.length()>=3 && path.length()<=48);
                p=new int[path.length()*2];
                for(int i=0;i<path.length();i++){
                    JSONObject xy=path.optJSONObject(i);
                    require(xy!=null && xy.length()==2);
                    p[2*i]=number(xy,"x");p[2*i+1]=number(xy,"y");
                }
                duration=Math.min(780,220+path.length()*14);break;
            default:throw new IllegalArgumentException();
        }
        double length=0;
        for(int i=0;i<p.length;i+=2){
            require(LiveRules.point(p[i],p[i+1]));
            if(i>0)length+=Math.hypot(p[i]-p[i-2],p[i+1]-p[i-1]);
        }
        if(p.length>=4)require(length>=12 && length<2600);
        points=p;text=value;ms=duration;
    }
}
