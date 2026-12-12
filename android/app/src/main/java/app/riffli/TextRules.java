package app.riffli;

import java.util.*;
import java.util.regex.*;

/** Lightweight script hints for mixed-language text. Unknown languages stay in Auto. */
final class TextRules {
    private static final Pattern MONEY =
            Pattern.compile(
                    "(?:₹|[$€£]|\\b(?:INR|USD|EUR|Rs\\.?))\\s*[0-9][0-9,.]*(?:\\s*(?:/\\s*(?:mo\\.?|month|yr|week)|per"
                        + " (?:month|year)))?",
                    Pattern.CASE_INSENSITIVE);

    static String lang(String language, String source) {
        if (!language.equalsIgnoreCase("Auto")) return language;
        String s = source.toLowerCase(Locale.ROOT);
        int last = s.lastIndexOf("last_incoming_message:");
        if (last >= 0) s = s.substring(last);
        if (Pattern.compile("[\\u0a80-\\u0aff]").matcher(s).find())
            return "Gujarati in Gujarati script";
        if (Pattern.compile("[\\u0900-\\u097f]").matcher(s).find())
            return "the user's language in Devanagari";
        if (Pattern.compile("\\b(che|chhe|shu|tame|tari|kem|kyare|karvu|mane|karo cho)\\b")
                .matcher(s)
                .find()) return "Roman Gujarati";
        if (Pattern.compile(
                        "\\b(kaise|kaisa|kya|karna|karo|milna|hai|hain|kitne|kal|batao|nahi|mujhe|yaar|karu|kaunsi|konsi|samjhao)\\b")
                .matcher(s)
                .find()) return "conversational Hinglish (Hindi written with English letters)";
        return "the same language and alphabet as the original message";
    }

    /** Curated, labelled fallback for common short messages. Never guess a time or price. */
    static String[] quickReplies(String source, String language) {
        String message = source.trim();
        if (message.contains("LAST_TURN: ME")
                || message.contains("\nME:") && !message.contains("LAST_INCOMING_MESSAGE:"))
            return null;
        int i = message.lastIndexOf("LAST_INCOMING_MESSAGE:");
        if (i >= 0) message = message.substring(i + 22);
        else if (message.contains("THEM:"))
            message = message.substring(message.lastIndexOf("THEM:") + 5);
        if (message.length() > 230 || message.contains("\n")) return null;
        String p = RiffIntent.clean(message).replaceAll("[?!।.]+$", "");
        String choice = lang(language, message).toLowerCase(Locale.ROOT);
        boolean hinglish = choice.contains("hinglish");
        boolean hindi = choice.equals("hindi") || choice.contains("devanagari");
        boolean gujarati = choice.contains("gujarati") && !choice.contains("roman");
        boolean romanGu = choice.contains("roman gujarati");
        if (!(hinglish
                || hindi
                || gujarati
                || romanGu
                || choice.equals("english")
                || choice.startsWith("the same"))) return null;
        if (p.matches(
                        ".*(what time|when (can|shall|should|do) we|kitne baje|kab mil|ketla"
                            + " vage|કેટલા વાગ|ક્યારે મળી|कितने बजे|कब मिल).*")
                && p.matches(".*(meet|mil|call|free|available|मिल|મળ|ફ્રી|कॉल|કૉલ).*")) {
            if (hinglish)
                return new String[] {
                    "Tumhe kaunsa time suit karega?",
                    "Do time options bhej do, main apna schedule check kar lu?",
                    "Subah ya shaam, kya better rahega?"
                };
            if (hindi)
                return new String[] {
                    "तुम्हें कौन सा समय ठीक लगेगा?",
                    "दो समय बता दो, मैं अपना शेड्यूल देख लूँ।",
                    "सुबह या शाम में से क्या बेहतर रहेगा?"
                };
            if (gujarati)
                return new String[] {
                    "તમને કયો સમય ફાવશે?",
                    "બે સમય જણાવશો? હું મારું શેડ્યૂલ જોઈ લઉં.",
                    "સવારે કે સાંજે મળવું છે?"
                };
            if (romanGu)
                return new String[] {
                    "Tamne kayo samay favshe?",
                    "Be time kaho, hu maru schedule joi lau.",
                    "Savare ke sanje maliye?"
                };
            return new String[] {
                "What time works best for you?",
                "Could you send two options so I can check my calendar?",
                "Would morning or evening be easier?"
            };
        }
        if (p.matches(".*\\b(quote|quotation|price|estimate|cost|budget|pricing)\\b.*")
                && p.matches(
                        ".*\\b(website|landing page|web design|app"
                            + " design|development|project)\\b.*")) {
            if (hinglish)
                return new String[] {
                    "Kaunse features chahiye? Usse estimate clear rahega.",
                    "Koi reference aur deadline share kar sakte ho?",
                    "Design chahiye ya development bhi?"
                };
            if (hindi || gujarati || romanGu) return null;
            return new String[] {
                "Sure, what features do you need included in the quote?",
                "Could you share a reference and your target launch date so I can estimate the"
                    + " work?",
                "Do you need design only or development too?"
            };
        }
        if (p.matches(
                "hi+|hello|hey+|hii+|namaste|नमस्ते|હેલો|કેમ છો|kem cho|kaise ho|how are you")) {
            if (hinglish)
                return new String[] {
                    "Hey, kaise ho?", "Haan bolo, kya chal raha hai?", "Hi! Sab theek?"
                };
            if (hindi)
                return new String[] {
                    "नमस्ते, कैसे हैं आप?", "हाय! क्या हाल है?", "बताइए, सब ठीक है?"
                };
            if (gujarati)
                return new String[] {"કેમ છો?", "બોલો, શું ચાલે છે?", "હેલો! બધું બરાબર ને?"};
            if (romanGu)
                return new String[] {
                    "Kem cho?", "Bolo, shu chale chhe?", "Hello! Badhu barabar ne?"
                };
            return new String[] {
                "Hey, how's it going?", "Hi! What's on your mind?", "Hello, how's your day been?"
            };
        }
        return null;
    }

