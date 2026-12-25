# RCH Register

An offline-first Android app for ANMs (Auxiliary Nurse Midwives) in India to replace paper registers for tracking **Pregnant Women (PW)**, **ANC visits**, **Delivery Outcomes**, **PNC visits**, and **HBNC visits**.

- **Package:** `org.rch.register`
- **Repository:** `socialdoctor555-droid/RCH_tracker`
- **Platform:** Android 8.0+ (`minSdk = 26`) targeting Android 17 (`compileSdk = 37`, `targetSdk = 37`)
- **UI Style:** Custom Light Pink iOS (Cupertino) / Miuix (HyperOS) design built on Jetpack Compose Foundation (no Material 3 widgets)
- **Connectivity:** Strictly offline (no `INTERNET` or network permissions)

---

## Features

### Clinical & Register Tracking
- **Area-based organization:** Create and manage villages/sub-centre areas from the left navigation drawer, keeping stored names intact.
- **Global dashboard search:** Search immediately by woman's name, husband/guardian name, mobile number, or RCH/MCP ID without having to remember which area a patient belongs to.
- **Live dashboard KPI cards:** Dynamic counts that open filtered lists for:
  1. Due for ANC
  2. Missed ANC date
  3. Due for delivery
  4. High-risk (PMSMA Red Sticker) active PW
  5. PNC due / missed (mother)
  6. HBNC due / missed (newborn)
- **Needs attention list:** Quick dashboard preview highlighting urgent, due, or high-risk cases for fast follow-up.
- **Full pregnancy-to-postnatal lifecycle:**
  - Registration with identifiers, **Date of birth** (live calculated age via `Period.between`, with manual age fallback when DOB is unknown), anthropometry (auto BMI with Asian-Indian risk note at `23.0` and recommended weight-gain ranges), anchor dates (LMP, live EDD/POG preview, optional EDD override), obstetric history (G-P-L-A), baseline labs, medical history, and PMSMA status.
  - Unlimited **ANC visits** with vitals, weight gain tracking, Hb/BP/sugar/urine screening, exam findings, Td/IFA/calcium/albendazole interventions, USG records, danger signs, and follow-up date.
  - **Delivery Outcome & Newborns:** Atomic status transition from active ANC to `DELIVERED_PNC_HBNC`, supporting single/twin/mixed outcomes (live birth / stillbirth / IUD) and auto-generating mother PNC and per-baby HBNC schedules.
  - **Status management:** Track non-active statuses such as `ABORTION`, `MIGRATED_OUT`, and `CLOSED` with a chosen status-change date.
- **Configurable clinical engine:** All visit windows, anaemia/BP/sugar thresholds, late-registration handling, and Day-1 conventions live in `domain/ClinicalRules.kt`.

### Design System & Usability
- **Pure Compose Foundation UI (`ui/cupertino/`):** Spring press-scale feedback (no Material ripples), inset grouped white cards with indented `0.5.dp` hairlines, sliding-pill segmented controls, capsule switches, bottom sheets, and thin-stroke vector icons.
- **Theme switcher:** Defaults to **Light Pink** for outdoor legibility, with **Light Pink / Dark / System** appearance selection in Settings.
- **Adaptive layouts:** Responsive phone and landscape-tablet layouts (no portrait lock, compliant with Android 17 large-screen resizing).
- **Custom calendar picker (`CupertinoCalendarSheet.kt`):**
  - Replaces manual date typing across registration, ANC, delivery, PNC, HBNC, and status-change forms.
  - Adaptive container (bottom sheet on compact phones, centered floating card on tablets).
  - Month/Year quick jumper (opens straight to Year + Month around ~22 years ago for empty Date of Birth fields), month swipe navigation, soft field bounds, and `Today` / `Clear` / `Cancel` / `Done` actions.
  - Live **EDD + POG preview** beneath LMP and live **Age** pill beneath Date of Birth.
- **Custom branding:** Adaptive mother-and-baby launcher icon (`@mipmap/ic_launcher` / `@mipmap/ic_launcher_round`) and cropped in-app sidebar logo (`ic_app_logo.png`).
- **Localization-ready strings:** UI text is split across focused `res/values/strings*.xml` files to simplify adding regional Indian languages (such as Tamil or Hindi) later.

