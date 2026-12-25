package app.riffli;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.regex.*;

/** The caller passes only typed or spoken instructions. Never route text scraped from an app. */
final class Commands {
    enum Kind {
        ASK,
        PLAN,
        CART_REVIEW,
        HELP,
        SCREENSHOT,
        GUIDE,
        NAVIGATE,
        SHORTCUT,
        FIRST,
        MOVE,
        PRIVATE,
        REELS,
        SHORTS,
        NEXT,
        PREV,
        LEFT,
        RIGHT,
        BACK,
        HOME,
        RECENTS,
        START_COUNT,
        STOP_COUNT,
        START_STEPS,
        STOP_STEPS,
        START_TRACKER,
        STOP_TRACKER,
        AUTO,
        STOP,
        SEARCH,
        JOBS,
        WEB,
        OPEN,
        MUSIC,
        VIDEO,
        PAUSE,
        RESUME,
        UNMUTE,
        MUTE,
        SKIP_FWD,
        SKIP_BACK,
        AUTO_LEFT,
        AUTO_RIGHT,
        VOL_UP,
        VOL_DOWN,
        TAP,
        LONG_PRESS,
        DRAG,
        NOTE,
        MATH,
        TYPE,
        TIMER,
        ALARM,
        CALENDAR,
        SETTINGS,
        CALL,
        MAPS,
        VOICE_ON,
        VOICE_OFF,
        REPLY,
        CLEAR
    }

    final Kind kind;
    final String arg;

    private Commands(Kind k, String a) {
        kind = k;
        arg = a.trim();
    }

    private static Commands cmd(Kind k) {
        return new Commands(k, "");
    }

