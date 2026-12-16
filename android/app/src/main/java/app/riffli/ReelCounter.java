package app.riffli;

import java.util.Locale;

/** Require a feed, a scroll event, and a changed page number or stable media label. */
final class ReelCounter {
    private int item = -1, signature;
    private long last = -1000;
    int total;

    static boolean platform(String pkg) {
        return pkg.equals("com.instagram.android")
                || pkg.equals("com.google.android.youtube")
                || pkg.equals("com.zhiliaoapp.musically")
                || pkg.equals("com.facebook.katana");
    }

    static boolean feed(String pkg, String labels) {
        String low = labels.toLowerCase(Locale.ROOT);
        if (!platform(pkg)
                || low.matches(
                        "(?s).*(search with meta ai|recent searches|chat details|inbox|search"
                            + " youtube).*"))
            return false;
        return (low.matches("(?s).*\\b(reels?|shorts|for you)\\b.*")
                        || low.contains("रील")
                        || low.contains("शॉर्ट्स"))
                && low.matches("(?s).*(comment|share|remix|like|subscribe|follow|टिप्पणी|पसंद).*");
    }

    static int signature(String labels) {
        StringBuilder sb = new StringBuilder();
        for (String s : labels.toLowerCase(Locale.ROOT).split("\n")) {
            String t = s.trim().replaceAll("\\b[\\d,.]+[kmb]?\\b", "").trim();
            if (t.length() < 3
                    || t.matches(
                            ".*\\b(likes?|dislikes?|comments?|views?|share|seconds?|play|pause|reels?|shorts|save|remix|subscribed|buttons?|tab|previous|next)\\b.*"))
                continue;
            sb.append(t).append('|');
            if (sb.length() > 220) break;
        }
        return sb.toString().hashCode();
    }

    void start(String labels) {
        item = -1;
        signature = signature(labels);
        total = 1;
        last = -1000;
    }

    boolean update(String labels, int index, long now) {
        int sig = signature(labels);
        boolean change =
                (item >= 0 && index >= 0)
                        ? index != item
                        : (sig != 0 && signature != 0 && sig != signature);
        if (index >= 0) item = index;
        if (sig != 0) signature = sig;
        if (!change || now - last < 420) return false;
        last = now;
        total++;
        return true;
    }
}
