import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute } from "@tanstack/react-router";
import { Copy, Trash2, Plus, X } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { Drawer } from "vaul";
import { Shell } from "@/components/Shell";
import { Riff } from "@/components/Riff";
import { AppGate } from "@/components/AppGate";
import { SheetPicker } from "@/components/SheetPicker";
import { deleteCloudReply, saveContact, useAccount, useRefreshAccount } from "@/lib/account";

export const Route = createFileRoute("/saved")({
  head: () =>
    pageMeta(
      "Saved & memory · Riffli",
      "Your private saved replies and contact memory, synced securely to your Google account.",
    ),
  component: SavedPage,
});
function SavedPage() {
  return (
    <AppGate>
      <Shell>
        <Saved />
      </Shell>
    </AppGate>
  );
}

function Saved() {
  const account = useAccount();
  const refresh = useRefreshAccount();
  const [tab, setTab] = useState<"replies" | "people">("replies");
  const [add, setAdd] = useState(false);
  return (
    <>
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-[30px] font-black">Your library</h1>
          <p className="font-semibold text-muted-foreground">Private to your Google account.</p>
        </div>
        {tab === "people" && (
          <Button
            variant="ghost"
            onClick={() => setAdd(true)}
            aria-label="Add contact"
            className="grid size-11 place-items-center rounded-full bg-primary text-primary-foreground"
          >
            <Plus className="size-5" />
          </Button>
        )}
      </div>
      <div className="mt-5 grid grid-cols-2 rounded-full bg-muted p-1">
        <button
          onClick={() => setTab("replies")}
          className={`rounded-full py-2.5 text-sm font-extrabold ${tab === "replies" ? "bg-card shadow-sm" : "text-muted-foreground"}`}
        >
          Replies & answers
        </button>
        <button
          onClick={() => setTab("people")}
          className={`rounded-full py-2.5 text-sm font-extrabold ${tab === "people" ? "bg-card shadow-sm" : "text-muted-foreground"}`}
        >
          People & memory
        </button>
      </div>
      {tab === "replies" &&
        ((account.data?.saved.length ?? 0) === 0 ? (
          <Empty text="Tap the bookmark on any answer you love." />
        ) : (
          <div className="mt-5 space-y-3">
            {account.data!.saved.map((r) => (
              <article key={r.id} className="anim-pop card-soft rounded-[18px] p-4">
                <span className="rounded-full bg-butter px-2.5 py-0.5 text-xs font-extrabold">
                  {r.label}
                </span>
                <p className="mt-2 whitespace-pre-wrap text-[17px] font-semibold">{r.text}</p>
                <div className="mt-3 flex gap-2">
                  <Button
                    variant="ghost"
                    aria-label="Copy"
                    onClick={() => {
                      navigator.clipboard.writeText(r.text);
                      toast.success("Copied!");
                    }}
                    className="press flex items-center gap-1.5 rounded-full bg-foreground px-4 py-2 text-sm font-extrabold text-background"
                  >
                    <Copy className="size-4" />
                  </Button>
                  <Button
                    variant="ghost"
                    aria-label="Delete"
                    onClick={async () => {
                      try {
                        await deleteCloudReply(r.id);
                        refresh();
                        toast("Saved reply deleted");
                      } catch {
                        toast.error("Could not delete");
                      }
                    }}
                    className="press grid size-9 place-items-center rounded-full bg-muted"
                  >
                    <Trash2 className="size-4" />
                  </Button>
                </div>
              </article>
            ))}
          </div>
        ))}
      {tab === "people" &&
        ((account.data?.contacts.length ?? 0) === 0 ? (
          <Empty text="Add a client, friend, partner or boss. Riff will remember their role, goal and your notes." />
        ) : (
          <div className="mt-5 space-y-3">
            {account.data!.contacts.map((c) => (
              <article key={c.id} className="card-soft rounded-[20px] p-4">
                <div className="flex items-center gap-3">
                  <span className="grid size-11 place-items-center rounded-full bg-secondary font-display text-lg font-black text-secondary-foreground">
                    {c.name.slice(0, 1).toUpperCase()}
                  </span>
                  <div>
                    <h2 className="font-black">{c.name}</h2>
                    <p className="text-xs font-bold text-primary">{c.role}</p>
                  </div>
                </div>
                {c.goal && (
                  <p className="mt-3 rounded-xl bg-butter/60 p-3 text-sm font-bold">
                    Goal: {c.goal}
                  </p>
                )}
                {c.notes && (
                  <p className="mt-2 text-sm font-semibold text-muted-foreground">{c.notes}</p>
                )}
              </article>
            ))}
          </div>
        ))}
      <ContactSheet
        open={add}
        onClose={() => setAdd(false)}
        onSaved={() => {
          setAdd(false);
          refresh();
        }}
      />
    </>
  );
}
function Empty({ text }: { text: string }) {
  return (
    <div className="mt-14 flex flex-col items-center text-center">
      <Riff mood="sleep" size={120} />
      <p className="mt-4 max-w-xs text-base font-extrabold">{text}</p>
    </div>
  );
}
function ContactSheet({
  open,
  onClose,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [name, setName] = useState("");
  const [role, setRole] = useState("Client");
  const [goal, setGoal] = useState("");
  const [notes, setNotes] = useState("");
  const [busy, setBusy] = useState(false);
  return (
    <Drawer.Root open={open} onOpenChange={(o) => !o && onClose()}>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" />
        <Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto max-h-[90dvh] max-w-md overflow-y-auto rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3">
          <div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" />
          <div className="flex items-center justify-between">
            <div>
              <Drawer.Title className="text-2xl font-black">Add a person</Drawer.Title>
              <Drawer.Description className="text-sm text-muted-foreground">
                Context makes every future reply smarter.
              </Drawer.Description>
            </div>
            <Drawer.Close className="grid size-9 place-items-center rounded-full bg-muted">
              <X className="size-4" />
            </Drawer.Close>
          </div>
          <div className="mt-5 space-y-4">
            <label className="block text-sm font-bold">
              Name
              <input
                value={name}
                onChange={(e) => setName(e.target.value.slice(0, 60))}
                placeholder="e.g. Rahul"
                className="mt-2 h-12 w-full rounded-2xl border border-border bg-card px-4 outline-hidden"
              />
            </label>
            <div>
              <p className="mb-2 text-sm font-bold">Relationship / role</p>
              <SheetPicker
                title="Contact role"
                description="Riff adapts tone and priorities"
                value={role}
                options={[
                  "Client",
                  "Boss",
                  "Colleague",
                  "Friend",
                  "Partner",
                  "Family",
                  "Customer",
                  "Other",
                ]}
                onChange={setRole}
                triggerClassName="w-full"
              />
            </div>
            <label className="block text-sm font-bold">
              Goal (optional)
              <input
                value={goal}
                onChange={(e) => setGoal(e.target.value.slice(0, 180))}
                placeholder="e.g. Close deal at ₹5,000 or more"
                className="mt-2 h-12 w-full rounded-2xl border border-border bg-card px-4 outline-hidden"
              />
            </label>
            <label className="block text-sm font-bold">
              Memory & context
              <textarea
                value={notes}
                onChange={(e) => setNotes(e.target.value.slice(0, 600))}
                rows={4}
                placeholder="e.g. Quoted ₹5,000 last week; prefers short Hinglish; payment due Friday"
                className="mt-2 w-full rounded-2xl border border-border bg-card p-4 outline-hidden"
              />
            </label>
          </div>
          <Button
            variant="tactile"
            disabled={!name.trim() || busy}
            className="mt-5 h-13 w-full"
            onClick={async () => {
              setBusy(true);
              try {
                await saveContact({ name, role, goal, notes });
                toast.success("Contact memory saved privately");
                onSaved();
              } catch (e) {
                toast.error(e instanceof Error ? e.message : "Could not save");
              } finally {
                setBusy(false);
              }
            }}
          >
            {busy ? "Saving…" : "Save private memory"}
          </Button>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
