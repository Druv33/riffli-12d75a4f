package app.riffli;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local, explicit aliases for a small set of navigation routines. No recursive or generated plans.
 */
final class Shortcuts {
    static final Pattern CREATE =
            Pattern.compile(
                    "^(?:learn|teach|save) shortcut ([\\p{L}\\p{M} ]{2,32}?)(?:\\s*=\\s*| to |"
                        + " equals | means )(.{2,90})$");
    static final Pattern USE =
            Pattern.compile("^(run|forget|delete) shortcut ([\\p{L}\\p{M} ]{2,32})$");
    final String name, target;
    final boolean erase;

    private Shortcuts(String name, String value, boolean remove) {
        this.name = name.trim();
        target = value.trim();
        erase = remove;
    }

    static Shortcuts parse(String text) {
        String q = text.toLowerCase(Locale.ROOT).trim();
        Matcher m = CREATE.matcher(q);
        if (m.matches()) return new Shortcuts(m.group(1), m.group(2), false);
        m = USE.matcher(q);
        if (m.matches()) return new Shortcuts(m.group(2), "", !m.group(1).equals("run"));
        return null;
    }

    static boolean permitted(String value) {
        if (value.length() > 90
                || !value.matches("[\\p{L}\\p{M} 0-9_-]+")
                || value.matches(
                        ".*(?:\\d{4}|password|pin code|card"
                            + " number|secret|bank|\\botp\\b|\\bpay\\b|checkout|order|cart|shortcut).*"))
            return false;
        Commands cmd = Commands.parse(value);
        switch (cmd.kind) {
            case OPEN:
                return cmd.arg.matches("[\\p{L}\\p{M} _-]{2,38}");
            case HOME:
            case REELS:
            case SHORTS:
            case GUIDE:
            case TIMER:
                return true;
            case PLAN:
                TaskPlan p = TaskPlan.parse(cmd.arg);
                return p != null && p.goal == TaskPlan.Goal.SEARCH && !p.cart && !p.app.isEmpty();
            default:
                return false;
        }
    }
}
