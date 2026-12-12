package app.riffli;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Only complete, explicit commands can run without a confirmation. A quoted phrase in an email, a
 * question about scrolling, or a caption that contains "like" is data.
 */
final class RiffIntent {
    final String action, value;

    RiffIntent(String a, String v) {
        action = a;
        value = v;
    }

    static String clean(String text) {
        return text.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .replaceFirst("^(please |pls |zara |कृपया |કૃપા કરીને )", "")
                .replaceFirst("[.!।]+$", "");
    }

    static RiffIntent parse(String text) {
        RiffIntent mapped = Tasks.command(text);
        if (mapped != null) return mapped;
        String p = clean(text);
        if (p.matches(
                "stop( (auto[ -]?)?scroll(ing)?)?|ruk jao?|scroll (band|stop) karo|रुको|બંધ કરો"))
            return new RiffIntent("stop", "");
        if (p.matches(
                "(endless scroll|scroll endless|auto[ -]?scroll|keep scrolling|continuous"
                    + " scroll|scroll karte raho|लगातार स्क्रॉल करो|સ્ક્રોલ કરતા રહો)( (every"
                    + " )?\\d{1,2} ?(s|sec|seconds?))?")) {
            Matcher m = Pattern.compile("\\d+").matcher(p);
            return new RiffIntent("auto_scroll", m.find() ? m.group() : "6");
        }
        if (p.matches(
                "((scroll|swipe)( (down|up|left|right|upar|neeche|niche|karo|kar do))?|next"
                    + " reel|(prev|previous) reel|(upar|neeche|niche) scroll( karo| kar"
                    + " do)?|(ऊपर|नीचे) स्क्रॉल( करो)?|(ઉપર|નીચે) સ્ક્રોલ( કરો)?|desliza"
                    + " (arriba|abajo)|向[上下]滚动)")) {
            return new RiffIntent(
                    "scroll",
                    p.contains("left")
                            ? "left"
                            : p.contains("right")
                                    ? "right"
                                    : p.matches(".*( up|upar|prev|ऊपर|ઉપર|arriba|向上).*")
                                            ? "up"
                                            : "down");
        }
        if (p.matches("(go )?back|wapas jao|पीछे जाओ|પાછા જાઓ")) return new RiffIntent("back", "");
        if (p.matches("(go )?home|home screen|होम स्क्रीन")) return new RiffIntent("home", "");
        if (p.matches(
                "like( (this )?(reel|video|post))?|(reel |video |post )?like (karo|kar do)|लाइक"
                    + " करो|લાઇક કરો"))
            return new RiffIntent("like", "");
        if (p.matches("(open )?comments?|follow|subscribe|share"))
            return new RiffIntent("button", p.contains("comment") ? "comments" : p);
        Matcher m =
                Pattern.compile("(?i)^(?:please\\s+)?(?:type|insert|टाइप करो|ટાઇપ કરો)\\s+(.+)$")
                        .matcher(text.trim());
        if (m.matches()) return new RiffIntent("type", m.group(1).replaceAll("^\"(.+)\"$", "$1"));
        m = Pattern.compile("^(?:open|launch|abre|ouvrir) ([\\p{L}\\p{M}0-9. ]{1,32})$").matcher(p);
        if (m.matches() && !m.group(1).contains(" and "))
            return new RiffIntent("open_app", m.group(1));
        m =
                Pattern.compile("^([\\p{L}\\p{M}0-9. ]{1,32}) (kholo|open karo|खोलो|खोलें|ખોલો)$")
                        .matcher(p);
        if (m.matches()) return new RiffIntent("open_app", m.group(1));
        m =
                Pattern.compile(
                                "^(?:play (.+?)|(.+?) (?:song |gaana )?(?:chalao|चलाओ|વગાડો))(?: on"
                                    + " (?:youtube|yt))?$")
                        .matcher(p);
        if (m.matches() && !p.contains("?") && !p.contains(" and "))
            return new RiffIntent("play_youtube", m.group(1) == null ? m.group(2) : m.group(1));
        return null;
    }

    static boolean deep(String prompt) {
        String p = clean(prompt);
        return p.matches(".*\\b(gallery|photos?|images?|profile|duplicates?|dating|feed)\\b.*")
                        && p.matches(
                                ".*\\b(delete|keep|remove|duplicates?|audit|cut|clean|scan|review|best|sharpest|konsi|kaunsi|analyze|analysis|analyse|rate|improve|hata|hatau|organize)\\b.*")
                || p.matches(
                        ".*(scan (all|this feed)|full scan|pura check|poora check|scroll"
                            + " (and|karke) (check|scan)|कौन सी फोटो|ફોટો કાઢ|પ્રોફાઇલ ચેક|प्रोफाइल"
                            + " चेक).*");
    }

    static boolean needsVision(String prompt) {
        return Tasks.promptFromImage(prompt)
                || Tasks.datingTask(prompt)
                || deep(prompt)
                || clean(prompt)
                        .matches(
                                ".*(caption|this post|this pin|इस पोस्ट|આ"
                                    + " પોસ્ટ|फोटो|photo|image|picture|screenshot|visual|colour|color|layout|gallery|dating"
                                    + " profile|video|reel|analyze (this"
                                    + " )?screen|फोटो|तस्वीर|ફોટો|ચિત્ર).*");
    }

    static boolean assistantTask(String prompt) {
        String p = clean(prompt);
        return parse(prompt) != null
                || Tasks.writing(prompt)
                || !Tasks.album(prompt, false).isEmpty()
                || deep(p)
                || p.matches(
                        "^(summari[sz]e|explain|analyse|analyze|calculate|what is|how"
                            + " (can|do)|write (a |an )?(email|essay|caption)|short"
                            + " summary|समझाओ|સમજાવો|resumir)\\b.*")
                || p.matches(".*(screen|summary|samjhao|samjavo|સ્ક્રીન|सारांश).*");
    }

    static boolean chatComposer(
            String id, String hint, boolean messagingApp, boolean focused, boolean lowerHalf) {
        String s = (id + " " + hint).toLowerCase(Locale.ROOT);
        if (s.matches(
                ".*(search|खोज|શોધ|buscar|rechercher|suche|cerca|搜索|検索|검색|بحث|comment|caption|subject|recipient|url_bar|username|password|enter"
                    + " code|passcode|verification|profile_bio|write a"
                    + " comment|टिप्पणी|ટિપ્પણી|comentario|commentaire|评论|bio_edit|edit_profile|otp).*"))
            return false;
        if (s.matches(
                ".*(message|conversation|chat_input|compose_box|reply|composer|write something|send"
                    + " a chat|say hi|chatbox|message_input|chatbox|chat text|type"
                    + " here|text_input_chat|schreib eine"
                    + " nachricht|mensagem|messaggio|сообщение|ข้อความ|pesan|پیغام|پیام|संदेश"
                    + " लिखें|:id/entry|mail_body|संदेश|मैसेज|સંદેશ|મેસેજ|mensaje|رسالة|消息|メッセージ|메시지).*"))
            return true;
        return messagingApp && (lowerHalf || focused);
    }

    static String cut(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max);
    }
}