    static Commands parse(String raw) {
        String input =
                raw.trim()
                        .replaceFirst("(?i)^(?:please|hey riff|like|just|now|ok|okay)[, ]+", "")
                        .replaceAll("\\s+", " ");
        String q = input.toLowerCase(Locale.ROOT).replaceAll("[.!।]+$", "").trim();
        if (q.matches(".*\\b(and|then|aur|fir|phir|uske baad)\\b.*\\b(click|tap|open|play|photo|photos|image|images|pic|pics|video|send|comment|like|scroll|select|download|save|share|first|second|post|reply|type|search)\\b.*")) {
            return new Commands(Kind.ASK, input);
        }
        if (q.matches("(scroll very fast|super fast scroll|turbo scroll|bahut tez scroll)")) {
            return new Commands(Kind.AUTO, "1");
        }
        if (q.matches("(scroll fast|fast scroll|scroll faster|auto scroll fast|jaldi scroll|tez scroll|fast swipe)")) {
            return new Commands(Kind.AUTO, "2");
        }
        Commands browser = browserCommand(input.replaceFirst("[.!।]+$", "").trim());
        if (browser != null) return browser;
        // Keep free-form questions/drafts unchanged. Normalise only named navigation requests.
        if (q.matches(
                "(?:जीमेल|જીમેલ|gmail|जेमिनी|जैमिनी|व्हाट्सएप|व्हाट्सऐप|इंस्टाग्राम|यूट्यूब|જેમિની|ઇન્સ્ટાગ્રામ|યુટ્યુબ|વોટ્સએપ|gemini|instagram|whatsapp|youtube)"
                    + " (?:खोलो|ओपन करो|ખોલો|ઓપન કરો)")) {
            String name = q.substring(0, q.indexOf(' '));
            q =
                    "open "
                            + switch (name) {
                                case "जीमेल", "જીમેલ" -> "gmail";
                                case "जेमिनी", "जैमिनी", "જેમિની" -> "gemini";
                                case "व्हाट्सएप", "व्हाट्सऐप", "વોટ્સએપ" -> "whatsapp";
                                case "इंस्टाग्राम", "ઇન્સ્ટાગ્રામ" -> "instagram";
                                case "यूट्यूब", "યુટ્યુબ" -> "youtube";
                                default -> name;
                            };
        }
        if (q.matches(
                "રીલ્સ? ખોલો|ઇન્સ્ટાગ્રામ રીલ્સ ખોલો|इंस्टाग्राम रील्स खोलो|insta reels kholo"))
            return cmd(Kind.REELS);
        if (q.matches("(મારી )?રીલ્સ ગણો|मेरी रील्स गिनो|meri reels gino"))
            return cmd(Kind.START_COUNT);
        if (q.matches("સાંભળવાનું બંધ કરો|आवाज़ बंद करो|सुनना बंद करो")) return cmd(Kind.VOICE_OFF);
        if (q.matches("અટકો|રોકો|રોકાઈ જાઓ|કામ બંધ કરો")) return cmd(Kind.STOP);
        if (q.matches("જવાબ લખો|જવાબ આપો|जवाब लिखो|जवाब दो|रिप्लाई दो")) return cmd(Kind.REPLY);
        if (q.matches(
                "(take |save |capture )?(a |this )?(screenshot|screen shot)( lo| le lo| le| save"
                        + " karo)?|स्क्रीनशॉट लो")) return cmd(Kind.SCREENSHOT);
        if (q.matches(
                "(show me where|where is|locate button|highlight|point to|show button|दिखाओ)"
                    + " .{2,55}"))
            return new Commands(
                    Kind.GUIDE,
                    q.replaceFirst(
                                    "^(show me where|where is|locate button|highlight|point to|show"
                                        + " button|दिखाओ) (the )?",
                                    "")
                            .replaceFirst("( button)?( is)?[?]?$", ""));
        if (q.matches(
                "(?:add(?: it| this| one)? to (?:my |the )?cart|review (?:these )?items|(?:isko"
                    + " |usko )?(?:cart (?:me|mai|mein) add|add to cart) (?:karo|kar do)|कार्ट में"
                    + " जोड़ो)")) return cmd(Kind.CART_REVIEW);
        if (Shortcuts.parse(q) != null) return new Commands(Kind.SHORTCUT, q);
        if (q.matches(
                "(?:tap|select tab|click|press) (?:the"
                    + " )?(?:search|jobs|explore|reels|shorts|library|filters|saved|photos|albums|profile|home|videos|subscriptions)(?:"
                    + " tab| button)?"))
            return new Commands(
                    Kind.NAVIGATE,
                    q.replaceFirst("^(?:tap|select tab|click|press) (?:the )?", "")
                            .replaceFirst(" (tab|button)$", ""));
        if (q.matches(
                "show commands|what can you do[?]?|help|command list|how to use riff|commands"
                        + " dikhao")) return cmd(Kind.HELP);
        if (TaskPlan.parse(q) != null
                && !q.matches(".*\\b(play|reel|reels|short|shorts|comment|like|share|analyze|analyse|make|write|create|banao|likho|send|bhejo|filter|apply|swipe|edit)\\b.*"))
            return new Commands(Kind.PLAN, q);
        if (q.matches(
                ".*(?:draft (?:a )?reply|reply draft|first post|top post|pehli post|पहली"
                    + " पोस्ट|रिप्लाई ड्राफ्ट).*"))
            return new Commands(Kind.ASK, raw);
        if (q.startsWith("long press ")
                || q.startsWith("press and hold ")
                || q.startsWith("long-press ")) {
            String name = q.replaceFirst("^(long press|long-press|press and hold) (?:the )?", "");
            return TaskPlan.safeLabel(name)
                    ? new Commands(Kind.LONG_PRESS, name)
                    : new Commands(Kind.ASK, raw);
        }
        if (q.startsWith("drag ")) {
            String[] pair = q.substring(5).split(" to ", -1);
            return pair.length == 2
                            && !pair[0].equals(pair[1])
                            && TaskPlan.safeLabel(pair[0])
                            && TaskPlan.safeLabel(pair[1])
                    ? new Commands(Kind.DRAG, q.substring(5))
                    : new Commands(Kind.ASK, raw);
        }
        if (q.matches(
                "(?:ब्लिंकिट|blink it|blinkit) (?:खोलो|ओपन करो|open karo|khol do|kholo)|open blink"
                        + " it")) return new Commands(Kind.OPEN, "blinkit");
        if (q.matches("voice on|enable voice|start listening|resume voice"))
            return cmd(Kind.VOICE_ON);
        if (q.matches("stop listening|mute voice|disable voice|voice off|mic (?:off|band(?: karo)?)|stop mic|सुनना बंद करो|माइक बंद करो|માઇક બંધ કરો"))
            return cmd(Kind.VOICE_OFF);
        if (q.matches(
                "stop( everything| scrolling| scroll| auto scroll| now| task)?|cancel( task)?|bas karo|band karo|ruk(o| jao)?|बस|रुको|बंद"
                        + " करो|બંધ કરો")) return cmd(Kind.STOP);
        if (q.matches("clear (chat|context|history)|new chat|forget this chat"))
            return cmd(Kind.CLEAR);
        if (q.matches(
                "stop (the )?(time tracker|stopwatch|tracker)|tracker (off|band karo)"))
            return cmd(Kind.STOP_TRACKER);
        if (q.matches(
                "(start )?(time tracker|stopwatch|track(ing)? (my )?time)|time track karo"))
            return cmd(Kind.START_TRACKER);
        if (q.matches(
                "stop (the )?(step(s)?( counter)?|counting steps?)|step(s)? counter (off|band karo)"))
            return cmd(Kind.STOP_STEPS);
        if (q.matches(
                "(start )?count(ing)? (the |my |mere )?steps?|(start )?step(s)? counter|(mere )?steps? (gino|count karo)|कदम (गिनो|काउंट करो)"))
            return cmd(Kind.START_STEPS);
        if (q.matches(
                "stop (the )?(counter|counting( (my )?(reels?|shorts?))?)|counter (off|band karo)"))
            return cmd(Kind.STOP_COUNT);
        if (q.matches(
                "(start )?count(ing)? (the |my |meri )?(reels?|shorts?|videos?)|start (reel"
                        + " |shorts? )?counter|(meri )?(reels?|shorts?) (gino|count karo)|रील(्स)?"
                        + " (गिनो|काउंट करो)")) return cmd(Kind.START_COUNT);
        if (!q.matches("^(what|why|how|explain|can i|is it) .*")
                && q.matches(
                        "(?s).*(incognito|private (tab|mode|window)|in"
                                + " private|इन्कॉग्निटो|इनकॉग्निटो).*")
                && q.matches(".*(open|kholo|khol do|link|https?://|खोल).*"))
            return new Commands(Kind.PRIVATE, raw);
        if (q.matches(
                "(play |make |do )?(the |my )?(first move|opening move|chess|chess move)( for"
                        + " me)?|chess (khelo|khel do)|पहली चाल चलो")) return cmd(Kind.FIRST);
        Matcher m =
                Pattern.compile(
                                "(?:(?:move|play|chess|pawn) )?([a-h][1-8])(?: ?(?:to|se|[-–])?"
                                        + " ?)([a-h][1-8])")
                        .matcher(q);
        if (m.matches()) return new Commands(Kind.MOVE, m.group(1) + m.group(2));
        Matcher timer =
                Pattern.compile(
                                "(\\d{1,3})\\s*(minutes?|mins?|min|seconds?|secs?|sec|hours?|hrs?|hr|मिनट|सेकंड|घंटा)")
                        .matcher(q);
        Matcher alarm =
                Pattern.compile(
                                ".*?\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.|baje)\\b.*")
                        .matcher(q);
        boolean isAlarmIntent =
                q.contains("alarm")
                        || q.contains("wake me")
                        || (q.contains("clock") && (q.contains("set") || q.contains("lagao") || q.contains("time") || q.contains("kar")));
        if (isAlarmIntent
                && alarm.matches()
                && !q.matches("^(?:what|why|how|explain|can i).*")) {
            int hr = Integer.parseInt(alarm.group(1));
            int min = alarm.group(2) != null ? Integer.parseInt(alarm.group(2)) : 0;
            String ampm = alarm.group(3) != null ? alarm.group(3).replace(".", "") : "";
            if ("pm".equals(ampm) && hr < 12) hr += 12;
            else if ("am".equals(ampm) && hr == 12) hr = 0;
            if (hr >= 0 && hr <= 23 && min >= 0 && min <= 59)
                return new Commands(Kind.ALARM, hr + ":" + (min < 10 ? "0" + min : "" + min));
        }
        if (q.matches(
                        "(?:add|create|schedule|set)(?: a)? (?:calendar"
                            + " )?(?:event|meeting|reminder).*|.*calendar (?:me|mai|mein)"
                            + " (?:add|set).*")
                && !q.matches("^(?:what|why|how|explain).*"))
            return new Commands(
                    Kind.CALENDAR,
                    input.replaceFirst(
                                    "(?i)^(?:add|create|schedule|set)(?: a)? (?:calendar"
                                        + " )?(?:event|meeting|reminder)(?: for| called| titled)?"
                                        + " ?",
                                    "")
                            .trim());
        if (q.matches(
                "(?:open |show |turn on |toggle"
                    + " )?(?:wifi|wi-fi|bluetooth|battery|display|brightness|sound|volume|location|app|mobile"
                    + " data|hotspot|airplane)? ?settings(?: open karo| kholo)?"))
            return new Commands(Kind.SETTINGS, q);
        if (q.matches("(?:call|dial) [+]?[0-9][0-9 -]{4,16}"))
            return new Commands(
                    Kind.CALL, q.replaceFirst("^(?:call|dial) ", "").replaceAll("[^+0-9]", ""));
        if (q.contains("timer") && timer.find()) {
            String unit = timer.group(2);
            int mult = unit.matches("min.*|मिनट") ? 60 : (unit.matches("h.*|घंटा") ? 3600 : 1);
            int seconds = Integer.parseInt(timer.group(1)) * mult;
            if (seconds >= 1 && seconds <= 86400) return new Commands(Kind.TIMER, "" + seconds);
        }
        if (q.matches("(show on maps|maps|directions to|open maps for) .+"))
            return new Commands(
                    Kind.MAPS,
                    q.replaceFirst("^(show on maps|maps|directions to|open maps for) ", ""));
        if (q.matches(
                "(open |show |play |go to )?(instagram |insta |ig )?(reels?)( on instagram|"
                        + " (open|open (karo|kar do)|kholo))?|रील(्स)? खोलो"))
            return cmd(Kind.REELS);
        if (q.matches(
                "(open |show |play |go to )?(youtube |yt )?shorts( on youtube| kholo| open karo)?"))
            return cmd(Kind.SHORTS);
        if (q.matches(
                "(auto ?scroll|endless scroll|start scrolling|scroll endlessly)( every \\d{1,2}"
                        + " seconds?)?")) return new Commands(Kind.AUTO, q.replaceAll("\\D", ""));
        if (q.matches(".*\\b(skip 10|forward 10|10 ?sec(?:onds?)? (?:skip|forward|aage)|aage karo)\\b.*"))
            return cmd(Kind.SKIP_FWD);
        if (q.matches(".*\\b(back 10|rewind 10|10 ?sec(?:onds?)? (?:back|rewind|piche)|piche karo)\\b.*"))
            return cmd(Kind.SKIP_BACK);
        if (q.matches(
                "(?:thoda )?scroll(?: down| bottom| end| kar| karo| kar do)?|(?:thoda )?niche(?: scroll)?(?: kar| karo| jao)?|end tak"
                    + " scroll|swipe up|next(?: (?:reel|short|video|page))?|agla reel|स्क्रॉल(?: करो)?|अगली रील|નીચે જાઓ"))
            return cmd(Kind.NEXT);
        if (q.matches(
                "(?:thoda )?scroll(?: up| top)|(?:thoda )?(?:uper|upar)(?: scroll)?(?: kar| karo| jao)?|swipe down|previous(?:"
                    + " (?:reel|short|video|page))?|ऊपर जाओ|ઉપર જાઓ")) return cmd(Kind.PREV);
        if (q.matches(".*(jab tak|keep|auto|continuous|lagatar).*(left swipe|swipe left).*|.*(left swipe|swipe left).*(karte raho|karna|chalu).*"))
            return cmd(Kind.AUTO_LEFT);
        if (q.matches(".*(jab tak|keep|auto|continuous|lagatar).*(right swipe|swipe right).*|.*(right swipe|swipe right).*(karte raho|karna|chalu).*"))
            return cmd(Kind.AUTO_RIGHT);
        if (q.matches("(?:swipe left|left swipe)(?: (?:kar|karo|kar do|karna|करो|कर|करना))?|pass|nope|dislike|लेफ्ट स्वाइप(?: करो)?"))
            return cmd(Kind.LEFT);
        if (q.matches("(?:swipe right|right swipe)(?: (?:kar|karo|kar do|karna|करो|कर|करना))?|like this(?: profile)?|राइट स्वाइप(?: करो)?"))
            return cmd(Kind.RIGHT);
        if (q.matches("(go )?back|cancel( and close)?|close (this|it|dialog|popup)|wapas jao|पीछे जाओ")) return cmd(Kind.BACK);
        if (q.matches(
                "(go )?home|home screen|(?:close|band)(?: kar| karo| kar do)? [a-z0-9 ]+(?: ko)?|.+"
                    + " (?:close|band) (?:kar|karo|kar do)"))
            return cmd(Kind.HOME);
        if (q.matches(".*\\b(volume (up|high|max|full|increase|badha|badhao|tez)|increase volume|louder|awaz badhao|awaz tez)\\b.*"))
            return cmd(Kind.VOL_UP);
        if (q.matches(".*\\b(volume (down|low|min|decrease|kam)|decrease volume|quieter|awaz kam)\\b.*"))
            return cmd(Kind.VOL_DOWN);
        if (q.matches(".*\\b(unmute|sound on|volume on|awaz on|voice unmute)\\b.*"))
            return cmd(Kind.UNMUTE);
        if (q.matches(".*\\b(mute|sound off|awaz band)\\b.*") && !q.contains("voice"))
            return cmd(Kind.MUTE);
        if (q.matches("recent apps|recents")) return cmd(Kind.RECENTS);
        if (q.matches("pause( (music|video|reel|playback))?")) return cmd(Kind.PAUSE);
        if (q.matches("resume( (music|video|reel|playback))?|play")) return cmd(Kind.RESUME);
        if (q.matches(
                "reply|reply to this|generate (a reply|replies)|suggest replies|reply"
                        + " (do|karo|banao)")) return cmd(Kind.REPLY);
        if (q.matches("(?:open )?spotify (?:and |& |me |mein |pe )?(?:play|chalao) .+"))
            return new Commands(
                    Kind.MUSIC,
                    q.replaceFirst("^(?:open )?spotify (?:and |& |me |mein |pe )?(?:play|chalao) ", "")
                            .replaceFirst(" (?:song|music|gaana|gana)$", "")
                            .trim());
        if (q.matches("play .+ on spotify"))
            return new Commands(
                    Kind.MUSIC,
                    q.substring(5, q.length() - 11).replaceFirst(" (?:song|music|gaana|gana)$", "").trim());
        if (q.matches("(?:open )?(?:youtube|yt) (?:and |& |me |mein |pe )?(?:search|play|watch) .+"))
            return new Commands(
                    Kind.VIDEO,
                    q.replaceFirst("^(?:open )?(?:youtube|yt) (?:and |& |me |mein |pe )?(?:search|play|watch) (?:for )?", "").trim());
        if (q.matches("(?:search|find|play|watch) .+ (?:open )?(?:in|on) (?:youtube|yt)"))
            return new Commands(
                    Kind.VIDEO,
                    q.replaceFirst("^(?:search|find|play|watch) (?:for )?", "")
                            .replaceFirst(" (?:open )?(?:in|on) (?:youtube|yt)$", "")
                            .trim());
        if (q.matches("(?:open )?(?:browser|chrome|google) (?:and |& )?(?:search|find|look up)(?: for)? .+"))
            return new Commands(
                    Kind.WEB,
                    q.replaceFirst("^(?:open )?(?:browser|chrome|google) (?:and |& )?(?:search|find|look up)(?: for)? ", "").trim());
        if (q.matches("(play|watch) .+ on youtube|play (video|song) .+"))
            return new Commands(
                    Kind.VIDEO,
                    q.replaceFirst("^(play|watch) ((song|video) )?", "")
                            .replaceFirst(" on youtube$", ""));
        if (q.matches("(?s)^(play|watch) (chess|first move).*")) return new Commands(Kind.ASK, raw);
        if (q.matches("^(click|tap|press|hit|select) .+")
                || q.matches(".+ (dabao|click karo|tap karo)$")) {
            String target =
                    q.replaceFirst("^(click|tap|press|hit|select) (on |the )?", "")
                            .replaceFirst(" (dabao|click karo|tap karo)$", "")
                            .trim();
            if (target.matches(
                    "(?iu).*(?:send|pay|place"
                        + " order|confirm|proceed|checkout|buy|purchase|subscribe|transfer|delete|remove|submit|post|publish|allow|accept|agree|sign|approve|cart|order|unlock|install|भेज|भुगतान|ચૂકવ).*"))
                return new Commands(Kind.ASK, raw);
            if (TaskPlan.safeLabel(target) && target.length() <= 40)
                return new Commands(Kind.TAP, target);
        }
        if (q.matches("^(make|create|add|save|write) (a )?(note|list) .+")
                || q.matches(".+ (note|notes|list) (banao|likho|save karo).*")) {
            String noteBody =
                    input.replaceFirst(
                                    "(?i)^(make|create|add|save|write) (a )?(note|list)( saying|"
                                        + " about| for|:)?\\s*",
                                    "")
                            .replaceFirst(
                                    "(?i)\\s*(note|notes|list) (banao|likho|save karo).*$", "")
                            .trim();
            if (!noteBody.isEmpty()) return new Commands(Kind.NOTE, noteBody);
        }
        if (q.matches(
                "^(?:what is |calculate |solve |calc |compute )?(?:\\(?\\s*\\d+(?:\\.\\d+)?\\s*\\)?\\s*(?:%|percent of|[+\\-*/x×÷^])\\s*(?:of\\s+)?\\(?\\s*\\d+(?:\\.\\d+)?\\s*\\)?(?:\\s*[+\\-*/x×÷^]\\s*\\(?\\s*\\d+(?:\\.\\d+)?\\s*\\)?)*)(?:\\s*(?:=|kitna(?: hota hai)?|kya hoga|equals))?\\??$")) {
            return new Commands(
                    Kind.MATH,
                    q.replaceFirst("^(?:what is |calculate |solve |calc |compute )", "")
                            .replaceFirst("(?:\\s*(?:=|kitna(?: hota hai)?|kya hoga|equals))?\\??$", "")
                            .trim());
        }
        if (q.startsWith("type ")) return new Commands(Kind.TYPE, input.substring(5));
        if (q.matches("(search|find|look for|dhundo|खोजो) .*(job|vacanc|opening|hiring|नौकरी).*"))
            return new Commands(
                    Kind.JOBS,
                    q.replaceFirst("^(search|find|look for|dhundo|खोजो) (for )?", "")
                            .replaceFirst(" (best )?for me$", ""));
        if (q.matches("(google|web search|search the web for|search google for) .+"))
            return new Commands(
                    Kind.WEB,
                    q.replaceFirst(
                            "^(google|web search|search the web for|search google for) ", ""));
        if (q.matches("(search|find|खोजो) .+|.+ search (karo|kar do)"))
            return new Commands(
                    Kind.SEARCH,
                    q.replaceFirst("^(search|find|खोजो) (for )?", "")
                            .replaceFirst(" search (karo|kar do)$", "")
                            .replaceFirst(" ((on|in) )?(instagram|insta|youtube)( id)?$", ""));
        if (q.matches("(open|launch|start) .+|.+ (kholo|khol do|open|open karo|open kar do|खोलो)")) {
            String target =
                    (uniqueUrl(raw) != null ? uniqueUrl(raw) : q)
                            .replaceFirst("^(open|launch|start) ", "")
                            .replaceFirst(" (kholo|khol do|open|open karo|open kar do|खोलो)$", "")
                            .replace("इंस्टाग्राम", "instagram")
                            .replace("यूट्यूब", "youtube")
                            .trim();
            boolean isMultiStep =
                    uniqueUrl(raw) == null
                            && (target.split("\\s+").length > 3
                                    || target.matches(
                                            ".*\\b(and|aur|karke|pe|me|mein|search|play|post|make|write|send|banao|likho|bhejo|comment|like|share|swipe|edit|call|delete|find|dhundo)\\b.*"));
            if (!isMultiStep && !target.isEmpty()) {
                return new Commands(Kind.OPEN, target);
            }
        }
        return new Commands(Kind.ASK, raw);
    }

