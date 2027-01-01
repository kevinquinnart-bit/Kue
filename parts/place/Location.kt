// v2027.01.01
package android.location

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import java.util.Locale
import java.util.concurrent.Executor
import java.util.function.Consumer
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.cinterop.useContents
import kue.base.Phone
import kue.base.Watched
import kue.base.nowMillis
import kue.parts.PlaceDoor
import platform.CoreLocation.CLGeocoder
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLPlacemark
import platform.Foundation.NSError
import platform.Foundation.NSLocale
import platform.Foundation.NSThread
import platform.Foundation.timeIntervalSince1970
import platform.MapKit.MKLocalSearch
import platform.MapKit.MKLocalSearchRequest
import platform.MapKit.MKLocalSearchResultTypeAddress
import platform.MapKit.MKMapItem
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_SEC
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time

class Location(val provider: String?) {
    var latitude = 0.0
    var longitude = 0.0
    var time = 0L
    var accuracy = 0f
    var altitude = 0.0
        set(to) {
            field = to
            high = true
        }

    var bearing = 0f
        set(to) {
            field = to
            pointed = true
        }

    var speed = 0f
        set(to) {
            field = to
            moved = true
        }

    private var high = false
    private var pointed = false
    private var moved = false

    fun hasAccuracy(): Boolean = accuracy > 0f

    fun hasAltitude(): Boolean = high

    fun hasBearing(): Boolean = pointed

    fun hasSpeed(): Boolean = moved

    fun distanceTo(to: Location): Float =
        FloatArray(1).also { distanceBetween(latitude, longitude, to.latitude, to.longitude, it) }[0]

    companion object {
        /** Metres between two places, into the first of [into]. */
        fun distanceBetween(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, into: FloatArray) {
            val turn = PI / 180
            val up = sin((toLat - fromLat) * turn / 2)
            val across = sin((toLon - fromLon) * turn / 2)
            val a = up * up + cos(fromLat * turn) * cos(toLat * turn) * across * across
            into[0] = (2 * 6_371_000 * atan2(sqrt(a), sqrt(1 - a))).toFloat()
        }

        internal fun of(at: CLLocation, provider: String): Location =
            Location(provider).apply {
                at.coordinate.useContents {
                    this@apply.latitude = latitude
                    this@apply.longitude = longitude
                }
                time = (at.timestamp.timeIntervalSince1970 * 1000).toLong()
                accuracy = at.horizontalAccuracy.toFloat()
                // Below nought is an iPhone's way of not knowing.
                if (at.verticalAccuracy >= 0) altitude = at.altitude
                if (at.course >= 0) bearing = at.course.toFloat()
                if (at.speed >= 0) speed = at.speed.toFloat()
            }
    }
}

fun interface LocationListener {
    fun onLocationChanged(location: Location)

    fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}

    fun onProviderEnabled(p: String) {}

    fun onProviderDisabled(p: String) {}
}

class LocationManager {
    fun getProviders(on: Boolean): List<String> = listOf(GPS_PROVIDER)

    fun isProviderEnabled(which: String): Boolean = which == GPS_PROVIDER && CLLocationManager.locationServicesEnabled()

    fun getLastKnownLocation(which: String): Location? = PlaceDoor.last()?.let { Location.of(it, which) }

    fun getCurrentLocation(which: String, cancel: CancellationSignal?, on: Executor, done: Consumer<Location?>) {
        val who = Any()
        val from = nowMillis()
        cancel?.setOnCancelListener { PlaceDoor.hush(who) }
        PlaceDoor.listen(who) { at ->
            // The first told may be an old one the iPhone had kept.
            if (at.timestamp.timeIntervalSince1970 * 1000 < from - 30_000) return@listen
            PlaceDoor.hush(who)
            on.execute { done.accept(Location.of(at, which)) }
        }
    }

    fun requestLocationUpdates(which: String, every: Long, metres: Float, heard: LocationListener, on: Looper? = null) =
        PlaceDoor.listen(heard) { heard.onLocationChanged(Location.of(it, which)) }

    fun requestSingleUpdate(which: String, heard: LocationListener, on: Looper?) =
        PlaceDoor.listen(heard) {
            PlaceDoor.hush(heard)
            heard.onLocationChanged(Location.of(it, which))
        }

