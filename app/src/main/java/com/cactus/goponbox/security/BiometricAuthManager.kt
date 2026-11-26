package com.cactus.goponbox.security

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Sealed outcome emitted by [BiometricAuthManager.authenticate].
 */
sealed class BiometricAuthResult {
    data object Authenticated : BiometricAuthResult()
    data class Error(val errorCode: Int, val message: String) : BiometricAuthResult()
    data object Cancelled : BiometricAuthResult()
    data class Unavailable(val reason: String) : BiometricAuthResult()
}

/**
 * Wraps AndroidX [BiometricPrompt] and [BiometricManager] for hardware-enforced vault unlocking.
 *
 * Uses `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` on Android 11+ (API 30+) and `BIOMETRIC_STRONG`
 * on API 26–29 to maintain compatibility across the full supported SDK matrix.
 */
class BiometricAuthManager {

    /**
     * Checks hardware/credential readiness and returns `null` if authentication can proceed,
     * or [BiometricAuthResult.Unavailable] explaining why authentication cannot start.
     */
    fun checkAvailability(activity: FragmentActivity): BiometricAuthResult.Unavailable? {
        val biometricManager = BiometricManager.from(activity)
        val status = biometricManager.canAuthenticate(supportedAuthenticators())
        return when (status) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                BiometricAuthResult.Unavailable("No biometric hardware available on this device.")
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                BiometricAuthResult.Unavailable("Biometric hardware is currently unavailable.")
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                BiometricAuthResult.Unavailable("No biometric or device credentials are enrolled.")
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                BiometricAuthResult.Unavailable("A security update is required for biometric authentication.")
            else ->
                BiometricAuthResult.Unavailable("Biometric authentication unavailable (code=$status).")
        }
    }

    /**
     * Displays the system biometric prompt and delivers a single [BiometricAuthResult] via [onResult].
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String = "Unlock গোপনবক্স",
        subtitle: String = "Authenticate to access your encrypted vault",
        negativeButtonText: String = "Cancel",
        onResult: (BiometricAuthResult) -> Unit
    ) {
        val unavailability = checkAvailability(activity)
        if (unavailability != null) {
            onResult(unavailability)
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onResult(BiometricAuthResult.Authenticated)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                if (isCancellationCode(errorCode)) {
                    onResult(BiometricAuthResult.Cancelled)
                } else {
                    onResult(BiometricAuthResult.Error(errorCode, errString.toString()))
                }
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                // Prompt remains open for retries until success, cancel, or lockout error.
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)
        val promptInfo = buildPromptInfo(title, subtitle, negativeButtonText)
        prompt.authenticate(promptInfo)
    }

    internal fun supportedAuthenticators(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        }
    }

    private fun buildPromptInfo(
        title: String,
        subtitle: String,
        negativeButtonText: String
    ): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(supportedAuthenticators())
        } else {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            builder.setNegativeButtonText(negativeButtonText)
        }
        return builder.build()
    }

    private fun isCancellationCode(errorCode: Int): Boolean {
        return errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
            errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
            errorCode == BiometricPrompt.ERROR_CANCELED
    }
}