---

## Clinical Rule Defaults

Verify defaults inside `ClinicalRules.kt` against your current official state NHM circular, MoHFW protocols, and ICMR STW 2025 guidance before entering live field records.

| Area | Default Rule (Configurable in `ClinicalRules.kt`) |
|---|---|
| **Core ANC windows** | Visit 1: 0–12 weeks · Visit 2: 14–26 weeks · Visit 3: 28–34 weeks (configurable to 36) · Visit 4: 36–40 weeks |
| **Late registration** | Prior unregistered windows are not flagged as missed by default |
| **Mother PNC schedule** | Days 1 (within 48 hrs), 3, 7, 14, 28, and 42 |
| **Newborn HBNC schedule** | **Institutional:** 6 visits (Days 3, 7, 14, 21, 28, 42) · **Home:** 7 visits (Days 1, 3, 7, 14, 21, 28, 42) · Days 3 & 7 flagged as joint ANM/CHO visits |
| **High-Risk (Red Sticker)** | Age `< 19` or `> 35`, para `> 4`, height `< 145 cm`, Rh-negative, HIV/HBsAg/Syphilis positive, multiple pregnancy, prior LSCS/stillbirth/pre-eclampsia, chronic conditions, Hb `< 11 g/dL` (review `< 9`, urgent `< 7`), BP `>= 140/90` (urgent `>= 160/110`), abnormal blood sugar (`>= 140` DIPSI/RBS/OGTT, `>= 92` FBS), urine albumin `1+` or higher, or manual override |
| **Td reminder logic** | Single Td-Booster if 2 prior doses were given within 3 years of last delivery; otherwise Td-1 and Td-2 (`>= 28` days apart) |

---

## Security, Privacy & Backups

- **Strictly offline:** `AndroidManifest.xml` omits `INTERNET` and `ACCESS_NETWORK_STATE`, and uses no analytics, crash reporting, cloud SDKs, or downloadable fonts.
- **No Android Auto Backup:** `android:allowBackup="false"` with explicit `backup_rules.xml` and `data_extraction_rules.xml`.
- **App lock & screen protection:**
  - 4–6 digit PIN (plus optional `BiometricPrompt` via `FragmentActivity`).
  - Auto re-locks after **60 seconds** in the background (`RELOCK_AFTER_MS = 60_000L`).
  - `FLAG_SECURE` enabled on the app window, CameraX capture dialog, and full-screen photo viewer to block screenshots and Recents previews.
- **Encrypted local storage:**
  - Room database encrypted via **SQLCipher**, with its passphrase protected by **Android Keystore**.
  - Direct `AndroidKeyStore` (`AES/GCM/NoPadding`) cryptography in `KeystoreCrypto.kt` (avoids deprecated `security-crypto` wrappers).
- **Aadhaar privacy (offline, no verification):**
  - Both manual Aadhaar entry and Aadhaar card photos are **optional** and perform **no** UIDAI/e-KYC/OTP/checksum verification.
  - Aadhaar numbers are stored encrypted (masked by default with tap-to-reveal; excluded from database search and default CSV exports).
  - Front and back ID photos are captured via in-app **CameraX** or Android Photo Picker, saved outside the public Gallery inside encrypted app-private storage (`PhotoStore.kt`), and deleted cleanly from temporary `cacheDir` files.
  - Includes a patient-consent toggle (`aadhaarConsentRecorded`) on the ID photos section.
- **Backup & CSV export:**
  - User-triggered password-protected encrypted backup/restore (`ChunkedGcm.kt` + `BackupManager.kt`) so records and encrypted photos can move across devices despite hardware-bound Keystore keys.
  - Summary CSV export (`CsvExporter.kt`) for monthly PHC reporting, excluding Aadhaar numbers and card photos by default.

> **Before field use:** Confirm local/state health-department authorization and applicable Indian data-protection requirements before storing real patient records or ID photos on a personal device. Always test backup and restore after clearing app data to simulate a phone replacement.

---

## Project Structure

