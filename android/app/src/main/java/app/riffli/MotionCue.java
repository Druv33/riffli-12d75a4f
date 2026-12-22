package app.riffli;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.view.*;

/** Touch-through feedback for a dispatched action. Never requests input focus or reads pixels. */
final class MotionCue extends View {
    private final WindowManager wm;
    private final WindowManager.LayoutParams params;
    private final Drawable arrow;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float unit;
    private ValueAnimator motion;
    private float phase;
    private boolean added;
    private long lastMove;
    private float lastX,lastY;
    private void restart() {
        removeCallbacks(expire);
        if (motion!=null) {
            motion.removeAllUpdateListeners();
            motion.cancel();
            motion=null;
        }
    }
    void stroke(Path path,int ms){
        PathMeasure pathMeasure=new PathMeasure(path,false);
        float[] endpoints=new float[4],point=new float[2];
        if(!pathMeasure.getPosTan(0,point,null))return;
        endpoints[0]=point[0];endpoints[1]=point[1];
        pathMeasure.getPosTan(pathMeasure.getLength(),point,null);
        playPath(endpoints[0],endpoints[1],point[0],point[1],ms,pathMeasure);
    }

    MotionCue(RiffAccessibilityService service) {
        super(service);
        unit = getResources().getDisplayMetrics().density;
        wm = service.getSystemService(WindowManager.class);
        arrow = service.getDrawable(R.drawable.riff_arrow);
        params =
                new WindowManager.LayoutParams(
                        (int) (96 * unit),
                        (int) (96 * unit),
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void play(float x0, float y0, float x1, float y1, int ms) {
        playPath(x0,y0,x1,y1,ms,null);
    }

    private void playPath(float x0,float y0,float x1,float y1,int ms,PathMeasure measure) {
        restart();
        if (!ValueAnimator.areAnimatorsEnabled()) { clear(); return; }
        boolean tap = measure==null && x0 == x1 && y0 == y1;
        Point origin = RiffBubbleService.cueOrigin();
        boolean recent=lastMove!=0 && SystemClock.uptimeMillis()-lastMove<3500;
        float startX = recent?lastX:origin != null ? origin.x : x0 + 22 * unit;
        float startY = recent?lastY:origin != null ? origin.y : y0 + 22 * unit;
        float[] point=new float[2];
        int travel = tap ? 180 : Math.max(1,ms);
        int duration = travel + 340;
        motion = ValueAnimator.ofFloat(0, duration);
        motion.setDuration(duration);
        motion.setInterpolator(new android.view.animation.LinearInterpolator());
        motion.addUpdateListener(
                a -> {
                    float t = (float) a.getAnimatedValue();
                    float progress = Math.min(1, t / travel);
                    float inverse = (float) Math.pow(1 - progress, 2);
                    float x = tap ? x1 + inverse * (startX - x1) : x0 + (x1 - x0) * progress;
                    float y = tap ? y1 + inverse * (startY - y1) : y0 + (y1 - y0) * progress;
                    if(measure!=null && measure.getPosTan(measure.getLength()*progress,point,null)) {
                        x=point[0];y=point[1];
                    }
                    lastX=x;lastY=y;lastMove=SystemClock.uptimeMillis();
                    phase = Math.max(0, (t - travel) / (duration - travel));
                    params.x = Math.round(x) - params.width / 2;
                    params.y = Math.round(y) - params.height / 2;
                    setAlpha(Math.min(1f, (1 - phase) * 3));
                    try {
                        if (!added) {
                            wm.addView(this, params);
                            added = true;
                        } else wm.updateViewLayout(this, params);
                        invalidate();
                    } catch (RuntimeException unavailable) {
                        clear();
                    }
                });
        motion.start();
        postDelayed(expire, duration + 45);
    }

    private final Runnable expire = this::detach;

    void clear() {
        lastMove=0;
        detach();
    }
    private void detach(){
        restart();
        if (added) {
            try {
                wm.removeViewImmediate(this);
            } catch (RuntimeException ignored) {
            }
            added = false;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.translate(getWidth() / 2f, getHeight() / 2f);
        c.scale(unit, unit);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(0xffff672e);
        ink.setAlpha((int) (85 * (1 - phase)));
        c.drawCircle(0, 0, 5 + 21 * phase, ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(1.8f);
        ink.setAlpha((int) (255 * (1 - phase)));
        c.drawCircle(0, 0, 5 + 21 * phase, ink);
        ink.setColor(Color.WHITE);
        ink.setStrokeWidth(1.1f);
        c.drawCircle(0, 0, 4, ink);
        arrow.setBounds(2, 2, 36, 36);
        arrow.draw(c);
    }
}
