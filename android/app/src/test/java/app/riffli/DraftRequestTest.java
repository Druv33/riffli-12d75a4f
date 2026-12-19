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
        System.out.println(checked+" draft and navigation checks passed");
    }
}
