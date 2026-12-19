package app.riffli;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Destination and operation are fixed by the user's command before any AI call. */
final class DraftRequest {
    final boolean gmail;
    final String recipient;
    final String prompt;
    final String problem;
    final String target;

    private static final Pattern EMAIL = Pattern.compile(
        "(?i)(?<![a-z0-9._%+@-])[a-z0-9._%+-]{1,64}@[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,24}(?![a-z0-9_@-])");
    private static final Pattern PHONE = Pattern.compile("(?<![0-9+])\\+[1-9](?:[ ()-]*[0-9]){7,14}(?![0-9])");
    private static final Pattern WRITE = Pattern.compile(
        "(?iu)\\b(draft|compose|write|type|likh|likho|likhna|likhdo|likhde|bana|banao|banado|banake|prepare|redacta|escribe|écris|schreib|escreva)\\b|ड्राफ्ट|लिख|बना|ડ્રાફ્ટ|લખ|બનાવ|اكتب|तैयार|اكتبي|撰写|下書き|작성");
    private DraftRequest(boolean gmail, String recipient, String prompt, String problem) {
        this.gmail = gmail;
        this.recipient = recipient;
        this.prompt = prompt;
        this.problem = problem;
        target = gmail ? "com.google.android.gm" : "com.whatsapp";
    }
    static DraftRequest parse(String raw) {
        String q = raw.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 1500 || !WRITE.matcher(q).find() ||
            q.matches("(?s).*(\\b(don't|do not|never|mat|nahi|nahin|how do i|how to|how can|kaise)\\b|मत |नहीं |નહીં ).*"))
            return null;
        boolean wa = q.matches("(?s).*(\\bwhats ?app\\b|व्हाट्सऐप|वॉट्सऐप|व्हाट्सएप|વોટ્સએપ|واتساب).*");
        boolean mail = q.matches("(?s).*(\\b(g ?mail|e-?mail|mail)\\b|जीमेल|ईमेल|જીમેલ|ઇમેઇલ).*");
        if (!wa && !mail) return null;
        if (wa && mail) return new DraftRequest(false, "", "", "Choose either Gmail or WhatsApp for this draft.");
        Matcher recipient = (mail ? EMAIL : PHONE).matcher(raw);
        String value = recipient.find() ? recipient.group() : "";
        String problem = "";
        if (!value.isEmpty() && recipient.find()) problem = "Choose just one recipient for a draft.";
        if (mail && (value.isEmpty() || raw.indexOf('@') != raw.lastIndexOf('@') || value.contains("..")))
            problem = "Type one full address, for example name@example.com, and a topic.";
        if (wa && q.contains("+") && (value.isEmpty() || q.indexOf('+') != q.lastIndexOf('+')))
            problem = "Use one phone number with its country code, or choose a contact in WhatsApp.";
        String prompt = value.isEmpty() ? raw : raw.replace(value, "");
        // An unqualified phone number or name always opens WhatsApp's own contact picker.
        if (wa) prompt = prompt.replaceAll("[0-9](?:[ ()-]*[0-9]){7,}", "");
        return new DraftRequest(mail, mail ? value : value.replaceAll("[^0-9]", ""), prompt.trim(), problem);
    }

    static String[] split(String answer, boolean email) {
        String body = answer.trim();
        String subject = "";
        if (email && body.regionMatches(true, 0, "Subject:", 0, 8) && body.indexOf('\n') > 8) {
            int end = body.indexOf('\n');
            subject = body.substring(8, Math.min(end, 148)).trim();
            body = body.substring(end+1).trim();
        }
        return new String[]{subject, body};
    }
}
