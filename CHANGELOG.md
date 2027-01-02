# Changelog

All notable changes to **Maatrini** are documented in this file.

## [5.1.0] — 2027-01-02 (Stable Release)

### Final Polish, Dashboard Priority, Repo Cleanup & Stable Packaging
- **Dashboard `Janani Pending` Moved to #1:** Moved **`Janani Pending`** to the very first card position on the Dashboard so ANMs and ASHAs see pending Janani portal enrollments immediately on opening the app (grouped area-wise on tap).
- **Complete Maatrini Branding Sweep:** Updated GitHub Release titles (`Maatrini v5.1.0`), release APK filenames (`Maatrini-v5.1.0.apk`), build artifacts (`maatrini-apk`), WhatsApp export filenames (`Maatrini_<area>_<date>.rchsync`), auto-backup prefixes (`Maatrini_Backup_*`, while continuing to prune legacy `Janani_Backup_*`), backup folder tips, About repository links (`socialdoctor555-droid/Maatrini`), and illustrated user guides.
- **Full Repository Audit, Zero-Warning Compile & ART Profile Expansion:**
  - Fixed all 11 Kotlin compiler warnings across `SyncManager`, `ClinicalRules`, `ChildHealthUi`, `MainScreen`, `ProfileUi`, and `Onboarding`.
  - Removed unused legacy Dashboard parameters (`syncRunState`, `pendingSyncCount`, `onSyncNow`, `onSendWhatsApp`, `onImportWhatsApp`), unused constants/helpers (`PreviousDeliveryOptions`, `ObstetricKeys`, `isPinkDark`), and obsolete Phase 1/6 placeholder strings.
  - Expanded `baseline-prof.txt` and `startup-prof.txt` to include all v5.1 screens (`ProfileUi`, `NotificationsUi`, `ChildHealthUi`, `CupertinoMotion`, `JananiEnrollment`, `ObstetricHistory`, `InputValidators`).
  - Optimized the README hero banner from `4.54 MB` to `~150 KB` WebP and added step-by-step illustrated ANM/ASHA setup guides under `docs/guides/`.
- **All v5.0 Beta Features Promoted to Stable:** Includes the MoHFW/NHM conditional 1st vs. 2nd+ pregnancy registration flow, Blood group in basic details, `Enrolled in Janani` profile switch, max 3 simultaneous devices per account with Active Devices inspector in My Profile, max 3 Co-ANMs & max 5 ASHAs per Area, 6–12 character password policy, ephemeral peer photo relay, ANM-only mother deletion, Child Health / RBSK / HBYC / NIS vaccination tracking, Smart Notification Center, 120 Hz zero-recomposition motion & draw-phase blur, automatic ≤ 4 GB low-RAM detection, and zero-idle post-sync quiescence.

## [5.0.4-beta] — 2027-01-02

### Janani Pending Dashboard Card & Profile Enrollment Tracker
- **Dashboard `Janani Pending` Card:** Added a live **`Janani Pending`** card to the Dashboard tracking active and delivered mothers not yet marked as enrolled in JANANI, opening into a searchable **area-wise grouped list**.
- **Mother Profile Enrollment Toggle:** Added an **`Enrolled in Janani`** switch card directly between the Profile header actions (`Edit` / `Change status`) and the `Profile & ID` tab bar — toggling it ON clears the mother from `Janani Pending` immediately and syncs automatically across ANM and ASHA devices with zero schema changes.

## [5.0.3-beta] — 2027-01-02

### Multi-Device Expansion (Max 3), Profile Active Devices & Password Policy
- **Max 3 Simultaneous Devices Per Account:** Increased the per-account simultaneous login limit from 2 to **3 devices** across Supabase (`supabase_v5_3_devices_and_password_policy.sql`) and the Android app.
- **Active Devices Inspector in My Profile:** Signed-in ANM and ASHA accounts can now view all active signed-in devices directly in **My Profile** (device count `N / 3`, device model names, `This device` vs `Active` badges, last active time, sign-in date, and one-tap refresh).
- **6–12 Character Password Policy:** Enforced a **6 to 12 character** password range across new ANM registration, invite sign-up, Change Login Password, and Forgot Password recovery (while existing signed-up accounts can still sign in cleanly).

## [5.0.2-beta] — 2027-01-01

### Branding, Battery Quiescence, Low-RAM Auto-Detect & Smart Obstetric Flow
- **Final App Name — Maatrini:** Renamed the app cleanly from `e-Maatrini` to **`Maatrini`** across headers, settings, onboarding, illustrated guides, CSV exports, and documentation.
- **Zero-Idle Background Quiescence:** After a sync completes, queued `SyncWorker` tasks are cancelled immediately, idle OkHttp TLS sockets are evicted, photo bitmap caches are trimmed, and SQLite WAL is checkpointed passively on background (`onStop()`), keeping RAM and battery draw minimal until the next open.
- **Automatic Low-RAM / Low-End Device Detection (Onboarding Step 3):** Automatically detects total RAM and Android version on fresh install or after reset, pre-selecting **Low-End / Fast Mode** (Animations OFF + Blur OFF) on phones with 4 GB RAM or less or Android 8–11.
- **Smart Conditional Pregnant Mother Registration Flow (MoHFW / NHM Guided):**
  - Reordered **Identity & Contact** cleanly: Area, Name, Husband/Guardian, mandatory DOB, auto-calculated Age, Caste, Mobile (10 digits), optional ID (12 digits), ABHA ID (14 digits), and Blood group (can still register without selecting it).
  - Asks **"Is this her 1st pregnancy?"** (`1st Pregnancy` | `2nd or More`) right after Identity: hides redundant Gravida/Para/Living/Abortions clutter for first-time mothers (`Primigravida`), and dynamically creates **Previous Pregnancy 1, 2…** cards (outcome, mode, date, birth weight, MoHFW complications) for 2nd/3rd+ pregnancies with automatic G-P-L-A calculation and PMSMA high-risk alerts.

