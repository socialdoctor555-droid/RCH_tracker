<div align="center">

<img src="docs/e-maatrini-banner.png" alt="e-Maatrini — Maternal, Antenatal & Newborn Register" width="100%" />

# 🌸 e-Maatrini

**Maternal, Antenatal & Newborn Register**

*One smart, pocket-sized digital register for ANMs, ASHAs, CHOs & Staff Nurses — choose **Complete Offline**, **WhatsApp Encrypted Sync (No Server)**, or **Supabase Cloud Sync**.*

<p>
  <a href="https://github.com/socialdoctor555-droid/e-Maatrini/releases"><img src="https://img.shields.io/github/v/release/socialdoctor555-droid/e-Maatrini?include_prereleases&style=for-the-badge&color=0D9488&label=Latest%20APK" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/3%20Sync%20Modes-Offline%20%7C%20WhatsApp%20%7C%20Supabase-DF6589?style=for-the-badge" alt="3 Sync Modes" />
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026–37)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Security-SQLCipher%20%2B%20AES--256%20E2EE-2563EB?style=for-the-badge&logo=sqlite&logoColor=white" alt="Encrypted Storage" />
  <img src="https://img.shields.io/badge/Cost-Free%20for%20Sub--Centres-7C3AED?style=for-the-badge" alt="Free for Sub-Centres" />
</p>

<p>
  <a href="#-sound-familiar">💡 Why e-Maatrini</a> ·
  <a href="#-three-sync-modes--you-choose">🔄 3 Sync Modes</a> ·
  <a href="#-built-for-every-visit">✨ Features</a> ·
  <a href="#-privacy--end-to-end-security">🔒 Privacy</a> ·
  <a href="#-get-started-in-3-minutes">🚀 Download &amp; Setup</a>
</p>

</div>

---

## 💡 Sound Familiar?

- 📚 **Tired of maintaining five different heavy registers** — and still struggling to find a pregnant mother's or newborn's details when she walks into the clinic?
- 🚑 **Waiting on your ASHA to send documents or hardcopies** of recorded vitals, Hb, BP, lab reports, or ID cards — especially when you need them urgently during a referral or emergency?
- 🌧️ **Worrying about paper notebooks getting torn, rain-soaked, faded, or lost** during busy village field visits?
- 🧮 **Calculating EDD, POG, High-Risk flags, and PNC/HBNC visit dates by hand** every single week?

**Meet `e-Maatrini` v4.0** — your entire sub-centre's maternal & newborn register right in your pocket, with flexible offline, WhatsApp, or cloud sync.

| Everyday Paper Struggle | With **e-Maatrini v4.0** |
| :--- | :--- |
| Flipping through worn-out registers to find one mother | **Instant Global Search** by Name, Husband/Guardian, Mobile, or ABHA ID |
| Chasing ASHAs for hardcopies of vitals, lab slips, or ID cards | **Encrypted WhatsApp `.rchsync` Area Files** or **Live Supabase ASHA → ANM Sync** |
| Loose 3–4 page blood report slips falling out of registers | **Multi-Page Lab Reports & Documents** attached directly inside every ANC, PNC & HBNC visit |
| Fear of damaged, wet, or misplaced notebooks | **Encrypted SQLCipher Database + 72-Hour Auto-Backup** |
| Missing due ANC, high-risk mothers, or newborn visits | **6 Colour-Coded Live KPI Cards** highlight every due, missed & Red-Sticker case at a glance |
| Zero mobile signal in remote hamlets | **100% Offline-First** — every form saves locally first with zero lag |

---

## 🔄 Three Sync Modes — You Choose

Open **Settings → Sync Mode** to pick the workflow that fits your sub-centre. The three modes are **strictly mutually exclusive** — enabling one automatically disables the other two:

| Mode | Best For | How It Works |
| :--- | :--- | :--- |
| **1. Complete Offline** | Solo ANMs / strict offline use | Zero network calls, background sync disabled, all records and photos remain strictly on your device. |
| **2. WhatsApp Sync (`.rchsync`)** | Zero-server, ₹0 forever, unlimited sub-centres | Export a single Area (or all areas) as a compact **AES-256-GCM encrypted `.rchsync`** file (delta or full snapshot, with optional photos) and share on WhatsApp or Nearby Share. The ANM imports and merges cleanly by UUID with zero duplicates. |
| **3. Supabase Cloud Sync** | Hands-off automatic ASHA ↔ ANM team sync | Silent push/pull on unlock, after saving, or via **Sync now**. Strict **1-ASHA-per-Area** Row-Level Security (RLS), self-service **Sub-Centre & Invite Codes**, relieving-ANM handover, instant lost-phone revocation, and **Auto-clear cloud photos**. |