    // An explicit browser destination takes precedence over the installed-app launcher
    // and any search widget on the current screen. Never infer a hostname from a brand.
    private static final String BROWSER = "(?:the )?(?:web|browser|chrome|google chrome|ब्राउज़र|ब्राउजर|વેબ|બ્રાઉઝર)";
    private static final Pattern IN_BROWSER = Pattern.compile(
            "(?iu)^(.{1,420}?) (?:(?:in|on|using|via) " + BROWSER + "|" + BROWSER + " (?:me|mein|mai|main|pe|par|में|पर|માં))$");
    private static final Pattern BROWSER_FIRST = Pattern.compile(
            "(?iu)^"+BROWSER+" (?:me|mein|mai|main|pe|par|में|पर|માં) (.{1,420})$");

    private static Commands browserCommand(String input) {
        if (input.length() > 500) return null;
        String line = input.replaceFirst("(?iu)^(?:in|on) "+BROWSER+"[, ]+", "");
        boolean browser = !line.equals(input);
        Matcher prefix = BROWSER_FIRST.matcher(line);
        if (prefix.matches()) { browser = true; line = prefix.group(1); }
        String value = line.replaceFirst("(?iu)^(?:open|launch|visit|search(?: for)?|find|look up|खोजो|શોધો) ", "");
        boolean search = line.matches("(?iu)^(?:search|find|look up|खोजो|શોધો) .*");
        if (value.equals(line)) {
            value = line.replaceFirst("(?iu) (?:open(?: karo| kar do)?|kholo|khol do|खोलो|खोल दो|ખોલો|search(?: karo| kar do)?|dhundo|खोजो|सर्च करो|શોધો)$", "");
            if (value.equals(line)) return null;
            search = line.substring(value.length()).matches("(?iu) (?:search.*|dhundo|खोजो|सर्च करो|શોધો)");
        }
        Matcher suffix = IN_BROWSER.matcher(value);
        if (suffix.matches()) { browser = true; value = suffix.group(1).trim(); }
        if (!browser || value.isEmpty()) return null;
        if (value.matches("(?iu).*(?:\\b(?:otp|password|passcode|cvv|pin|token|api key|secret|mat|nahi|don't|never)\\b|मत |नहीं |નહીં ).*"))
            return new Commands(Kind.ASK, input);
        if (search) return new Commands(Kind.WEB, value);
        String dest = switch (value.toLowerCase(Locale.ROOT)) {
            case "instagram", "insta", "ig", "इंस्टाग्राम", "ઇન્સ્ટાગ્રામ" -> "https://www.instagram.com/";
            case "instagram reels", "insta reels" -> "https://www.instagram.com/reels/";
            case "youtube", "yt", "यूट्यूब", "યુટ્યુબ" -> "https://www.youtube.com/";
            case "gmail", "जीमेल", "જીમેલ" -> "https://mail.google.com/";
            case "whatsapp", "whatsapp web" -> "https://web.whatsapp.com/";
            case "linkedin" -> "https://www.linkedin.com/";
            case "twitter", "x" -> "https://x.com/";
            case "facebook" -> "https://www.facebook.com/";
            case "reddit" -> "https://www.reddit.com/";
            case "github" -> "https://github.com/";
            case "google" -> "https://www.google.com/";
            default -> {
                String url = value.matches("(?i)[a-z0-9.-]+\\.[a-z]{2,24}(?:/\\S*)?") ? "https://"+value : value;
                yield url.startsWith("https://") && url.equals(uniqueUrl(url)) ? url : null;
            }
        };
        if (dest == null && value.matches(".*[:/@].*")) return new Commands(Kind.ASK,input);
        return dest == null ? new Commands(Kind.WEB, value) : new Commands(Kind.OPEN, dest);
    }

