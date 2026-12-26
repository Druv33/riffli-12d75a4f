package app.riffli;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finite, user-specified sequences. Never accept a plan from a page, assistant or model. */
final class TaskPlan {
    static final String BLINKIT = "com.grofers.customerapp";
    final String app, query, preference;
    final boolean cart;

    enum Goal {
        SEARCH,
        OPEN_POST,
        DRAFT
    }

    final Goal goal;
    static final String IG = "com.instagram.android", WA = "com.whatsapp";

    private TaskPlan(String app, String query, boolean add, String pref) {
        this(app, query, add, pref, Goal.SEARCH);
    }

    private TaskPlan(String app, String query, boolean add, String pref, Goal goal) {
        this.goal = goal;
        this.app = app;
        this.query = query;
        cart = add;
        preference = pref;
    }

    private static final Pattern ADD =
            Pattern.compile(
                    "(?:^| )(?:(?:and|then|aur|phir) )*(?:(?:usko|ise|isko|it|उसे) )?(?:add(?: it|"
                        + " this| one)? to (?:my |the )?cart|(?:cart|basket) (?:me|mai|mein)"
                        + " (?:add|daal)|कार्ट में (?:ऐड|जोड़))(?: (?:karo|kar do|do|दो|करो))?(?:"
                        + " |$)");
    private static final Pattern START =
            Pattern.compile(
                    "^(?:open|launch|start|kholo|खोलो) ([\\p{L}\\p{M}0-9 .&+_-]{1,38}?)"
                            + " (?:(?:and|then|aur|phir|waha|wahan|usme|और|फिर) )+(.*)$");
    private static final Pattern HINGLISH =
            Pattern.compile(
                    "^([\\p{L}\\p{M}0-9 .&+_-]{1,38}?) (?:open karo|open kar do|kholo|khol"
                            + " kar|kholke|खोलो|खोलकर|pe|par|mein|mai|में)"
                            + " (?:(?:and|then|aur|phir|waha|wahan|usme|और|फिर) )*(.+)$");
    private static final Pattern SEARCH =
            Pattern.compile("^(?:search|find|look for|dhundo|सर्च|खोजो)(?: for)? (.+)$");
    private static final Pattern REVERSE =
            Pattern.compile(
                    "^(.+?) (?:search|dhundo|find|सर्च|खोजो)(?: karo| kar do| करना| करो| karna|"
                            + " karke)?$");

    private static final String JOIN = "(?:and |then |aur |phir |और |फिर )*";
    private static final String OPEN = "(?:(?:open|launch|start|kholo|खोलो) )?";
    private static final String AT = " (?:(?:kholo|open karo|pe|par|mein|mai|में|खोलो) )?" + JOIN;
    private static final String FIND = "(?:search|find|dhundo|खोजो|सर्च)(?: for| karo| करो)? ";
    private static final Pattern POST =
            Pattern.compile(
                    "^"
                            + OPEN
                            + "(?:instagram|insta|इंस्टाग्राम)"
                            + AT
                            + "(.{1,110}?) "
                            + JOIN
                            + "(?:(?:open|show|खोलो) (?:the )?)?(?:top|first|pehli|पहली)"
                            + " (?:post|पोस्ट)(?: kholo| open karo| खोलो)?$");
    private static final Pattern DRAFT =
            Pattern.compile(
                    "^"
                            + OPEN
                            + "(?:whatsapp|whats app|व्हाट्सएप)"
                            + AT
                            + "(.{1,110}?) "
                            + JOIN
                            + "(?:draft (?:a |the )?reply|reply draft(?: karo| kar do)?|रिप्लाई"
                            + " ड्राफ्ट करो)$");

    static boolean safeLabel(String label) {
        if (label == null || !label.matches("[\\p{L}\\p{M}0-9 @._-]{1,65}")) return false;
        String t = label.toLowerCase(Locale.ROOT).replace('_', ' ');
        return !t.matches(
                        ".*(?:password|secret|passcode|verification|otp|security"
                            + " code|cvv|bank|pay|purchase|buy|subscribe|checkout|cart|send|post"
                            + " button|publish|upload|withdraw|submit|delete|remove|approve|confirm|agree|allow|grant|log"
                            + " in|sign in|install|unlock|transfer|place"
                            + " order|continue|reject|block|report|unfollow|donate|accept|decline|authorize|archive|backup|reset|permission|trash|uninstall|restore|share|भेज|भुगतान|हटाएं|મોકલ|ચૂકવ).*")
                && !t.matches(
                        ".*\\b(?:pin|buy|like|follow|call|post|order|done|ok|yes|no|next|cancel|connect|join|subscribe|apply|download|erase|reset)\\b.*");
    }

