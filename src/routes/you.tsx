import { usePhoneStatus } from "@/lib/use-phone-status";
import { Onboarding } from "@/components/Onboarding";
import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute, Link } from "@tanstack/react-router";
import { useState } from "react";
import { toast } from "sonner";
import {
  Coins,
  RotateCcw,
  ShieldCheck,
  ChevronRight,
  BookOpen,
  LogOut,
  UserRound,
  FileText,
  History,
  Pencil,
  Check,
  X,
  Trash2,
  AlertTriangle,
  Brain,
} from "lucide-react";
import { PermissionSettings } from "@/components/PermissionSettings";
import { FloatingCard } from "@/components/FloatingCard";
import { Shell } from "@/components/Shell";
import { AppGate } from "@/components/AppGate";
import { Riff as RiffNative, isAndroidApp } from "@/lib/native";
import { setState, useStore } from "@/lib/store";
import {
  clearCachedAccount,
  updateDisplayName,
  useAccount,
  useRefreshAccount,
} from "@/lib/account";
import { deleteAccount } from "@/lib/account.functions";
import { useAuth } from "@/lib/auth";

export const Route = createFileRoute("/you")({
  head: () =>
    pageMeta(
      "Settings · Riffli",
      "Manage your Google account, credits, floating assistant, permissions, notifications, privacy and personalisation.",
    ),
  component: YouPage,
});

function YouPage() {
  return (
    <AppGate>
      <Shell>
        <You />
      </Shell>
    </AppGate>
  );
}

