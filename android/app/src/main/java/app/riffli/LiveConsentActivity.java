package app.riffli;

import android.app.*;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Toast;

/** A fresh, visible opt-in for each paid session, even with a prior mic grant. */
public final class LiveConsentActivity extends Activity {
    private boolean accepted, permissionPending, started;
    private AlertDialog notice;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(!valid() || state!=null){finish();return;}
        String prompt=getIntent().getStringExtra("prompt");
        notice=new AlertDialog.Builder(this,android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Start Riffli Live?")
            .setMessage("2 credits for up to 30 seconds. Charged when the connection token is issued, even if you stop early. No auto-renewal.\n\n"+
                "Riffli streams your microphone to Google Gemini. During a task, Android Accessibility shares visible controls and up to one screen image per second from enabled apps. Messages and photos may be visible. Avoid private information.\n\n"+
                "Review each action before Riffli uses Accessibility to tap, scroll, draw or type. You handle sending and payments. Tap Stop or the bubble to end."+
                (prompt==null||prompt.isEmpty()?"":"\n\nStart with your typed request?\n"+prompt))
            .setPositiveButton("Start · 2 credits",(d,w)->{
                accepted=true;
                if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                    permissionPending=true;
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},41);
                }
            })
            .setNegativeButton("Cancel",(d,w)->finish())
            .setOnCancelListener(d->finish()).create();
        notice.setOnDismissListener(d->{if(!accepted)finish();else launch();});
        notice.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        notice.show();
        notice.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }

    private boolean valid(){
        return RiffBubbleService.running&&RiffBubbleService.bubbleShown()&&!LiveAgentService.active()
            && RiffBubbleService.userId.equals(getIntent().getStringExtra("owner"))
            && !RiffBubbleService.userId.isEmpty() && RiffAccessibilityService.enabledWindow
            && RiffAccessibilityService.lastPackage.equals(getIntent().getStringExtra("target"))
            && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    @Override public void onRequestPermissionsResult(int code,String[] names,int[] grants){
        super.onRequestPermissionsResult(code,names,grants);
        if(code!=41)return;
        permissionPending=false;
        if(grants.length==0 || grants[0]!=PackageManager.PERMISSION_GRANTED){
            accepted=false;
            Toast.makeText(this,"Live needs the microphone. No credits used.",Toast.LENGTH_SHORT).show();
            finish();return;
        }
        launch();
    }

    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused)launch();
    }

    private void launch(){
        if(started||!accepted||permissionPending||!hasWindowFocus()||isFinishing())return;
        if(!valid()){finish();return;}
        started=true;
        try{
            startForegroundService(new Intent(this,LiveAgentService.class)
                .putExtra("target",getIntent().getStringExtra("target"))
                .putExtra("owner",getIntent().getStringExtra("owner"))
                .putExtra("prompt",getIntent().getStringExtra("prompt")));
            // Keep the foreground activity visible through the microphone FGS handoff.
            getWindow().getDecorView().postDelayed(this::finish,280);
        }catch(RuntimeException denied){
            Toast.makeText(this,"Android blocked Live. Reopen Riffli and check permissions.",Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    @Override protected void onDestroy(){
        if(notice!=null&&notice.isShowing())notice.dismiss();
        super.onDestroy();
    }
}
