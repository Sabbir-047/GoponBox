# Layer 3: Android Hardware Keystore & AES-256-GCM Encryption Engine

**Branch:** `layer-3/keystore-aes-gcm`  
**Status:** `[x] Completed & Verified` (Verified on `2026-11-26`; awaiting merge approval to `main`)  
**Goal:** Implement the hardware-backed `AndroidKeyStore` symmetric key manager and chunked streaming AES-256-GCM encryption/decryption engine with strict binary header validation and tamper detection.

---

## 1. Keystore Architecture ([`KeystoreManager.kt`](../app/src/main/java/com/cactus/goponbox/security/KeystoreManager.kt))

- **Provider & Alias:** Manages a 256-bit AES symmetric key under alias `"goponbox_master_aes_key"` inside `"AndroidKeyStore"`.
- **Key Generation Parameters (`KeyGenParameterSpec`):**
  - `PURPOSE_ENCRYPT or PURPOSE_DECRYPT`
  - `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, `256`-bit key size
  - `setRandomizedEncryptionRequired(true)` so `AndroidKeyStore` generates a fresh, unpredictable 12-byte IV on every `Cipher.ENCRYPT_MODE` initialization.
- **Cipher Creation:**
  - `createEncryptCipher()` initializes `AES/GCM/NoPadding` in `ENCRYPT_MODE` without a caller-supplied IV.
  - `createDecryptCipher(iv: ByteArray)` validates the 12-byte IV and initializes `AES/GCM/NoPadding` with `GCMParameterSpec(128, iv)` (128-bit authentication tag).
  - Internal `SecretKey` overloads allow deterministic JVM unit testing of the identical framing and cipher behavior without hardware Keystore dependencies.

---

## 2. Chunked Stream Engine & `.dat` Wire Format ([`CryptoEngine.kt`](../app/src/main/java/com/cactus/goponbox/security/CryptoEngine.kt))

Streams payloads through `CipherOutputStream` / `CipherInputStream` using a fixed **8,192-byte (`8 KB`)** buffer so multi-megabyte documents maintain constant heap memory usage.

| Offset | Length | Field | Validation / Guarantee |
| :--- | :--- | :--- | :--- |
| `0` | `1` byte | Format Version | Must equal `0x01` |
| `1` | `1` byte | IV Length | Must equal `12` (`GCM_IV_LENGTH_BYTES`) |
| `2..13` | `12` bytes | Random GCM IV | Extracted from `cipher.iv`; unique per encryption |
| `14..EOF` | Variable | Ciphertext + GCM Tag | AES-256-GCM payload + 16-byte integrity tag |

Any version mismatch, invalid IV length, truncated header/body, tampered ciphertext/IV byte, or wrong decryption key throws `SecurityException` rather than returning corrupted plaintext.

---

## 3. Automated Test Verification (`CryptoEngineTest` & Full Suite)

Executed via `bash scripts/run_tests.sh` (`TEST-com.cactus.goponbox.security.CryptoEngineTest.xml`):

| # | Test Case | Verified Behavior | Result |
| :---: | :--- | :--- | :---: |
| 1 | `encryptAndDecryptSmallTextRoundTrip` | Byte-for-byte UTF-8 encryption/decryption and `.dat` header framing | `PASS` (0.003s) |
| 2 | `encryptAndDecryptMultiChunkStream` | Streams a `2.5 MB` binary payload across >300 8 KB chunks without corruption | `PASS` (1.347s) |
| 3 | `repeatedEncryptionGeneratesUniqueIvAndCiphertext` | Confirms distinct 12-byte IVs and ciphertexts on repeated identical inputs | `PASS` (0.046s) |
| 4 | `tamperedCiphertextFailsAuthentication` | Mutated ciphertext byte and mutated IV byte both fail with `SecurityException` | `PASS` (0.003s) |
| 5 | `truncatedOrInvalidHeaderFailsSafely` | Empty stream, short header, bad version, bad IV length, and truncated body fail safely | `PASS` (0.006s) |
| 6 | `wrongKeyFailsDecryption` | Decryption with a mismatched AES-256 key fails with `SecurityException` | `PASS` (0.001s) |

**Full Suite Summary:** `CryptoEngineTest` (`6/6` passed in `1.408s`) + `VaultDatabaseTest` (`6/6` passed in `6.532s`) = **`12/12` passed, `0` skipped, `0` failures, `0` errors** + `assembleDebug` `BUILD SUCCESSFUL` + KSP `VaultDatabase_Impl.kt` verified.
