<div align="center">

<img src="docs/maatrini-banner.png" alt="Maatrini — Maternal, Antenatal & Newborn Register" width="100%" />

# 🌸 Maatrini

**Maternal, Antenatal & Newborn Register**

*One smart, pocket-sized digital register for ANMs, ASHAs, CHOs & Staff Nurses — works **100% offline** in remote villages, supports **zero-server WhatsApp encrypted sync**, and **syncs seamlessly online** across your Sub-Centre team.*

<p>
  <a href="https://github.com/socialdoctor555-droid/e-Maatrini/releases"><img src="https://img.shields.io/github/v/release/socialdoctor555-droid/e-Maatrini?include_prereleases&style=for-the-badge&color=0D9488&label=Latest%20APK" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/Version-5.0.4--beta-DF6589?style=for-the-badge" alt="Version 5.0.4-beta" />
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026–37)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Security-SQLCipher%20%2B%20AES--256%20E2EE-2563EB?style=for-the-badge&logo=sqlite&logoColor=white" alt="Encrypted Storage" />
  <img src="https://img.shields.io/badge/Cost-Free%20for%20Sub--Centres-7C3AED?style=for-the-badge" alt="Free for Sub-Centres" />
</p>

<p>
  <a href="#-sound-familiar">💡 Why Maatrini</a> ·
  <a href="#-three-sync-modes">☁️ 3 Sync Modes</a> ·
  <a href="#-built-for-every-visit">✨ Features</a> ·
  <a href="#-privacy--end-to-end-security">🔒 Privacy</a> ·
  <a href="#-get-started-in-3-minutes">🚀 Download &amp; Setup</a>
</p>

</div>

---

## 💡 Sound Familiar?

- 📚 **Tired of maintaining five different heavy registers** — and still struggling to find a pregnant mother's, newborn's, or immunization record when she walks into the clinic?
- 🚑 **Waiting on your ASHA to send hardcopies** of recorded vitals, Hb, BP, lab reports, or ID cards — especially when you need them urgently during a referral or emergency?
- 🌧️ **Worrying about paper notebooks getting torn, rain-soaked, faded, or lost** during busy village field visits?
- 🧮 **Calculating EDD, POG, High-Risk flags, PNC/HBNC visit dates, and India NIS vaccine due dates by hand** every single week?

**Meet `Maatrini`** — your entire sub-centre's maternal, newborn & child immunization register in your pocket, shared securely across your ANMs and ASHAs.

| Everyday Paper Struggle | With **Maatrini (v5.0.4-beta)** |
| :--- | :--- |
| Flipping through worn-out registers to find one mother | **Instant Global Search** by Name, Husband/Guardian, Mobile, or ABHA ID |
| Chasing ASHAs for hardcopies of vitals, reports, or IDs | **Live ASHA ↔ ANM Sync** with encrypted multi-page lab reports & automatic local photo backup |
| Large villages with multiple ASHAs or joint ANMs | **Up to 3 Co-ANMs per Sub-Centre** (equal rights) & **up to 5 ASHAs per Area** |
| Missing due ANC, high-risk mothers, or child vaccines | **9 Colour-Coded Live KPI Cards (incl. Janani Pending)** + **Area-Wise Lists** + **Smart Notification Center** |
| Accidental typos (digits in names, extra digits in IDs/vitals) | **Strict Validation**, mandatory DOB with auto-Age, & **Cupertino Scrolling Wheel Pickers** |
| Zero mobile signal in remote hamlets | **100% Offline-First** — save locally with zero signal; sync via WhatsApp `.rchsync` or Supabase Cloud |

---

## ☁️ Three Sync Modes

Switch cleanly anytime in **Settings → Sync Mode** (mutually exclusive — enabling one turns off the other two):

