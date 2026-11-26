# Layer 2: Local Room Metadata Database & Runtime Verification

**Branch:** `layer-2/room-metadata-db`  
**Status:** `[x] Completed & Verified` (Verified on `2026-11-26`; awaiting merge approval to `main`)  
**Goal:** Implement the application-private Room SQLite metadata store (`vault.db`) for encrypted vault entries and verify all CRUD, ordering, conflict, edge-case, and singleton guarantees with automated JVM SQLite tests.

---

## 1. SQLite Schema (`vault_files`)

Defined by [`VaultFileEntity`](../app/src/main/java/com/cactus/goponbox/data/db/VaultFileEntity.kt):

| Column | Kotlin Type | SQLite Constraint | Purpose |
| :--- | :--- | :--- | :--- |
| `id` | `String` | `PRIMARY KEY NOT NULL` | Unique vault item UUID |
| `originalName` | `String` | `NOT NULL` | Original user-facing filename |
| `mimeType` | `String` | `NOT NULL` | Document MIME type for preview/intent dispatch |
| `encryptedFileName` | `String` | `NOT NULL` | Ciphertext blob filename inside `getFilesDir()` |
| `fileSizeBytes` | `Long` | `NOT NULL` | Original file size in bytes |
| `createdAt` | `Long` | `NOT NULL` | Epoch timestamp (ms) used for `ORDER BY createdAt DESC` |

> **Security Isolation:** Plaintext payloads are never stored in SQLite. `VaultDao` exposes reactive `Flow<List<VaultFileEntity>>` queries and `suspend` CRUD operations via [`VaultDao`](../app/src/main/java/com/cactus/goponbox/data/db/VaultDao.kt).

---

## 2. KSP Code Generation & OS Sandboxing

- **KSP Annotation Processing:** Room `2.8.0` (`com.google.devtools.ksp` `2.0.21-1.0.27`) compiles `@Database` and `@Dao` contracts at build time into `app/build/generated/ksp/debug/kotlin/com/cactus/goponbox/data/db/VaultDatabase_Impl.kt`.
- **Private App Sandbox Storage:** [`VaultDatabase`](../app/src/main/java/com/cactus/goponbox/data/db/VaultDatabase.kt) initializes `"vault.db"` with double-checked locking (`@Volatile private var INSTANCE`) and `context.applicationContext`. On Android OS, SQLite stores the database at `/data/data/com.cactus.goponbox/databases/vault.db` under the app's unique Linux UID/GID (`rwx------`), and `allowBackup="false"` (configured in Layer 1) blocks unencrypted ADB/cloud extraction.

---

## 3. Automated Test Verification (`VaultDatabaseTest`)

Executed via `bash scripts/run_tests.sh` using Robolectric `4.14.1` (`@Config(sdk = [35])`) and `Room.inMemoryDatabaseBuilder` on the JVM:

| # | Test Case | Verified Behavior | Result |
| :---: | :--- | :--- | :---: |
| 1 | `insertAndRetrieveFileById` | Persists and loads all `VaultFileEntity` columns accurately | `PASS` (51.04s) |
| 2 | `getAllFilesReturnsNewestFirst` | Confirms `getAllFiles().first()` orders strictly by `createdAt DESC` | `PASS` (0.139s) |
| 3 | `insertWithDuplicateIdReplacesCleanly` | Confirms `OnConflictStrategy.REPLACE` updates without duplicates or SQL errors | `PASS` (0.181s) |
| 4 | `deleteByIdRemovesOnlyTargetRecord` | Confirms `deleteFileById` removes only the targeted row | `PASS` (0.239s) |
| 5 | `queryAndDeleteNonExistentIdHandledGracefully` | Returns `null` on missing UUID and deletes safely with no exception | `PASS` (0.230s) |
| 6 | `singletonDatabaseReturnsSameInstance` | Confirms `VaultDatabase.getInstance(context)` returns identical instance | `PASS` (0.086s) |

**Suite Summary:** `6 tests, 0 skipped, 0 failures, 0 errors` (`TEST-com.cactus.goponbox.data.db.VaultDatabaseTest.xml`) + `assembleDebug` `BUILD SUCCESSFUL` + KSP `VaultDatabase_Impl.kt` verified.
