<div align="center">

<img src="app/src/main/res/drawable-nodpi/ic_app_logo.png" alt="ANM's Janani Logo" width="132" />

# 🌸 ANM's Janani (`JANANI`)

**Journey of Antenatal, Natal and Neonatal Integrated Care**

*A colourful, offline-first Android register built for Auxiliary Nurse Midwives (ANMs) in India to track pregnant women, ANC visits, deliveries, mother PNC, and newborn HBNC care—with zero internet required.*

<p>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%E2%80%9337)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.3.21" />
  <img src="https://img.shields.io/badge/Compose-Cupertino%20UI-DF6589?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/100%25%20Offline-CI%20Verified-0D9488?style=for-the-badge" alt="Offline Only" />
  <img src="https://img.shields.io/badge/Storage-SQLCipher%20AES--256-2563EB?style=for-the-badge&logo=sqlite&logoColor=white" alt="SQLCipher Encrypted" />
</p>

<p>
  <a href="#-features">✨ Features</a> ·
  <a href="#-themes-and-logos">🎨 Themes &amp; Logos</a> ·
  <a href="#-clinical-defaults">🩺 Clinical Defaults</a> ·
  <a href="#-privacy-and-security">🔒 Privacy</a> ·
  <a href="#-tech-stack">🛠️ Tech Stack</a> ·
  <a href="#-build-and-sign">🚀 Build &amp; Sign</a> ·
  <a href="#-disclaimer-and-credits">📜 Credits</a>
</p>

</div>

---

## ✨ Features

Simple, fast, and built for busy sub-centre clinics and field visits—no paper flipping and no network lag.

| Area | What You Get |
| :--- | :--- |
| 🏘️ **Areas &amp; Global Search** | Organize records by village/sub-centre and search instantly by name, husband/guardian, mobile number, or ABHA ID. |
| 🤰 **Full Care Lifecycle** | Track **Registration → ANC Visits (with Td date) → Delivery Outcome → Mother PNC → Newborn HBNC** in one connected profile. |
| 🎂 **Smart Dates &amp; Age** | Adaptive calendar picker with a Year/Month jumper, **live Age calculation** from Date of Birth (plus manual fallback), and **live EDD + POG preview** under LMP. |
| 🩺 **Risk &amp; Screening Flags** | Auto-flags High-Risk (**Red Sticker**) pregnancies, BMI notes, Td reminders, danger signs, and twins/mixed outcomes. |
| 📷 **Encrypted Profile &amp; ID Photos** | Capture mother profile photos and optional ID photos via **CameraX** or Photo Picker—kept outside the public Gallery behind `FLAG_SECURE` zoom viewing. |
| 💾 **72-Hour Auto-Backup &amp; CSV** | Automatic encrypted local backup to a chosen folder, one-tap **Backup now** chip on the Dashboard banner, password-protected restore, and de-identified CSV export. |
| 📖 **First-Run Onboarding** | Mandatory **Disclaimer** and **Credits** acceptance on fresh install or data reset, plus a skippable **User Guide** available anytime under **Settings → Guide &amp; About**. |
| 📱 **Phone &amp; Tablet Ready** | Custom iOS / Miuix (HyperOS) style UI built on pure Compose Foundation (zero Material 3 dependency), responsive in portrait and landscape. |

### 📊 Six Colour-Coded Dashboard KPIs

Every card stays bright and unmistakable—in Light, Grey Black, and Pitch Black modes:

