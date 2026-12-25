// v2026.12.25
package androidx.biometric

import android.content.Context
import androidx.fragment.app.FragmentActivity
import java.util.concurrent.Executor
import kue.base.Phone
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics

class BiometricManager private constructor() {
    object Authenticators {
        const val BIOMETRIC_STRONG = 15
        const val BIOMETRIC_WEAK = 255
        const val DEVICE_CREDENTIAL = 32768
    }

    fun canAuthenticate(by: Int): Int =
        if (LAContext().canEvaluatePolicy(policy(by), null)) BIOMETRIC_SUCCESS else BIOMETRIC_ERROR_NONE_ENROLLED

    companion object {
        const val BIOMETRIC_SUCCESS = 0
        const val BIOMETRIC_ERROR_NONE_ENROLLED = 11

        fun from(context: Context): BiometricManager = BiometricManager()
    }
}

/** Without the passcode allowed, only a fingerprint or a face will do. */
private fun policy(by: Int): Long =
    if (by and BiometricManager.Authenticators.DEVICE_CREDENTIAL != 0) LAPolicyDeviceOwnerAuthentication.toLong()
    else LAPolicyDeviceOwnerAuthenticationWithBiometrics.toLong()

class BiometricPrompt(activity: FragmentActivity, private val on: Executor, private val heard: AuthenticationCallback) {
    class AuthenticationResult internal constructor()

    abstract class AuthenticationCallback {
        open fun onAuthenticationSucceeded(result: AuthenticationResult) {}

        open fun onAuthenticationError(errorCode: Int, errString: CharSequence) {}

        open fun onAuthenticationFailed() {}
    }

    class PromptInfo private constructor(internal val title: String, internal val by: Int) {
        class Builder {
            private var title = ""
            private var by = BiometricManager.Authenticators.BIOMETRIC_STRONG

            fun setTitle(to: CharSequence): Builder = apply { title = to.toString() }

            fun setSubtitle(to: CharSequence?): Builder = this

            fun setDescription(to: CharSequence?): Builder = this

            fun setNegativeButtonText(to: CharSequence): Builder = this

            fun setConfirmationRequired(needed: Boolean): Builder = this

            fun setAllowedAuthenticators(to: Int): Builder = apply { by = to }

            fun build(): PromptInfo = PromptInfo(title, by)
        }
    }

    private var asking: LAContext? = null

    fun authenticate(info: PromptInfo) {
        val asked = LAContext()
        asking = asked
        asked.evaluatePolicy(policy(info.by), info.title) { yes, error ->
            Phone.onMain {
                asking = null
                on.execute {
                    if (yes) heard.onAuthenticationSucceeded(AuthenticationResult())
                    else heard.onAuthenticationError(error?.code?.toInt() ?: 0, error?.localizedDescription ?: "")
                }
            }
        }
    }

    fun cancelAuthentication() {
        asking?.invalidate()
        asking = null
    }
}
