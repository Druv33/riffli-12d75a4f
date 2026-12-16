package app.riffli;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finite, user-specified sequences. Never accept a plan from a page, assistant or model. */
final class TaskPlan {
    static final String BLINKIT = "com.grofers.customerapp";
    final String app, query, preference;
    final boolean cart;

    private TaskPlan(String app, String query, boolean add, String pref) {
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
                                        + " )?(blinkit|amazon|flipkart|youtube|instagram|spotify|linkedin|zepto|gmail|whatsapp|pinterest)"
                                        + " (?:and |then |aur )?(.+)$")
                            .matcher(s);
            Matcher end =
                    Pattern.compile(
                                    "^((?:search|find|look for) .+?) (?:on|in)"
                                        + " (blinkit|amazon|flipkart|youtube|instagram|spotify|linkedin|zepto|gmail|whatsapp|pinterest)("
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
                        .replaceFirst("^(?:for |a |an |the )", "")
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