<p align="center">
  <img src="https://img.shields.io/badge/Due%20for%20ANC-Rose%20Pink-E11D48?style=flat-square" alt="Due for ANC" />
  <img src="https://img.shields.io/badge/Missed%20ANC-Amber%20Orange-D97706?style=flat-square" alt="Missed ANC" />
  <img src="https://img.shields.io/badge/Due%20for%20Delivery-Royal%20Blue-2563EB?style=flat-square" alt="Due for Delivery" />
  <img src="https://img.shields.io/badge/High%20Risk%20(Red%20Sticker)-Clinical%20Red-DC2626?style=flat-square" alt="High Risk" />
  <img src="https://img.shields.io/badge/PNC%20Due%20%2F%20Missed-Violet%20Purple-7C3AED?style=flat-square" alt="PNC" />
  <img src="https://img.shields.io/badge/HBNC%20Due%20%2F%20Missed-Teal%20Emerald-0D9488?style=flat-square" alt="HBNC" />
</p>

---

## 🎨 Themes and Logos

Switch looks anytime under **Settings → Appearance**—every combination balances outdoor legibility with crisp dark-mode contrast.

### App Branding

| In-App Sidebar Logo | Adaptive Launcher Art | App Labels |
| :---: | :---: | :--- |
| <img src="app/src/main/res/drawable-nodpi/ic_app_logo.png" alt="Sidebar Logo" width="88" /> | <img src="app/src/main/res/drawable-nodpi/ic_launcher_art.webp" alt="Launcher Art" width="88" /> | **Launcher / App Info:** `ANM's Janani`<br>**In-App Header:** `JANANI`<br>**Package:** `org.rch.register` |

### 6 Accent Palettes + 4 Surface Modes

<p>
  <img src="https://img.shields.io/badge/Pink-%23DF6589-DF6589?style=for-the-badge" alt="Pink" />
  <img src="https://img.shields.io/badge/Blue-%233B82F6-3B82F6?style=for-the-badge" alt="Blue" />
  <img src="https://img.shields.io/badge/Teal-%230D9488-0D9488?style=for-the-badge" alt="Teal" />
  <img src="https://img.shields.io/badge/Green-%2316A34A-16A34A?style=for-the-badge" alt="Green" />
  <img src="https://img.shields.io/badge/Lavender-%237C3AED-7C3AED?style=for-the-badge" alt="Lavender" />
  <img src="https://img.shields.io/badge/Peach-%23EA580C-EA580C?style=for-the-badge" alt="Peach" />
</p>

<p>
  <img src="https://img.shields.io/badge/Light-Blush%20White-FDF4F6?style=flat-square&logoColor=24171B" alt="Light" />
  <img src="https://img.shields.io/badge/Grey%20Black-%23141416-141416?style=flat-square" alt="Grey Black" />
  <img src="https://img.shields.io/badge/Pitch%20Black-%23000000-000000?style=flat-square" alt="Pitch Black" />
  <img src="https://img.shields.io/badge/System-Follows%20Device-52525B?style=flat-square" alt="System" />
</p>

---

## 🩺 Clinical Defaults

All visit windows and risk rules live inside one file—[`ClinicalRules.kt`](app/src/main/kotlin/org/rch/register/domain/ClinicalRules.kt)—so they stay easy to audit and update.

> [!NOTE]
> Verify these defaults against your current state NHM circular, MoHFW protocols, and ICMR guidance before live field use.

| Module | Default Schedule / Rule |
| :--- | :--- |
| **Core ANC Visits** | Visit 1: `0–12w` · Visit 2: `14–26w` · Visit 3: `28–34w` · Visit 4: `36–40w` |
| **Late Registration** | Earlier missed windows before registration are not flagged by default |
| **Mother PNC** | Days `1`, `3`, `7`, `14`, `28`, and `42` |
| **Newborn HBNC** | **Institutional:** 6 visits (`3, 7, 14, 21, 28, 42`) · **Home:** 7 visits (`1, 3, 7, 14, 21, 28, 42`) · Days 3 &amp; 7 flagged as joint ANM/CHO visits |
| **High-Risk Triggers** | Age `< 19` or `> 35`, para `> 4`, height `< 145 cm`, Rh-negative, HIV/HBsAg/Syphilis positive, twins/multiple, prior LSCS/stillbirth/pre-eclampsia, chronic illness, Hb `< 11` (urgent `< 7`), BP `>= 140/90` (urgent `>= 160/110`), abnormal sugar, urine albumin `1+`+, or manual override |
| **Td Reminder** | Booster if 2 prior doses were given within 3 years of last delivery; else Td-1 &amp; Td-2 (`>= 28` days apart) |

