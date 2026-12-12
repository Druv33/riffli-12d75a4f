package app.riffli;

import java.util.Locale;
import java.util.regex.Pattern;

/** Local recognition uses package or launcher label, never a background read of chat contents. */
final class AppRules {
    private static final Pattern DATING =
            Pattern.compile(
                    "(^|[^a-z0-9])(dating|date app|singles|matchmaking|matrimony|speed"
                        + " dating|tinder|bumble|hinge|okcupid|badoo|aisle|happn|feeld|tantan|boo"
                        + " dating|trulymadly|quackquack|schmooze|wooplus|betterhalf|grindr|shaadi|dil"
                        + " mil|dilmil|coffee meets bagel|hily|pure"
                        + " dating|फ्रेंडशिप|डेटिंग|ડેટિંગ|rencontres|citas|namoro|"
                        + " знакомства|マッチング|交友|約會|데이팅)([^a-z0-9]|$)");

    static boolean looksDating(String pkg, String label) {
        String id = pkg.toLowerCase(Locale.ROOT);
        if (id.replace("updating", "").contains("dating")
                || id.contains("matchmaking")
                || id.contains("okcupid")) return true;
        return DATING.matcher(id + " " + label.toLowerCase(Locale.ROOT)).find();
    }

    static boolean eligible(String pkg) {
        String id = pkg.toLowerCase(Locale.ROOT);
        return !id.isEmpty()
                && !BubbleVisibility.isTransientPackage(id)
                && !id.matches(
                        ".*(password|autofill|credential|bank|wallet|payment|authenticator|lockscreen|\\.settings$|\\.launcher|com.android.vending|packageinstaller|documentsui|systemui).*");
    }

    static boolean gallery(String pkg) {
        return pkg.toLowerCase(Locale.ROOT)
                .matches(
                        ".*(gallery|\\.photos(\\.|$)|\\.albums?($|\\.)|\\.photomanager|\\.photogallery).*");
    }

    static boolean allowDating(
            boolean blocked,
            boolean enabledExplicitly,
            boolean catalogued,
            boolean otherEnabled,
            boolean recognized) {
        return !blocked && (enabledExplicitly || catalogued || (otherEnabled && recognized));
    }
}
