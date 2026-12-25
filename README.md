# RCH Register – Phase 1

## Folder tree (★ = in Phase 1; others show their phase)
    .github/workflows/android-build.yml ★
    settings.gradle.kts, build.gradle.kts, gradle.properties, .gitignore ★
    gradle/libs.versions.toml ★
    app/build.gradle.kts ★
    app/schemas/                      (generated, P2)
    app/src/main/AndroidManifest.xml ★
    app/src/main/res/{values,xml,drawable}/ ★
    app/src/main/kotlin/org/rch/register/
      RchApplication.kt, MainActivity.kt ★ (starters)
      domain/ClinicalRules.kt         P2
      data/db/{entity,dao}/           P2
      security/ data/photo/ data/backup/  P3
      data/repository/ di/AppContainer.kt ui/viewmodel/  P4
      ui/{dashboard,drawer,list}/     P5
      ui/{form,detail,camera,viewer}/ P6
    app/src/test/kotlin/              P2

## Versions
AGP 9.4.0 · Gradle 9.6.0 · JDK 17 · Kotlin 2.3.21 · KSP 2.3.9 · Compose BOM 2026.09.00 ·
Room 2.8.4 · SQLCipher 4.19.1 · CameraX 1.6.0 · Biometric 1.1.0

Do not move to Compose BOM 2026.12.00 while compileSdk is 37: it needs 37.1 or later.

## Build
No Gradle wrapper is needed: the workflow installs Gradle itself. Push to `main`, open
Actions, and download the `rch-register-apk` artifact.

## Signing (set up before entering real patient data)
Debug APKs from GitHub get a new signing key on each run, so an update cannot install over the
old app, and uninstalling erases all records. Create one key, keep a safe copy, never commit it:

    keytool -genkeypair -v -keystore release.jks -alias rch -keyalg RSA -keysize 2048 -validity 10000
    base64 -w0 release.jks

Add repository secrets KEYSTORE_B64, KEYSTORE_PASSWORD, KEY_ALIAS (rch), KEY_PASSWORD.
