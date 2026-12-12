package app.riffli;

import java.util.regex.*;

/** Short explicit intents only. Never turn a screenshot, a quote or an AI answer into an action. */
final class Tasks {
    static String normalized(String s) {
        return RiffIntent.clean(s).replaceAll("[?？!।]+$", "");
    }

    static String album(String text, boolean inGallery) {
        String p = normalized(text);
        if (p.matches(
                ".*(prompt|caption|e-?mail|write|example|how (do|to)|don't|do not|mat karo|दिख"
                    + " रहे|visible only|on this screen|this grid|profile|post ke liye prompt).*"))
            return "";
        boolean files =
                p.matches(
                        ".*(album|gallery|camera"
                            + " roll|गैलरी|एल्बम|ગેલેરી|આલ્બમ|álbum|galería|相册|フォルダ|앨범).*");
        boolean dup =
                p.matches(
                        ".*(duplicat|same photo|same image|double photo|डुप्लिकेट|સમાન"
                            + " ફોટા|ડુપ્લિકેટ|重复照片|重複).*");
        boolean choose =
                p.matches(
                        ".*(select|choose|pick|shortlist|all photos|top to bottom|top"
                            + " se|छांट|चुन|પસંદ|બધા|elige|选择|best photo|best image|top 5).*");
        boolean photos =
                p.matches(".*(image|photos?|pics?\\b|तस्वीर|फोटो|ફોટો|pictures?|ફોટા|fotos).*");
        if (!(files
                || inGallery
                || dup && photos
                || choose
                        && photos
                        && p.matches(
                                ".*(all photos|album|top 5|top se|best photo select|best image"
                                    + " select).*")))
            return "";
        if (!dup
                && !choose
                && !p.matches(
                        ".*(scan|analyse|analyze|best|sort|organize|review|clean|pura|पूरी|સૌથી|सबसे).*"))
            return "";
        if (!files && !photos && !dup && !choose) return "";
        return dup && !p.contains("best")
                ? "duplicates"
                : p.matches(".*(top ?5|best ?5|five|best and|best aur).*") ? "top5" : "best";
    }

    static boolean promptFromImage(String cmd) {
        String p = normalized(cmd);
        if (p.contains("dating")
                || p.contains("improve my prompts")
                || p.contains("profile prompt")) return false;
        return (p.contains("prompt")
                        || p.matches(
                                ".*(प्रॉम्प्ट|प्रॉम्पट|પ્રોમ્પ્ટ|提示词|프롬프트|プロンプト|پرامپٹ|وصف"
                                    + " الصورة).*"))
                && p.matches(
                        ".*(this|image|visual|pin\\b|post|reel|screen|photo|pic\\b|is[ k]|es["
                            + " k]|iska|eska|ye|same|aise|similar|reference|इस|ફોટો|આ"
                            + " |ઇમેજ|तस्वीर|imagen|bild|cette|图片|사진|画像|صورة).*");
    }

    static boolean datingTask(String cmd) {
        return normalized(cmd)
                .matches(
                        ".*(profile|dating|match\\b|opener|opening"
                            + " line|bio\\b|swipe|\\binterests?\\b|red flags|vibe"
                            + " check|प्रोफाइल|प्रोफ़ाइल|प्रोफाईल|प्रोफ़ाइल|પ્રોફાઇલ|મેચ|perfil|相亲).*");
    }

    static boolean ownReview(String cmd) {
        String q = normalized(cmd);
        return q.matches(
                        ".*(my (dating )?profile|meri (dating )?profile|mera profile|mari"
                            + " profile|मेरी प्रो|મારી પ્રો).*")
                && q.matches(".*(review|analy|audit|improve|check|rate|देखो|विश्लेषण|ચેક|સુધાર).*")
                && !q.matches(".*(bio only|compare|interests|swipe|don't open).*");
    }

    static boolean matchRequest(String cmd) {
        return normalized(cmd)
                .matches(
                        ".*(match\\b|compatib|swipe|right or"
                            + " left|\\binterests?\\b|pasand|पसंद|પસંદ|મેચ|pareja).*");
    }

    static boolean research(String cmd) {
        return normalized(cmd)
                .matches(
                        "^(web research|research|search the web|web search|internet pe search|वेब"
                            + " पर खोजो|વેબ પર શોધો)(:| )+.{2,}");
    }

    static boolean writing(String cmd) {
        String p = normalized(cmd);
        return shareDraft(p)
                || promptFromImage(p)
                || datingTask(p)
                || research(p)
                || p.matches(
                        ".*(caption|headline|thread|linkedin"
                            + " post|blog|copywriting|prompt|e-?mail|script|कॅप्शन|कैप्शन|ईमेल|પોસ્ટ|મેલ|પ્રોમ્પ્ટ|correo|legenda|邮件|이메일|منشور|whatsapp"
                            + " (message|draft)|post (banao|likho|banake|likh)).*");
    }

