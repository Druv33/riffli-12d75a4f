package app.riffli;

public final class LiveRulesTest {
    private static int count;
    private static void check(boolean expected){
        if(!expected) throw new AssertionError("Live rule check "+(count+1));
        count++;
    }
    public static void main(String[] args){
        check(LiveRules.COST==2&&LiveRules.DURATION==30000);
        for(String pkg:new String[]{"com.phonepe.app","net.one97.paytm","com.google.android.apps.nbu.paisa.user",
                "com.android.settings","com.sbi.mobile","com.android.systemui","com.hdfcbank","com.android.permissioncontroller"})
            check(LiveRules.restricted(pkg,""));
        for(String field:new String[]{"OTP","Payment","password","UPI PIN","verification code","enter code","checkout","पासवर्ड","ચુકવણી","card number"})
            check(LiveRules.restricted("com.android.chrome",field));
        check(!LiveRules.restricted("com.google.android.apps.photos","Edit photo"));
        for(String blocked:new String[]{"Send","Post","Pay","Grant","Delete","Buy","Uninstall","Submit","Confirm",
                    "Like","Save","Share","Allow","Follow","Message sent","Continue","Sign in","Remove","Reset","भेजें","ચૂકવણી","发送"})
            check(!LiveRules.navigation(blocked,"button"));
        check(LiveRules.navigation("Reels","tab_reels"));
        check(LiveRules.navigation("Search","query"));
        check(!LiveRules.navigation("Search","button_send"));
        check(!LiveRules.navigation("Reels","approve_permission"));
        check(!LiveRules.safeText("123456"));
        check(!LiveRules.safeText("first\nsecond"));
        check(LiveRules.safeText("Meet me at five?"));
        check(!LiveRules.safeText("hello\u202esend"));
        check(LiveRules.pixel(0,18,1000)==18);
        check(LiveRules.pixel(1000,18,1000)==1017);
        check(!LiveRules.point(-1,300)&&!LiveRules.point(0,1001));
        check(LiveRules.scroll(500,780,500,280,370));
        check(!LiveRules.scroll(500,780,500,779,200));
        check(!LiveRules.scroll(500,760,500,5,350));
        check(!LiveRules.scroll(500,760,500,300,900));
        check(!LiveRules.canRun(150,1000,110,1,1,false));
        check(!LiveRules.canRun(150,1000,110,1,2,true));
        check(!LiveRules.canRun(1000,1000,990,2,2,true));
        check(!LiveRules.canRun(8100,15000,100,1,1,true));
        check(LiveRules.canRun(1700,1800,650,1,1,true));
        check(!LiveRules.sendFrame(5000,7000,3000,false));
        check(!LiveRules.sendFrame(5000,7000,4001,true));
        check(LiveRules.sendFrame(5000,7000,4000,true));
        check(!LiveRules.sendFrame(7000,7000,4000,true));
        for(String phrase:new String[]{"Stop!","Stop listening","band karo","रुको","બંધ કરો","توقف","停止","Para"})
            check(LiveRules.stop(phrase));
        check(!LiveRules.stop("where is the bus stop?"));
        System.out.println(count+" Live safety, billing, timing and voice checks passed");
    }
}
