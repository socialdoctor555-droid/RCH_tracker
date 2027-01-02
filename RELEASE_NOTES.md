## 🌸 Maatrini v5.1.0 — Stable Release

**Maatrini** *(formerly e-Maatrini)* is now officially at **v5.1.0 Stable** — a fast, offline-first, end-to-end encrypted Maternal, Antenatal, Newborn & Child Immunization register built for **ANMs, ASHAs, CHOs, and Staff Nurses**.

> **Seamless Upgrade:** Package ID (`org.rch.register.sync`) is unchanged — **v5.1.0** installs directly over existing v3.x, v4.x, and v5.0-beta builds while preserving all local records and encrypted photos.

---

### ✨ Complete Highlights in v5.1.0 (Since v4.0.2 Stable)

#### 🏷️ Final Branding & Janani Enrollment Tracker
- **Official Name — Maatrini:** Renamed cleanly from `e-Maatrini` to **Maatrini** across the launcher, Dashboard, Sidebar, Settings, User Guide, About screen, `.rchsync` & `.rchbak` export filenames, CSV exports, GitHub Releases, and documentation.
- **`Janani Pending` (#1 Dashboard Card):** Placed first on the Dashboard, opening a searchable **area-wise grouped list** of active and delivered mothers not yet marked enrolled in the official JANANI app.
- **1-Tap `Enrolled in Janani` Profile Switch:** Placed directly between `Edit` / `Change status` and the `Profile & ID` tab bar on every mother's profile — toggling it ON clears her from `Janani Pending` immediately and syncs across ANM & ASHA devices.

#### 🤰 Smarter Registration Flow & Strict Clinical Validation (MoHFW / NHM Guided)
- **Guided 1st vs. 2nd+ Pregnancy Flow:** Asks **"Is this her 1st pregnancy?"** right after Identity & contact — hiding G-P-L-A clutter for first-time mothers (`Primigravida`) while dynamically generating **Previous Pregnancy 1, 2…** cards (outcome, delivery mode, date, birth weight, MoHFW complications) with automatic **G-P-L-A** calculation and **PMSMA high-risk alerts** for multigravida mothers.
- **Streamlined Identity Sequence + Blood Group:** Ordered cleanly as *Area → Name → Husband/Guardian → Mandatory DOB (auto-calculates Age) → Caste → Mobile (10 digits) → Optional ID (12 digits) → ABHA ID (14 digits) → Blood group* (non-blocking; Rh-negative auto-flags High Risk).
- **Hard Input Guards & Wheel Pickers:** Rejects digits in person/staff/child names, enforces exact digit caps (`10` Mobile, `14` ABHA/U-WIN, `12` optional ID) and safe vital ranges, and introduces smooth **Cupertino scrolling wheel pickers**.

#### 👥 Expanded Sub-Centre Team Governance & Multi-Device Access
- **Up to 3 Simultaneous Devices per Account:** Raised per-account simultaneous login limit to **3 devices** (signing in on a 4th device displays active devices and prompts before logging out previous devices).
- **Active Devices Inspector in My Profile:** View live device count (`1/3 – 3/3`), device model names, `This device` vs. `Active` badges, last active times, and sign-in dates right inside **My Profile**.
- **Joint Co-ANMs (Max 3) & Multi-ASHA Areas (Max 5):** Up to **3 active ANMs** per Sub-Centre with equal add, edit, and delete rights (including **ANM-only mother deletion** with sync cascade), and up to **5 active ASHAs** allotted to a single large Area (all ASHA names shown cleanly in the Sidebar).
- **6–12 Character Password Policy:** Enforced `6–12` character passwords across **New ANM**, **Join code**, **Change login password**, and **Forgot password** self-service recovery.
- **Ephemeral Peer Photo Relay:** Photos automatically back up locally to receiving teammates and clear from free-tier cloud storage; newly signed-in or formatted phones automatically request and restore missing photos from teammates.

#### 👶 Child Health, NIS Immunization & Smart Notification Center
- **Child & Vaccine Tab (Mapped Inside Mother's Profile):** Tracks birth anthropometry (auto ELBW/VLBW/LBW), APGAR, Vit-K, early breastfeeding, **RBSK 2.0 (4Ds)**, **HBYC (3–15 mo)**, and the full India **National Immunization Schedule (NIS · UIP)** from Birth through 16 years.
- **9 Area-Wise Dashboard KPI Cards:** **Janani Pending** (first), **Due for ANC**, **Missed ANC**, **Delivery Due**, **High Risk**, **PNC Due**, **HBNC Due**, **Child Immunization Due (3-day window)**, and **Immunization Overdue**.
- **Smart Notification Center:** Area-wise ASHA/Team sync updates (`+N New PW` & visit badges), compact 1-row-per-mother due/overdue alerts, and smooth **swipe-left to clear** with Undo.
- **My Profile & Compact Avatar:** Single-swipe Sidebar access to registration date, login method, active days, lifetime register totals, ~25 KB encrypted avatar (Camera with Flip / Gallery), PIN-gated Sync Passphrase viewer, and self-service Recovery Question.

#### ⚡ 120 Hz Smoothness, Low-RAM Auto-Detect & Zero-Idle Battery Quiescence
- **66% Fewer Janky Frames (Verified at 120 Hz):** Deferred Compose animation reads out of Composition into layout/draw/`graphicsLayer` phases, moved sidebar blur to single-pass native Android 12+ `BlurEffect`, and added settle-once scroll motion (`90th-percentile frame time: 7 ms`, `0.0% idle CPU`, `~54 MB PSS`).
- **Auto Low-RAM Detection (Onboarding Step 3):** Automatically detects ≤ 4 GB RAM or Android 8–11 phones on first run and pre-selects **Low-End / Fast Mode** (Animations OFF + Blur OFF), adjustable anytime in **Settings → Animations & Blur**.
- **Zero-Idle Post-Sync Quiescence:** Cancels queued sync workers once synced, evicts idle TLS sockets, trims photo bitmap caches, and passively checkpoints SQLite WAL on background (`onStop()`).
- **Zero-Warning Clean Build & Expanded ART Profiles:** Resolved all Kotlin compiler warnings, removed unused legacy code/strings, expanded ART Baseline & Startup Profiles to cover all v5.1 screens, and verified 16 KB ELF alignment + ARM-only release packaging.

---

### 🛠️ Supabase SQL Setup (Cloud Team Sync Users Only)
If upgrading an existing Supabase project from v4.x, run these idempotent scripts once in **Supabase Dashboard → SQL Editor**:
1. `supabase_photo_relay.sql` *(ephemeral cloud photo relay)*
2. `supabase_v5_beta_limits_and_devices.sql` *(3 Co-ANMs, 5 ASHAs/Area & device registry)*
3. `supabase_v5_3_devices_and_password_policy.sql` *(3 simultaneous devices, Profile active devices list & 6–12 char recovery rule)*

### 📦 Download
Download **`Maatrini-v5.1.0.apk`** from **Assets** below and install on Android 8.0+ (API 26–37).
