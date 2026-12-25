// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** An iPhone has one VPN for every app, turned on in its own Settings or in the VPN's own app. */
object Vpn {
    var changes by mutableIntStateOf(0)
        private set

    var screenOpen by mutableStateOf(false)
    val level = 0
    val isOn = false
    val isTrying = false

    class Details(val config: String, val user: String, val pass: String) {
        val isEmpty: Boolean
            get() = config.isBlank()
    }

    fun details(context: Context): Details = Details("", "", "")

    fun adopt(context: Context, config: String, user: String, pass: String) {}

    fun connectOnOpen(context: Context): Boolean = false

    fun connectOnOpen(context: Context, on: Boolean) {}

    fun permissionAsk(context: Context): Intent? = null

    fun start(context: Context) {}

    fun listen(context: Context) {}
}

internal fun vpnLine(context: Context): String = ""

@Composable internal fun VpnScreen(onDone: () -> Unit) = onDone()
