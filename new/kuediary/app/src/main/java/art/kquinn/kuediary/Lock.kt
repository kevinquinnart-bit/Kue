// v2026.12.24
package art.kquinn.kuediary

import android.content.Context
import android.os.Build
import android.os.SystemClock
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
 * The journal's lock: off to start, turned on or off in Settings after one successful check. When on, the journal asks
 * when it is opened and again after KueDiary has been out of sight for [AWAY_MS]. The diary and Daily stay open. The
 * phone's own PIN, pattern or password always works too.
 */
object Lock {
    private const val AWAY_MS = 30_000L

    /** Lock on. */
    var on by mutableStateOf(false)
        private set

    /** Locked now: nothing is shown until unlocked. */
    var locked by mutableStateOf(false)
        private set

    private var leftAt = 0L
    private var started = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("lock", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (started) return
        started = true
        on = prefs(context).getBoolean("on", false)
        locked = on
    }

    /**
     * Fingerprint or face, else the phone's own PIN. Strong (class 3) fingerprints only from Android 11, as Android
     * allows.
     */
    private fun allowed(): Int =
        if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** Whether the phone has a fingerprint, face or screen lock set up to use. */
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

    fun unlock(activity: FragmentActivity) = ask(activity, "Unlock your journal") { if (it) locked = false }

    /** Turns the lock on or off, after a successful check either way: Settings itself isn't locked. */
    fun choose(activity: FragmentActivity, want: Boolean, said: (String) -> Unit) {
        if (want && !possible(activity)) {
            said("Set up a fingerprint, face or screen lock on the phone first")
            return
        }
        // A phone whose screen lock has been taken away can't be asked; the lock then has nothing to go by.
        if (!want && !possible(activity)) {
            set(activity, false)
            said("Journal lock off")
            return
        }
        ask(activity, if (want) "Lock your journal" else "Turn the journal lock off") { ok ->
            if (ok) {
                set(activity, want)
                said(if (want) "Journal lock on" else "Journal lock off")
            }
        }
    }

    private fun set(context: Context, want: Boolean) {
        on = want
        locked = false
        prefs(context).edit().putBoolean("on", want).apply()
    }

    fun leaving() {
        leftAt = SystemClock.elapsedRealtime()
    }

    fun back() {
        if (on && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > AWAY_MS) locked = true
    }
}
