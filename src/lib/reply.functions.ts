import { createServerFn } from "@tanstack/react-start";
import { z } from "zod";
import { generateReplies } from "./reply.server";

const schema = z.object({
  text: z.string().max(6000),
  image: z.string().max(8_000_000).optional(),
  platform: z.string().max(40),
  tone: z.string().max(40),
  goal: z.string().max(80),
  language: z.string().max(40),
  length: z.string().max(20),
  emoji: z.string().max(30),
  formality: z.number().min(1).max(5),
  playfulness: z.number().min(1).max(5),
  directness: z.number().min(1).max(5),
  custom: z.string().max(500).optional(),
});

export const getReplies = createServerFn({ method: "POST" })
  .inputValidator((d) => {
    const v = schema.parse(d);
    if (!v.text.trim() && !v.image) throw new Error("Add a message or screenshot");
    return v;
  })
  .handler(({ data }) => generateReplies(data));