```text
.github/workflows/android-build.yml
settings.gradle.kts
build.gradle.kts
gradle.properties
.gitignore
gradle/libs.versions.toml
app/build.gradle.kts
app/src/main/
  AndroidManifest.xml
  kotlin/org/rch/register/
    RchApplication.kt              # App instance, lock state, DB & container lifecycle
    MainActivity.kt                # FLAG_SECURE, edge-to-edge PinkTheme, 60s re-lock
    di/
      AppContainer.kt              # Manual dependency injection container
    domain/
      Enums.kt                     # Status, obstetric, lab, screening, and visit enums
      ClinicalRules.kt             # Pure-Kotlin ANC/PNC/HBNC rules & risk engine
    data/
      db/
        AppDatabase.kt             # Room DB (version 2, MIGRATION_1_2)
        DatabaseProvider.kt        # SQLCipher provider + migrations
        Entities.kt                # Room entities (incl. nullable dateOfBirth)
        Daos.kt                    # Queries & reactive flows
        Mappers.kt                 # Entity/domain mapping & currentAgeYears()
        Models.kt                  # UI/query projection models
      repository/
        RegisterRepository.kt      # Repository facade & changeStatus(date)
      photo/
        PhotoStore.kt              # Encrypted app-private photo storage
      backup/
        ChunkedGcm.kt              # Streaming chunked AES-GCM helper
        BackupManager.kt           # Password-protected backup & restore
        CsvExporter.kt             # De-identified summary CSV register export
    security/
      KeystoreCrypto.kt            # Android Keystore AES-256-GCM helper
      PinManager.kt                # PIN setup, storage & verification
    ui/
      cupertino/
        PinkTheme.kt               # Light Pink / Dark / System tokens & ThemeStore
        Components.kt              # Custom Foundation UI primitives (no Material 3)
        CupertinoCalendarSheet.kt  # Adaptive calendar picker & date field row
      lock/
        LockScreen.kt              # PIN keypad & biometric unlock screen
      viewmodel/
        ViewModels.kt              # Screen state, actions & projections
      main/
        MainScreen.kt              # Dashboard, KPI grid, Needs Attention & sidebar logo
        Lists.kt                   # Search, area & KPI-filtered PW lists
        Detail.kt                  # 3-tab PW detail & status-change sheet
        Form.kt                    # Reusable grouped form & picker helpers
        Forms.kt                   # PW, ANC, Delivery, PNC & HBNC forms
        Manage.kt                  # Areas, Appearance, Backup & CSV export screens
        Photos.kt                  # CameraX capture & FLAG_SECURE zoomable viewer
  res/
    drawable/                      # Thin-stroke vector icons & adaptive foreground XML
      ic_launcher_foreground.xml   # Inset wrapper around ic_launcher_art.png
      ic_baby.xml, ic_back.xml, ic_backspace.xml, ic_calendar.xml, ic_camera.xml,
      ic_check.xml, ic_chevron_right.xml, ic_clear.xml, ic_emblem.xml,
      ic_heart_alert.xml, ic_hospital.xml, ic_launcher.xml, ic_location.xml,
      ic_lock.xml, ic_menu.xml, ic_mother.xml, ic_phone.xml, ic_plus.xml,
      ic_search.xml, ic_settings.xml, ic_warning.xml
    drawable-nodpi/
      ic_launcher_art.png          # Mother-and-baby launcher artwork
      ic_app_logo.png              # 256x256 sidebar emblem
    mipmap-anydpi-v26/
      ic_launcher.xml              # Adaptive launcher icon
      ic_launcher_round.xml        # Adaptive round launcher icon
    values/
      strings.xml, strings_cupertino.xml, strings_forms.xml,
      strings_lock.xml, strings_main.xml, strings_photo.xml,
      themes.xml, ic_launcher_colors.xml
    xml/
      backup_rules.xml
      data_extraction_rules.xml
app/src/test/kotlin/org/rch/register/domain/
  ClinicalRulesTest.kt             # Clinical rules unit tests
```

---

## Tech Stack & Versions

| Component | Version |
|---|---|
| AGP | `9.4.0` |
| Gradle | `9.6.0` |
| JDK | `17` |
| Kotlin | `2.3.21` |
| KSP | `2.3.9` |
| Compose BOM | `2026.09.00` |
| Room | `2.8.4` |
| SQLCipher | `4.19.1` |
| CameraX | `1.6.0` |
| Biometric | `1.1.0` |

