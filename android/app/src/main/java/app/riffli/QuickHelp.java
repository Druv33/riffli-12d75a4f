package app.riffli;

import org.json.*;

import java.util.Locale;

/** Small deterministic helpers after a confirmed gateway failure. No weights or training. */
final class QuickHelp {
    static JSONObject instant(JSONObject body) throws Exception {
        String source = body.optString("text"), cmd = body.optString("custom", "");
        if ("reply".equals(body.optString("mode"))
                && (cmd.isEmpty() || cmd.equals("Reply to a message"))
                && "Auto".equalsIgnoreCase(body.optString("tone", "Auto"))) {
            String[] drafts = TextRules.quickReplies(source, body.optString("language", "Auto"));
            if (drafts != null) {
                JSONArray cards = new JSONArray();
                for (String draft : drafts)
                    cards.put(new JSONObject().put("label", "Quick draft").put("text", draft));
                return new JSONObject().put("suggestions", cards).put("instant", true);
            }
        } else if ("assistant".equals(body.optString("mode"))
                && body.optBoolean("quick")
                && cmd.toLowerCase(Locale.ROOT).contains("summar")
                && body.optString("language", "Auto").equalsIgnoreCase("Auto")) {
            String lines = TextRules.highlights(source);
            if (!lines.isEmpty())
                return new JSONObject()
                        .put("instant", true)
                        .put(
                                "suggestions",
                                new JSONArray()
                                        .put(
                                                new JSONObject()
                                                        .put("label", "Screen highlights")
                                                        .put("text", lines)));
        }
        return null;
    }
}