---

## 🔒 Privacy and Security

Built to keep sensitive maternal and newborn records strictly on the device:

- 📵 **Zero internet access (CI-enforced):** `INTERNET` and `ACCESS_NETWORK_STATE` are stripped from the manifest and automatically checked via `aapt2` on every GitHub Actions build.
- 🛡️ **No Android Auto Backup:** `android:allowBackup="false"` with explicit backup exclusion rules.
- 🔐 **Encrypted database &amp; files:** Room database (v5) encrypted with **SQLCipher**, keys wrapped in **Android Keystore** (`AES/GCM/NoPadding`).
- 🔢 **App lock &amp; screenshot guard:** Optional PIN + biometric unlock, background auto re-lock, and `FLAG_SECURE` blocking screenshots and Recents previews.
- 🪪 **Optional offline ID storage:** Manual ID fields and card photos are strictly optional, encrypted locally, masked by default, excluded from search and default CSV exports, and perform **no online/UIDAI verification**.
- 📦 **Portable encrypted backups:** Streaming chunked AES-256-GCM backup/restore (`BackupManager.kt` + `AutoBackupManager.kt`) so records move safely across devices.

> [!TIP]
> Before entering real patient data, test a full **Backup → Clear App Data → Restore** cycle on your device so you know your backup passphrase works when you need it.

---

## 🛠️ Tech Stack

<p>
  <img src="https://img.shields.io/badge/AGP-9.4.0-3DDC84?style=flat-square&logo=android&logoColor=white" alt="AGP" />
  <img src="https://img.shields.io/badge/Gradle-9.6.0-02303A?style=flat-square&logo=gradle&logoColor=white" alt="Gradle" />
  <img src="https://img.shields.io/badge/JDK-17-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="JDK 17" />
  <img src="https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/KSP-2.3.9-7F52FF?style=flat-square" alt="KSP" />
  <img src="https://img.shields.io/badge/Compose%20BOM-2026.09.00-DF6589?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Compose BOM" />
  <img src="https://img.shields.io/badge/Room-2.8.4%20(v5)-4285F4?style=flat-square&logo=sqlite&logoColor=white" alt="Room" />
  <img src="https://img.shields.io/badge/SQLCipher-4.19.1-2563EB?style=flat-square" alt="SQLCipher" />
  <img src="https://img.shields.io/badge/CameraX-1.6.0-16A34A?style=flat-square" alt="CameraX" />
  <img src="https://img.shields.io/badge/Biometric-1.1.0-7C3AED?style=flat-square" alt="Biometric" />
  <img src="https://img.shields.io/badge/R8-Full%20Mode-F59E0B?style=flat-square" alt="R8 Full Mode" />
  <img src="https://img.shields.io/badge/CI-GitHub%20Actions-2088FF?style=flat-square&logo=githubactions&logoColor=white" alt="GitHub Actions" />
</p>

> [!WARNING]
> **Do not upgrade Compose BOM to `2026.12.00` while `compileSdk` is `37`**—it requires `compileSdk 37.1` or later.

### Project Map

