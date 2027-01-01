# Changelog

All notable changes to **e-Maatrini** are documented in this file.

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
