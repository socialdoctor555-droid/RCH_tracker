<div align="center">

<img src="docs/e-maatrini-banner.png" alt="e-Maatrini — Maternal, Antenatal & Newborn Register" width="100%" />

<br />

<img src="app/src/main/res/drawable-nodpi/ic_app_logo.png" alt="e-Maatrini Logo" width="84" />

# 🌸 e-Maatrini

**Maternal, Antenatal & Newborn Register**

*One smart, pocket-sized digital register for ANMs, ASHAs, CHOs & Staff Nurses — works **100% offline** in remote villages and **syncs seamlessly online** across your sub-centre team.*

<p>
  <img src="https://img.shields.io/badge/Works-Offline%20%26%20Online%20Sync-0D9488?style=for-the-badge" alt="Offline and Online Sync" />
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026–37)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Security-SQLCipher%20%2B%20AES--256%20E2EE-2563EB?style=for-the-badge&logo=sqlite&logoColor=white" alt="Encrypted Storage" />
  <img src="https://img.shields.io/badge/UI-Cupertino%20Compose-DF6589?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Cost-Free%20for%20Sub--Centres-7C3AED?style=for-the-badge" alt="Free for Sub-Centres" />
</p>

</div>

---

## 💡 Sound Familiar?

- 📚 **Tired of maintaining five different heavy registers** — and still struggling to find a pregnant mother's or newborn's details when she walks into the clinic?
- 🚑 **Waiting on your ASHA to send documents or hardcopies** of recorded vitals, Hb, BP, or ID cards — especially when you need them urgently during a referral or emergency?
- 🌧️ **Worrying about paper notebooks getting torn, rain-soaked, faded, or lost** during busy village field visits?
- 🧮 **Calculating EDD, POG, High-Risk flags, and PNC/HBNC visit dates by hand** every single week?

**Meet `e-Maatrini`** — your entire sub-centre's maternal & newborn register right in your pocket, shared securely with your ASHAs in real time.

| Everyday Paper Struggle | With **e-Maatrini** |
| :--- | :--- |
| Flipping through worn-out registers to find one mother | **Instant Global Search** by Name, Husband/Guardian, Mobile, or ABHA ID |
| Chasing ASHAs for hardcopies of vitals or ID documents | **Live ASHA → ANM Sync** — ASHA logs a visit in the village, ANM sees it immediately |
| Fear of damaged, wet, or misplaced notebooks | **Encrypted Local Database + 72-Hour Auto-Backup + Cloud Sync** |
| Missing due ANC, high-risk mothers, or newborn visits | **6 Colour-Coded Live KPI Cards** highlight every due, missed & Red-Sticker case at a glance |
| Zero mobile signal in remote hamlets | **100% Offline-First** — save forms with zero network; auto-syncs the moment signal returns |

---

## ☁️ Works Offline. Syncs Online.

- 📵 **Offline-First Always:** Every registration, ANC check-up, delivery outcome, PNC, and HBNC visit saves directly to your phone's encrypted **SQLCipher** database first — fast and reliable with zero internet.
- 🔄 **Smart Team Sync (1 ANM + Multiple ASHAs):** When signal returns (on unlock, after saving, or via **Sync now**), updates push and pull automatically with zero idle battery drain.
- 🏘️ **Strict 1-ASHA-per-Area Isolation:** Powered by database-level Row-Level Security (RLS), each ASHA accesses **only her allotted village/area**, while the ANM oversees every area in the sub-centre.
- 👩‍⚕️ **Self-Service Sub-Centre Setup:** Any ANM can create her own sub-centre right inside the app, generate expiring **ASHA Invite Codes**, revoke a lost phone instantly, or hand over the sub-centre cleanly to a relieving/temporary ANM.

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
| 🤰 **Smart PW Registration** | Area assignment, profile & optional ID photos, **live Age** from Date of Birth, **ABHA ID**, live **EDD & POG** preview under LMP, auto-BMI, G-P-L-A obstetric history, and collapsible optional sections. |
| 🗓️ **Effortless Calendar Picker** | Custom Cupertino date sheet with a fast Year/Month jumper across every form. |
| 📋 **Unlimited ANC Visits** | Track vitals, weight gain, Hb, BP, blood sugar, urine albumin, Td vaccination dates, IFA/calcium/albendazole, USG findings, danger signs, and follow-up dates. |
| 🚨 **Auto High-Risk (PMSMA Red Sticker)** | Automatically flags high-risk pregnancies with clear clinical reasons listed directly on the mother's profile. |
| 👶 **Delivery, Mother PNC & Newborn HBNC** | Atomic transition from active pregnancy to postnatal tracking — supports single, twin, and mixed outcomes and auto-generates Mother PNC and per-baby HBNC schedules. |
| 📈 **Dashboard Extras & Reports** | Monthly/yearly registered & delivered counts plus one-tap **de-identified CSV export** for PHC reporting. |
| 📷 **Encrypted Profile & Card Photos** | In-app **CameraX** capture & Photo Picker — kept out of public Gallery, viewable with pinch-to-zoom behind `FLAG_SECURE`, with a one-tap **Remove cloud photo** option. |
| 💾 **72-Hour Auto-Backup** | Automatic rolling encrypted `.rchbak` backups on your device alongside one-tap **Backup now**. |

