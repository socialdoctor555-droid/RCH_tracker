# Changelog

All notable changes to **e-Maatrini** (Maternal, Antenatal & Newborn Register) are documented in this file.

---

## [4.0.2] — 2026-12-29 (Official Public Stable Release)

Official public release combining the **v4.0** feature set (**3 mutually exclusive sync modes**, **multi-page Lab reports & documents**, single **Aadhaar card** capture) with the **v4.0.1** SQLCipher stability fix and **v4.0.2** deep battery and radio optimizations.

### ⚡ Battery, Radio & Efficiency Upgrades (v4.0.2)
- **Zero Idle-Sync Rewrites & Cursor Churn:** Incremental pulls now use exclusive `gt.` queries (falling back to `gte.` only across full 200-row page splits), identical already-synced rows are skipped before writing (`shouldApplyRemote()`), and sync cursors update only when the server timestamp advances—preventing redundant Room invalidations and Dashboard recomputations.
- **Debounced Background Sync & Unlock Cooldown:** Rapid form saves coalesce with a **15-second debounce** (`ExistingWorkPolicy.REPLACE`) into a single network burst. Unlock sync verifies validated internet connectivity (`ConnectivityManager`) and skips redundant pulls within a **4-minute cooldown** when zero local changes are pending.
- **Faster Radio Active Window & Smart Retries:** `pullAll()` prefetches page 1 of all 7 tables concurrently (bounded to 3 streams matching OkHttp's pool), cutting rural cellular radio wake time from 7 sequential round-trips to ~2–3. Staff directory refreshes use a **30-minute TTL**, and `SyncWorker` stops retrying immediately on auth/revocation errors.
- **True Zero-Network Footprint in Offline & WhatsApp Modes:** UI screens observe `SyncSessionStore` directly and collect `syncRunState` / `pendingSyncCount` only in Supabase mode—keeping `SyncManager`, `SupabaseClient`, and `OkHttpClient` completely uninitialized in Complete Offline and WhatsApp Sync modes. WorkManager now initializes on-demand (`Configuration.Provider`) instead of opening `workdb` on every cold start, and idle OkHttp TLS sockets are evicted on background/low memory (`trimMemory()`).
- **Zero Infinite Loading Spinners:** `DocumentThumbnail`, `ReportPageThumbnail`, and `PhotoViewer` track explicit loading completion (`PhotoLoadState`) and render a static fallback icon if a photo is unavailable offline, eliminating continuous 60–120 FPS spinner drain.
- **Lazy ID Decryption:** Patient profiles display a masked ID placeholder by default and invoke AndroidKeyStore decryption only when **Show** is tapped (clearing plaintext immediately on **Hide**).

### 🐛 Stability Fixes (v4.0.1)
- **Fixed Startup Force Close on SQLCipher:** Switched `PRAGMA temp_store` from `FILE` to `MEMORY` in `DatabaseProvider.kt` so SQLCipher temporary sort/join B-trees never fail against Android's non-writable `/tmp`.
- **Main-Thread Hygiene:** Moved WhatsApp export cache cleanup (`cleanupExportCache()`) onto `Dispatchers.IO`.

---

## [4.0.0] — 2026-12-29 (Major Feature Release)

A major release introducing **3 mutually exclusive sync modes**, **multi-page Lab reports & documents** inside every ANC, PNC, and HBNC visit, a simplified single **Aadhaar card** capture slot, and core performance/reliability upgrades for 4 GB+ Android devices.

### ✨ Added
- **3 Mutually Exclusive Sync Modes (*Settings → Sync Mode*):** Switch cleanly between **Complete Offline**, **WhatsApp Sync (`.rchsync`)**, and **Supabase Cloud Sync**. Enabling one mode disables the other two across both UI and background workers.
  - **Complete Offline:** Cancels scheduled background sync, hides all sync bars, and keeps every record and photo strictly local.
  - **WhatsApp Encrypted Sync (Zero-Server, ₹0 Forever):** Export a single Area or all Areas as an AES-256-GCM encrypted `.rchsync` file (delta or full snapshot, with optional photos) via `FileProvider` to WhatsApp or Nearby Share. Uses PBKDF2-HMAC-SHA256 (210,000 iterations), an 8-character **Key ID** mismatch guard, per-file HMAC keys, chunked GCM verification, preview-before-merge sheet, and idempotent UUID/timestamp transactional merge.
  - **Supabase Cloud Sync:** Offline-first ASHA ↔ ANM team sync with strict 1-ASHA-per-Area Row-Level Security, self-service Sub-Centre creation, invite codes, relieving-ANM handover, and instant lost-phone revocation.
- **Multi-Page Lab Reports & Documents (ANC, PNC & HBNC):**
  - Dedicated **Lab reports & documents** section placed directly below **Visit & Vitals** (`AncForm`), **Postnatal Check** (`PncForm`), and **Newborn Check** (`HbncForm`) so it is never missed during field entry.
  - Capture unlimited multi-page reports (3–4+ pages) via **Camera** or multi-select **Gallery** (`PickMultipleVisualMedia`), view scrollable `P1, P2, P3...` page thumbnails, and inspect reports in the zoomable viewer with **`Prev` / `Page X of Y` / `Next`**, per-page replace, and 2-tap delete.
  - Document count badges (`1 doc`, `4 docs`) shown on ANC history, PNC schedule, and HBNC schedule rows; full encrypted support across Room `v7` (`MIGRATION_6_7`), `.rchbak` backups, WhatsApp `.rchsync`, and Supabase sync.
- **Automated `v*` Release Workflow:** Updated `.github/workflows/android-build.yml` and `app/build.gradle.kts` to build, verify (unit tests, Baseline Profile, 16 KB ELF alignment), and auto-attach signed APKs on `v*` and `sync-v*` tags.

### 🔄 Changed
- **Simplified Single Aadhaar Card Slot:** Removed the redundant **Aadhaar card back (optional)** row from registration and profile screens, leaving one clean **Aadhaar card** slot while preserving full backward compatibility with older records and backups.
- **Upgrade-Safe Sync Defaults:** Existing signed-in Supabase installs automatically stay in **Supabase** mode on upgrade; fresh installs default to **Complete Offline** until another mode is selected.

### ⚡ Core Performance & Security Upgrades (v4.0.0)
- **Zero-I/O Thumbnail Scroll Hits:** Cached thumbnails in `PatientAvatar`, `DocumentThumbnail`, and `ReportPageThumbnail` render immediately without launching an IO coroutine or disk `stat()` call; rounded shapes hoisted out of recomposition.
- **AndroidKeyStore & PhotoStore Hardening:** Cached non-exportable `SecretKey` handle (cutting repeated Binder IPC), crash-safe atomic `.tmp` + `fd.sync()` + rename photo writes, heap-scaled thumbnail LRU (`4–12 MB`), and zero-wiping of plaintext byte buffers.
- **Batched SQLCipher Sync & Zero-Copy WhatsApp Merge:** 2-minute profile TTL for photo downloads, `CompletableDeferred` in-flight download deduplication, 30-second 404 backoff, 60-second OkHttp `callTimeout`, parent ID caches + batched `withTransaction` commits, zero-copy `movePreEncryptedFrom()`, non-blocking `.apply()` preferences, zero-allocation `VisitPhotoPaths.count()`, and updated ART Baseline & Startup Profiles.

### ⬆️ Upgrading to v4.0.2
- **From v3.x / v4.0.0 / v4.0.1 (`online-sync` / `org.rch.register.sync`):** Install `e-Maatrini-v4.0.2.apk` directly over your existing app (do not uninstall). Room migrates in place (`v6 → v7`) and preserves all records, photos, and settings.
- **From v2.0.0 (legacy offline `org.rch.register`):** `e-Maatrini v4.0.2` installs side-by-side. Export an encrypted `.rchbak` backup from v2.0.0 and restore it inside v4.0.2.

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
