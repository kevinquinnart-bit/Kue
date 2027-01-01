// v2027.01.01
package kue.base

import android.util.Log
import platform.Foundation.NSUserDefaults

/** Said in the phone's log while the app is being checked on a simulated iPhone, and at no other time. */
object Watched {
    private val on by lazy { NSUserDefaults.standardUserDefaults.boolForKey("kueChecks") }

    fun say(who: String, what: String) {
        if (on) Log.i(who, what)
    }
}
