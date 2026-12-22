package app.riffli;

import java.util.Locale;
import java.util.regex.Pattern;

/** No Android dependency. All Live inputs, including model arguments, are untrusted. */
final class LiveRules {
    static final long DURATION = 30_000L, APPROVAL = 8_000L;
    static final int COST = 2, MAX_CALLS = 18, MAX_STEPS = 8;
    private static final Pattern PRIVATE = Pattern.compile(
        "(?iu)(bank|phonepe|paytm|gpay|nbu.paisa|net.one97|bhim|npci|cashapp|revolut|paytm|banking|com.google.android.apps.walletnfcrel|google ?pay|wallet|financ|paypal|razorpay|bhim|sbi|hdfc|icici|axisbank|kotak|cred\\b|bajaj|trading|crypto|invest|authenticat|permissioncontroller|password|passkey|passcode|\\botp\\b|one[ -]?time (?:code|pin|password)|\\b(?:upi|pin|cvv|cvc|iban|pan|aadhaar)\\b|card (?:number|details)|payment|checkout|pay now|security code|verification code|recovery phrase|enter code|private key|sign in|log in|two.factor|incognito|private browsing|भुगतान|पासवर्ड|ओटीपी|ચુકવણી|પાસવર્ડ|contraseña|mot de passe|验证码|رمز التحقق)");
    private static final Pattern BLOCKED = Pattern.compile(
        "(?iu)(send|publish|post|checkout|payment|delete|remove|grant|permission|approve|submit|transfer|order|login|sign.?in|subscribe|install|purchase|uninstall|share|confirm|checkout|permission|dismiss|archive|like.button|follow.button|shutter|capture|call.button|upload|(?:^|[^a-z])(?:pay|buy|add|ok|allow|like|join|done|save|follow)\\b|भेज|મોકલ|હટાવ|enviar|envoyer|发送|senden)");
    private static final Pattern NAV = Pattern.compile(
        "(?iu)(home|search|find|explore|discover|videos?|reels?|shorts|messages?|chats?|inbox|profile|photos?|albums?|gallery|library|collections?|playlists?|music|comments?|description|details|menu|more|edit|draw|doodle|markup|pen|brush|stickers|filters?|crop|back|next tab|previous tab|switch camera|flip camera|selfie|front camera|camera|saved|jobs|feed|recent|recents|compose|new message|reply|होम|खोजें|खोज|चैट|रील्स|संदेश|શોધો|હોમ|ચેટ|buscar|inicio|rechercher|accueil|بحث|搜索)");
    static boolean restricted(String pkg, String labels) {
        return pkg == null || pkg.isEmpty() || labels == null || PRIVATE.matcher(pkg).find()
                || pkg.equals("com.android.settings") || pkg.startsWith("com.android.systemui")
                || pkg.contains("permissioncontroller") || PRIVATE.matcher(labels).find();
    }
    static boolean navigation(String label, String id) {
        if (label == null || label.length()>55 || !NAV.matcher(label.trim()).matches()) return false;
        String control=id==null?"":id.substring(id.lastIndexOf('/')+1).replace('_',' ');
        return !BLOCKED.matcher(label+" "+control).find() && !PRIVATE.matcher(control).find();
    }
    static boolean safeText(String s) {
        return s!=null && !s.trim().isEmpty() && s.length()<=240 && !PRIVATE.matcher(s).find()
                && !s.matches("(?s).*(?:[\\p{Cc}\\p{Cf}]|\\d{4,}|(?:\\d[ -]?){10}).*");
    }
    static boolean stop(String raw) {
        if(raw==null)return false;
        String words=raw.trim().toLowerCase(Locale.ROOT).replaceAll("[.,!?।。؟…]+$","").trim();
        return words.matches("(?iu)(?:please |riff |hey riff )?(?:stop(?: live| listening| now| session)?|cancel(?: live)?|end live|band karo|bas karo|ruk(?:o| jao)?|रुको|रुक जाओ|बंद करो|બંધ કરો|રોકો|બસ|स्टॉप|para|detente|arrête|stopp|توقف|停止|止めて|멈춰)(?: please)?");
    }
    static boolean point(int x,int y) {return x>=0 && y>=0 && x<=1000 && y<=1000;}
    static int pixel(int value,int start,int length) {
        if (length<2 || value<0 || value>1000)throw new IllegalArgumentException("Invalid grid");
        return start + Math.round((length-1)*(value/1000f));
    }
    static boolean scroll(int x,int y,int tx,int ty,int ms){
        int dx=Math.abs(x-tx),dy=Math.abs(y-ty);
        return point(x,y)&&point(tx,ty)&&Math.min(x,tx)>=65&&Math.max(x,tx)<=935
               && Math.min(y,ty)>=110&&Math.max(y,ty)<=890
               && ms>=160 && ms<=650 && Math.max(dx,dy)>=165 && Math.min(dx,dy)<=110;
    }
    static boolean canRun(long now,long deadline,long proposed,int epoch,int current,boolean approved) {
        return approved && epoch==current && now>=proposed && now-proposed<APPROVAL && now<deadline;
    }
    static boolean sendFrame(long now,long deadline,long last,boolean working) {
        return working && now<deadline && now-last>=1000;
    }
    private LiveRules(){}
}
