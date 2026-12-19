package app.riffli;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only explicit, single-field commands from the user's input reach the review panel. */
final class FormRequest {
    final String kind, value;
    private FormRequest(String field, String text) { kind = field; value = text; }
    private static final String FIELD="(full name|name|naam|नाम|નામ|e-?mail(?: address)?|ईमेल|इमेल|ઇમેઇલ|address|pata|पता|पते|સરનામું)";
    private static final Pattern SET = Pattern.compile("(?iu)^(?:(?:form|फॉर्म|ફોર્મ) (?:me|mai|mein|में|માં) )?(?:fill(?: in)?|enter|set|type|put|add) (?:the |my )?"+FIELD+"(?: field)?(?: to| with| as| is|:| =) (.+)$");
    private static final Pattern IN = Pattern.compile("(?iu)^(?:(?:form|फॉर्म|ફોર્મ) (?:me|mai|mein|में|માં) )?"+FIELD+"(?: field)? (?:me|mai|mein|में|मेंं|માં) (.+?) (?:add karo|add kar do|fill karo|daalo|dalo|likho|लिखो|डालो|भर दो|ऐड करो|લખો|ભરો)$");
    private static final Pattern PUT = Pattern.compile("(?iu)^(?:type|enter|put|add) (.+) (?:in|into) (?:the |my )?"+FIELD+"(?: field)?$");
    static FormRequest parse(String raw) {
        if(raw==null || raw.length()>360 || raw.contains("\n"))return null;
        String s=raw.trim().replaceAll("\\s+"," ");
        Matcher m=SET.matcher(s);
        if(!m.matches())m=IN.matcher(s);
        boolean reverse=!m.matches();
        if(reverse)m=PUT.matcher(s);
        if(!m.matches())return null;
        String field=m.group(reverse?2:1).toLowerCase(Locale.ROOT), v=m.group(reverse?1:2).trim();
        String kind=field.matches("full name|name|naam|नाम|નામ")?"Name":
            field.matches("e-?mail.*|ईमेल|इमेल|ઇમેઇલ")?"Email":"Address";
        if(v.isEmpty() || v.length()>240 || v.matches("(?iu).*(?:\\b(?:pay|submit|otp|passcode|pin|password|cvv|send|click|checkout|then|aur|and fill|and set)\\b|[<>;]|\\d{10,}).*"))return null;
        if(kind.equals("Name") && !v.matches("[\\p{L}\\p{M} .’'-]{2,80}"))return null;
        if(kind.equals("Email")) {
            v=v.replaceAll("(?i) (?:at|at the rate) ","@").replaceAll("(?i) dot ",".");
            if(!v.matches("[\\w.+-]+@[\\w.-]+\\.[A-Za-z]{2,24}"))return null;
        }
        return new FormRequest(kind,v);
    }
    boolean matches(String label) {
        String l=label.toLowerCase(Locale.ROOT).replaceAll("[_*:./-]+"," ").replaceAll("\\s+"," ").trim();
        if(l.matches(".*(?:login|user ?name|search|url bar|address bar|browser|card|credit|account|sign in|recipient|send to|subject|payment|password|confirm|billing|shipping|verification|first name|last name|company|bank|coupon|checkout|upi).*"))return false;
        return switch(kind) {
            case "Name" -> l.matches("(?:enter |your |enter your )?(?:full ?name|name|नाम|पूरा नाम|નામ|પૂરું નામ)");
            case "Email" -> l.matches("(?:enter |your |enter your )?(?:e ?mail(?: address)?|ईमेल|ઇમેઇલ)");
            default -> l.matches("(?:enter |your |enter your )?(?:(?:street |home |full |postal )?address|पता|સરનામું)");
        };
    }
}