---

## ✨ Built for Every Visit

### 📊 Six Colour-Coded Dashboard KPIs

<p align="center">
  <img src="https://img.shields.io/badge/Due%20for%20ANC-Rose%20Pink-E11D48?style=flat-square" alt="Due for ANC" />
  <img src="https://img.shields.io/badge/Missed%20ANC-Amber%20Orange-D97706?style=flat-square" alt="Missed ANC" />
  <img src="https://img.shields.io/badge/Due%20for%20Delivery-Royal%20Blue-2563EB?style=flat-square" alt="Due for Delivery" />
  <img src="https://img.shields.io/badge/High%20Risk%20(Red%20Sticker)-Clinical%20Red-DC2626?style=flat-square" alt="High Risk" />
  <img src="https://img.shields.io/badge/PNC%20Due%20%2F%20Missed-Violet%20Purple-7C3AED?style=flat-square" alt="PNC" />
  <img src="https://img.shields.io/badge/HBNC%20Due%20%2F%20Missed-Teal%20Emerald-0D9488?style=flat-square" alt="HBNC" />
</p>

### 🩺 Complete Pregnancy-to-Newborn Lifecycle

| Module | What You Get |
| :--- | :--- |
| 🤰 **Smart PW Registration** | Area assignment, patient photo & optional single **Aadhaar card** photo, **live Age** from Date of Birth, **ABHA ID**, live **EDD & POG** preview under LMP, auto-BMI, G-P-L-A obstetric history, and collapsible optional sections. |
| 🗓️ **Effortless Calendar Picker** | Custom Cupertino date sheet with a fast Year/Month jumper across every form. |
| 📋 **Unlimited ANC Visits** | Track vitals, weight gain, Hb, BP, blood sugar, urine albumin, Td vaccination dates, IFA/calcium/albendazole, USG findings, danger signs, and follow-up dates. |
| 🧪 **Multi-Page Lab Reports & Documents** | Dedicated section placed right below vitals in every **ANC, PNC, and HBNC** visit — attach 3–4+ report pages via **Camera** or multi-select **Gallery**, browse `P1, P2, P3...` thumbnails, and inspect pages in the zoomable `Prev / Page X of Y / Next` viewer. |
| 🚨 **Auto High-Risk (PMSMA Red Sticker)** | Automatically flags high-risk pregnancies with clear clinical reasons listed directly on the mother's profile. |
| 👶 **Delivery, Mother PNC & Newborn HBNC** | Atomic transition from active pregnancy to postnatal tracking — supports single, twin, and mixed outcomes and auto-generates Mother PNC and per-baby HBNC schedules with attached document counts. |
| 📈 **Dashboard Extras & Reports** | Monthly/yearly registered & delivered counts plus one-tap **de-identified CSV export** for PHC reporting. |
| 💾 **72-Hour Auto-Backup** | Automatic rolling encrypted `.rchbak` backups on your device alongside one-tap **Backup now**. |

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

- 🔐 **Encrypted Local Vault:** Room database encrypted with **SQLCipher (AES-256)**; local keys protected by **Android Keystore (`AES/GCM/NoPadding`)** with crash-safe atomic photo storage.
- 🛡️ **Client-Side E2EE Everywhere:** Both **WhatsApp `.rchsync`** transfers (PBKDF2-HMAC-SHA256 + per-file HMAC key + chunked AES-256-GCM) and **Supabase** sensitive fields/photos (shared Sub-Centre Sync Passphrase) are end-to-end encrypted on-device before leaving the phone.
- 🚫 **Zero UIDAI / Online Verification:** ID fields and card photos are strictly optional, masked by default, excluded from search and CSV exports, and perform zero UIDAI/e-KYC calls.
- 🔒 **App Lock & Screenshot Protection:** Optional PIN + biometric unlock, 60-second background auto re-lock, `android:allowBackup="false"`, and app-wide `FLAG_SECURE`.
- 🚨 **Instant Lost-Phone Revocation:** In Supabase mode, an ANM can disable any lost or reassigned ASHA device immediately from **Manage ASHA Staff**.