    private static TaskPlan extended(String s) {
        Matcher m = POST.matcher(s);
        boolean media = m.matches();
        if (!media) m = DRAFT.matcher(s);
        if (!m.matches()) return null;
        String part = m.group(1).trim();
        if (media
                && !s.matches(
                        ".*(?:open (?:the )?(?:top|first|pehli)|show (?:the )?(?:top|first)|post"
                            + " (?:kholo|open karo)|पोस्ट खोलो).*"))
            return null;
        boolean search =
                part.matches("^" + FIND + ".+")
                        || part.matches(".+ (?:search|dhundo|सर्च|खोजो)(?: karo| करो)?");
        if (!media)
            part =
                    part.replaceFirst(
                            "(?: (?:ka|ki|की|का))? (?:chat|चैट)(?: (?:khol ke|khol kar|kholo|open"
                                + " karo|खोलो|खोलकर))?$",
                            "");
        if (media && !search) return null;
        String q =
                part.replaceFirst("^" + FIND, "")
                        .replaceFirst(" (?:search|dhundo|सर्च|खोजो)(?: karo| करो)?$", "")
                        .trim();
        if (!safeLabel(q)
                || q.matches(
                        ".*\\b(?:and|then|aur|phir|never|not|don"
                            + " t|open|kholo|search|draft|chat|no)\\b.*"))
            return null;
        return new TaskPlan(
                media ? "instagram" : "whatsapp",
                q,
                false,
                "",
                media ? Goal.OPEN_POST : Goal.DRAFT);
    }

    static boolean successfulLocal(String result) {
        if (result == null || result.isEmpty()) return false;
        return result.matches(
                "(?s)^(?:[+-]?[0-9]+(?:\\.[0-9]+)?$|(?:Opened |Submitted |Entered |Found |Requested"
                    + " |Tapped |Clicked |Launch requested|Volume |Swiped |Swipe delivered.|Long pressed |Dragged |Counting from |Auto-scroll · |Draft"
                    + " inserted|Screenshot saved|Done\\.|Selected the video tab|Asked Clock |Alarm"
                    + " set |Home requested|Back requested|Recent apps requested|Browser"
                    + " requested|Audio muted|Audio unmuted|Playback control sent|Spotify request"
                    + " sent|YouTube search requested|Played |Moved |Saved shortcut|Learned"
                    + " |Removed shortcut|No job search field here\\. Requested ).*)");
    }

    static TaskPlan review(String lastQuery) {
        if (lastQuery == null || lastQuery.isEmpty() || lastQuery.length() > 140) return null;
        return new TaskPlan("blinkit", lastQuery, true, "");
    }

