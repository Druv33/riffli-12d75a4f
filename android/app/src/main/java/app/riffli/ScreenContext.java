package app.riffli;

import java.util.Locale;

/** No guesses from a package name alone. Keep copy-only comments apart from insertable DMs. */
final class ScreenContext {
    static boolean feed(String pkg, String labels) {
        if (!pkg.matches(
                ".*(instagram|facebook|youtube|tiktok|musically|pinterest|twitter|linkedin|reddit|threads).*"))
            return false;
        String t = labels.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (t.matches(
                ".*(direct inbox|send a message|unsend message|sent a message|message"
                        + " requests|typing…|last seen|active now|vanish mode).*")) return false;
        boolean reel =
                t.matches(
                        ".*\\b(reels?|shorts?|for you|repost|short video|your"
                            + " story|sponsored|explore|original audio)\\b.*");
        boolean controls =
                t.matches(
                        ".*\\b(comments?|share|likes?|follow|following|repost|subscribe|send"
                                + " post|save post|remix|caption|views|more)\\b.*");
        return t.contains("suggested for you")
                || t.contains("you've seen the latest posts")
                || t.contains("view all comments")
                || t.contains("add a comment")
                || t.contains("original audio")
                || (reel && controls)
                || (t.contains("follow")
                        && (t.contains("comment") || t.contains("share") || t.contains("like")));
    }

    static final String GMAIL = "com.google.android.gm";

    static boolean mailSubject(String label) {
        return label.matches("(?isu).*(?:\\bsubject\\b|:id/subject_|विषय|વિષય|asunto|objet|betreff|موضوع).*");
    }

    static boolean mailBody(String label) {
        return !mailSubject(label) && !label.matches("(?isu).*(?:recipient|address|:id/(?:to|cc|bcc)(?:\\b|_)|\\bto\\b|\\bcc\\b|\\bbcc\\b|search).*")
                && label.matches("(?isu).*(?:composearea|compose_area|:id/body|mail_body|message_body|body_wrapper|body_editor|compose email|compose mail|email body|reply body|write (?:an )?email|write a reply|ईमेल लिखें|ઇમેઇલ લખો|redactar correo|rédiger un e-mail).*");
    }

    static boolean mailThread(String labels) {
        return labels.length() > 35 && labels.matches("(?isu).*(?:\\breply\\b|\\bforward\\b|जवाब दें|ફૉરવર્ડ|જવાબ આપો|responder|répondre|antworten).*");
    }

    static String forReply(
            boolean home, String pkg, String labels, String chat, String instruction) {
        if (!home
                && chat.startsWith("VISIBLE_CHAT_ONLY")
                && chat.contains("\nLAST_INCOMING_MESSAGE: ")) return "chat";
        if (!home && feed(pkg, labels)) return "post";
        return instruction.trim().isEmpty() ? "empty" : "draft";
    }
}