- 📵 **Complete Offline:** 100% local encrypted SQLCipher database with zero network usage and zero background sync battery drain.
- 💬 **WhatsApp Sync (`.rchsync`):** Free forever with zero server required — export and import AES-256-GCM encrypted Area bundles (verified by an 8-character Key ID) over WhatsApp or Nearby Share.
- 🔄 **Supabase Cloud Team Sync:** Automatic debounced ASHA ↔ ANM sync with **ephemeral cloud photo relay** (photos auto-back up to the receiving device and clear from cloud storage; new or formatted phones automatically fetch missing photos from teammates).
- 👩‍⚕️ **Sub-Centre Governance (v5.0):**
  - **Max 3 Co-ANMs per Sub-Centre** sharing equal add, edit, and delete rights over mothers, areas, invites, and staff.
  - **Max 5 ASHAs per Area** with database-level Row-Level Security (RLS) isolation and all allotted ASHA names shown in the left Sidebar.
  - **Max 3 Active Devices per Account** — inspect all signed-in devices in **My Profile**; signing in on a 4th device prompts to confirm logging out previous devices.

---

## ✨ Built for Every Visit

### 📊 Eight Colour-Coded Dashboard KPIs (Area-Wise Lists)

<p align="center">
  <img src="https://img.shields.io/badge/Due%20for%20ANC-Rose%20Pink-E11D48?style=flat-square" alt="Due for ANC" />
  <img src="https://img.shields.io/badge/Missed%20ANC-Amber%20Orange-D97706?style=flat-square" alt="Missed ANC" />
  <img src="https://img.shields.io/badge/Due%20for%20Delivery-Royal%20Blue-2563EB?style=flat-square" alt="Due for Delivery" />
  <img src="https://img.shields.io/badge/High%20Risk%20(Red%20Sticker)-Clinical%20Red-DC2626?style=flat-square" alt="High Risk" />
  <img src="https://img.shields.io/badge/PNC%20Due%20%2F%20Missed-Violet%20Purple-7C3AED?style=flat-square" alt="PNC" />
  <img src="https://img.shields.io/badge/HBNC%20Due%20%2F%20Missed-Teal%20Emerald-0D9488?style=flat-square" alt="HBNC" />
  <img src="https://img.shields.io/badge/Child%20Imm.%20Due-Sky%20Blue-0284C7?style=flat-square" alt="Child Immunization Due" />
  <img src="https://img.shields.io/badge/Imm.%20Overdue-Clinical%20Red-B91C1C?style=flat-square" alt="Immunization Overdue" />
</p>

### 🩺 Complete Pregnancy-to-Childhood Lifecycle

| Module | What You Get |
| :--- | :--- |
| 🤰 **Smart PW Registration & Strict Validation** | Mandatory **Date of Birth** (auto-calculates Age), live **EDD & POG** preview under LMP, **Cupertino scrolling wheel pickers** (`0–9` / `1–9`) for Gravida/Para/Living/Abortions, hard digit caps (Mobile `10`, ABHA `14`, optional ID `12`, Height/Weight `3` digits), and zero-digit filtering on all person names. |
| 🔔 **Smart Notification Center** | Area-wise ASHA/Team sync updates (`+N New PW` & visit badges), consolidated 1-row-per-mother alerts (3-day upcoming + all overdue), and instant **swipe-left to clear** with Undo. |
| 📋 **Unlimited ANC, PNC & HBNC + Multi-Page Lab Reports** | Record vitals, Hb, BP, sugar, Td doses, supplements, USG, danger signs, and attach **multi-page encrypted lab reports (`P1, P2, P3...`)** via Camera or multi-select Gallery with a pinch-zoom viewer. |
| 🚨 **Auto High-Risk (PMSMA Red Sticker)** | Automatically flags high-risk pregnancies with exact clinical reasons directly in the mother's profile header. |
| 👶 **Delivery, Postnatal & Child / NIS Vaccine Tab** | Dedicated **Child & Vaccine** tab mapped inside the mother's profile — tracks birth anthropometry, APGAR, Vit-K, early breastfeeding, **RBSK 2.0 (4Ds)**, **HBYC (3–15 mo)**, and the full India **National Immunization Schedule (NIS · UIP)** from Birth to 16 years. |
| 👤 **My Profile, Staff Control & Safe Deletion** | 1-swipe Sidebar access to **My Profile** (compact ~25 KB encrypted avatar, lifetime stats, PIN-protected Passphrase viewer, self-service Recovery Question) plus **ANM-only mother deletion** with confirmation and sync cascade. |
| ✨ **Fluid iOS-Style Motion, Blur & Low-End Controls** | Smooth 120 Hz springs, frosted glass blur behind menus/sheets, **first-run Visual Setup**, and **Settings → Animations & Blur** (`No animation` / `Minimal` / `Complete` + Blur toggle) so budget phones stay lag-free. |
| 📖 **Illustrated User Guide & About Screen** | Built-in tap-to-zoom illustrated guide, 72-hour rolling encrypted `.rchbak` auto-backups, de-identified CSV export, and **Settings → About Maatrini** with auto-stamped version & IST build timestamp. |