    fun removeUpdates(heard: LocationListener) = PlaceDoor.hush(heard)

    companion object {
        const val GPS_PROVIDER = "gps"
        const val NETWORK_PROVIDER = "network"
        const val PASSIVE_PROVIDER = "passive"
        const val FUSED_PROVIDER = "fused"
    }
}

/** A place's names. */
class Address
internal constructor(
    /** What it is called: a place's own name, a town's, or a street and number. */
    val featureName: String?,
    val subLocality: String?,
    val locality: String?,
    val subAdminArea: String?,
    val adminArea: String?,
    val countryName: String?,
    /** Its two letters: "GB". */
    val countryCode: String?,
    val postalCode: String?,
    val thoroughfare: String?,
    val subThoroughfare: String?,
    val latitude: Double,
    val longitude: Double,
) {
    fun getAddressLine(n: Int): String? {
        val street = listOfNotNull(subThoroughfare, thoroughfare).joinToString(" ")
        return listOf(street, locality ?: subLocality, postalCode, countryName)
            .filter { !it.isNullOrBlank() }
            .joinToString(", ")
            .ifEmpty { null }
    }
}

class Geocoder(context: Context, private val words: Locale = Locale.getDefault()) {
    /** [how] asks somebody, who is told of what was found or what went wrong, and is held on to until then. */
    private fun ask(what: String, how: (told: (List<*>?, NSError?) -> Unit) -> Any): List<Address> {
        // The answer comes on the page's own line of work, so it can't be waited for there.
        if (NSThread.isMainThread) return emptyList()
        val gate = dispatch_semaphore_create(0)
        var got: List<*> = emptyList<Any>()
        var wrong = "no answer in time"
        var asked: Any? = null
        Phone.onMain {
            asked = how { all, error ->
                got = all.orEmpty()
                wrong = error?.run { "$domain $code: $localizedDescription" } ?: "nothing there"
                dispatch_semaphore_signal(gate)
            }
        }
        dispatch_semaphore_wait(gate, dispatch_time(DISPATCH_TIME_NOW, 10L * NSEC_PER_SEC.toLong()))
        if (got.isEmpty()) Watched.say("KuePlaces", "$what: $wrong")
        asked = null
        return got.filterIsInstance<CLPlacemark>().map { p ->
            val at = p.location?.coordinate?.useContents { latitude to longitude }
            Address(
                p.name,
                p.subLocality,
                p.locality,
                p.subAdministrativeArea,
                p.administrativeArea,
                p.country,
                p.ISOcountryCode,
                p.postalCode,
                p.thoroughfare,
                p.subThoroughfare,
                at?.first ?: 0.0,
                at?.second ?: 0.0,
            )
        }
    }

    fun getFromLocation(lat: Double, lon: Double, most: Int): List<Address>? =
        ask("what is at $lat, $lon") { told ->
            CLGeocoder().apply {
                reverseGeocodeLocation(CLLocation(lat, lon), NSLocale(words.toLanguageTag())) { all, e -> told(all, e) }
            }
        }

    /** The likeliest first; the map's own search knows the others of the same name. */
    fun getFromLocationName(name: String, most: Int): List<Address>? {
        fun sure() =
            ask("$name by its name") { told ->
                CLGeocoder().apply { geocodeAddressString(name) { all, e -> told(all, e) } }
            }
        val first = sure()
        if (most < 2) return first
        val more =
            ask("$name on the map") { told ->
                val what = MKLocalSearchRequest()
                what.naturalLanguageQuery = name
                what.resultTypes = MKLocalSearchResultTypeAddress
                MKLocalSearch(what).apply {
                    startWithCompletionHandler { got, e ->
                        told(got?.mapItems?.mapNotNull { (it as? MKMapItem)?.placemark }, e)
                    }
                }
            }
        // The iPhone's maps can be slow to wake: asked once more when neither knew of it.
        val all = (first + more).ifEmpty { sure() }
        Watched.say("KuePlaces", "$name: " + all.joinToString(" | ") { listOfNotNull(it.locality ?: it.featureName, it.adminArea, it.countryName).joinToString() })
        return all.distinctBy { listOf(it.locality ?: it.featureName, it.subAdminArea, it.adminArea, it.countryName) }.take(most)
    }

    companion object {
        fun isPresent(): Boolean = true
    }
}