    static TaskPlan parse(String raw) {
        if (raw == null || raw.length() > 380) return null;
        String s =
                raw.toLowerCase(Locale.ROOT)
                        .replaceAll("[,;，।!?]", " ")
                        .replaceAll("\\s+", " ")
                        .trim()
                        .replaceAll("[.]$", "")
                        .replaceAll("\\bblink it\\b|ब्लिंकिट", "blinkit");
        // Normalize a named Blinkit item into the existing search and explicit review flow.
        Matcher cartCommand = Pattern.compile("^(?:open )?blinkit (?:me |mai |mein |par |pe |में )?(?:add )?(.{2,90}?) (?:ko )?(?:to (?:my |the )?cart|cart (?:mein|me|mai) (?:add|daal)(?: karo| kar do)?|कार्ट में (?:ऐड करो|जोड़ो))$").matcher(s);
        Matcher cartEnd = Pattern.compile("^add (.{2,90}?) to (?:my |the )?cart (?:on|in) blinkit$").matcher(s);
        if(cartEnd.matches()) cartCommand=cartEnd;
        if(cartCommand.matches() && !s.matches(".*(?:search|find|dhundo|खोजो|सर्च).*")) {
            String item=cartCommand.group(1).trim();
            if(item.matches(".*(?:\\b(?:pay|checkout|buy|order|don't|not|never|mat|and|aur|then)\\b|https?://|नहीं|मत).*")) return null;
            s="open blinkit and search for "+item+" and add it to cart";
        }
        TaskPlan extra = extended(s);
        if (extra != null) return extra;
        if (s.matches(
                ".*(?:draft (?:a )?reply|reply draft|first post|top post|pehli post|पहली"
                    + " पोस्ट|रिप्लाई ड्राफ्ट).*"))
            return null;
        if (!s.matches(".*(?:search|find |dhundo|look for|खोजो|सर्च).*")
                || s.matches(
                        "^(?:why|how|do not|don't|what|write|explain|can i|tell me|describe|type)"
                                + " .*")) return null;
        String app = "", rest;
        Matcher m = START.matcher(s);
        if (!m.matches() || m.group(1).matches(".*(?:search|find|look for|dhundo|सर्च|खोजो).*"))
            m = HINGLISH.matcher(s);
        if (m.matches()) {
            app = m.group(1).replaceFirst("^(open|launch) ", "").replaceFirst(" app$", "").trim();
            rest = m.group(2);
        } else {
            Matcher simple =
                    Pattern.compile(
                                    "^(?:open"
                                        + " )?(blinkit|amazon|flipkart|youtube|instagram|spotify|linkedin|zepto|gmail|whatsapp|pinterest|chrome|google|play store|maps|swiggy|zomato|myntra|nykaa|meesho|snapchat|telegram|facebook|reddit|twitter)"
                                        + " (?:and |then |aur |waha |wahan |usme )?(.+)$")
                            .matcher(s);
            Matcher end =
                    Pattern.compile(
                                    "^((?:search|find|look for) .+?) (?:on|in)"
                                        + " (blinkit|amazon|flipkart|youtube|instagram|spotify|linkedin|zepto|gmail|whatsapp|pinterest|chrome|google|play store|maps|swiggy|zomato|myntra|nykaa|meesho|snapchat|telegram|facebook|reddit|twitter)("
                                        + " .*)?$")
                            .matcher(s);
            if (simple.matches()) {
                app = simple.group(1);
                rest = simple.group(2);
            } else if (end.matches()) {
                app = end.group(2);
                rest = end.group(1) + (end.group(3) == null ? "" : end.group(3));
            } else if (ADD.matcher(s).find()) {
                rest = s;
            } else return null;
        }
        boolean add = false;
        String pref = "";
        Matcher a = ADD.matcher(rest);
        if (a.find()) {
            add = app.isEmpty() || app.equals("blinkit");
            String tail = rest.substring(a.end());
            if (tail.contains("cash") || tail.contains("cod") || tail.contains("कैश"))
                pref = "Cash on delivery";
            if (tail.contains("online") || tail.contains("upi"))
                pref = pref.isEmpty() ? "Online payment" : "";
            rest = rest.substring(0, a.start()).trim();
        }
        Matcher search = SEARCH.matcher(rest);
        if (!search.matches()) search = REVERSE.matcher(rest);
        if (!search.matches()) return null;
        String query =
                search.group(1)
                        .replaceFirst("^(?:for |a |an |the |karo |करो )", "")
                        .replaceFirst(" (?:karo|kar do|करो)$", "")
                        .trim()
                        .replace("waterbottle", "water bottle");
        if (query.length() < 2
                || query.length() > 140
                || query.matches(
                        ".*(?:https?://|\\b(?:checkout|pay|place order|otp|password|card"
                                + " number|cvv|send|buy now|upi pin|do not|don't|never)\\b).*"))
            return null;
        return new TaskPlan(app, query, add, pref);
    }

    static boolean matchesProduct(String query, String label) {
        String s = " " + normal(label) + " ";
        if (!label.matches("(?is).*(?:₹|rs\\.?|inr)\\s*\\d[\\d,.]*.*")
                || s.matches(
                        ".* (?:unavailable|sold out|out of"
                                + " stock|proceed|checkout|subscribe|pay|order now|buy"
                                + " now|payment|delivery address|place order) .*")) return false;
        int hits = 0;
        for (String token : normal(query).split(" ")) {
            if (token.isEmpty()) continue;
            if (!s.contains(" " + token + " ")) return false;
            hits++;
        }
        return hits > 0;
    }

    private static String normal(String s) {
        return s.toLowerCase(Locale.ROOT)
                .replace("waterbottle", "water bottle")
                .replaceAll("(\\d)(ml|kg|g|l|litres?|liters?)\\b", "$1 $2")
                .replaceAll("\\b(?:litres?|liters?)\\b", "l")
                .replaceAll("[^\\p{L}\\p{M}0-9.]+", " ")
                .trim();
    }
}
