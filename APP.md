# Riffli Android APK — Complete Publish & Build Guide

Is guide mein **Publish → GitHub Connect → `RIFFLI_URL` Set → GitHub Actions Build → APK Download** ke saare exact steps diye hain.

---

## Step 1: Lovable App Publish karo

1. Lovable editor ke top-right mein **Publish** button par click karo.
2. **Publish** confirm karo aur apna live HTTPS URL copy kar lo (jaise `https://riffli.lovable.app`).
3. Ek baar browser mein wo URL khol kar check karo ki app open ho rahi hai aur reply generate ho raha hai.

> **Kyun zaroori hai?** Android APK aapke live published URL ko load karta hai aur floating bubble usi URL ke `/api/reply` se real-time AI replies lata hai.

---

## Step 2: GitHub Repository Connect karo

1. Lovable mein **Project Settings → Git** open karo (ya chat input ke `+` menu → **Project → GitHub**).
2. Apna GitHub account connect karo aur **Create repository** par click karo.
3. Sync complete hone ke baad GitHub par apni nayi repository open karo.

---

## Step 3: `RIFFLI_URL` Repository Variable Set karo

1. Apni GitHub repository mein **Settings** tab open karo.
2. Left sidebar mein **Secrets and variables → Actions** par click karo.
3. **Variables** tab select karo (Secrets nahi, **Variables**).
4. **New repository variable** par click karo:
   - **Name:** `RIFFLI_URL`
   - **Value:** Aapka published HTTPS URL (e.g. `https://riffli.lovable.app`) — end mein `/` mat lagana.
5. **Add variable** par click karo.

---

## Step 4: GitHub Actions se APK Build chalao

1. GitHub repository mein **Actions** tab open karo.
2. Left side mein **Build Riffli APK** workflow par click karo.
3. Right side mein **Run workflow → Run workflow** par click karo.
4. 2–4 minute wait karo jab tak green checkmark (✓) na aa jaye.

---

## Step 5: APK Download & Phone mein Install karo

1. Complete hue workflow run par click karo.
2. Neeche **Artifacts** section mein **riffli-debug-apk** par click karke ZIP download karo.
3. ZIP unzip karo — andar `app-debug.apk` milega.
4. `app-debug.apk` apne Android phone par bhejo aur tap karke install karo (agar prompt aaye to **Install from unknown sources** allow karo).

---

## Step 6: Phone mein Floating Riff ON karo

1. Phone mein **Riffli** app kholo.
2. **Settings → Permissions** (ya `/setup`) mein jaakar 3 permissions allow karo:
   - **Display over other apps** (floating bubble ke liye)
   - **Background running** (taaki bubble band na ho)
   - **Riff screen reading** (Accessibility — sirf bubble tap karne par chat padhne aur reply box mein dalne ke liye; Send aap khud press karoge)
3. Ab WhatsApp, Instagram, ya Tinder kholo, floating Riff bubble par tap karo, aur real-time AI reply (ya offline quick reply) ek tap mein chat box mein add karo!