### 🎨 6 Accent Palettes + 4 Surface Modes (*Settings → Appearance*)

<p>
  <img src="https://img.shields.io/badge/Pink-%23DF6589-DF6589?style=for-the-badge" alt="Pink" />
  <img src="https://img.shields.io/badge/Blue-%233B82F6-3B82F6?style=for-the-badge" alt="Blue" />
  <img src="https://img.shields.io/badge/Teal-%230D9488-0D9488?style=for-the-badge" alt="Teal" />
  <img src="https://img.shields.io/badge/Green-%2316A34A-16A34A?style=for-the-badge" alt="Green" />
  <img src="https://img.shields.io/badge/Lavender-%237C3AED-7C3AED?style=for-the-badge" alt="Lavender" />
  <img src="https://img.shields.io/badge/Peach-%23EA580C-EA580C?style=for-the-badge" alt="Peach" />
</p>

<p>
  <img src="https://img.shields.io/badge/Light-Outdoor%20Blush%20White-FDF4F6?style=flat-square&logoColor=24171B" alt="Light" />
  <img src="https://img.shields.io/badge/Grey%20Black-%23141416-141416?style=flat-square" alt="Grey Black" />
  <img src="https://img.shields.io/badge/Pitch%20Black-%23000000-000000?style=flat-square" alt="Pitch Black" />
  <img src="https://img.shields.io/badge/System-Follows%20Device-52525B?style=flat-square" alt="System" />
</p>

---

## 🔒 Privacy & End-to-End Security

- 🔐 **Encrypted Local Vault:** Room database encrypted with **SQLCipher (AES-256)**; local keys protected by **Android Keystore (`AES/GCM/NoPadding`)**.
- 🛡️ **Client-Side E2EE for Synced Sensitive Docs:** Optional government ID numbers and compressed card/report photos are encrypted on-device with **AES-256-GCM** using your shared **Sub-Centre Sync Passphrase** before upload, and temporary cloud photos auto-clear once backed up locally.
- 🚫 **Zero UIDAI / Online Verification:** ID fields and card photos are strictly optional, masked by default, excluded from search and CSV exports, and perform zero UIDAI/e-KYC calls.
- 🔒 **App Lock, Device Cap & Screenshot Protection:** Optional PIN + biometric unlock, 60-second background auto re-lock, max 3 devices per account, `android:allowBackup="false"`, and app-wide `FLAG_SECURE`.
- 🚨 **Instant Lost-Phone Revocation:** Any active ANM can deactivate a lost or reassigned ASHA device immediately from **Manage ASHA & ANM Staff**.

---

## 🚀 Get Started in 3 Minutes

