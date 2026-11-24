package com.anandu.windsor.security

import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Every command to the car needs the owner's fingerprint or face (or the phone's screen lock as
 * a fallback, which Android offers itself). One check unlocks controls for [GRACE_MS], so sending
 * two commands in a row doesn't ask twice.
 */
object Biometric {
    private const val GRACE_MS = 60_000L
    private const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** Elapsed-realtime of the last successful check; survives screen changes, not app restarts. */
    @Volatile private var verifiedAt = 0L

    fun recentlyVerified(): Boolean = verifiedAt != 0L && SystemClock.elapsedRealtime() - verifiedAt < GRACE_MS

    /** False when the phone has no screen lock at all; controls then stay unavailable. */
    fun available(activity: FragmentActivity): Boolean =
        BiometricManager.from(activity).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Runs [onSuccess] after a successful check (or straight away inside the grace window).
     * [onFail] gets a short reason when the user cancels or the phone can't check.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String? = null,
        onFail: (String) -> Unit = {},
        onSuccess: () -> Unit,
    ) {
        if (recentlyVerified()) {
            onSuccess()
            return
        }
        if (!available(activity)) {
            onFail("Set up a fingerprint, face or screen lock on this phone to use the controls.")
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    verifiedAt = SystemClock.elapsedRealtime()
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onFail(
                        when (errorCode) {
                            BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED -> "Cancelled"
                            else -> errString.toString()
                        },
                    )
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .apply { subtitle?.let { setSubtitle(it) } }
                .setAllowedAuthenticators(ALLOWED)
                .setConfirmationRequired(false)
                .build(),
        )
    }
}