    static String uniqueUrl(String text) {
        Matcher m = Pattern.compile("(?i)\\bhttps?://[^\\s<>\"\\[\\]]+").matcher(text);
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        while (m.find()) {
            String link = m.group().replaceAll("[.,!?;)।]+$", "");
            try {
                URI uri = new URI(link);
                if (uri.getHost() != null
                        && uri.getUserInfo() == null
                        && uri.getHost().contains(".")
                        && link.length() <= 2048) urls.add(link);
            } catch (Exception ignored) {
            }
        }
        return urls.size() == 1 ? urls.iterator().next() : null;
    }

    static boolean screenNeeded(String q) {
        if (q == null || q.trim().isEmpty()) return true;
        // Keep general knowledge questions and private writing tasks independent of unrelated
        // screens.
        if (q.trim().startsWith("/image")) return false;
        return java.util.regex.Pattern.compile(
                        "(?iu)\\b(this|these|here|visible|screen|screenshot|above|current|that|on"
                            + " display|selected|reel|shorts?|post|thread|page|chat|conversation|profile|bio|comments?|captions?|last"
                            + " message|summari[sz]e|translate|"
                            + "yeh?|yai|isko|iska|eska|usko|dikh|samjhao|ye|aa|aama|iska|isme|ispe|yaha|eno|aane)\\b|स्क्रीन|इसका|इसे|આનો|આને")
                .matcher(q)
                .find();
    }
}
