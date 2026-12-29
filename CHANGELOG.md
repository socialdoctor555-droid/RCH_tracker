# Changelog

All notable changes to **e-Maatrini** (Maternal, Antenatal & Newborn Register) are documented in this file.

---

## [4.0.0] — 2026-12-29 (Major Refined Stable Release)

A major refined release introducing **3 mutually exclusive sync modes**, **multi-page Lab reports & documents** inside every ANC, PNC, and HBNC visit, a simplified single **Aadhaar card** capture slot, and deep performance, memory, and reliability optimizations for 4 GB+ Android devices.

### ✨ Added
- **3 Mutually Exclusive Sync Modes (*Settings → Sync Mode*):** Switch cleanly between **Complete Offline**, **WhatsApp Sync (`.rchsync`)**, and **Supabase Cloud Sync**. Enabling one mode disables the other two across both UI and background workers.
  - **Complete Offline:** Cancels scheduled background sync, hides all sync bars, and keeps every record and photo strictly local.
  - **WhatsApp Encrypted Sync (Zero-Server, ₹0 Forever):** Export a single Area or all Areas as an AES-256-GCM encrypted `.rchsync` file (delta or full snapshot, with optional photos) via `FileProvider` to WhatsApp or Nearby Share. Uses PBKDF2-HMAC-SHA256 (210,000 iterations), an 8-character **Key ID** mismatch guard, per-file HMAC keys, chunked GCM verification, preview-before-merge sheet, and idempotent UUID/timestamp transactional merge.
  - **Supabase Cloud Sync:** Retains automatic offline-first ASHA ↔ ANM team sync with strict 1-ASHA-per-Area isolation, self-service Sub-Centre creation, invite codes, relieving-ANM handover, and instant lost-phone revocation.
- **Multi-Page Lab Reports & Documents (ANC, PNC & HBNC):**
  - Added a dedicated **Lab reports & documents** section directly below **Visit & Vitals** (`AncForm`), **Postnatal Check** (`PncForm`), and **Newborn Check** (`HbncForm`) so it is never missed during field entry.
  - Capture unlimited multi-page reports (3–4+ pages) via **Camera** or multi-select **Gallery** (`PickMultipleVisualMedia`), view scrollable `P1, P2, P3...` page thumbnails, and inspect reports in the `FLAG_SECURE` zoomable viewer with **`Prev` / `Page X of Y` / `Next`**, per-page replace, and 2-tap delete.
  - Added document count badges (`1 doc`, `4 docs`) directly on ANC history, PNC schedule, and HBNC schedule rows.
  - Full encrypted support across Room `v7` (`MIGRATION_6_7`), `.rchbak` backups, WhatsApp `.rchsync` files, and Supabase E2EE photo sync/cleanup.
- **Automated `v*` Release Workflow:** Updated `.github/workflows/android-build.yml` and `app/build.gradle.kts` to support clean `v4.0.0` stable tags alongside `sync-v*` tags, with automatic signed APK attachment and 16 KB ELF alignment verification.

### 🔄 Changed
- **Simplified Single Aadhaar Card Slot:** Removed the redundant **Aadhaar card back (optional)** row from registration and profile screens, leaving one clean **Aadhaar card** slot while preserving full backward compatibility with older records and backups.
- **Upgrade-Safe Sync Defaults:** Existing signed-in Supabase installs automatically stay in **Supabase** mode on upgrade; fresh installs default to **Complete Offline** until another mode is selected.
- **Refreshed Documentation:** Updated `README.md` for v4.0 with the 3-mode comparison, multi-page lab reports workflow, and updated setup instructions.

