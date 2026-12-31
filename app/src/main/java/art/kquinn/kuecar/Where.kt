// v2026.12.31
package art.kquinn.kuecar

// Where the phone is, from Android itself (no Google services needed), so it works the same on any Android phone.

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

object Where {
    /** The last place the phone was found, shared by every page. */
    var last by mutableStateOf<Pt?>(null)

    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Where the phone is now as closely as it can tell, for finding a car again: from its satellites, not the masts. */
    @SuppressLint("MissingPermission")
    suspend fun exact(context: Context, wait: Long = 12_000): Pt? {
        if (!allowed(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val gps = fine && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val got = if (gps) withTimeoutOrNull(wait) { once(context, lm, LocationManager.GPS_PROVIDER) } else null
        return if (got != null) Pt(got.latitude, got.longitude).also { last = it } else now(context)
    }

    /** Where the phone is now, within about 12 seconds; the last known place if a fresh one doesn't come. */
    @SuppressLint("MissingPermission")
    suspend fun now(context: Context): Pt? {
        if (!allowed(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers =
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val known =
            providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        val fresh =
            if (known != null && System.currentTimeMillis() - known.time < 60_000) known
            else
                withTimeoutOrNull(12_000) {
                    val use =
                        when {
                            LocationManager.NETWORK_PROVIDER in providers -> LocationManager.NETWORK_PROVIDER
                            LocationManager.GPS_PROVIDER in providers -> LocationManager.GPS_PROVIDER
                            else -> null
                        } ?: return@withTimeoutOrNull null
                    once(context, lm, use)
                }
        val got = fresh ?: known ?: return last
        return Pt(got.latitude, got.longitude).also { last = it }
    }

    @SuppressLint("MissingPermission")
    private suspend fun once(context: Context, lm: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { c ->
            if (Build.VERSION.SDK_INT >= 30) {
                val cancel = CancellationSignal()
                c.invokeOnCancellation { cancel.cancel() }
                lm.getCurrentLocation(provider, cancel, context.mainExecutor) { c.resume(it) }
            } else {
                val l =
                    object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            lm.removeUpdates(this)
                            if (c.isActive) c.resume(location)
                        }

                        @Deprecated("Android's own") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}

                        override fun onProviderEnabled(p: String) {}

                        override fun onProviderDisabled(p: String) {}
                    }
                c.invokeOnCancellation { lm.removeUpdates(l) }
                @Suppress("DEPRECATION") lm.requestSingleUpdate(provider, l, Looper.getMainLooper())
            }
        }
}
