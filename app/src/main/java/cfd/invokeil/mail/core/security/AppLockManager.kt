package cfd.invokeil.mail.core.security

import android.app.Activity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-lock gate (screen 20 settings). Biometric/PIN prompt over the whole app
 * when enabled and the lock timeout has passed.
 */
@Singleton
class AppLockManager @Inject constructor() {

    /**
     * Authenticator set must be version-aware: combining DEVICE_CREDENTIAL with
     * biometrics throws IllegalArgumentException on API < 30 (a startup crash
     * whenever app-lock is enabled). API 28-29 → strong biometrics only.
     */
    private val allowedAuthenticators: Int
        get() = if (android.os.Build.VERSION.SDK_INT >= 30) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        }

    /** Whether the app supports strong-enough biometrics or device credential. */
    fun canAuthenticate(activity: Activity): Boolean {
        val bm = BiometricManager.from(activity)
        return bm.canAuthenticate(allowedAuthenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }

    /** Shows the system prompt. [onSuccess]/[onError] are called on the main thread. */
    fun authenticate(activity: FragmentActivity, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val executor = Executors.newSingleThreadExecutor()
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    activity.runOnUiThread { onSuccess() }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    activity.runOnUiThread { onError(errString.toString()) }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Dakly")
            .setSubtitle("Your mail is protected")
            .setAllowedAuthenticators(allowedAuthenticators)
            .build()
        runCatching { prompt.authenticate(info) }.onFailure { onError(it.message ?: "Lock unavailable.") }
    }
}
