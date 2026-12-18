import { BriefcaseBusiness, Clapperboard, Heart, MessagesSquare, ScanSearch } from "lucide-react";

export const scenes = [
  {
    key: "dating",
    title: "Dating & connection",
    hint: "Go from a match to a plan",
    Icon: Heart,
    photo: "coffee",
    platform: "Hinge",
    person: "Alex",
    channel: "New match",
    line: "You know a place with good coffee?",
    outgoing: "I’m picky about my flat whites.",
    challenge: ["Ask them out naturally", "Keep it playful", "Get past small talk"],
    examples: [
      ["Confident", "I do. Want to try it together on Saturday?"],
      ["Playful", "I’ll share my secret spot if you rate the croissants."],
      ["Natural", "There’s a little place by the park. What’s your order?"],
    ],
    context: "First date ideas",
    by: "Your weekend guide",
    detail:
      "The café opens at 10. The flower market next door runs until noon. The park is a short walk away.",
    ask: "Plan a relaxed first date from this.",
    result:
      "Meet at the café at 10:30, then walk through the flower market before it closes at noon.",
    hook: ["Make the first", "move easier."],
    caption: "A little help turning a good chat into a coffee date.",
    label: "Coffee & conversation",
    guide: "Suggest a specific plan and leave room for them to choose.",
  },
  {
    key: "client",
    title: "Clients & business",
    hint: "Talk price and follow up",
    Icon: BriefcaseBusiness,
    photo: "studio",
    platform: "WhatsApp",
    person: "Sam",
    channel: "Website enquiry",
    line: "Could we do the whole site for $400?",
    outgoing: "The five-page site is $600.",
    challenge: ["Hold my price", "Offer a smaller scope", "Get a clear next step"],
    examples: [
      ["Confident", "The five pages come to $600. Which pages matter most for launch?"],
      ["Professional", "For $400 we could launch one page now and add the rest later."],
      ["Direct", "Would a ten-minute call tomorrow help us narrow the scope?"],
    ],
    context: "Website launch",
    by: "Brief from Sam",
    detail:
      "Launch by Friday. The home page and booking form come first. The gallery can wait. Budget is $400.",
    ask: "What should I confirm before I quote?",
    result:
      "Confirm what the booking form connects to, who supplies the copy and whether $400 covers the launch page only.",
    hook: ["Stand by", "your price."],
    caption: "Show what fits their budget and give them a reason to reply.",
    label: "The client follow-up",
    guide: "Be specific about scope. Never promise a price or deadline I haven’t provided.",
  },
  {
    key: "creator",
    title: "Content creation",
    hint: "Write hooks and handle collabs",
    Icon: Clapperboard,
    photo: "road",
    platform: "Instagram",
    person: "Noor",
    channel: "Creator inbox",
    line: "Can you make this a 15-second Reel?",
    outgoing: "I have the road trip footage.",
    challenge: ["Pitch the hook", "Ask for a brief", "Set expectations"],
    examples: [
      ["Playful", "What about opening with ‘We took the wrong turn on purpose’?"],
      ["Professional", "Yes, what’s the one thing you want people to remember?"],
      ["Direct", "I can do a 15-second cut. Do you need captions too?"],
    ],
    context: "The scenic route",
    by: "Travel notes",
    detail:
      "We skipped the highway and found an empty canyon road at sunset. The detour took 12 minutes.",
    ask: "Give me a hook for this Reel.",
    result: "The best 12 minutes of our road trip weren’t on the itinerary.",
    hook: ["Turn a clip", "into a hook."],
    caption: "Ask the red Riff for a first line while the Reel is still on screen.",
    label: "Reels & ideas",
    guide: "Give one specific idea at a time. Avoid generic promotional phrases.",
  },
  {
    key: "work",
    title: "Jobs & career",
    hint: "Answer recruiters with clarity",
    Icon: ScanSearch,
    photo: "office",
    platform: "LinkedIn",
    person: "Taylor",
    channel: "Recruiter",
    line: "Are you open to a design role?",
    outgoing: "Thanks for reaching out.",
    challenge: ["Show interest", "Check the fit", "Discuss the salary"],
    examples: [
      ["Friendly", "I’d love to hear more. What’s the team working on?"],
      ["Professional", "Could you share the job description and work location?"],
      ["Direct", "I’m open to a conversation. What’s the salary range for the role?"],
    ],
    context: "Product designer",
    by: "Open position",
    detail:
      "Hybrid, three days a week in the studio. Include two case studies. Applications close Friday.",
    ask: "What do I need to apply?",
    result:
      "Send two case studies by Friday. Check that three days in the studio works for you before applying.",
    hook: ["Be ready for", "the next role."],
    caption: "Ask the right questions before you book the interview.",
    label: "Career moves",
    guide:
      "Be professional and ask about the next step. Never invent qualifications or work history.",
  },
  {
    key: "friends",
    title: "Everyday chats",
    hint: "Catch up and make plans",
    Icon: MessagesSquare,
    photo: "friends",
    platform: "WhatsApp",
    person: "Robin",
    channel: "Friends",
    line: "I miss our Sunday walks. You free?",
    outgoing: "It’s been way too long!",
    challenge: ["Make a plan", "Sound more like me", "Say no kindly"],
    examples: [
      ["Natural", "Sunday morning works. Same spot by the lake?"],
      ["Playful", "Only if we bring back the post-walk pancakes too."],
      ["Caring", "I miss them too. This weekend’s full, but how about next Sunday?"],
    ],
    context: "Sunday plans",
    by: "Weekend group",
    detail:
      "We meet at the lake at 9. Bring snacks. The south entrance is closed so use the north gate.",
    ask: "Remind me what we agreed on.",
    result: "Meet at the north gate of the lake at 9 on Sunday. Bring snacks.",
    hook: ["Make time", "for friends."],
    caption: "Get past the blank message box and back to the people you love.",
    label: "Everyday chats",
    guide: "Keep it personal. Use the language of the conversation unless I specify another.",
  },
] as const;

