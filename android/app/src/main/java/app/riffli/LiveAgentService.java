package app.riffli;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.provider.Settings;
import android.util.Base64;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import okhttp3.*;
import okio.ByteString;
import org.json.*;

/** User-started, prepaid Live session. No background restart or automatic renewal. */
public final class LiveAgentService extends Service {
    private static final String SOCKET="wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained";
    private static final String CHANNEL="riffli_live_1";
    private static final OkHttpClient client=new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(6,TimeUnit.SECONDS).pingInterval(7,TimeUnit.SECONDS).build();
    private static volatile LiveAgentService instance;
    private static long now(){return SystemClock.elapsedRealtime();}
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService actions=Executors.newSingleThreadExecutor();
    private final ExecutorService vision=Executors.newSingleThreadExecutor();
    private final Set<String> seen=new HashSet<>();
    private final AtomicBoolean ended=new AtomicBoolean(false), capturing=new AtomicBoolean();
    private volatile WebSocket ws;
    private volatile long deadline, lastFrame, dispatchUntil, switchingUntil;
    private volatile boolean ready,working;
    private boolean topUp, registered;
    private volatile String pkg="",expected="";
    private String owner="",prompt="",spoken="",input="",summary="";
    private int balance,steps;
    private volatile int epoch;
    private long started;
    private LivePanel panel;
    private LiveAudio audio;
    private LiveStep pending;
    private final BroadcastReceiver lock=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent intent){finish("");}
    };
    public static boolean active(){LiveAgentService s=instance;return s!=null&&!s.ended.get();}
    static void stopLive(){LiveAgentService s=instance;if(s!=null)s.finish("");}
    static void observe(String app,int event,boolean secret){
        LiveAgentService s=instance;
        if(s==null || !s.ready || s.ended.get())return;
        if(secret || LiveRules.restricted(app,"")){s.finish("");return;}
        if(!s.pkg.equals(app)){
            if(event==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !app.equals(s.expected))
                s.finish("");
            return;
        }
        if(now()>s.dispatchUntil&&(event==AccessibilityEvent.TYPE_VIEW_CLICKED||
                event==AccessibilityEvent.TYPE_VIEW_LONG_CLICKED||event==AccessibilityEvent.TYPE_VIEW_SCROLLED)){
            s.ui.post(()->{
                if(!s.ready || s.ended.get())return;
                s.interrupt("Manual control · Listening",true);
            });
        }
    }

    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null || "STOP".equals(i.getAction())){
            finish("");return START_NOT_STICKY;
        }
        if(instance!=null)return START_NOT_STICKY;
        instance=this;
        owner=i.getStringExtra("owner");pkg=i.getStringExtra("target");prompt=i.getStringExtra("prompt");
        if(prompt==null)prompt="";
        if(owner==null||owner.isEmpty()||pkg==null||!permitted()){
            finish("");return START_NOT_STICKY;
        }
        try{
            NotificationManager manager=getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Riffli Live",NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,76,new Intent(this,LiveAgentService.class)
                    .setAction("STOP"),PendingIntent.FLAG_IMMUTABLE);
            Notification note=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_riff).setContentTitle("Riffli Live")
                .setContentText("Microphone on · Screen shared during tasks")
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(new Notification.Action.Builder(null,"Stop Live",stop).build()).build();
            startForeground(76,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if(Build.VERSION.SDK_INT>=33) registerReceiver(lock,filter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(lock,filter);
            registered=true;
            stopService(new Intent(this,HandsFreeService.class));
            panel=new LivePanel(this,()->finish(""));
            started=now();
            ui.postDelayed(this::prepare,520);
            ui.postDelayed(tick,300);
        }catch(RuntimeException denied){finish("Couldn’t start Live. Check microphone and overlay access.");}
        return START_NOT_STICKY;
    }

    private boolean permitted(){
        return Build.VERSION.SDK_INT>=30 && !ended.get() && owner.equals(RiffBubbleService.userId)
                && RiffBubbleService.running && RiffBubbleService.bubbleShown() && !MainActivity.foreground
                && RiffAccessibilityService.instance!=null && RiffAccessibilityService.enabledWindow
                && getSharedPreferences("riff",MODE_PRIVATE).getBoolean("bubbleEnabled",false)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
                && Settings.canDrawOverlays(this) && !getSystemService(KeyguardManager.class).isKeyguardLocked()
                && getSystemService(PowerManager.class).isInteractive();
    }
    private boolean running(){
        return ready && !ended.get() && now()<deadline && instance==this &&
               owner.equals(RiffBubbleService.userId) && RiffBubbleService.running && RiffAccessibilityService.enabledWindow;
    }

    private void prepare(){
        if(!permitted()){finish("");return;}
        if(HandsFreeService.active){
            if(now()-started>2200)finish("Microphone is busy. Try Live again.");
            else ui.postDelayed(this::prepare,160);
            return;
        }
        try {
            audio=new LiveAudio(this,()->finish("Microphone or audio focus unavailable."));
            audio.prepare();
        }catch(RuntimeException e){finish("Couldn’t access the microphone. No credits used.");return;}
        actions.execute(()->{
            try{
                if(!permitted()||LiveScreen.read(pkg)==null){
                    finish("Live needs an enabled, non-sensitive app. No credits used.");return;
                }
                JSONObject grant=RiffBubbleService.liveGrant(owner);
                if(!permitted()) {finish("");return;}
                String token=grant.getString("token");
                String model=grant.getString("model");
                balance=grant.getInt("creditsRemaining");
                if(!model.equals("models/gemini-live-1")||!"v1beta".equals(grant.getString("version"))
                        ||!token.startsWith("auth_tokens/")||token.length()>33000||balance<0
                        ||grant.getInt("seconds")!=30||grant.getInt("creditsUsed")!=LiveRules.COST)
                    throw new IllegalArgumentException();
                Request request=new Request.Builder().url(SOCKET).header("Authorization","Token "+token).build();
                WebSocket connected=client.newWebSocket(request,new Feed(model));
                ws=connected;
                if(ended.get())connected.cancel();
            }catch(RiffBubbleService.ApiProblem api){
                topUp=api.code==402;
                finish(topUp?"Live needs 2 credits.":api.code==401?"Sign in to Riffli again.":"Live could not start. Check your balance.");
            }catch(Exception failed){finish("Live connection failed. Check your balance before retrying.");}
        });
    }

    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(ended.get())return;
            if(!permitted()){finish("");return;}
            long time=now();
            if(!ready){
                if(time-started>20000){finish("Live timed out. Check your balance.");return;}
            }else{
                if(time>=deadline){finish("Live ended · 30 seconds");return;}
                String current=RiffAccessibilityService.lastPackage;
                if(!pkg.equals(current) && !(time<switchingUntil && current.equals(expected))){
                    finish("");return;
                }
                panel.seconds((int)((deadline-time+999)/1000),balance);
                if(pending==null&&time>switchingUntil&&LiveRules.sendFrame(time,deadline,lastFrame,working))frame();
            }
            ui.postDelayed(this,180);
        }
    };

    private final class Feed extends WebSocketListener {
        final String model;
        Feed(String model){this.model=model;}
        @Override public void onOpen(WebSocket socket,Response response){
            if(ended.get()){socket.cancel();return;}
            ws=socket;
            try{
                if(!socket.send(new JSONObject().put("setup",new JSONObject().put("model",model)).toString()))
                    finish("Live setup failed.");
            }catch(Exception ignored){finish("Live setup failed.");}
        }
        @Override public void onMessage(WebSocket s,ByteString b){
            if(b.size()>600000){finish("Live ended.");return;}
            onMessage(s,b.utf8());
        }
        @Override public void onMessage(WebSocket s,String msg){
            if(ended.get())return;
            if(msg.length()>600000){finish("Live ended.");return;}
            try{
                JSONObject event=new JSONObject(msg);
                ui.post(()->{
                    if(ended.get())return;
                    try{receive(event);}catch(Exception malformed){finish("Live response interrupted.");}
                });
            }catch(Exception malformed){finish("Live response interrupted.");}
        }
        @Override public void onClosing(WebSocket s,int code,String reason){finish("Live ended.");}
        @Override public void onClosed(WebSocket s,int code,String reason){finish("");}
        @Override public void onFailure(WebSocket s,Throwable error,Response response){finish("Live connection interrupted.");}
    }

    private void send(JSONObject msg){
        WebSocket channel=ws;
        if(!running()||channel==null)return;
        if(channel.queueSize()>240000 || !channel.send(msg.toString()))finish("Network too slow for Live.");
    }
    private void media(String type,String mime,String data){
        try{
            send(new JSONObject().put("realtimeInput",new JSONObject().put(type,
                new JSONObject().put("mimeType",mime).put("data",data))));
        }catch(JSONException malformed){finish("");}
    }

    private void receive(JSONObject event) throws Exception {
        if(event.has("error") || event.has("goAway")){finish("Live ended.");return;}
        if(event.has("setupComplete")){
            if(ready||!permitted()){finish("");return;}
            deadline=now()+LiveRules.DURATION;
            ready=true;
            ui.postDelayed(()->finish("Live ended · 30 seconds"),LiveRules.DURATION);
            panel.seconds(30,balance);
            panel.label("Listening","");
            audio.stream(this::running,(bytes,count)->{
                if(now()>=switchingUntil && pkg.equals(RiffAccessibilityService.lastPackage))
                    media("audio","audio/pcm;rate=16000",Base64.encodeToString(bytes,0,count,Base64.NO_WRAP));
            });
            if(!prompt.isEmpty()){
                send(new JSONObject().put("realtimeInput",new JSONObject().put("text",prompt)));
                prompt="";
            }
            return;
        }
        if(!running())return;
        JSONObject content=event.optJSONObject("serverContent");
        if(event.has("toolCallCancellation") || (content!=null && content.optBoolean("interrupted")))
            interrupt("Listening",false);
        if(content!=null){
            JSONObject heard=content.optJSONObject("inputTranscription");
            JSONObject interim=content.optJSONObject("interimInputTranscription");
            if(heard!=null||interim!=null){
                String part=(heard!=null?heard:interim).optString("text","");
                if(!part.trim().isEmpty()){
                    if(heard!=null)input=tail(input+part,440);
                    if(LiveRules.stop(part)||LiveRules.stop(input)){finish("");return;}
                    if(pending!=null)interrupt("Listening",true);
                    if(pending==null)panel.label("Listening",heard!=null?input:part);
                }
            }
            JSONObject transcript=content.optJSONObject("outputTranscription");
            if(transcript!=null){
                spoken=tail(spoken+transcript.optString("text",""),850);
                if(pending==null)panel.label("Live",spoken);
            }
            JSONObject turn=content.optJSONObject("modelTurn");
            JSONArray parts=turn!=null?turn.optJSONArray("parts"):null;
            if(parts!=null)for(int k=0;k<parts.length();k++){
                JSONObject part=parts.getJSONObject(k),data=part.optJSONObject("inlineData");
                if(data!=null && data.optString("mimeType").startsWith("audio/pcm"))
                    audio.play(Base64.decode(data.getString("data"),Base64.DEFAULT));
            }
            if(content.optBoolean("turnComplete")){
                if(!spoken.isEmpty())summary=spoken;
                if(pending==null){
                    working=false;
                    panel.label("Listening",spoken);
                }
                spoken="";input="";
            }
        }
        JSONObject tools=event.optJSONObject("toolCall");
        if(tools!=null){
            JSONArray calls=tools.getJSONArray("functionCalls");
            if(calls.length()>6){finish("Live step limit reached.");return;}
            for(int i=0;i<calls.length()&&running();i++)propose(calls.getJSONObject(i));
        }
    }
    private static String tail(String s,int length){return s.substring(Math.max(0,s.length()-length));}


    private void respond(String id,String name,String result){
        if(!running())return;
        try{
            JSONObject r=new JSONObject().put("id",id).put("name",name).put("response",new JSONObject().put("result",result));
            send(new JSONObject().put("toolResponse",new JSONObject().put("functionResponses",new JSONArray().put(r))));
        }catch(JSONException e){finish("");}
    }
    private void respond(LiveStep s,String result){respond(s.id,s.kind,result);}
    private void interrupt(String title,boolean reply){
        epoch++;working=false;
        audio.interrupt();
        LiveStep old=pending;
        pending=null;
        if(reply && old!=null)respond(old,"User took control. Cancel that action and wait.");
        input=spoken="";
        panel.clear();panel.label(title,"");
        if(RiffAccessibilityService.instance!=null)RiffAccessibilityService.instance.cancelCue();
    }
    private boolean share(LiveScreen view,int version) {
        if(!running() || epoch!=version || !pkg.equals(view.pkg)
                || !LiveRules.sendFrame(now(),deadline,lastFrame,working)
                || !capturing.compareAndSet(false,true))return false;
        try {
            if(!LiveRules.sendFrame(now(),deadline,lastFrame,working))return false;
            lastFrame=now();
            String jpeg=view.jpeg(()->running() && working && epoch==version && pkg.equals(view.pkg));
            if(jpeg==null || !running() || !working || epoch!=version || !pkg.equals(view.pkg))return false;
            media("video","image/jpeg",jpeg);
            return true;
        }finally{capturing.set(false);}
    }

    private final AtomicBoolean checking=new AtomicBoolean();
    private void frame(){
        if(!running() || !working || capturing.get() || !checking.compareAndSet(false,true))return;
        final int version=epoch;
        final String source=pkg;
        vision.execute(()->{
            try{
                if(!running()||version!=epoch || !working)return;
                LiveScreen view=LiveScreen.read(source);
                if(view==null){
                    if(working&&epoch==version&&now()>=switchingUntil)finish("Live paused on this screen.");
                    return;
                }
                share(view,version);
            }catch(RuntimeException failure){finish("Screen sharing stopped.");}
            finally{checking.set(false);}
        });
    }

    private void propose(JSONObject call){
        String id=call.optString("id",""),name=call.optString("name","");
        if(id.isEmpty()||id.length()>180||name.length()>40){finish("Invalid Live request.");return;}
        if(!seen.add(id))return;
        if(seen.size()>LiveRules.MAX_CALLS){finish("Live step limit reached.");return;}
        final LiveStep step;
        try{step=new LiveStep(call);}catch(IllegalArgumentException invalid){
            respond(id,name,"Unsupported or sensitive action. Leave it to the user. Do not retry.");return;
        }
        if(step.kind.equals("stop_session")){finish("");return;}
        if(pending!=null||now()<switchingUntil){respond(step,"Busy. Wait for the prior result.");return;}
        if(step.kind.equals("task_done") || step.kind.equals("ask_user")){
            working=false;
            if(step.kind.equals("task_done"))summary=step.text;
            panel.label("Listening",step.text);
            respond(step,"Displayed. Stop visual processing and wait for the user.");
            return;
        }
        pending=step;
        int version=++epoch;
        if(step.kind.equals("wait")){
            ui.postDelayed(()->{
                if(running()&&pending==step&&epoch==version){pending=null;respond(step,"Waited. Inspect the view if needed.");}
            },step.ms);
            return;
        }
        if(steps>=LiveRules.MAX_STEPS){finish("Live step limit reached.");return;}
        working=true;
        actions.execute(()->{
            try{
                LiveScreen view=LiveScreen.read(pkg);
                if(!running() || epoch!=version)return;
                if(view==null){finish("Live stopped on a private or unavailable screen.");return;}
                boolean inspect=step.kind.equals("inspect_screen");
                String description=inspect ? view.map():view.describe(step);
                // Queue the checked image first so a fast turnComplete cannot discard it.
                boolean sent=inspect && share(view,version);
                ui.post(()->{
                    if(!running()||pending!=step||epoch!=version)return;
                    if(inspect){
                        pending=null;
                        panel.label("Viewing screen","");
                        respond(step,description+(sent?". Frame supplied.":". No new image available. Use verified controls only."));
                    }else if(description==null){
                        pending=null;
                        working=false;
                        panel.label("Listening","Can't verify this step. Use the app directly.");
                        respond(step,"Blocked. No verified safe target. Do not try another method.");
                    }else{
                        working=false;
                        long proposed=now();
                        panel.proposal(description,step,()->decide(step,view,version,proposed,true),
                            ()->decide(step,view,version,proposed,false));
                        ui.postDelayed(()->decide(step,view,version,proposed,false),LiveRules.APPROVAL);
                    }
                });
            }catch(RuntimeException invalid){finish("Couldn’t verify this screen.");}
        });
    }

    private void decide(LiveStep step,LiveScreen view,int version,long proposed,boolean accepted){
        if(!running() || pending!=step||epoch!=version)return;
        panel.clear();
        if(!LiveRules.canRun(now(),deadline,proposed,version,epoch,accepted)){
            pending=null;epoch++;
            panel.label("Listening","Skipped");
            respond(step,"Skipped or timed out. No action allowed. Wait for user input.");return;
        }
        // A second tap, an old timeout, or an intervening gesture cannot authorize a different action.
        final int job=++epoch;
        steps++;
        panel.label("Checking…","");
        actions.execute(()->{
            try{
                LiveScreen fresh=LiveScreen.read(pkg);
                if(!running()||job!=epoch)return;
                if(!view.same(fresh)||!permitted()||now()-proposed>=LiveRules.APPROVAL){
                    ui.post(()->{if(job==epoch&&running())interrupt("Screen changed",true);});
                    return;
                }
                boolean launch="open_app".equals(step.kind);
                if(launch){
                    String target=fresh.service.livePackage(step.text);
                    if(target==null){finish("Open this app manually.");return;}
                    expected=target;switchingUntil=now()+2300;
                }
                dispatchUntil=now()+Math.max(430,step.ms+175);
                boolean ok=fresh.apply(step,()->running()&&job==epoch&&now()-proposed<LiveRules.APPROVAL);
                if(!running()||job!=epoch)return;
                if(ok && launch){
                    while(now()<switchingUntil && running() && job==epoch &&
                        !expected.equals(RiffAccessibilityService.lastPackage))SystemClock.sleep(60);
                    if(!running()||job!=epoch)return;
                    if(!expected.equals(RiffAccessibilityService.lastPackage)){finish("Check the opened app.");return;}
                    pkg=expected;
                    summary="";
                }
                switchingUntil=0;expected="";
                if(ok && "press_system".equals(step.kind) && !"back".equals(step.text)){finish("");return;}
                SystemClock.sleep(350);
                if(!running()||job!=epoch)return;
                LiveScreen after=LiveScreen.read(pkg);
                if(after==null){finish("Live ended on a different or private screen.");return;}
                if(ok && running() && job==epoch){
                    working=true;
                    share(after,job);
                }
                String message=ok?"Approved step dispatched. "+(after.same(view)?"No visible change confirmed. Do not repeat.":"View changed.")+
                        " "+after.map():"Action failed. Do not repeat.";
                ui.post(()->{
                    if(job!=epoch || !running()||pending!=step)return;
                    pending=null;
                    working=ok;
                    panel.label(ok?"Checking result":"Listening",ok?"":"Couldn’t verify that step.");
                    respond(step,message);
                });
            }catch(RuntimeException unsafe){finish("Couldn’t complete this step.");}
        });
    }

    private void finish(String message){
        if(!ended.compareAndSet(false,true))return;
        ready=working=false;
        WebSocket socket=ws;
        if(socket!=null)socket.cancel();
        ui.post(()->{
            if(!message.isEmpty())Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
            stopSelf();
        });
    }

    @Override public void onDestroy(){
        ended.set(true);ready=working=false;epoch++;
        ui.removeCallbacksAndMessages(null);
        if(ws!=null)ws.cancel();
        if(instance==this)instance=null;
        if(registered)try{unregisterReceiver(lock);}catch(RuntimeException ignored){}
        if(audio!=null)audio.close();
        actions.shutdownNow();vision.shutdownNow();
        if(panel!=null)panel.close();
        if(RiffAccessibilityService.instance!=null)RiffAccessibilityService.instance.cancelCue();
        stopForeground(STOP_FOREGROUND_REMOVE);
        if(owner!=null&&pkg!=null)RiffBubbleService.liveEnded(topUp,summary,pkg,owner);
        pending=null;summary=prompt=spoken=input="";
        super.onDestroy();
    }
}
