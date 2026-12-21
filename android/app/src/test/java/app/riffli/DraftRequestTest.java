package app.riffli;
public final class DraftRequestTest {
    static int checked;
    static void check(boolean value) { if (!value) throw new AssertionError("draft "+checked); checked++; }
    public static void main(String[] args) {
        DraftRequest a=DraftRequest.parse("Gmail open karke abc+xyz@example.com pe leave email draft karo");
        check(a.gmail && a.problem.isEmpty() && a.recipient.equals("abc+xyz@example.com"));
        check(!a.prompt.contains("@"));
        check(!DraftRequest.parse("draft email to a@b.co and c@z.com").problem.isEmpty());
        check(!DraftRequest.parse("Gmail pe email draft karo").problem.isEmpty());
        DraftRequest b=DraftRequest.parse("WhatsApp par +91 90000 00000 ko kal milte hai message likho");
        check(!b.gmail && b.recipient.equals("919000000000") && !b.prompt.contains("90000"));
        check(DraftRequest.parse("WhatsApp Rahul ko message draft karo").recipient.isEmpty());
        check(DraftRequest.parse("WhatsApp 9876543210 draft hello").recipient.isEmpty());
        check(DraftRequest.parse("जीमेल में name@example.org को मेल लिखो").gmail);
        check(!DraftRequest.parse("વોટ્સએપ પર મેસેજ લખો").gmail);
        check(DraftRequest.parse("open instagram reel")==null && Commands.parse("open instagram reel").kind==Commands.Kind.REELS);
        check(DraftRequest.parse("do not draft Gmail to xyz@example.com")==null);
        check(DraftRequest.parse("how to compose email in Gmail")==null);
        check(DraftRequest.parse("open gmail")==null);
        check(!DraftRequest.parse("draft a Gmail and WhatsApp message").problem.isEmpty());
        check(!DraftRequest.parse("draft WhatsApp to +11111111111 or +12222222222").problem.isEmpty());
        String[] parts=DraftRequest.split("Subject: Update\n\nHi team,\nReady.",true);
        check(parts[0].equals("Update") && parts[1].equals("Hi team,\nReady."));
        check(DraftRequest.split("No title",true)[1].equals("No title"));
        check(DraftRequest.split("Subject: fake\nHi",false)[0].isEmpty());
        DraftRequest direct=DraftRequest.parse("send sam@example.com hi email");
        check(direct.gmail && direct.problem.isEmpty() && !direct.prompt.contains("@") && direct.prompt.endsWith("hi"));
        check(DraftRequest.parse("bhejo dev@example.org ko meeting ka mail").gmail);
        check(DraftRequest.parse("sam@example.org ને ઇમેઇલ મોકલો").gmail);
        check(DraftRequest.parse("send email to sam@example.org").problem.length()>0);
        check(DraftRequest.parse("do not send an email to sam@example.org")==null);
        check(DraftRequest.parse("how to send an email to a@b.org")==null);
        check(DraftRequest.parse("send hello to sam@example.org").gmail);
        check(!DraftRequest.parse("send a WhatsApp to +12025550106 saying hi").gmail);
        check(DraftRequest.parse("open WhatsApp and search Rahul then draft a reply")==null);
        check(Commands.parse("open instagram in browser").arg.equals("https://www.instagram.com/"));
        check(Commands.parse("browser mai insta kholo").kind==Commands.Kind.OPEN);
        check(Commands.parse("ઇન્સ્ટાગ્રામ બ્રાઉઝર માં ખોલો").arg.startsWith("https://www.instagram."));
        check(Commands.parse("search insta in web").kind==Commands.Kind.WEB);
        check(Commands.parse("search insta in web").arg.equals("insta"));
        check(Commands.parse("open https://example.net/AbC in browser").arg.endsWith("AbC"));
        check(Commands.parse("open https://user@host.com in browser").kind==Commands.Kind.ASK);
        check(Commands.parse("open Instagram").arg.equals("instagram"));
        check(Commands.parse("search jobs in browser").kind==Commands.Kind.WEB);
        check(Commands.parse("search for otp in web").kind==Commands.Kind.ASK);
        check(Commands.parse("mic band karo").kind==Commands.Kind.VOICE_OFF);
        check(ScreenContext.mailSubject("com.google.android.gm:id/subject"));
        check(!ScreenContext.mailBody("com.google.android.gm:id/to Compose email"));
        check(!ScreenContext.mailBody("com.google.android.gm:id/cc"));
        check(!ScreenContext.mailBody("Subject"));
        check(ScreenContext.mailBody("com.google.android.gm:id/composearea"));
        check(ScreenContext.mailBody("Compose email"));
        check(ScreenContext.mailBody("ईमेल लिखें"));
        check(!ScreenContext.mailThread("Inbox unread today important message notification"));
        System.out.println(checked+" draft and navigation checks passed");
    }
}
