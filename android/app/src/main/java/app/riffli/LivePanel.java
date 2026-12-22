package app.riffli;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Touch-through outside the pill. Stop always remains accessible, including during a call. */
final class LivePanel {
    private final WindowManager wm;
    private final Context context;
    private final LinearLayout panel, row;
    private final TextView state,clock,caption,approve,skip;
    private final ScrollView details;
    private final WindowManager.LayoutParams params;
    private final GesturePreview drawing;
    private final int width;
    private String last="";
    private int dp(int n){return Math.round(n*context.getResources().getDisplayMetrics().density);}
    private GradientDrawable rounded(int color,int corner){
        GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(corner));return bg;
    }
    private TextView text(String label,int size,int color,boolean bold){
        TextView t=new TextView(context);t.setText(label);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);return t;
    }
    private TextView button(String label,int color){
        TextView t=text(label,13,0xffffffff,true);t.setBackground(rounded(color,21));t.setGravity(Gravity.CENTER);
        t.setFilterTouchesWhenObscured(true);t.setPadding(dp(11),0,dp(11),0);return t;
    }
    LivePanel(Context ctx,Runnable stop){
        context=ctx;wm=ctx.getSystemService(WindowManager.class);
        width=Math.min(dp(324),ctx.getResources().getDisplayMetrics().widthPixels-dp(24));
        panel=new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(7),dp(7),dp(7));
        GradientDrawable bg=rounded(0xfa28222c,26);bg.setStroke(dp(1),0x50ffffff);
        panel.setBackground(bg);panel.setElevation(dp(8));
        LinearLayout bar=new LinearLayout(ctx);bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon=new ImageView(ctx);icon.setImageResource(R.drawable.riff_arrow);
        bar.addView(icon,new LinearLayout.LayoutParams(dp(27),dp(27)));
        state=text("Connecting…",13,0xfffff8ed,true);state.setPadding(dp(6),0,0,0);
        bar.addView(state,new LinearLayout.LayoutParams(0,-2,1));
        clock=text("",12,0xffffd196,true);clock.setPadding(0,0,dp(9),0);bar.addView(clock);
        TextView end=button("Stop",0xffc83624);end.setOnClickListener(v->stop.run());
        end.setContentDescription("Stop Live microphone and screen sharing");
        bar.addView(end,new LinearLayout.LayoutParams(-2,dp(40)));
        panel.addView(bar);
        details=new ScrollView(ctx);
        caption=text("",14,0xfffdf8f4,false);caption.setPadding(dp(4),dp(6),dp(8),dp(8));
        details.addView(caption);details.setVisibility(View.GONE);panel.addView(details);
        drawing=new GesturePreview(ctx);drawing.setVisibility(View.GONE);
        panel.addView(drawing,new LinearLayout.LayoutParams(-1,dp(72)));
        row=new LinearLayout(ctx);row.setGravity(Gravity.CENTER);row.setPadding(0,dp(4),dp(1),dp(1));
        approve=button("Allow once",0xffae351a);skip=button("Skip",0xff524753);
        row.addView(skip,new LinearLayout.LayoutParams(0,dp(42),1));
        LinearLayout.LayoutParams next=new LinearLayout.LayoutParams(0,dp(42),1.6f);next.leftMargin=dp(6);
        row.addView(approve,next);row.setVisibility(View.GONE);panel.addView(row);
        params=new WindowManager.LayoutParams(width,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|
            WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        params.y=dp(22);
        wm.addView(panel,params);
    }

    void label(String title,String msg){
        state.setText(title);
        if(last.equals(msg))return;
        last=msg;
        caption.setText(msg);
        details.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
        caption.measure(View.MeasureSpec.makeMeasureSpec(width-dp(20),View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED);
        details.setLayoutParams(new LinearLayout.LayoutParams(-1,Math.min(caption.getMeasuredHeight()+dp(4),dp(130))));
        details.post(()->details.fullScroll(View.FOCUS_DOWN));
    }
    void seconds(int seconds,int balance){clock.setText(seconds+"s · "+balance+" cr");}
    void proposal(String msg,LiveStep step,Runnable allow,Runnable decline){
        label("Review step",msg);
        row.setVisibility(View.VISIBLE);
        details.post(()->details.scrollTo(0,0));
        drawing.points=step.points;drawing.invalidate();
        drawing.setVisibility(step.points.length>0?View.VISIBLE:View.GONE);
        approve.setOnClickListener(v->allow.run());skip.setOnClickListener(v->decline.run());
    }
    void clear(){
        row.setVisibility(View.GONE);drawing.setVisibility(View.GONE);
        approve.setOnClickListener(null);skip.setOnClickListener(null);
    }
    void close(){try{wm.removeViewImmediate(panel);}catch(RuntimeException ignored){}}
    private static class GesturePreview extends View {
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] points;
        GesturePreview(Context context){super(context);}
        @Override protected void onDraw(Canvas c){
            if(points==null||points.length<2)return;
            float h=getHeight()-8,w=h*getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().heightPixels;
            float left=(getWidth()-w)/2;
            pen.setStyle(Paint.Style.FILL);pen.setColor(0xff504750);c.drawRoundRect(left,4,left+w,h+4,6,6,pen);
            pen.setColor(0xffff976b);pen.setStrokeWidth(3);
            float lastX=0,lastY=0;
            for(int i=0;i<points.length;i+=2){
                float x=left+w*points[i]/1000f,y=4+h*points[i+1]/1000f;
                if(i>0)c.drawLine(lastX,lastY,x,y,pen);
                lastX=x;lastY=y;
            }
            c.drawCircle(lastX,lastY,5,pen);
        }
    }
}
