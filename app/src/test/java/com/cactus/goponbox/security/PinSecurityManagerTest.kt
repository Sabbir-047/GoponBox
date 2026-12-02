package com.cactus.goponbox.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PinSecurityManagerTest {

    private lateinit var context: Context
    private lateinit var keystoreManager: KeystoreManager
    private lateinit var pinStateFile: File
    private var fakeNowMs: Long = 1_000_000L

    private fun generateTestKey(): SecretKey {
        val generator = KeyGenerator.getInstance("AES")
        generator.init(256)
        return generator.generateKey()
    }

    private fun createManager(
        iterations: Int = PinSecurityManager.DEFAULT_PBKDF2_ITERATIONS
    ): PinSecurityManager {
        return PinSecurityManager(
            context = context,
            keystoreManager = keystoreManager,
            clockMs = { fakeNowMs },
            pbkdf2Iterations = iterations
        )
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        pinStateFile = File(context.filesDir, PinSecurityManager.PIN_STATE_FILE_NAME)
        pinStateFile.delete()
        File(context.filesDir, "${PinSecurityManager.PIN_STATE_FILE_NAME}.tmp").delete()

        val testKey = generateTestKey()
        keystoreManager = KeystoreManager(testKeyProvider = { testKey })
        fakeNowMs = 1_000_000L
    }

    @After
    fun tearDown() {
        pinStateFile.delete()
        File(context.filesDir, "${PinSecurityManager.PIN_STATE_FILE_NAME}.tmp").delete()
    }

    @Test
    fun setPinStoresEncryptedNonPlaintextRecordWithUniqueSaltAndVerifies() {
        val manager = createManager()
        assertFalse(manager.isPinConfigured())
        assertEquals(PinVerificationResult.NotConfigured, manager.verifyPin("1234"))

        val secretPin = "739158"
        manager.setPin(secretPin)
        assertTrue(manager.isPinConfigured())
        assertTrue(pinStateFile.exists())

        // Zero plaintext PIN digits may appear anywhere in the encrypted file on disk.
        val rawText = pinStateFile.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse("Plaintext PIN must never be written to storage", rawText.contains(secretPin))

        val firstSnapshot = pinStateFile.readBytes()

        assertEquals(PinVerificationResult.Success, manager.verifyPin(secretPin))

        // Re-setting the exact same PIN must sample a new random 16-byte salt & fresh IV.
        manager.setPin(secretPin)
        val secondSnapshot = pinStateFile.readBytes()
        assertFalse(firstSnapshot.contentEquals(secondSnapshot))
        assertEquals(PinVerificationResult.Success, manager.verifyPin(secretPin))

        // Rejects invalid PIN lengths and non-numeric inputs cleanly.
        assertThrows(IllegalArgumentException::class.java) { manager.setPin("123") }
        assertThrows(IllegalArgumentException::class.java) { manager.setPin("1234567") }
        assertThrows(IllegalArgumentException::class.java) { manager.setPin("12ab") }
    }

    @Test
    fun fiveConsecutiveWrongAttemptsTriggerCooldownAndResetOnValidOrBiometricUnlock() {
        val manager = createManager()
        manager.setPin("2468")

        for (attempt in 1..4) {
            val result = manager.verifyPin("0000")
            assertEquals(
                PinVerificationResult.Incorrect(
                    failedAttempts = attempt,
                    remainingAttempts = PinSecurityManager.MAX_FAILED_ATTEMPTS - attempt
                ),
                result
            )
            assertEquals(0L, manager.getCooldownRemainingMillis())
        }

        // 5th consecutive failure triggers 30s cooldown immediately.
        val fifthResult = manager.verifyPin("9999")
        assertTrue(fifthResult is PinVerificationResult.CooldownActive)
        fifthResult as PinVerificationResult.CooldownActive
        assertEquals(5, fifthResult.failedAttempts)
        assertEquals(PinSecurityManager.COOLDOWN_DURATION_MS, fifthResult.remainingMillis)

        // Even the correct PIN is blocked while cooldown is active.
        val blockedResult = manager.verifyPin("2468")
        assertTrue(blockedResult is PinVerificationResult.CooldownActive)

        // After advancing past cooldown, valid PIN succeeds and resets failure counters.
        fakeNowMs += PinSecurityManager.COOLDOWN_DURATION_MS
        assertEquals(0L, manager.getCooldownRemainingMillis())
        assertEquals(PinVerificationResult.Success, manager.verifyPin("2468"))
        assertEquals(0, manager.getFailedAttempts())

        // Repeat 5 wrong attempts and verify biometric resetFailedAttempts clears cooldown immediately.
        repeat(5) { manager.verifyPin("1111") }
        assertTrue(manager.getCooldownRemainingMillis() > 0L)
        manager.resetFailedAttempts()
        assertEquals(0, manager.getFailedAttempts())
        assertEquals(0L, manager.getCooldownRemainingMillis())
        assertEquals(PinVerificationResult.Success, manager.verifyPin("2468"))
    }

    @Test
    fun clearPinAndTamperedFileFailClosedCleanly() {
        val manager = createManager()
        manager.setPin("4815")
        assertTrue(manager.isPinConfigured())

        // Corrupting the AES-GCM ciphertext fails authentication closed rather than bypassing.
        val bytes = pinStateFile.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0x55).toByte()
        pinStateFile.writeBytes(bytes)
        assertFalse(manager.isPinConfigured())
        assertEquals(PinVerificationResult.NotConfigured, manager.verifyPin("4815"))

        manager.setPin("9021")
        assertTrue(manager.isPinConfigured())
        manager.clearPin()
        assertFalse(manager.isPinConfigured())
        assertFalse(pinStateFile.exists())
        assertEquals(PinVerificationResult.NotConfigured, manager.verifyPin("9021"))
    }

    @Test
    fun enforcesMinimumHundredThousandPbkdf2Iterations() {
        assertThrows(IllegalArgumentException::class.java) {
            createManager(iterations = 99_999)
        }
    }

    @Test
    fun decoyPinRequiresPrimaryRejectsSamePinAndDistinguishesUnlockModes() {
        val manager = createManager()

        // Decoy PIN requires primary PIN to be configured first.
        assertThrows(IllegalStateException::class.java) {
            manager.setDecoyPin("8899")
        }

        manager.setPin("1357")
        assertTrue(manager.isPinConfigured())
        assertFalse(manager.isDecoyPinConfigured())

        // Rejects decoy PIN matching the primary PIN cleanly.
        assertThrows(IllegalArgumentException::class.java) {
            manager.setDecoyPin("1357")
        }
        assertFalse(manager.isDecoyPinConfigured())

        // Configures distinct decoy PIN stored encrypted without plaintext digits.
        manager.setDecoyPin("889900")
        assertTrue(manager.isDecoyPinConfigured())
        val rawText = pinStateFile.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(rawText.contains("1357"))
        assertFalse(rawText.contains("889900"))

        assertEquals(
            PinVerificationResult.Unlocked(PinUnlockMode.VALID_PRIMARY),
            manager.verifyPin("1357")
        )
        assertEquals(
            PinVerificationResult.Unlocked(PinUnlockMode.VALID_DECOY),
            manager.verifyPin("889900")
        )

        // Updating primary PIN to match decoy PIN fails; updating primary PIN preserves decoy.
        assertThrows(IllegalArgumentException::class.java) {
            manager.setPin("889900")
        }
        manager.setPin("2468")
        assertTrue(manager.isDecoyPinConfigured())
        assertEquals(
            PinVerificationResult.Unlocked(PinUnlockMode.VALID_PRIMARY),
            manager.verifyPin("2468")
        )
        assertEquals(
            PinVerificationResult.Unlocked(PinUnlockMode.VALID_DECOY),
            manager.verifyPin("889900")
        )

        // Failed attempts cooldown blocks BOTH primary and decoy PINs.
        repeat(5) { manager.verifyPin("0000") }
        assertTrue(manager.verifyPin("2468") is PinVerificationResult.CooldownActive)
        assertTrue(manager.verifyPin("889900") is PinVerificationResult.CooldownActive)

        fakeNowMs += PinSecurityManager.COOLDOWN_DURATION_MS
        assertEquals(
            PinVerificationResult.Unlocked(PinUnlockMode.VALID_DECOY),
            manager.verifyPin("889900")
        )
        assertEquals(0, manager.getFailedAttempts())

        // clearDecoyPin removes only the decoy digest while keeping primary PIN functional.
        manager.clearDecoyPin()
        assertFalse(manager.isDecoyPinConfigured())
        assertTrue(manager.isPinConfigured())
        assertEquals(
            PinVerificationResult.Unlocked(PinUnlockMode.VALID_PRIMARY),
            manager.verifyPin("2468")
        )
        assertTrue(manager.verifyPin("889900") is PinVerificationResult.Incorrect)

        manager.clearPin()
        assertFalse(manager.isPinConfigured())
        assertFalse(manager.isDecoyPinConfigured())
    }
}
