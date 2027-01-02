<div align="center">

<img src="docs/maatrini-banner.webp" alt="Maatrini — Maternal, Antenatal & Newborn Register" width="100%" />

# 🌸 Maatrini

**Maternal, Antenatal, Newborn & Child Immunization Register**

*One smart, pocket-sized digital register for ANMs, ASHAs, CHOs & Staff Nurses — replaces rough field notebooks, works **100% offline** in remote villages, supports **zero-server WhatsApp encrypted sync**, and **syncs seamlessly online** across your Sub-Centre team.*

<p>
  <a href="https://github.com/socialdoctor555-droid/Maatrini/releases/latest"><img src="https://img.shields.io/github/v/release/socialdoctor555-droid/Maatrini?style=for-the-badge&color=0D9488&label=Latest%20APK" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/Stable-v5.1.0-DF6589?style=for-the-badge" alt="Stable v5.1.0" />
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026–37)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Security-SQLCipher%20%2B%20AES--256%20E2EE-2563EB?style=for-the-badge&logo=sqlite&logoColor=white" alt="Encrypted Storage" />
  <img src="https://img.shields.io/badge/Cost-Free%20for%20Sub--Centres-7C3AED?style=for-the-badge" alt="Free for Sub-Centres" />
</p>

<p>
  <a href="#-why-maatrini">💡 Why Maatrini</a> ·
  <a href="#-quick-download--first-run-setup">🚀 Download &amp; Setup</a> ·
  <a href="#-step-by-step-guide-create-anm-add-ashas--log-in">👩‍⚕️ ANM &amp; ASHA Guide</a> ·
  <a href="#-visual-walkthrough-of-every-screen">📸 Visual Walkthrough</a> ·
  <a href="#-device-specs--performance">⚡ Performance</a> ·
  <a href="#-privacy--end-to-end-security">🔒 Privacy</a> ·
  <a href="CHANGELOG.md">📜 Changelog</a>
</p>

</div>

---

## 💡 Why Maatrini?

Maintaining official physical registers and updating the government JANANI portal is mandatory — yet carrying rough paper notebooks through villages leads to torn pages, missed visits, and repeated calls to ASHAs for vitals and ID copies. **Maatrini** replaces your rough field notebook with an encrypted, team-synced pocket register:

