// v2026.12.25
package android.telephony

/** An iPhone doesn't tell apps about the phone's network or SIM, so everything here is empty. */
class TelephonyManager {
    val simCountryIso: String
        get() = ""

    val networkCountryIso: String
        get() = ""

    val networkOperatorName: String
        get() = ""

    val simOperatorName: String
        get() = ""

    /** An iPhone shows its signal at the top of its screen and tells no app of it. */
    val signalStrength: SignalStrength?
        get() = null
}

class SignalStrength internal constructor(val level: Int)