---

## 🎨 Themes & Visual Design

| In-App Emblem | Adaptive Launcher Icon | App Identity |
| :---: | :---: | :--- |
| <img src="app/src/main/res/drawable-nodpi/ic_app_logo.png" alt="e-Maatrini Sidebar Logo" width="84" /> | <img src="app/src/main/res/drawable-nodpi/ic_launcher_art.webp" alt="e-Maatrini Launcher Art" width="84" /> | **App Name:** `e-Maatrini`<br>**Subtitle:** `Maternal, Antenatal & Newborn Register`<br>**Package:** `org.rch.register.sync` |

**6 Accent Palettes + 4 Surface Modes** (*Settings → Appearance*):

<p>
  <img src="https://img.shields.io/badge/Pink-%23DF6589-DF6589?style=for-the-badge" alt="Pink" />
  <img src="https://img.shields.io/badge/Blue-%233B82F6-3B82F6?style=for-the-badge" alt="Blue" />
  <img src="https://img.shields.io/badge/Teal-%230D9488-0D9488?style=for-the-badge" alt="Teal" />
  <img src="https://img.shields.io/badge/Green-%2316A34A-16A34A?style=for-the-badge" alt="Green" />
  <img src="https://img.shields.io/badge/Lavender-%237C3AED-7C3AED?style=for-the-badge" alt="Lavender" />
  <img src="https://img.shields.io/badge/Peach-%23EA580C-EA580C?style=for-the-badge" alt="Peach" />
</p>

---

## 🔒 Privacy & End-to-End Security

- 🔐 **Encrypted Local Vault:** Room database encrypted with **SQLCipher (AES-256)**; local keys protected by **Android Keystore (`AES/GCM/NoPadding`)**.
- 🛡️ **Client-Side E2EE for Synced Sensitive Docs:** Optional ID numbers and compressed card photos are encrypted on the phone with **AES-256-GCM** using your team's shared **Sub-Centre Sync Passphrase** before upload.
- 🚫 **Zero UIDAI / Online Verification:** ID fields and card photos are strictly optional, masked by default, excluded from search and CSV exports, and make zero UIDAI/e-KYC calls.
- 🔒 **App Lock & Screenshot Protection:** Optional PIN + biometric unlock, 60-second background auto re-lock, `android:allowBackup="false"`, and app-wide `FLAG_SECURE`.
- 🚨 **Instant Lost-Phone Revocation:** An ANM can disable any lost or reassigned ASHA device immediately from **Manage ASHA Staff**.

---

## 🚀 Get Started in 3 Minutes

1. **Install the APK:** Download the latest `e-Maatrini` APK from **GitHub Releases** (or **Actions → `e-maatrini-apk`**).
2. **Solo / Offline Use:** Accept the Disclaimer, add your village Areas, and start registering mothers right away with zero internet.
3. **Sub-Centre Team Sync:** As an **ANM**, open **Team Sync → New ANM**, set your shared **Sync Passphrase**, add your Areas, and generate **ASHA Invite Codes**. Each ASHA taps **Join code** on her phone to sync immediately.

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
