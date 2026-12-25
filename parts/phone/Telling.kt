// v2026.12.25
package android.telecom

/** Which app rings: on an iPhone always its own. */
class TelecomManager {
    val defaultDialerPackage: String = "com.apple.mobilephone"

    companion object {
        const val EXTRA_START_CALL_WITH_SPEAKERPHONE = "android.telecom.extra.START_CALL_WITH_SPEAKERPHONE"
    }
}