### ⚡ Performance, Security & Reliability Optimizations
- **Zero-I/O Thumbnail Scroll Hits:** Cached thumbnails in `PatientAvatar`, `DocumentThumbnail`, and `ReportPageThumbnail` now render immediately without launching an IO coroutine or disk `stat()` call; rounded thumbnail shapes are hoisted out of recomposition.
- **AndroidKeyStore Handle Caching:** `KeystoreCrypto` caches the opaque, non-exportable `SecretKey` handle (with automatic retry on `InvalidKeyException`) to eliminate repeated Keystore Binder IPC, and zero-wipes plaintext byte buffers in `encryptText`/`decryptText`.
- **Crash-Safe Atomic Photo Storage:** `PhotoStore` now writes encrypted files via `.tmp` + `fd.sync()` + POSIX `renameTo`, scales thumbnail LRU cache dynamically with device heap (`4–12 MB`, evicted on `onTrimMemory()`), and zero-wipes plaintext buffers after decode/import.
- **Smarter Supabase Networking & Batched SQLCipher Writes:** Added a 2-minute profile verification TTL for on-demand photo downloads (keeping strict profile checks on `syncNow()` and ANM admin actions), `CompletableDeferred` in-flight download deduplication, 30-second 404 backoff, 60-second OkHttp `callTimeout`, lighter `ConnectionPool(3, 2 min)`, in-memory parent ID caches across `pullAll()`/`pushAll()`, and batched `db.withTransaction` sync-state commits.
- **Consistent & Low-RAM WhatsApp Sync:** Export reads all 7 tables inside one transaction for a point-in-time snapshot; import caches UUID lookups, frees parsed `JSONArray` buffers early, and moves staged photos via zero-copy `movePreEncryptedFrom()`.
- **Non-Blocking Preferences & Zero-Allocation UI Badges:** Switched UI-facing `SharedPreferences` writes to `.apply()`, cached uploaded/cleared photo sets and WhatsApp cursors in memory, added `PRAGMA temp_store = FILE`, and introduced zero-allocation `VisitPhotoPaths.count()` for visit list badges.
- **Expanded ART Profiles & Unit Tests:** Added `WhatsAppSyncUi**` to `baseline-prof.txt`, sync startup classes to `startup-prof.txt`, and pure-JVM JUnit tests covering 3-mode exclusivity, `RCHSYNC1` encryption/merge rules, and `VisitPhotoPaths` helpers.

### ⬆️ Upgrading to v4.0.0
- **From v3.x (`online-sync` / `org.rch.register.sync`):** Install `e-Maatrini-v4.0.0.apk` directly over your existing app (do not uninstall). Room runs `MIGRATION_6_7` in place and preserves all records, photos, and settings.
- **From v2.0.0 (legacy offline `org.rch.register`):** `e-Maatrini v4.0.0` installs side-by-side. Export an encrypted `.rchbak` backup from v2.0.0 and restore it inside v4.0.0.

---

## [3.0.x] — 2026-12-28 (`online-sync` Architecture)

- Rebranded app and repository to **e-Maatrini** (`org.rch.register.sync`) with hero banner and updated credits/disclaimer.
- Introduced offline-first **Supabase (`ap-south-1` Mumbai) Team Sync** (Room `v5 → v6` UUIDs, tombstones, delta pull/push cursors, and Row-Level Security for 1-ASHA-per-Area isolation).
- Added self-service **New ANM Sub-Centre setup**, expiring **ASHA & Co-ANM handover invite codes**, staff area assignment, lost-phone revocation, allotted ASHA subtitles beneath every Area, client-side AES-256-GCM E2EE for synced sensitive IDs/photos, and **Auto-clear cloud photos**.

---

## [2.0.0] — 2026-12-27 (Stable Offline Release)

- Completed Performance & Memory Optimization Batches 1–5: R8 Full Mode, ARM-only release builds, SQLCipher WAL + composite indices, `RGB_565` thumbnail pipeline with `onTrimMemory()` eviction, virtualized search, phase-deferred Compose animations, and embedded ART Baseline & Startup Profiles (`profileinstaller`).
- Added 6 accent palettes + 4 surface modes (Light, Grey Black, Pitch Black OLED, System), custom Cupertino Calendar Picker with live DOB age and LMP EDD/POG previews, collapsible optional registration sections, and 72-hour rolling encrypted `.rchbak` auto-backups with status notifications.

---

## [1.0.0] — 2026-12-25 (Initial Offline Foundation)

- Launched encrypted offline-first maternal & newborn register (**Room + SQLCipher + AndroidKeyStore**) with ANC, Delivery, Mother PNC, Newborn HBNC schedules, automated PMSMA high-risk detection, CameraX encrypted photo capture, PIN + biometric lock, encrypted backup/restore, and de-identified CSV export.