> **Compatibility warning:** Do **not** upgrade Compose BOM to `2026.12.00` while `compileSdk` is `37`; it requires `37.1` or later.

---

## Building & Downloading the APK

No Gradle wrapper (`gradlew`) is committed to the repository—the GitHub Actions workflow installs Gradle directly.

1. Push commits to `main`.
2. Open the **Actions** tab on GitHub and select the latest run of `.github/workflows/android-build.yml`.
3. Once it turns green, download the **`rch-register-apk`** artifact and install the APK on your Android device.

If you open the repo locally in Android Studio or build from a local terminal, run `gradle wrapper` once (or let Android Studio generate the wrapper).

### Database Migrations
- **v1 → v2 (`MIGRATION_1_2`):** Adds nullable `dateOfBirth` (`INTEGER` epoch day) to `pregnant_women` so existing device records upgrade in place without losing data. Manual age remains supported when `dateOfBirth` is `NULL`, and `currentAgeYears()` computes live age everywhere (high-risk flagging, detail view, and CSV export).

---

## Release Signing (Required Before Real Patient Data)

Debug APKs built on GitHub Actions receive a new signing key on each run. Installing a newer debug APK over an older one fails, and uninstalling wipes all local records. Set up **one persistent keystore** before entering real patient data, keep an offline backup copy, and **never commit it**.

```bash
keytool -genkeypair -v -keystore release.jks -alias rch -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.jks
```

Add these four GitHub repository secrets (**Settings → Secrets and variables → Actions**):

| Secret | Value |
|---|---|
| `KEYSTORE_B64` | Single-line base64 output of `release.jks` |
| `KEYSTORE_PASSWORD` | Keystore password chosen above |
| `KEY_ALIAS` | `rch` |
| `KEY_PASSWORD` | Key password chosen above |

---

## Workflow Note (Termux)

When pushing updates from Termux, stage specific paths (`git add app/` or `git add README.md`) rather than `git add .` to avoid sweeping temporary zips or pasted terminal snippets into commits.

---

## Maintenance Checklist / Planned Improvements

- **Export Room schemas (`app/schemas/`):** Enable schema export JSON tracking for safer future migrations beyond `version = 2`.
- **Release shrinking rules (`proguard-rules.pro`):** Add explicit Room and SQLCipher keep rules before enabling R8 minification on release APKs.
- **Expand automated tests:** Add coverage beyond `ClinicalRulesTest.kt` for edge cases (late registration, twins/mixed outcomes, Td booster logic) plus `ChunkedGcm`, `BackupManager`, `CsvExporter`, and `PinManager`.
- **Optional cleanup:** Verify and remove the `material3` Gradle dependency once confirmed unused across the entire project (Kotlin screens no longer import it), and swap `ic_emblem` on `LockScreen.kt` to `ic_app_logo.png` if desired for matching branding.
- **Regional languages:** Add translated `res/values-ta/` or `res/values-hi/` string files using the existing split `strings_*.xml` layout.

---

## Project History

- **Phases 1–6b:** Project skeleton & CI, Room DB + `ClinicalRules.kt` + unit tests, Keystore/SQLCipher/PIN/photo encryption/backup & CSV export, manual DI & ViewModels, dashboard/drawer/lists, detail tabs, forms, CameraX capture, and `FLAG_SECURE` viewer.
- **Icon update:** Replaced the default launcher graphic with the adaptive mother-and-baby icon (`@mipmap/ic_launcher`, `@mipmap/ic_launcher_round`).
- **UI redesign (Batches 1–3):** Migrated all screens from Material 3 to a custom Light Pink Cupertino/Miuix design system (`ui/cupertino/`), added thin-stroke vector icons, Light Pink/Dark/System theme switching, adaptive `CupertinoCalendarSheet` across all date inputs, and removed `LegacyMaterialBridge` and Material 3 Kotlin imports.
- **DOB & sidebar logo update:** Added nullable `dateOfBirth` with Room `MIGRATION_1_2`, live age calculation, and `ic_app_logo.png` in the navigation sidebar.
