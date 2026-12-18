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
  Sparkles,
  BookOpen,
  LogOut,
  Bell,
  UserRound,
  FileText,
  History,
  Pencil,
  Check,
  X,
  Trash2,
  AlertTriangle,
  Brain,
  Crown,
} from "lucide-react";
import { PermissionSettings } from "@/components/PermissionSettings";
import { FloatingCard } from "@/components/FloatingCard";
import { Shell } from "@/components/Shell";
import { AppGate } from "@/components/AppGate";
import { Riff as RiffNative, isAndroidApp } from "@/lib/native";
import { setState, useStore } from "@/lib/store";
import { clearCachedAccount, savePersonalisation, updateDisplayName, useAccount, useRefreshAccount } from "@/lib/account";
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

function SectionHeading({ children }: { children: string }) {
  return (
    <h2 className="mt-6 mb-2 px-1 text-[11px] font-black uppercase tracking-[0.12em] text-muted-foreground">
      {children}
    </h2>
  );
}

function You() {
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
      } catch {}
      setShowDeleteModal(false);
      toast.success("Your Riffli account and data have been deleted.");
      await signOut();
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not delete account right now");
    } finally {
      setDeletingAccount(false);
    }
  };

  return (
    <div className="pb-4">
      <div className="mb-4 flex items-center justify-between">
        <h1 className="text-[28px] font-black tracking-tight">Settings</h1>
        <span className="rounded-full bg-muted px-3 py-1 text-[11px] font-extrabold text-muted-foreground">
          v2.9
        </span>
      </div>

      {/* Profile Card */}
      <div className="rounded-[22px] border border-border/70 bg-card p-4 shadow-2xs">
        <div className="flex items-center gap-3.5">
          {avatar ? (
            <img
              src={avatar}
              alt="Your Google profile"
              className="size-13 shrink-0 rounded-full border-2 border-background shadow-xs"
            />
          ) : (
            <span className="grid size-13 shrink-0 place-items-center rounded-full bg-secondary">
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
                  className="h-9 min-w-0 flex-1 rounded-xl border border-primary bg-background px-3 text-sm font-bold outline-hidden"
                />
                <button
                  type="button"
                  disabled={savingName}
                  onClick={handleSaveName}
                  aria-label="Save name"
                  className="press grid size-8 shrink-0 place-items-center rounded-full bg-primary text-primary-foreground"
                >
                  <Check className="size-4" />
                </button>
                <button
                  type="button"
                  disabled={savingName}
                  onClick={() => setEditingName(false)}
                  aria-label="Cancel"
                  className="press grid size-8 shrink-0 place-items-center rounded-full bg-muted text-foreground"
                >
                  <X className="size-4" />
                </button>
              </div>
            ) : (
              <div className="flex items-center gap-2">
                <p className="truncate text-[18px] font-black leading-tight">{account.data?.displayName}</p>
                <button
                  type="button"
                  onClick={startEditName}
                  aria-label="Edit display name"
                  className="press grid size-7 shrink-0 place-items-center rounded-full border border-[#F6B8A6]/70 bg-[#FFF0EA] text-[#D94A27]"
                >
                  <Pencil className="size-3.5" />
                </button>
              </div>
            )}
            <p className="mt-0.5 truncate text-xs font-semibold text-muted-foreground">
              {account.session?.user.email}
            </p>
          </div>
        </div>
      </div>

      {/* Credits & Pro Banner */}
      <SectionHeading>Credits &amp; packs</SectionHeading>
      <Link
        to="/pro"
        className="press block rounded-[22px] border border-[#F6B8A6]/80 bg-gradient-to-br from-[#FFF4CC] via-[#FFF0E6] to-[#FFE4D6] p-4 shadow-xs"
      >
        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <span className="grid size-11 shrink-0 place-items-center rounded-2xl bg-[#19171F] text-[#FFD76A] shadow-xs">
              <Crown className="size-5" />
            </span>
            <div>
              <div className="flex items-center gap-1.5">
                <Coins className="size-4 text-[#D94A27]" />
                <span className="text-[17px] font-black text-[#19171F]">
                  {account.data?.balance ?? 0} credits
                </span>
              </div>
              <p className="mt-0.5 text-[11.5px] font-bold text-[#6E4935]">
                No subscription · never expire · Google Play
              </p>
            </div>
          </div>
          <span className="flex shrink-0 items-center gap-1 rounded-full bg-primary px-3.5 py-2 text-xs font-black text-white shadow-2xs">
            Top up
            <ChevronRight className="size-3.5" />
          </span>
        </div>
      </Link>

      {(account.data?.transactions.length ?? 0) > 0 && (
        <details className="mt-2.5 rounded-[20px] border border-border/70 bg-card px-4 py-3">
          <summary className="flex cursor-pointer list-none items-center justify-between text-xs font-extrabold text-foreground">
            <span className="flex items-center gap-2">
              <History className="size-4 text-primary" />
              Recent credit activity
            </span>
            <ChevronRight className="size-4 text-muted-foreground" />
          </summary>
          <div className="mt-3 space-y-2 border-t border-border/60 pt-3">
            {account.data!.transactions.slice(0, 8).map((t) => (
              <div key={t.id} className="flex justify-between gap-3 text-xs">
                <span className="font-semibold text-muted-foreground">{t.description}</span>
                <span className={`shrink-0 font-black ${t.amount > 0 ? "text-emerald-600" : "text-foreground"}`}>
                  {t.amount > 0 ? "+" : ""}
                  {t.amount}
                </span>
              </div>
            ))}
          </div>
        </details>
      )}

      {/* Floating Assistant & Permissions */}
      <SectionHeading>Floating assistant</SectionHeading>
      <div className="space-y-2.5">
        <FloatingCard />
        <PermissionSettings />
      </div>

      {/* Grouped Preferences Card */}
      <SectionHeading>Preferences</SectionHeading>
      <div className="overflow-hidden rounded-[22px] border border-border/70 bg-card divide-y divide-border/60 shadow-2xs">
        <div className="flex items-center gap-3.5 px-4 py-3.5">
          <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-[#FFF0EA] text-[#EE5336]">
            <Brain className="size-4.5" />
          </span>
          <div className="min-w-0 flex-1">
            <p className="text-sm font-extrabold text-foreground">Auto-Memory Save</p>
            <p className="text-[11.5px] font-semibold text-muted-foreground">
              Remember accounts, niche &amp; preferences automatically
            </p>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={s.autoMemory}
            aria-label="Toggle Auto-Memory Save"
            onClick={() => {
              const next = !s.autoMemory;
              setState({ autoMemory: next });
              if (isAndroidApp()) {
                RiffNative.setAutoMemory({ enabled: next }).catch(() => {});
              }
              toast.success(next ? "Auto-Memory Save enabled" : "Auto-Memory Save turned off");
            }}
            className={`relative inline-flex h-7 w-12 shrink-0 items-center rounded-full transition-colors ${
              s.autoMemory ? "bg-[#EE5336]" : "bg-muted"
            }`}
          >
            <span
              className={`inline-block size-5 rounded-full bg-white shadow-sm transition-transform ${
                s.autoMemory ? "translate-x-6" : "translate-x-1"
              }`}
            />
          </button>
        </div>

        <Link to="/apps" className="press flex items-center gap-3.5 px-4 py-3.5">
          <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-muted text-foreground">
            <Sparkles className="size-4.5" />
          </span>
          <div className="min-w-0 flex-1">
            <p className="text-sm font-extrabold text-foreground">Apps, modes &amp; personal style</p>
            <p className="text-[11.5px] font-semibold text-muted-foreground">Choose enabled apps, tone &amp; language</p>
          </div>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Link>

        <button
          type="button"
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
          className="press flex w-full items-center gap-3.5 px-4 py-3.5 text-left"
        >
          <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-muted text-foreground">
            <Bell className="size-4.5" />
          </span>
          <div className="min-w-0 flex-1">
            <p className="text-sm font-extrabold text-foreground">Phone notifications</p>
            <p className="text-[11.5px] font-semibold text-muted-foreground">Credit &amp; floating bubble alerts</p>
          </div>
          <ChevronRight className="size-4 text-muted-foreground" />
        </button>

        <button
          type="button"
          onClick={async () => {
            setState({ onboarded: false });
            try {
              await savePersonalisation(false);
              location.assign("/");
            } catch {
              toast.error("Could not restart personalisation");
            }
          }}
          className="press flex w-full items-center gap-3.5 px-4 py-3.5 text-left"
        >
          <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-muted text-foreground">
            <RotateCcw className="size-4.5" />
          </span>
          <div className="min-w-0 flex-1">
            <p className="text-sm font-extrabold text-foreground">Redo personalisation</p>
            <p className="text-[11.5px] font-semibold text-muted-foreground">Re-run onboarding &amp; style calibration</p>
          </div>
          <ChevronRight className="size-4 text-muted-foreground" />
        </button>

        <Link to="/android" className="press flex items-center gap-3.5 px-4 py-3.5">
          <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-muted text-foreground">
            <BookOpen className="size-4.5" />
          </span>
          <div className="min-w-0 flex-1">
            <p className="text-sm font-extrabold text-foreground">Android setup &amp; troubleshooting</p>
            <p className="text-[11.5px] font-semibold text-muted-foreground">Permissions, battery &amp; bubble help</p>
          </div>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Link>
      </div>

      {/* Grouped Privacy & Legal Card */}
      <SectionHeading>Privacy &amp; legal</SectionHeading>
      <div className="overflow-hidden rounded-[22px] border border-border/70 bg-card divide-y divide-border/60 shadow-2xs">
        <Link to="/privacy" className="press flex items-center gap-3.5 px-4 py-3.5">
          <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-muted text-foreground">
            <ShieldCheck className="size-4.5" />
          </span>
          <span className="flex-1 text-sm font-extrabold text-foreground">Privacy Policy</span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Link>
        <Link to="/terms" className="press flex items-center gap-3.5 px-4 py-3.5">
          <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-muted text-foreground">
            <FileText className="size-4.5" />
          </span>
          <span className="flex-1 text-sm font-extrabold text-foreground">Terms &amp; Accessibility disclosure</span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </Link>
      </div>

      <p className="mt-3 rounded-[18px] border border-border/60 bg-accent/55 px-4 py-3 text-xs font-semibold leading-relaxed text-muted-foreground">
        Your account data is isolated per Google user. Visible screen text is sent to AI only when you tap Riff; Riff pauses automatically on 18+ or banking screens and never sends messages without your review.
      </p>

      {/* Account Actions */}
      <SectionHeading>Account</SectionHeading>
      <div className="space-y-2.5">
        <Button
          variant="ghost"
          onClick={() => signOut()}
          className="press flex h-13 w-full items-center justify-center gap-2 rounded-[18px] border border-border/70 bg-card font-extrabold text-foreground shadow-2xs"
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
          className="press flex h-12 w-full items-center justify-center gap-2 rounded-[18px] border border-destructive/30 bg-destructive/5 text-sm font-extrabold text-destructive"
        >
          <Trash2 className="size-4" />
          Delete account
        </Button>
      </div>

      <p className="mt-3 text-center text-[11.5px] font-semibold text-muted-foreground">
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
              This permanently deletes your profile, remaining credits, saved replies, contacts, and app settings. This cannot be undone.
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