1. **Download the APK:** Grab the latest `Maatrini` APK from [**GitHub Releases**](https://github.com/socialdoctor555-droid/e-Maatrini/releases) (or the latest green build in [**Actions**](https://github.com/socialdoctor555-droid/e-Maatrini/actions)).
2. **Solo / Offline Use:** Complete the mandatory Disclaimer & Credits, choose your preferred Animation/Blur preset, add your village Areas, and start registering mothers right away — zero internet needed.
3. **Sub-Centre Team Sync:** As an **ANM**, open **Settings → Sync Mode → Supabase → New ANM**, set your shared **Sync Passphrase**, add your Areas, and generate **ASHA or Co-ANM Invite Codes**. Teammates tap **Join code** on their phones to sync immediately.

---

<details>
<summary><strong>🩺 Clinical Defaults (ANC, PNC, HBNC, NIS &amp; High-Risk Rules)</strong></summary>

<br />

All schedules and high-risk thresholds live in auditable domain modules: [`ClinicalRules.kt`](app/src/main/kotlin/org/rch/register/domain/ClinicalRules.kt), [`ChildHealth.kt`](app/src/main/kotlin/org/rch/register/data/sync/ChildHealth.kt), and [`InputValidators.kt`](app/src/main/kotlin/org/rch/register/domain/InputValidators.kt). Always verify against your current state NHM circular, MoHFW protocols, U-WIN, and ICMR guidance before live field use.

| Care Stage | Default Schedule / Rule |
| :--- | :--- |
| **Core ANC Visits** | Visit 1: `0–12w` · Visit 2: `14–26w` · Visit 3: `28–34w` · Visit 4: `36–40w` |
| **Late Registration** | Earlier unregistered windows are not flagged as missed by default |
| **Mother PNC** | Days `1`, `3`, `7`, `14`, `28`, and `42` |
| **Newborn HBNC** | **Institutional:** 6 visits (`3, 7, 14, 21, 28, 42`) · **Home:** 7 visits (`1, 3, 7, 14, 21, 28, 42`) · Days 3 & 7 flagged as joint ANM/CHO visits |
| **Child Health & NIS** | RBSK 2.0 (4Ds screening), HBYC (Months `3, 6, 9, 12, 15`), and India NIS (`Birth` through `16 years`, optional JE-endemic toggle) |
| **High-Risk Triggers** | Age `< 19` or `> 35`, para `> 4`, height `< 145 cm`, Rh-negative, HIV/HBsAg/Syphilis positive, twins/multiple, prior LSCS/stillbirth/pre-eclampsia, chronic illness, Hb `< 11` (urgent `< 7`), BP `>= 140/90` (urgent `>= 160/110`), abnormal sugar, urine albumin `1+`+, or manual override |
| **Td Reminder** | Single Td-Booster if 2 prior doses were given within 3 years of last delivery; otherwise Td-1 & Td-2 (`>= 28` days apart) |

</details>

<details>
<summary><strong>🛠️ Developer Tech Stack &amp; Build Secrets</strong></summary>

<br />

- **Stack:** Kotlin `2.3.21` · Jetpack Compose (Cupertino UI, zero Material 3 bloat) · Room + SQLCipher · CameraX · R8 Full Mode + ARM-only 16 KB ELF-aligned release builds (`~6.9 MB`) + Baseline Profile · Supabase (`ap-south-1` Mumbai) · Package `org.rch.register.sync`
- **GitHub Actions Secrets** (*Settings → Secrets and variables → Actions*):
  - Signing: `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
  - Sync backend: `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`
- **Release Tag Pattern:** Push a tag starting with `sync-v` (e.g., `sync-v5.0.4-beta`) to trigger automated signed APK attachment on GitHub Releases (tags containing `-beta`, `-rc`, or `-alpha` are automatically marked as Pre-releases).

</details>

---

## 📜 Disclaimer & Credits

> [!IMPORTANT]
> **Independent, Unofficial Tool:** `Maatrini` is **not** a clone of, affiliated with, endorsed by, or maintained by the Ministry of Health and Family Welfare (MoHFW), the Government of India, or any official government portal/app (including Janani, RCH, U-WIN, or ANMOL). Users remain solely responsible for complying with applicable Indian data-protection and patient-confidentiality laws (including the DPDP Act, IT Act, and Aadhaar Act).

<div align="center">

💖 **Dedicated to all ANMs, ASHAs, CHOs, and frontline nurses** in gratitude for their tireless care of mothers and newborns.

✨ Built with help from **Gemini AI**  
👨‍💻 Developed by **[socialdoctor555](https://github.com/socialdoctor555-droid)** in association with **stoned420** on GitHub

<sub>Built with care for safer pregnancies and healthier beginnings.</sub>

</div>
