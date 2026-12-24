// v2026.12.24
package art.kquinn.kuemoney

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * The lock: off to start, turned on in Settings after one successful check. When on, KueMoney asks on opening and again
 * after it has been out of sight for [AWAY_MS]. The phone's own PIN, pattern or password always works too.
 */
object Lock {
    private const val AWAY_MS = 30_000L

    /** Lock on. */
    var on by mutableStateOf(false)
        private set

    /** Locked now: nothing is shown until unlocked. */
    var locked by mutableStateOf(false)
        private set

    /** Hide KueMoney's pages in Recent apps and from screenshots. Off to start, so screenshots can be shared. */
    var hide by mutableStateOf(false)
        private set

    private var leftAt = 0L
    /** Set just before handing over to another app on purpose (a file picker), so coming back doesn't lock. */
    private var awayOnPurpose = false
    private var started = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("lock", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (started) return
        started = true
        on = prefs(context).getBoolean("on", false)
        hide = prefs(context).getBoolean("hide", false)
        locked = on
    }

    /**
     * Fingerprint or face, else the phone's own PIN. Strong (class 3) fingerprints only from Android 11, as Android
     * allows.
     */
    private fun allowed(): Int =
        if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** Whether the phone has a fingerprint, face or screen lock set up for KueMoney to use. */
    fun possible(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(allowed()) == BiometricManager.BIOMETRIC_SUCCESS

    /** Asks for a fingerprint, face or PIN; [done] hears true when it was given. */
    fun ask(activity: FragmentActivity, title: String, done: (Boolean) -> Unit) {
        val prompt =
            BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        leftAt = 0
                        done(true)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        Report.note("lock: $errorCode")
                        done(false)
                    }
                },
            )
        val info =
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle("Fingerprint, face or your phone's PIN")
                .setAllowedAuthenticators(allowed())
                .build()
        runCatching { prompt.authenticate(info) }
            .onFailure {
                Report.note("lock couldn't ask: " + it.message)
                done(false)
            }
    }

    fun unlock(activity: FragmentActivity) = ask(activity, "Unlock KueMoney") { if (it) locked = false }

    /** Turns the lock on (after a successful check) or off. */
    fun choose(activity: FragmentActivity, want: Boolean, said: (String) -> Unit) {
        if (!want) {
            on = false
            prefs(activity).edit().putBoolean("on", false).apply()
            said("Lock off.")
            return
        }
        if (!possible(activity)) {
            said("Set up a fingerprint, face or screen lock on the phone first.")
            return
        }
        ask(activity, "Lock KueMoney") { ok ->
            if (ok) {
                on = true
                locked = false
                prefs(activity).edit().putBoolean("on", true).apply()
                said("Lock on.")
            }
        }
    }

    fun chooseHide(activity: FragmentActivity, want: Boolean) {
        hide = want
        prefs(activity).edit().putBoolean("hide", want).apply()
        applyHide(activity)
    }

    fun applyHide(activity: FragmentActivity) {
        if (hide)
            activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun expectAway() {
        awayOnPurpose = true
    }

    fun leaving() {
        leftAt = SystemClock.elapsedRealtime()
    }

    fun back() {
        if (awayOnPurpose) {
            awayOnPurpose = false
            return
        }
        if (on && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > AWAY_MS) locked = true
    }
}