| Everyday Field Struggle | With **Maatrini v5.1.0** |
| :--- | :--- |
| Flipping through rough notebooks to find one mother | **Instant Global Search** by Name, Husband/Guardian, Mobile, or ABHA ID |
| Forgetting which newly registered mothers still need entry in the official JANANI app | **`Janani Pending` (#1 Card on Dashboard)** grouped area-wise + 1-tap **`Enrolled in Janani`** switch on every profile |
| Chasing ASHAs for hardcopies of Hb, BP, lab reports, or ID cards | **Live ASHA ↔ ANM Sync** with encrypted multi-page lab reports & automatic local photo backup |
| Large villages with multiple ASHAs or relieving/joint ANMs | **Up to 3 Co-ANMs per Sub-Centre** (equal rights) & **up to 5 ASHAs per Area** |
| Using the app across both phone and tablet | **Up to 3 Simultaneous Devices per Account** with live **Active Devices** viewer in **My Profile** |
| Slow entry & cluttered obstetric fields for 1st-time mothers | **Smart MoHFW/NHM Flow** — hides G-P-L-A clutter for 1st pregnancy; builds per-pregnancy cards for 2nd/3rd+ |
| Zero mobile signal in remote hamlets | **100% Offline-First** — save locally with zero signal; sync via **WhatsApp `.rchsync`** or **Supabase Cloud** |

---

## 🚀 Quick Download & First-Run Setup

1. **Download the APK:** Grab **`Maatrini-v5.1.0.apk`** from [**GitHub Releases (Latest)**](https://github.com/socialdoctor555-droid/Maatrini/releases/latest) and install it on Android 8.0+ (API 26–37).
   - *Upgrading from v3.x / v4.x / v5.0-beta?* Install directly over your existing app — all encrypted local records and photos stay intact.
2. **Complete First-Run Onboarding (4 Quick Steps):**
   - **Step 1 — Disclaimer & Terms:** Scroll to the bottom and tick the acknowledgement checkbox.
   - **Step 2 — Credits & Dedication:** Scroll and tick to continue.
   - **Step 3 — Visual Effects Setup (Auto-Detected):** Maatrini automatically checks your phone's RAM and Android version — pre-selecting **Low-End / Fast Mode** (Animations OFF + Blur OFF) on ≤ 4 GB RAM or Android 8–11 phones, and **Full Animations & Blur** on 6 GB+ Android 12+ devices.
   - **Step 4 — Illustrated User Guide:** Tap any screenshot to pinch-zoom (or tap **Skip** and reopen anytime from **Settings → User guide & instructions**).

---

## 👩‍⚕️ Step-by-Step Guide: Create ANM, Add ASHAs & Log In

<p align="center">
  <img src="docs/guides/guide_anm_asha_setup.webp" alt="Maatrini Team Setup — Create ANM, Invite ASHAs, Join & Active Devices" width="100%" />
</p>

### 1. Choose Your Sync Mode (*Settings → Sync Mode*)

<p align="center">
  <img src="docs/guides/guide_sync_modes.webp" alt="Maatrini Three Sync Modes — Complete Offline, WhatsApp Sync, Supabase Cloud Sync" width="88%" />
</p>

Open **Settings (⚙)** and select one of **3 mutually exclusive modes** (enabling one automatically pauses the other two to protect battery):
- **📵 Complete Offline:** 100% local encrypted SQLCipher vault — zero internet usage, zero background sync.
- **💬 WhatsApp Sync (`.rchsync`):** Free forever with zero server — set a shared **Transfer Passphrase** (confirm the 8-character **Key ID** matches on both phones) and exchange encrypted Area updates over WhatsApp or Nearby Share.
- **☁️ Supabase Cloud Team Sync:** Automatic debounced ASHA ↔ ANM sync with end-to-end encrypted ID numbers & photos and zero-idle background quiescence.

---

### 2. How to Create a Sub-Centre as a New ANM (Cloud Sync)

1. Tap **Settings (⚙) → Sync Mode → Supabase Cloud Sync → Set up / Sign in to Team Sync**.
2. Switch to the **`New ANM`** tab at the top.
3. Fill in:
   - **Sub-Centre / PHC name** *(e.g., `Koduvai Sub-Centre`)*
   - **Your full name** *(letters only — numbers are blocked automatically)*
   - **Staff Login ID:** Use a simple login ID ending in **`@maatrini.local`** *(e.g., `anm@maatrini.local` — no real email inbox required)*, or your own email address.
   - **Create password:** **6 to 12 characters** (tap the **Eye** icon to double-check your spelling).
   - **Sub-Centre Sync Passphrase (8+ chars) & Confirm:** Shared end-to-end encryption key used by your entire Sub-Centre team so ID photos decrypt cleanly on every phone. *Write it down safely!*
   - *(Recommended)* Expand **Password recovery question (optional)** and set a question + answer so you can reset a forgotten `@maatrini.local` password right inside the app.
4. Tap **`Create & start`**.
5. **Create Your Village Areas First:** Swipe right from the Dashboard (or tap **☰**) → **`Add / manage areas`** → add every village/hamlet area in your Sub-Centre before inviting ASHAs.

---

### 3. How to Invite & Add ASHAs or Co-ANMs (ANM Only)

- **Capacity:** Each Sub-Centre supports **up to 3 active Co-ANMs** (all sharing equal add, edit, and delete rights) and **up to 5 active ASHAs per village Area**.
- **Steps to Generate an Invite Code:**
  1. Swipe right from the Dashboard (or tap **☰**) → tap **`Manage ASHA & ANM staff`**.
  2. Switch to the **`Invites`** tab.
  3. Select **`ASHA invite`** (and pick her allotted **Village Area**) or **`ANM handover`** (for a joint/relieving Co-ANM).
  4. Choose expiry (`1 day`, `7 days`, or `14 days`) and tap **`Generate invite code`**.
  5. Tap **`Copy`** or **`Share`** to send the 8-character code *(e.g., `A1B2-C3D4`)* to your teammate, and share your Sub-Centre's **Sync Passphrase** separately.
- **Managing Staff Later:** Inside the **`Staff`** tab, any active ANM can assign/change an ASHA's Area, promote/demote roles between ANM and ASHA, or **Revoke** a lost/stolen phone immediately.

---

### 4. How ASHAs & Co-ANMs Join for the First Time

1. Install **Maatrini** and complete the quick onboarding steps.
2. Open **Settings (⚙) → Sync Mode → Supabase Cloud Sync → Set up / Sign in to Team Sync**.
3. Switch to the **`Join code`** tab.
4. Enter:
   - **Invite code** shared by the ANM *(e.g., `A1B2-C3D4`)*
   - **Your full name**
   - **Staff Login ID** *(e.g., `asha1@maatrini.local`)*
   - **Create password** *(6 to 12 characters)*
   - **Sub-Centre Sync Passphrase** *(must match the ANM's passphrase exactly — verify the 8-character **Key ID** matches in **My Profile**)*
   - *(Recommended)* Set a **Password recovery question** in the collapsible section.
5. Tap **`Join & sync`**. Her allotted village area and existing mothers will download automatically.

---

### 5. Signing In on Additional Devices, Checking Active Devices & Recovery

- **Logging In on Phone + Tablet (Max 3 Simultaneous Devices):**
  - Open **Settings → Supabase Cloud Sync → Sign in** tab and enter your Staff Login ID, password, and Sub-Centre Sync Passphrase.
  - One account can stay signed in on **up to 3 devices simultaneously** *(e.g., personal phone, tablet, and work phone)*. Signing in on a **4th device** shows the active device list and asks confirmation before logging out previous devices.
- **Inspecting Active Devices (`My Profile`):**
  - Swipe right from the Dashboard → tap your **Profile card** → scroll to **Active Devices** to view the live slot count (`1 / 3`, `2 / 3`, or `3 / 3`), every device's model name, **`This device`** vs. **`Active`** badge, last active time, and sign-in date, with one-tap **Refresh active devices**.
- **Viewing/Copying Sync Passphrase or Changing Password:**
  - Open **Sidebar → My Profile → Password, Passphrase & Recovery** to reveal/copy your saved Sync Passphrase (PIN-protected when App Lock is on), change your login password (`6–12` chars), or update your Password Recovery Question.
- **Forgot Password?** Tap **`Forgot password or passphrase?`** on the Sign-In sheet to reset via your saved **Recovery Question** (works for `@maatrini.local` IDs and regular emails) or email reset link.

---

## 📸 Visual Walkthrough of Every Screen

### 📊 Dashboard — 9 Colour-Coded Area-Wise KPI Cards (`Janani Pending` First)

<p align="center">
  <img src="docs/guides/guide_dashboard.webp" alt="Maatrini Dashboard with Janani Pending first and 9 KPI cards" width="88%" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/1.%20Janani%20Pending-Amber-D97706?style=flat-square" alt="Janani Pending" />
  <img src="https://img.shields.io/badge/2.%20Due%20for%20ANC-Rose%20Pink-E11D48?style=flat-square" alt="Due for ANC" />
  <img src="https://img.shields.io/badge/3.%20Missed%20ANC-Amber%20Orange-D97706?style=flat-square" alt="Missed ANC" />
  <img src="https://img.shields.io/badge/4.%20Due%20for%20Delivery-Royal%20Blue-2563EB?style=flat-square" alt="Due for Delivery" />
  <img src="https://img.shields.io/badge/5.%20High%20Risk%20(Red%20Sticker)-Clinical%20Red-DC2626?style=flat-square" alt="High Risk" />
  <img src="https://img.shields.io/badge/6.%20PNC%20Due%20%2F%20Missed-Violet%20Purple-7C3AED?style=flat-square" alt="PNC" />
  <img src="https://img.shields.io/badge/7.%20HBNC%20Due%20%2F%20Missed-Teal%20Emerald-0D9488?style=flat-square" alt="HBNC" />
  <img src="https://img.shields.io/badge/8.%20Child%20Imm.%20Due-Sky%20Blue-0284C7?style=flat-square" alt="Child Immunization Due" />
  <img src="https://img.shields.io/badge/9.%20Imm.%20Overdue-Clinical%20Red-B91C1C?style=flat-square" alt="Immunization Overdue" />
</p>

- Every KPI drill-down list groups mothers cleanly **area-wise** with Area Name headers and per-area counts.
- **`Janani Pending` (#1 Card):** Lists all active & delivered mothers not yet marked enrolled in the official JANANI app. Open any mother's profile and flip **`Enrolled in Janani`** ON to clear her immediately.

### 🗂️ Left Side Menu, Profile Photo & Multi-ASHA Areas

<p align="center">
  <img src="docs/guides/guide_sidebar.webp" alt="Maatrini Left Side Menu — Profile, Staff Management and Areas" width="88%" />
</p>

- Single-swipe access to **My Profile** (compact ~25 KB encrypted avatar via front/rear Camera or Gallery, registration timeline, lifetime stats, **Active Devices**, and passphrase/password controls), **Manage ASHA & ANM staff** (ANM only), and all **Village Areas** displaying every allotted ASHA name.

### 🤰 Smart PW Registration, Conditional Obstetric Flow & Multi-Page Lab Reports

<p align="center">
  <img src="docs/guides/guide_register_reports.webp" alt="Maatrini PW Registration and Multi-Page Lab Reports" width="88%" />
</p>

- **Exact Identity & Contact Sequence:** Area → Name → Husband/Guardian → Mandatory DOB *(auto-calculates Age)* → Caste → Mobile *(10 digits)* → Optional ID *(12 digits)* → ABHA ID *(14 digits)* → **Blood group** *(non-blocking; Rh-negative auto-flags High Risk)*.
- **MoHFW/NHM Conditional Obstetric Flow:** Tap **`1st Pregnancy`** to skip G-P-L-A clutter completely, or tap **`2nd or More`** to fill structured **Previous Pregnancy 1, 2…** cards (Live birth, Abortion, Stillbirth, Neonatal loss, delivery mode, date, birth weight, and MoHFW complications) with automatic **G-P-L-A** calculation and PMSMA alerts.
- **Multi-Page Lab Reports:** Attach 3–4+ lab/USG report pages (`P1, P2, P3…`) inside ANC, PNC, and HBNC visits with a pinch-zoom viewer.

### 👶 Child Health, RBSK 2.0, HBYC & National Immunization Schedule (NIS · UIP)

<p align="center">
  <img src="docs/guides/guide_child_nis.webp" alt="Maatrini Child Health and National Immunization Schedule Tab" width="88%" />
</p>

- Dedicated **Child & Vaccine** tab mapped directly inside each delivered mother's profile — tracking birth weight (auto ELBW/VLBW/LBW), length, APGAR, Vit-K, early breastfeeding, **RBSK 2.0 (4Ds)**, **HBYC (Months 3, 6, 9, 12, 15)**, and every India **NIS vaccine** from Birth to 16 years.

### 🔔 Smart Notification Center & Swipe-Left Clear

<p align="center">
  <img src="docs/guides/guide_notifications.webp" alt="Maatrini Smart Notification Center with Swipe-Left to Clear" width="88%" />
</p>

- Area-wise ASHA sync updates (`+N New PW` & visit badges), 1-row-per-mother consolidated due/overdue alerts, and smooth **swipe-left to clear** with Undo.

### ⚙️ Security, 72-Hour Auto-Backups, Appearance & Performance Controls

<p align="center">
  <img src="docs/guides/guide_security_settings.webp" alt="Maatrini Security, Auto-Backups, Appearance and Animations Settings" width="88%" />
</p>

- **6 Accent Palettes** (`Pink`, `Blue`, `Teal`, `Green`, `Lavender`, `Peach`) + **4 Surface Modes** (`Light`, `Grey Black`, `Pitch Black`, `System`).
- **72-Hour Rolling Encrypted Auto-Backups (`.rchbak`)** + one-tap **de-identified CSV export** for PHC reporting.
- **Settings → Animations & Blur:** Switch anytime between `No animation`, `Minimal`, and `Complete`, plus an independent **Blur & glass effects** toggle.

---

## ⚡ Device Specs & Performance

Maatrini uses only **~54–64 MB RAM (PSS)**, **~6.9 MB** ARM-only release APK, **0.0% idle CPU**, and **zero-idle post-sync quiescence** (cancelling queued workers, closing idle sockets, and trimming caches automatically when backgrounded):

| Experience Tier | Recommended In-App Setting | RAM | Android OS |
| :--- | :--- | :--- | :--- |
| **Butter-Smooth 90–120 Hz** | **Complete** + **Blur ON** | **8 GB+** | Android 13–17 (`arm64-v8a`) |
| **Smooth 60 Hz** | **Complete** + **Blur ON** | **6 GB** | Android 12+ (API 31+) |
| **Budget Field Phones (No Lag)** | **Minimal** or **No animation** + **Blur OFF** *(auto-recommended on first run)* | **2–4 GB** *(incl. Android Go)* | Android 8.0–16 (API 26+) |

---

## 🔒 Privacy & End-to-End Security

- 🔐 **Encrypted Local Vault:** Room v7 database encrypted with **SQLCipher (AES-256)**; local keys protected by hardware-backed **Android Keystore (`AES/GCM/NoPadding`)**.
- 🛡️ **Client-Side E2EE + Ephemeral Cloud Photo Relay:** Optional ID numbers and compressed photos are encrypted on-device with **AES-256-GCM** using your shared **Sub-Centre Sync Passphrase** before upload; cloud photo copies auto-clear once backed up locally by teammates.
- 🚫 **Zero UIDAI / Online Verification:** ID fields and card photos are strictly optional, masked by default, excluded from search and CSV exports, kept out of public Gallery/MediaStore, and perform zero UIDAI/e-KYC calls.
- 🔒 **App Lock & Account Controls:** Optional 4–6 digit PIN + biometric unlock with 60-second background auto re-lock, `android:allowBackup="false"`, HTTPS-only `network_security_config`, max 3 simultaneous devices per account with **Active Devices** visibility in **My Profile**, and instant ANM lost-phone revocation.

---

<details>
<summary><strong>🩺 Clinical Defaults (ANC, PNC, HBNC, NIS &amp; High-Risk Rules)</strong></summary>

<br />

All schedules and high-risk thresholds live in auditable pure-Kotlin domain modules: [`ClinicalRules.kt`](app/src/main/kotlin/org/rch/register/domain/ClinicalRules.kt), [`ObstetricHistory.kt`](app/src/main/kotlin/org/rch/register/domain/ObstetricHistory.kt), [`ChildHealth.kt`](app/src/main/kotlin/org/rch/register/data/sync/ChildHealth.kt), and [`InputValidators.kt`](app/src/main/kotlin/org/rch/register/domain/InputValidators.kt). Always verify against your current state NHM circular, MoHFW protocols, U-WIN, and ICMR guidance before live field use.

| Care Stage | Default Schedule / Rule |
| :--- | :--- |
| **Core ANC Visits** | Visit 1: `0–12w` · Visit 2: `14–26w` · Visit 3: `28–34w` · Visit 4: `36–40w` |
| **Late Registration** | Earlier unregistered windows are not flagged as missed by default |
| **Mother PNC** | Days `1`, `3`, `7`, `14`, `28`, and `42` |
| **Newborn HBNC** | **Institutional:** 6 visits (`3, 7, 14, 21, 28, 42`) · **Home:** 7 visits (`1, 3, 7, 14, 21, 28, 42`) · Days 3 & 7 flagged as joint ANM/CHO visits |
| **Child Health & NIS** | RBSK 2.0 (4Ds screening), HBYC (Months `3, 6, 9, 12, 15`), and India NIS (`Birth` through `16 years`, optional JE-endemic toggle) |
| **High-Risk Triggers** | Age `< 19` or `> 35`, para `> 4`, height `< 145 cm`, underweight/obesity, Rh-negative, HIV/HBsAg/Syphilis positive, twins/multiple, prior LSCS/stillbirth/neonatal loss/pre-eclampsia/PPH/obstructed labour, short `< 18 mo` spacing, chronic illness, Hb `< 11` (urgent `< 7`), BP `>= 140/90` (urgent `>= 160/110`), abnormal sugar, urine albumin `1+`+, or manual override |
| **Td Reminder** | Single Td-Booster if 2 prior doses were given within 3 years of last delivery; otherwise Td-1 & Td-2 (`>= 28` days apart) |

</details>

<details>
<summary><strong>🛠️ Developer Tech Stack, Build Secrets &amp; Automated Releases</strong></summary>

<br />

- **Stack:** Kotlin `2.3.21` · Jetpack Compose (Cupertino UI, zero Material 3 bloat) · Room v7 + SQLCipher `4.19.1` · CameraX `1.6.0` · OkHttp `5.5.1` · R8 Full Mode + ARM-only 16 KB ELF-aligned release builds (`~6.9 MB`) + ART Baseline/Startup Profiles · Supabase (`ap-south-1` Mumbai) · Package `org.rch.register.sync`
- **GitHub Actions Secrets** (*Settings → Secrets and variables → Actions*):
  - Signing: `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
  - Sync backend: `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`
- **Automated Releases:** Push a tag starting with `v*` (e.g., `v5.1.0` for Stable Latest) or `sync-v*` (e.g., `sync-v5.1.1-beta` for Pre-release) to build, run all JVM unit tests, verify permissions & 16 KB ELF alignment, attach `Maatrini-<version>.apk`, and populate release notes automatically from `RELEASE_NOTES.md`.

</details>

---

## 📜 Disclaimer & Credits

> [!IMPORTANT]
> **Independent, Unofficial Tool:** `Maatrini` is **not** a clone of, affiliated with, endorsed by, or maintained by the Ministry of Health and Family Welfare (MoHFW), the Government of India, or any official government portal/app (including JANANI, RCH, U-WIN, or ANMOL). Users remain solely responsible for complying with applicable Indian data-protection and patient-confidentiality laws (including the DPDP Act, IT Act, and Aadhaar Act).

<div align="center">

💖 **Dedicated to all ANMs, ASHAs, CHOs, and frontline nurses** in gratitude for their tireless care of mothers and newborns.

✨ Built with help from **Gemini AI**  
👨‍💻 Developed by **[socialdoctor555](https://github.com/socialdoctor555-droid)** in association with **stoned420** on GitHub

<sub>Built with care for safer pregnancies and healthier beginnings.</sub>

</div>