    /** Return original lines, with payment periods and delivery qualifiers intact. */
    static String highlights(String text) {
        Set<String> lines = new LinkedHashSet<>();
        String[] chunks = text.split("\\n+|\\s+[·|]\\s+|(?<=[.!?])\\s+(?=[\\p{Lu}])");
        for (int pass = 0; pass <= 1 && lines.size() < 5; pass++)
            for (String chunk : chunks) {
                String v = chunk.trim().replaceFirst("^(ME|THEM|UNKNOWN):\\s*", "");
                if (v.length() < 4
                        || v.matches("^(VISIBLE_|LAST_|RECENT_CONTEXT|SCREEN_CONTENT).*")
                        || lines.contains(v)) continue;
                if (pass == 0
                        && !lines.isEmpty()
                        && !MONEY.matcher(v).find()
                        && !v.matches(
                                "(?i).*(mrp|cost emi|delivery|delivers|arrives|free"
                                    + " shipping|cashback|deadline|inclusive of).*"))
                    continue;
                lines.add(v.length() > 235 ? RiffIntent.cut(v, 235) + "…" : v);
                if (lines.size() >= 5) break;
            }
        return lines.isEmpty() ? "" : "• " + String.join("\n• ", lines);
    }

    /** Keep monetary evidence available verbatim if a summary drops a price. */
    static String includePrices(String original, String answer, String request) {
        if (!request.toLowerCase(Locale.ROOT)
                .matches(
                        "(?s).*(summar|price|mrp|emi\\b|cost|कीमत|સારાંશ|ભાવ|सारांश|kitne|kimat|daam).*"))
            return answer;
        Matcher m = MONEY.matcher(original);
        Set<String> missing = new LinkedHashSet<>();
        String compact = answer.replaceAll("[,\\s]", "");
        while (m.find() && missing.size() < 4) {
            String found = m.group().trim();
            if (!compact.contains(found.replaceAll("[,\\s]", ""))) missing.add(found);
        }
        return missing.isEmpty() ? answer : answer + "\n\n" + String.join("  ·  ", missing);
    }
}
