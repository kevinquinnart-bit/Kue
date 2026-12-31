// v2026.12.31
package kue.parts

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import androidx.activity.result.ActivityResult
import kue.base.Doors
import kue.base.Phone
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication

/** Asking for a fingerprint, a face or the phone's own passcode. */
fun lock() {
    Doors.passcode = { LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication.toLong(), null) }
    Doors.asking[KeyguardManager.CONFIRM] = { asked, done ->
        val why = asked.getStringExtra(Intent.EXTRA_TITLE).orEmpty().ifEmpty { "Locked" }
        LAContext().evaluatePolicy(LAPolicyDeviceOwnerAuthentication.toLong(), why) { yes, _ ->
            Phone.onMain { done(ActivityResult(if (yes) Activity.RESULT_OK else Activity.RESULT_CANCELED, null)) }
        }
    }
}
