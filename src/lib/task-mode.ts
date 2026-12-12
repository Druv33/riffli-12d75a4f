const tasks = new Set([
  "Ask anything",
  "Image to prompt",
  "Write an email",
  "Create a post",
  "Compare dating interests",
  "Research the web",
  "Understand the message",
  "Summarize this screen",
  "Guide me",
  "Translate",
  "Scan this feed",
  "Caption & title ideas",
  "Improve my dating profile",
  "Find photos to clean up",
]);
export function isAssistantGoal(goal: string) {
  return tasks.has(goal);
}