```text
RCH_tracker/
├── .github/workflows/android-build.yml   # Automated CI test, offline check & APK build
├── gradle/libs.versions.toml             # Pinned dependency versions
└── app/
    ├── build.gradle.kts                  # SDK 26–37, R8 shrinking, ARM ABIs, Compose, Room
    ├── proguard-rules.pro                # Release R8 keep rules
    ├── stability_config.conf             # Compose stability config (java.time.*)
    ├── src/main/
    │   ├── AndroidManifest.xml           # Offline-only manifest & adaptive icon
    │   ├── kotlin/org/rch/register/
    │   │   ├── MainActivity.kt · RchApplication.kt
    │   │   ├── di/AppContainer.kt        # Manual dependency injection
    │   │   ├── domain/                   # ClinicalRules.kt & Enums.kt
    │   │   ├── data/db/                  # Room v5 (MIGRATION_1_2 .. 4_5) + SQLCipher
    │   │   ├── data/backup/              # AutoBackup, Backup, ChunkedGcm, CSV
    │   │   ├── data/photo/               # Encrypted PhotoStore.kt
    │   │   ├── data/repository/          # RegisterRepository.kt & Models.kt
    │   │   ├── security/                 # KeystoreCrypto.kt & PinManager.kt
    │   │   └── ui/
    │   │       ├── cupertino/            # PinkTheme, Components, CalendarSheet
    │   │       ├── lock/                 # PIN & biometric LockScreen
    │   │       ├── viewmodel/            # State & actions
    │   │       └── main/                 # Dashboard, Lists, Detail, Forms,
    │   │                                 # Manage, Onboarding, Photos
    │   └── res/
    │       ├── drawable-nodpi/           # ic_app_logo.png & ic_launcher_art.webp
    │       ├── drawable/                 # Thin-stroke UI icons
    │       ├── mipmap-anydpi-v26/        # Adaptive launcher icons
    │       └── values/                   # Split strings_*.xml (ready for i18n)
    └── src/test/.../ClinicalRulesTest.kt # Clinical rules unit tests
```

**Database Migrations (In-Place Upgrades):** Room `v1 → v5` upgrades existing records safely without data loss (`MIGRATION_1_2` DOB, `MIGRATION_2_3` profile photo, `MIGRATION_3_4` Td date, `MIGRATION_4_5` performance indices).

---

## 🚀 Build and Sign

No Gradle wrapper (`gradlew`) is committed—**GitHub Actions** installs Gradle `9.6.0` automatically.

1. Push commits to `main`.
2. Open the **Actions** tab on GitHub and open the latest **Android build** run.
3. Download the **`janani-apk`** artifact and install the APK on Android.

### Release Signing (Set Up Before Real Data)

> [!IMPORTANT]
> Set up **one** permanent keystore before entering real patient data so future APKs install cleanly as updates over older versions. Keep an offline copy of your `.jks` file and **never commit it**.

```bash
keytool -genkeypair -keystore janani.jks -keyalg RSA -keysize 2048 -validity 10000 -alias janani -dname "CN=JANANI"
base64 -w 0 janani.jks
```

Add these four secrets under **GitHub Repo → Settings → Secrets and variables → Actions**:

| Secret | Value |
| :--- | :--- |
| `KEYSTORE_B64` | Single-line base64 output of `janani.jks` |
| `KEYSTORE_PASSWORD` | Keystore password chosen above |
| `KEY_ALIAS` | `janani` |
| `KEY_PASSWORD` | Key password chosen above |

---

## 📜 Disclaimer and Credits

> [!IMPORTANT]
> **Unofficial Tool:** This application is **not** a clone of, affiliated with, endorsed by, or maintained by the Ministry of Health and Family Welfare (MoHFW), the Government of India, or the official Janani/RCH/ANMOL apps. Users remain solely responsible for complying with applicable Indian laws (including confidentiality and data-protection rules) and never leaking, sharing, or misusing maternal or newborn records.

<div align="center">

💖 **Dedicated to all ANMs, ASHAs, CHOs, and frontline nurses** in gratitude for their tireless care of mothers and newborns.

✨ Inspired by **Janani** · Built with help from **Gemini AI**  
👨‍💻 Coded by **[socialdoctor555](https://github.com/socialdoctor555-droid)** in association with **stoned420** on GitHub

<sub>Made completely offline with care for mothers &amp; newborns.</sub>

</div>