## [5.0.1-beta] — 2027-01-01

### 120 Hz Performance & Smoothness Optimizations
- **Zero-Recomposition Control Animations:** Deferred `animate*AsState` reads out of Compose Composition into layout, draw, and `graphicsLayer` phases across `CupertinoSegmentedControl`, `CupertinoSwitch`, `CollapsibleGroupedSection`, `CupertinoTopBar`, and `CupertinoTextField` (eliminating per-frame recompositions during tab switches, focus rings, and scroll header transitions).
- **Single-Pass Draw-Phase Sidebar Blur:** Replaced composition-phase drawer blur with `Modifier.iosDrawerBackdropLayer` using native Android 12+ `BlurEffect` inside a single `graphicsLayer` pass, detaching automatically when the side menu is closed.
- **Settle-Once Scroll Motion:** Added a bounded `SettledScrollCache` (256 entries) to `iosScrollMotion()` so list cards animate once on first reveal and drop their hardware layer after settling.
- **Verified Runtime Gains (OnePlus Pad 2, 120 Hz, `speed-profile`):** Cut janky frames by 66% (`3.83% → 1.30%`), brought 90th-percentile frame time to `7 ms` (under the `8.3 ms` 120 Hz deadline), reduced GPU 95th percentile to `3 ms`, and confirmed `0.0%` idle CPU across all threads (`~54 MB` PSS, `6.9 MB` ARM-only release APK).

## [5.0.0-beta.1] — 2027-01-01

### Team Governance & Device Security
- **Max 2 Devices Per Account:** Enforces a strict 2-device login limit per ANM/ASHA account via Supabase `staff_devices` RPCs (`supabase_v5_beta_limits_and_devices.sql`). Signing in on a 3rd device opens a confirmation dialog listing active devices so the user can confirm logging out previous devices; evicted devices sign out cleanly on their next sync.
- **Joint Co-ANM Sub-Centres (Max 3 ANMs):** Supports up to 3 active ANMs per Sub-Centre with identical permissions to add, edit, and delete mothers, areas, invites, and staff.
- **Multi-ASHA Areas (Max 5 ASHAs per Area):** Supports up to 5 active ASHAs allotted to a single large Area, displaying all allotted ASHA names cleanly in the Dashboard left Sidebar.
- **Area-Wise Dashboard Lists:** Every Dashboard section (`Due for ANC`, `Missed ANC`, `Delivery Due`, `High Risk`, `PNC`, `HBNC`, `Child Immunization Due`, `Immunization Overdue`, and `EXTRAS`) now groups patients cleanly area-wise with Area Name headers only (no ASHA names in drill-down lists).

### Strict Clinical Input Validation & Pickers
- **Mandatory Date of Birth & Auto-Calculated Age:** Date of birth is now mandatory during registration, and Age (years) calculates automatically from DOB.
- **Obstetric Scrolling Number Wheel Pickers:** Gravida (`1–9`), Para (`0–9`), Living children (`0–9`), and Abortions (`0–9`) now use a smooth Cupertino scrolling number wheel capped at 9.
- **Strict Digit & ID Caps:** Enforced hard input limits and validation across Mobile (`10` digits), ABHA ID (`14` digits), optional government ID (`12` digits), U-WIN/RCH Child ID (`14` digits), Height (`3` digits cm, `50–250`), Weight (`3` digits kg, `20–250`), BP, Pulse, Hb, Blood Sugar, Fundal Height, Abdominal Girth, FHS, Temperature, Baby Weight, and APGAR.
- **Zero Digits in Person Names:** Mother Name, Husband/Guardian Name, Child Name, Caste, Staff Full Name, and WhatsApp Display Name automatically reject numbers across all scripts.

### Earlier Beta Foundations Included in 5.0.0-beta.1
- Ephemeral Cloud Photo Sync & New-Phone Peer Photo Restore Relay (`supabase_photo_relay.sql`).
- ANM-only mother deletion with confirmation sheet and full local + cloud cascade cleanup.
- Dedicated `Child & Vaccine` tab inside Mother's Profile (RBSK 2.0, HBYC 3–15 mo, India NIS schedule) and separate Dashboard Immunization Due/Overdue KPI cards.
- Area-wise Smart Notification Center with 1-row-per-mother grouping, 3-day upcoming window, unbounded overdue alerts, and instant swipe-left to clear.
- Apple iOS-style fluid animations (`No animation` / `Minimal` / `Complete`), app-wide frosted glass blur with Settings toggle, first-run Visual Setup prompt, illustrated tap-to-zoom User Guide, and Settings → About Maatrini.
