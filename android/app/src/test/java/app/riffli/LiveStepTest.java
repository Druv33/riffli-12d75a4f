package app.riffli;

import org.json.JSONObject;

/** Run with the JVM org.json jar. Never uses an Android device or sends a request. */
public final class LiveStepTest {
    private static int count;

    private static void validate(boolean allow, String name, String args) throws Exception {
        JSONObject call = new JSONObject("{\"id\":\"step01\",\"name\":\""+name+"\",\"args\":"+args+"}");
        boolean accepted;
        try {
            LiveStep step = new LiveStep(call);
            accepted = "step01".equals(step.id) && name.equals(step.kind);
        } catch (IllegalArgumentException expected) {
            accepted = false;
        }
        if (accepted != allow) throw new AssertionError(name+" "+args);
        count++;
    }

    public static void main(String[] args) throws Exception {
        validate(true,"inspect_screen","{}");
        validate(true,"open_app","{\"name\":\"Gmail\"}");
        validate(true,"click_text","{\"label\":\"Search\"}");
        validate(true,"tap","{\"x\":15,\"y\":925}");
        validate(true,"long_press","{\"x\":500,\"y\":800}");
        validate(true,"swipe","{\"x1\":500,\"y1\":800,\"x2\":500,\"y2\":250,\"duration_ms\":240}");
        validate(true,"drag","{\"x1\":500,\"y1\":800,\"x2\":510,\"y2\":700}");
        validate(true,"draw_path","{\"points\":[{\"x\":20,\"y\":88},{\"x\":50,\"y\":100},{\"x\":80,\"y\":80}]}");
        validate(true,"type_text","{\"text\":\"મજા માં?\",\"submit\":false}");
        validate(true,"press_system","{\"key\":\"back\"}");
        validate(true,"set_volume","{\"direction\":\"mute\"}");
        validate(true,"wait","{\"ms\":350}");
        validate(true,"ask_user","{\"question\":\"Which photo?\"}");
        validate(true,"task_done","{\"summary\":\"The draft is ready.\"}");
        validate(true,"stop_session","{}");
        validate(false,"inspect_screen","[]");
        validate(false,"open_app","{\"name\":\"https://example.com\"}");
        validate(false,"open_app","{\"name\":\"PhonePe\"}");
        validate(false,"open_app","{\"name\":\"gmail\",\"approve\":true}");
        validate(false,"click_text","{\"label\":\"Send\"}");
        validate(false,"tap","{\"x\":-1,\"y\":3}");
        validate(false,"tap","{\"x\":0.5,\"y\":5}");
        validate(false,"tap","{\"x\":\"5\",\"y\":3}");
        validate(false,"tap","{\"x\":1001,\"y\":3}");
        validate(false,"tap","{\"x\":501}");
        validate(false,"swipe","{\"x1\":500,\"y1\":800,\"x2\":500,\"y2\":250,\"duration_ms\":900}");
        validate(false,"drag","{\"x1\":10,\"y1\":10,\"x2\":10,\"y2\":10}");
        validate(false,"draw_path","{\"points\":[{\"x\":20,\"y\":88}]}");
        validate(false,"draw_path","{\"points\":[{\"x\":20,\"y\":88},{\"x\":50,\"y\":100},{\"x\":80,\"y\":1001}]}");
        validate(false,"type_text","{\"text\":\"Hi\",\"submit\":true}");
        validate(false,"type_text","{\"text\":\"Hi\"}");
        validate(false,"type_text","{\"text\":\"OTP 584213\",\"submit\":false}");
        validate(false,"press_system","{\"key\":\"settings\"}");
        validate(false,"set_volume","{\"direction\":\"max\"}");
        validate(false,"wait","{\"ms\":10000}");
        validate(false,"unknown","{}");
        validate(false,"send","{}");
        System.out.println(count+" Live proposal checks passed");
    }
}