export type Scene = (typeof scenes)[number];
export const findScene = (id: string): Scene =>
  scenes.find((s) => s.key === id || s.title === id) ?? scenes[0];
export const heroScenes = [scenes[0], scenes[1], scenes[2]] as const;
export const photo = (scene: Scene) => "/tour/" + scene.photo + ".jpg";
export const previewLines: Record<string, string> = {
  English: "Friday at seven? I know a great spot.",
  Hindi: "शुक्रवार शाम सात बजे? एक अच्छी जगह पता है।",
  Gujarati: "શુક્રવારે સાત વાગ્યે મળીએ? એક સરસ જગ્યા છે.",
  "Roman Gujarati": "Shukravare saat vaagye maliye? Ek saras jagya chhe.",
  "Roman Hinglish": "Friday ko 7 baje milein? Ek mast jagah pata hai.",
  Spanish: "¿El viernes a las siete? Conozco un sitio genial.",
  French: "Vendredi à 19 h ? Je connais un super endroit.",
  Arabic: "الجمعة الساعة السابعة؟ أعرف مكانًا رائعًا.",
  Marathi: "शुक्रवारी सात वाजता भेटूया? एक छान जागा माहीत आहे.",
  Punjabi: "ਸ਼ੁੱਕਰਵਾਰ ਸੱਤ ਵਜੇ ਮਿਲੀਏ? ਮੈਨੂੰ ਇੱਕ ਵਧੀਆ ਥਾਂ ਪਤਾ ਹੈ।",
  Bengali: "শুক্রবার সাতটায় দেখা করি? একটা দারুণ জায়গা চিনি।",
  Tamil: "வெள்ளிக்கிழமை ஏழு மணிக்கு சந்திப்போமா? நல்ல இடம் தெரியும்.",
  Telugu: "శుక్రవారం ఏడింటికి కలుద్దామా? నాకు మంచి చోటు తెలుసు.",
  Kannada: "ಶುಕ್ರವಾರ ಏಳು ಗಂಟೆಗೆ ಸಿಗೋಣವೇ? ಒಂದು ಒಳ್ಳೆಯ ಜಾಗ ಗೊತ್ತು.",
  Malayalam: "വെള്ളിയാഴ്ച ഏഴിന് കാണാമോ? നല്ലൊരു സ്ഥലം അറിയാം.",
  Urdu: "جمعے کو سات بجے ملیں؟ مجھے ایک اچھی جگہ معلوم ہے۔",
  German: "Freitag um sieben? Ich kenne einen tollen Ort.",
  Portuguese: "Sexta às sete? Conheço um lugar ótimo.",
  Indonesian: "Jumat jam tujuh? Aku tahu tempat yang asyik.",
  Korean: "금요일 7시에 만날까요? 좋은 곳을 알아요.",
  Japanese: "金曜の7時はどう？いいお店を知ってるよ。",
};

// Capture style cues only. Never make the demo contact, budget or fictional draft part of an AI request.
export function tourPreferences(
  goals: string[],
  primary: Scene,
  challenge: number,
  pick: number | null,
  language: string,
  style: string,
  emoji: string,
  length: string,
) {
  const chosen = primary.examples[pick ?? challenge]!;
  const names = goals.map((id) => findScene(id).title);
  const custom = [
    "When relevant, help with " + names.join(", ") + ".",
    "My priority is to " + primary.challenge[challenge]!.toLowerCase() + ".",
    primary.guide,
    pick !== null ? "For similar chats I prefer a " + chosen[0].toLowerCase() + " reply." : "",
  ]
    .filter(Boolean)
    .join(" ");
  return {
    onboarded: true,
    focus: primary.title,
    language,
    style,
    emoji,
    length,
    custom,
    platform: primary.platform,
  };
}