    static boolean shareDraft(String cmd) {
        String p = normalized(cmd);
        return p.matches(".*(whatsapp|whats app|वॉट्सऐप|व्हाट्सएप|વોટ્સએપ|واتساب).*")
                && p.matches(".*(share|send|draft|message|bhej|msg|likh|reply|भेज|લખ|મોકલ).*");
    }

    static boolean scrollBatch(String cmd) {
        return normalized(cmd)
                .matches(
                        "(scroll|swipe) (down |up )?([1-9]|1[0-2])( times?| pages?| baar| bar)("
                            + " karo)?|scroll to (top|bottom)|top tak scroll karo|end tak scroll"
                            + " karo|नीचे तक स्क्रॉल करो|નીચે સુધી સ્ક્રોલ કરો");
    }

    static boolean isHorizontal(RiffIntent r) {
        return r != null
                && "scroll".equals(r.action)
                && ("left".equals(r.value) || "right".equals(r.value));
    }

    static RiffIntent command(String text) {
        String p = normalized(text);
        if (p.matches(
                "(share|send) (this )?(reel|post|video|pin|short|link) (to|on|via) whats"
                    + " ?app|(ye|is|yeh|es|yai) (reel|post|video|pin|short|link) whatsapp (pe|par)"
                    + " (bhejo|share karo|bhej do)"))
            return new RiffIntent("share_media", "");
        if (scrollBatch(p)) return new RiffIntent("batch", p);
        if (p.matches(
                "(scroll|swipe) (up|down|upar|neeche|niche) (karo|kar do)|scroll"
                    + " (upar|niche|neeche) karo"))
            return new RiffIntent("scroll", p.matches(".*(up|upar).*") ? "up" : "down");
        if (p.matches(
                "(swipe|slide) (left|right) (karo|kar do)|(left|right) swipe( karo)?|दाएं स्वाइप"
                    + " करो|बाएं स्वाइप करो|જમણે સ્વાઇપ કરો|ડાબે સ્વાઇપ કરો"))
            return new RiffIntent("scroll", p.matches(".*(left|बाएं|ડાબે).*") ? "left" : "right");
        Matcher note =
                Pattern.compile("(?isu)^(?:comment|comment draft|कमेंट|કોમેન્ટ)\\s*[:：]\\s*(.+)$")
                        .matcher(text.trim());
        if (note.matches()) return new RiffIntent("comment", note.group(1).trim());
        if (p.matches("open (dialer|phone)|dial|call|dialer kholo"))
            return new RiffIntent("dial", "");
        if (p.matches("(call|dial) \\+?[\\d ()-]{6,22}"))
            return new RiffIntent("dial", p.replaceAll("[^+0-9]", ""));
        if (p.matches(
                "open (gallery|photos app)|gallery (khol|kholo|open karo)|गैलरी खोलो|ગેલેરી ખોલો"))
            return new RiffIntent("gallery", "");
        Matcher m =
                Pattern.compile(
                                "(?isu)^(?:(?:send|share)(?: this| a| the)?(?: message| text)?"
                                    + " (?:to |on |via )?whats ?app|whats ?app(?: pe| par| mein|"
                                    + " mai)?(?: message| msg)?(?: bhejo| send karo| bhej do|"
                                    + " karo)?|વોટ્સએપ પર મોકલો|व्हाट्सएप पर"
                                    + " भेजो)\\s*[:：]\\s*(.+)$")
                        .matcher(text.trim());
        if (m.matches()) return new RiffIntent("whatsapp", m.group(1).trim());
        m =
                Pattern.compile("(?isu)^(?:send|share) (.+?) (?:on|to|via) whats ?app$")
                        .matcher(text.trim());
        if (m.matches()
                && !m.group(1)
                        .matches(
                                "(?i)this|this (post|reel|video|photo|image|link)|it|a message|a"
                                    + " text|message"))
            return new RiffIntent("whatsapp", m.group(1));
        if (p.matches("(search youtube( for)?|youtube search|youtube (pe|par) search( karo)?) .+"))
            return new RiffIntent(
                    "search_youtube",
                    p.replaceFirst(
                            "^(search youtube( for)?|youtube search|youtube (pe|par) search("
                                + " karo)?) ",
                            ""));
        if (p.matches("add to (cart|bag)|cart (me|mein|mai) add karo"))
            return new RiffIntent("cart", "");
        if (p.matches("(go to|open|show) (my )?profile|meri profile kholo"))
            return new RiffIntent("profile", "");
        return null;
    }

    static int steps(String command) {
        Matcher m = Pattern.compile("\\d+").matcher(command);
        return m.find() ? Math.max(1, Math.min(12, Integer.parseInt(m.group()))) : 40;
    }

    static boolean up(String command) {
        return command.contains(" up ") || command.contains("top");
    }
}
