package com.cactus.goponbox.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Manages the hardware-backed AES-256 symmetric master key in `AndroidKeyStore`.
 *
 * Raw key material remains isolated inside the device's Trusted Execution Environment (TEE)
 * when running on Android hardware. Internal [SecretKey] overloads allow deterministic JVM
 * testing of the identical AES-256-GCM cipher configuration without Android Keystore hardware.
 */
class KeystoreManager internal constructor(
    private val testKeyProvider: (() -> SecretKey)? = null
) {

    constructor() : this(testKeyProvider = null)

    /**
     * Retrieves the existing AES-256 master key from `AndroidKeyStore` or generates a new one.
     */
    @Synchronized
    fun getOrCreateMasterKey(): SecretKey {
        testKeyProvider?.let { return it.invoke() }

        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply {
                load(null)
            }

            if (keyStore.containsAlias(KEY_ALIAS)) {
                val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
                if (existingKey != null) {
                    return existingKey
                }
            }

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE_PROVIDER
            )

            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(AES_KEY_SIZE_BITS)
                .setRandomizedEncryptionRequired(true)
                .build()

            keyGenerator.init(spec)
            return keyGenerator.generateKey()
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Android Keystore master key access failed: ${e.message}", e)
        } catch (e: RuntimeException) {
            throw SecurityException("Android Keystore provider error: ${e.message}", e)
        }
    }

    /**
     * Initializes an AES-256-GCM encryption [Cipher].
     *
     * Under `AndroidKeyStore` with `setRandomizedEncryptionRequired(true)`, the Keystore
     * automatically generates a fresh 12-byte IV accessible via `cipher.iv`.
     */
    fun createEncryptCipher(): Cipher {
        val testProvider = testKeyProvider
        if (testProvider != null) {
            return createEncryptCipher(testProvider.invoke())
        }

        try {
            return Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
            }
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Failed to initialize encryption cipher: ${e.message}", e)
        } catch (e: RuntimeException) {
            throw SecurityException("Keystore encryption cipher initialization error: ${e.message}", e)
        }
    }

    /**
     * Initializes an AES-256-GCM decryption [Cipher] bound to the supplied 12-byte [iv].
     */
    fun createDecryptCipher(iv: ByteArray): Cipher {
        val testProvider = testKeyProvider
        if (testProvider != null) {
            return createDecryptCipher(testProvider.invoke(), iv)
        }

        return createDecryptCipher(getOrCreateMasterKey(), iv)
    }

    internal fun createEncryptCipher(secretKey: SecretKey): Cipher {
        try {
            val iv = ByteArray(GCM_IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            return Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            }
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Failed to initialize test encryption cipher: ${e.message}", e)
        }
    }

    internal fun createDecryptCipher(secretKey: SecretKey, iv: ByteArray): Cipher {
        require(iv.size == GCM_IV_LENGTH_BYTES) {
            "Expected $GCM_IV_LENGTH_BYTES-byte GCM IV, got ${iv.size} bytes."
        }
        try {
            return Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            }
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Failed to initialize decryption cipher: ${e.message}", e)
        } catch (e: RuntimeException) {
            throw SecurityException("Keystore decryption cipher initialization error: ${e.message}", e)
        }
    }

    companion object {
        const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "goponbox_master_aes_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val AES_KEY_SIZE_BITS = 256
        const val GCM_IV_LENGTH_BYTES = 12
        const val GCM_TAG_LENGTH_BITS = 128

        private val secureRandom = SecureRandom()
    }
}