---

## 🚀 Get Started in 3 Minutes

1. **Download the APK:** Grab the latest `e-Maatrini` APK from [**GitHub Releases**](https://github.com/socialdoctor555-droid/e-Maatrini/releases) (or the latest green build in [**Actions**](https://github.com/socialdoctor555-droid/e-Maatrini/actions)).
2. **Solo / Complete Offline:** Accept the Disclaimer, add your village Areas, and start registering mothers right away — zero internet needed.
3. **WhatsApp Sync (No Server):** Open **Settings → Sync Mode → WhatsApp**, set the same 8+ character **Transfer passphrase** on ANM & ASHA phones (verify the 8-character **Key ID** matches), then tap **Send Area Update** / **Import `.rchsync`**.
4. **Supabase Team Sync:** Open **Settings → Sync Mode → Supabase**. As an **ANM**, tap **New ANM**, set your shared **Sync Passphrase**, add your Areas, and generate **ASHA Invite Codes**. Each ASHA taps **Join code** on her phone to sync immediately.

---

<details>
<summary><strong>🩺 Clinical Defaults (ANC, PNC, HBNC &amp; High-Risk Rules)</strong></summary>

<br />

All schedules and high-risk thresholds live in one auditable file: [`ClinicalRules.kt`](app/src/main/kotlin/org/rch/register/domain/ClinicalRules.kt). Always verify against your current state NHM circular, MoHFW protocols, and ICMR guidance before live field use.

| Care Stage | Default Schedule / Rule |
| :--- | :--- |
| **Core ANC Visits** | Visit 1: `0–12w` · Visit 2: `14–26w` · Visit 3: `28–34w` · Visit 4: `36–40w` |
| **Late Registration** | Earlier unregistered windows are not flagged as missed by default |
| **Mother PNC** | Days `1`, `3`, `7`, `14`, `28`, and `42` |
| **Newborn HBNC** | **Institutional:** 6 visits (`3, 7, 14, 21, 28, 42`) · **Home:** 7 visits (`1, 3, 7, 14, 21, 28, 42`) · Days 3 & 7 flagged as joint ANM/CHO visits |
| **High-Risk Triggers** | Age `< 19` or `> 35`, para `> 4`, height `< 145 cm`, Rh-negative, HIV/HBsAg/Syphilis positive, twins/multiple, prior LSCS/stillbirth/pre-eclampsia, chronic illness, Hb `< 11` (urgent `< 7`), BP `>= 140/90` (urgent `>= 160/110`), abnormal sugar, urine albumin `1+`+, or manual override |
| **Td Reminder** | Single Td-Booster if 2 prior doses were given within 3 years of last delivery; otherwise Td-1 & Td-2 (`>= 28` days apart) |

</details>

<details>
<summary><strong>🛠️ Developer Tech Stack &amp; Build Secrets</strong></summary>

<br />

- **Stack:** Kotlin `2.3.21` · Jetpack Compose (Cupertino UI, zero Material 3 bloat) · Room v7 + SQLCipher · CameraX · R8 Full Mode + ARM-only release builds + ART Baseline/Startup Profiles (`profileinstaller`) · 16 KB ELF alignment verified · Supabase (`ap-south-1` Mumbai) · Package `org.rch.register.sync`
- **GitHub Actions Secrets** (*Settings → Secrets and variables → Actions*):
  - Signing: `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
  - Sync backend: `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`

</details>

---

## 📜 Disclaimer & Credits

> [!IMPORTANT]
> **Independent, Unofficial Tool:** `e-Maatrini` is **not** a clone of, affiliated with, endorsed by, or maintained by the Ministry of Health and Family Welfare (MoHFW), the Government of India, or any official government portal/app (including Janani, RCH, or ANMOL). Users remain solely responsible for complying with applicable Indian data-protection and patient-confidentiality laws (including the DPDP Act, IT Act, and Aadhaar Act).

<div align="center">

💖 **Dedicated to all ANMs, ASHAs, CHOs, and frontline nurses** in gratitude for their tireless care of mothers and newborns.

✨ Built with help from **Gemini AI**  
👨‍💻 Developed by **[socialdoctor555](https://github.com/socialdoctor555-droid)** in association with **stoned420** on GitHub

<sub>Built with care for safer pregnancies and healthier beginnings.</sub>

</div>
