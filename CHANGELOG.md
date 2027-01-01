# Changelog

All notable changes to **e-Maatrini** are documented in this file.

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
- Apple iOS-style fluid animations (`No animation` / `Minimal` / `Complete`), app-wide frosted glass blur with Settings toggle, first-run Visual Setup prompt, illustrated tap-to-zoom User Guide, and Settings → About e-Maatrini.
