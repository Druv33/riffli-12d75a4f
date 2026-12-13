import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute, Link } from "@tanstack/react-router";
import { useState } from "react";
import { toast } from "sonner";
import { Coins, RotateCcw, ShieldCheck, ChevronRight, Sparkles, BookOpen, LogOut, Bell, UserRound, FileText, History, Pencil, Check, X } from "lucide-react";
import { PermissionSettings } from "@/components/PermissionSettings";
import { FloatingCard } from "@/components/FloatingCard";
import { Shell } from "@/components/Shell";
import { AppGate } from "@/components/AppGate";
import { Riff as RiffNative, isAndroidApp } from "@/lib/native";
import { setState } from "@/lib/store";
import { savePersonalisation, updateDisplayName, useAccount, useRefreshAccount } from "@/lib/account";
import { useAuth } from "@/lib/auth";

export const Route = createFileRoute("/you")({
  head: () => pageMeta("Settings · Riffli", "Manage your Google account, credits, floating assistant, permissions, notifications, privacy and personalisation."),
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

function You() {
  const account = useAccount();
  const refresh = useRefreshAccount();
  const { signOut } = useAuth();
  const avatar = account.data?.avatarUrl;
  const [editingName, setEditingName] = useState(false);
  const [nameInput, setNameInput] = useState("");
  const [savingName, setSavingName] = useState(false);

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

  return (
    <>
      <div className="flex items-center gap-3">
        {avatar ? (
          <img src={avatar} alt="Your Google profile" className="size-14 shrink-0 rounded-full border-2 border-card shadow-sm" />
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
              <h1 className="truncate text-[26px] font-black">{account.data?.displayName}</h1>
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
          <p className="truncate text-xs font-bold text-muted-foreground">{account.session?.user.email}</p>
        </div>
      </div>

      <h2 className="section-label mt-6">Credit wallet</h2>
      <Link to="/pro" className="block rounded-[22px] bg-butter p-5">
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
        <p className="mt-2 text-xs font-bold text-warm-foreground">No subscription · credits never expire · Google Play</p>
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
                <span className="font-semibold text-muted-foreground">{t.description}</span>
                <span className={`shrink-0 font-black ${t.amount > 0 ? "text-accent-foreground" : "text-foreground"}`}>
                  {t.amount > 0 ? "+" : ""}
                  {t.amount}
                </span>
              </div>
            ))}
          </div>
        </details>
      )}

      <h2 className="section-label mt-6">Floating assistant</h2>
      <FloatingCard />
      <PermissionSettings />

      <h2 className="section-label mt-6">Assistant controls</h2>
      <div className="divide-y divide-border">
        <Link to="/apps" className="flex min-h-16 items-center gap-3 py-3">
          <Sparkles className="size-5" />
          <span className="flex-1 text-sm font-semibold">Apps, modes &amp; personal style</span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Link>
        <Button
          variant="ghost"
          onClick={async () => {
            if (!isAndroidApp()) {
              toast("Open Riffli on Android to allow phone notifications");
              return;
            }
            try {
              await RiffNative.requestNotifications();
              toast.success("Notification permission requested");
            } catch {
              toast.error("Allow notifications from Android App Info");
            }
          }}
          className="flex min-h-16 w-full items-center gap-3 py-3 text-left"
        >
          <Bell className="size-5" />
          <span className="flex-1 text-sm font-semibold">Phone notifications</span>
          <span className="text-xs font-bold text-muted-foreground">Credit &amp; bubble alerts</span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Button>
        <Button
          variant="ghost"
          onClick={async () => {
            setState({ onboarded: false });
            try {
              await savePersonalisation(false);
              location.assign("/");
            } catch {
              toast.error("Could not restart personalisation");
            }
          }}
          className="flex min-h-16 w-full items-center gap-3 py-3 text-left"
        >
          <RotateCcw className="size-5" />
          <span className="flex-1 text-sm font-semibold">Redo personalisation</span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Button>
        <Link to="/android" className="flex min-h-16 items-center gap-3 py-3">
          <BookOpen className="size-5" />
          <span className="flex-1 text-sm font-semibold">Android setup &amp; troubleshooting</span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Link>
      </div>

      <h2 className="section-label mt-6">Privacy &amp; legal</h2>
      <div className="divide-y divide-border">
        <Link to="/privacy" className="flex min-h-14 items-center gap-3">
          <ShieldCheck className="size-5" />
          <span className="flex-1 text-sm font-semibold">Privacy Policy</span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Link>
        <Link to="/terms" className="flex min-h-14 items-center gap-3">
          <FileText className="size-5" />
          <span className="flex-1 text-sm font-semibold">Terms &amp; Accessibility disclosure</span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Link>
      </div>

      <p className="mt-4 rounded-2xl border border-border bg-accent/70 p-4 text-sm font-semibold leading-relaxed text-muted-foreground">
        Your account data is isolated per Google user. Visible screen text is sent to AI only when you tap Riff; Riff never sends a message without your review.
      </p>

      <Button
        variant="ghost"
        onClick={() => signOut()}
        className="mt-6 flex h-13 w-full items-center justify-center gap-2 rounded-2xl bg-muted font-extrabold text-destructive"
      >
        <LogOut className="size-4" />
        Sign out
      </Button>
      <p className="mt-3 text-center text-xs font-semibold text-muted-foreground">
        Your credits and personal data stay safe for your next sign-in.
      </p>
    </>
  );
}