export function You() {
  const phone = usePhoneStatus();
  const [replay, setReplay] = useState(false);
  const [changing, setChanging] = useState(false);
  const s = useStore();
  const account = useAccount();
  const refresh = useRefreshAccount();
  const { signOut } = useAuth();
  const avatar = account.data?.avatarUrl;
  const [editingName, setEditingName] = useState(false);
  const [nameInput, setNameInput] = useState("");
  const [savingName, setSavingName] = useState(false);
  const [showDeleteModal, setShowDeleteModal] = useState(false);
  const [deleteConfirmText, setDeleteConfirmText] = useState("");
  const [deletingAccount, setDeletingAccount] = useState(false);

  const startEditName = () => {
    setNameInput(account.data?.displayName || "");
    setEditingName(true);
  };

  const handleSaveName = async () => {
    const clean = nameInput.trim();
    if (!clean) {
      toast.error("Please enter a valid name");
      return;
    }
    setSavingName(true);
    try {
      await updateDisplayName(clean);
      await refresh();
      setEditingName(false);
      toast.success("Display name updated");
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not update name");
    } finally {
      setSavingName(false);
    }
  };

  const handleDeleteAccount = async () => {
    if (deleteConfirmText.trim().toUpperCase() !== "DELETE") {
      toast.error('Type "DELETE" to confirm');
      return;
    }
    setDeletingAccount(true);
    try {
      await deleteAccount();
      if (isAndroidApp()) {
        await RiffNative.stop().catch(() => {});
        await RiffNative.clearAuthTokens().catch(() => {});
      }
      clearCachedAccount();
      try {
        localStorage.removeItem("riffli-state-v1");
      } catch {
        /* Finish signing out even when local storage is disabled. */
      }
      setShowDeleteModal(false);
      toast.success("Your Riffli account and data have been deleted.");
      await signOut();
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not delete account right now");
    } finally {
      setDeletingAccount(false);
    }
  };

  if (replay)
    return (
      <div className="fixed inset-0 z-[70] overflow-auto bg-background">
        <Onboarding
          signedIn
          onExit={() => setReplay(false)}
          onComplete={() => {
            setReplay(false);
            void refresh();
          }}
        />
      </div>
    );
  return (
    <div className="rt-settings">
      <header>
        <h1>Settings</h1>
      </header>
      <div className="flex items-center gap-3">
        {avatar ? (
          <img
            src={avatar}
            alt="Your Google profile"
            className="size-14 shrink-0 rounded-full border-2 border-card shadow-sm"
          />
        ) : (
          <span className="grid size-14 shrink-0 place-items-center rounded-full bg-secondary">
            <UserRound className="size-6" />
          </span>
        )}
        <div className="min-w-0 flex-1">
          {editingName ? (
            <div className="flex items-center gap-1.5">
              <input
                value={nameInput}
                onChange={(e) => setNameInput(e.target.value.slice(0, 60))}
                onKeyDown={(e) => {
                  if (e.key === "Enter") handleSaveName();
                  if (e.key === "Escape") setEditingName(false);
                }}
                autoFocus
                placeholder="Your name"
                className="h-10 min-w-0 flex-1 rounded-xl border border-primary bg-card px-3 text-base font-bold outline-hidden"
              />
              <button
                type="button"
                disabled={savingName}
                onClick={handleSaveName}
                aria-label="Save name"
                className="press grid size-9 shrink-0 place-items-center rounded-full bg-primary text-primary-foreground"
              >
                <Check className="size-4" />
              </button>
              <button
                type="button"
                disabled={savingName}
                onClick={() => setEditingName(false)}
                aria-label="Cancel"
                className="press grid size-9 shrink-0 place-items-center rounded-full bg-muted text-foreground"
              >
                <X className="size-4" />
              </button>
            </div>
          ) : (
            <div className="flex items-center gap-2">
              <h2 className="truncate text-xl font-bold">
                {account.data?.displayName || "Your account"}
              </h2>
              <button
                type="button"
                onClick={startEditName}
                aria-label="Edit display name"
                className="press grid size-8 shrink-0 place-items-center rounded-full bg-[#FFF0EA] text-[#D94A27] border border-[#F6B8A6]/70"
              >
                <Pencil className="size-3.5" />
              </button>
            </div>
          )}
          <p className="truncate text-xs font-bold text-muted-foreground">
            {account.session?.user.email}
          </p>
        </div>
      </div>

      <Link to="/pro" className="rt-wallet">
        <div className="flex items-center justify-between">
          <span className="flex items-center gap-2 font-black">
            <Coins className="size-5 text-warm-foreground" />
            {account.data?.balance ?? 0} credits
          </span>
          <span className="flex items-center gap-1 text-sm font-bold text-warm-foreground">
            Top up
            <ChevronRight className="size-4" />
          </span>
        </div>
        <p className="mt-2 text-xs font-bold text-warm-foreground">
          One-time packs · No subscription
        </p>
      </Link>

      {(account.data?.transactions.length ?? 0) > 0 && (
        <details className="mt-3 rounded-2xl bg-card p-4">
          <summary className="flex cursor-pointer items-center gap-2 text-sm font-extrabold">
            <History className="size-4" />
            Recent credit activity
          </summary>
          <div className="mt-3 space-y-2">
            {account.data!.transactions.slice(0, 8).map((t) => (
              <div key={t.id} className="flex justify-between gap-3 text-xs">
                <span className="font-semibold text-muted-foreground">
                  {t.description}
                  <time className="mt-0.5 block text-[11px] font-medium" dateTime={t.created_at}>
                    {new Date(t.created_at).toLocaleString(undefined, {
                      day: "numeric",
                      month: "short",
                      year: "numeric",
                      hour: "numeric",
                      minute: "2-digit",
                    })}
                  </time>
                </span>
                <span
                  className={`shrink-0 font-black ${t.amount > 0 ? "text-accent-foreground" : "text-foreground"}`}
                >
                  {t.amount > 0 ? "+" : ""}
                  {t.amount}
                </span>
              </div>
            ))}
          </div>
        </details>
      )}

      <h2 className="rt-section">On your phone</h2>
      <FloatingCard phone={phone} />
      <PermissionSettings phone={phone} />
      <h2 className="rt-section">Make it yours</h2>
      <div className="rt-rows">
        <button type="button" onClick={() => setReplay(true)}>
          <RotateCcw />
          <span>
            Replay tour & personalise
            <small>
              {s.language === "Auto" ? "Auto language" : s.language} ·{" "}
              {s.style === "Auto" ? "Auto tone" : s.style} · {s.length}
            </small>
          </span>
          <ChevronRight />
        </button>
        <button
          type="button"
          role="switch"
          disabled={changing}
          aria-checked={s.autoMemory}
          onClick={async () => {
            const next = !s.autoMemory;
            setChanging(true);
            try {
              if (phone.native) await RiffNative.setAutoMemory({ enabled: next });
              setState({ autoMemory: next });
            } catch {
              toast.error("Couldn’t update memory. Please try again.");
            } finally {
              setChanging(false);
            }
          }}
        >
          <Brain />
          <span>
            Auto-memory<small>Save creator context and preferences</small>
          </span>
          <i className="rt-check-switch" />
        </button>
        <Link to="/android">
          <BookOpen />
          <span>
            Using Riffli<small>Bubble, commands and troubleshooting</small>
          </span>
          <ChevronRight />
        </Link>
      </div>
      <h2 className="rt-section">Privacy & account</h2>
      <div className="rt-rows">
        <Link to="/privacy">
          <ShieldCheck />
          <span>Privacy policy</span>
          <ChevronRight />
        </Link>
        <Link to="/terms">
          <FileText />
          <span>Terms & Accessibility use</span>
          <ChevronRight />
        </Link>
      </div>
      <p className="rt-privacy-note">
        A tap or voice request may send visible text and images to the AI service. You review drafts
        before sending.
      </p>

      <Button
        variant="ghost"
        onClick={() => signOut()}
        className="mt-6 flex h-13 w-full items-center justify-center gap-2 rounded-2xl bg-muted font-extrabold text-foreground"
      >
        <LogOut className="size-4" />
        Sign out
      </Button>

      <Button
        variant="ghost"
        onClick={() => {
          setDeleteConfirmText("");
          setShowDeleteModal(true);
        }}
        className="mt-2.5 flex h-12 w-full items-center justify-center gap-2 rounded-2xl border border-destructive/30 bg-destructive/5 text-sm font-extrabold text-destructive"
      >
        <Trash2 className="size-4" />
        Delete account
      </Button>

      <section className="mt-6 rounded-3xl border border-border/80 bg-card p-4 shadow-xs">
        <h2 className="text-sm font-black tracking-tight text-foreground">
          How Riff Assistant Works
        </h2>
        <p className="mt-1 text-xs font-semibold leading-relaxed text-muted-foreground">
          Use voice or type in the floating bubble for fast everyday actions. Advanced multi-app
          automations are coming soon.
        </p>
        <div className="mt-3 space-y-2 text-xs font-semibold text-foreground/90">
          <div className="rounded-2xl bg-muted/50 px-3 py-2">
            <span className="font-extrabold text-[#EE5336]">Quick Actions:</span> Open apps, Scroll
            / Fast scroll, Swipe, Search, Click / Tap, Play / Pause, Back &amp; Home
          </div>
          <div className="rounded-2xl bg-muted/50 px-3 py-2">
            <span className="font-extrabold text-[#EE5336]">Live Floating Tools:</span> Timers
            (&ldquo;2 min timer&rdquo;), Time Tracker (&ldquo;start time tracker&rdquo;), Step
            Counter (&ldquo;count my steps&rdquo;), Reel Counter (&ldquo;count my reels&rdquo;)
          </div>
          <div className="rounded-2xl bg-muted/50 px-3 py-2">
            <span className="font-extrabold text-[#EE5336]">Smart Replies:</span> Automatically
            matches the chat or comment language. Customize tone &amp; language anytime on the Reply
            screen.
          </div>
        </div>
      </section>

      <p className="mt-4 text-center text-xs font-semibold text-muted-foreground">
        Sign out keeps your credits safe. Delete account permanently removes all your cloud data.
      </p>

      {showDeleteModal && (
        <div className="fixed inset-0 z-50 grid place-items-center bg-black/55 px-5 backdrop-blur-xs">
          <div className="w-full max-w-sm rounded-3xl border border-border bg-card p-6 shadow-2xl">
            <div className="flex items-center gap-2.5 text-destructive">
              <AlertTriangle className="size-5 shrink-0" />
              <h3 className="text-lg font-black">Delete Riffli account?</h3>
            </div>
            <p className="mt-2.5 text-sm font-semibold leading-relaxed text-muted-foreground">
              This permanently deletes your profile, remaining credits, saved replies, contacts, and
              app settings. This cannot be undone.
            </p>
            <label className="mt-4 block text-xs font-extrabold uppercase tracking-wide text-muted-foreground">
              Type DELETE to confirm
            </label>
            <input
              value={deleteConfirmText}
              onChange={(e) => setDeleteConfirmText(e.target.value)}
              placeholder="DELETE"
              autoCapitalize="characters"
              className="mt-1.5 h-11 w-full rounded-xl border border-border bg-background px-3.5 text-sm font-extrabold outline-hidden focus:border-destructive"
            />
            <div className="mt-5 flex gap-2.5">
              <Button
                variant="ghost"
                disabled={deletingAccount}
                onClick={() => setShowDeleteModal(false)}
                className="h-12 flex-1 rounded-xl bg-muted font-extrabold"
              >
                Cancel
              </Button>
              <Button
                variant="ghost"
                disabled={deletingAccount || deleteConfirmText.trim().toUpperCase() !== "DELETE"}
                onClick={handleDeleteAccount}
                className="h-12 flex-1 rounded-xl bg-destructive font-extrabold text-white disabled:opacity-40"
              >
                {deletingAccount ? "Deleting…" : "Delete forever"}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
