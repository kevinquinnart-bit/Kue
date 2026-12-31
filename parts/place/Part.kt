// v2026.12.31
package kue.parts

import android.content.Context
import android.content.pm.ServiceInfo
import android.location.LocationManager
import kue.base.Permissions
import kue.base.Phone
import kue.base.Services
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.Foundation.NSBundle
import platform.Foundation.NSError
import platform.darwin.NSObject

/** Where the iPhone is, told to everyone who asks while any of them is still asking. */
object PlaceDoor {
    private val heard = LinkedHashMap<Any, (CLLocation) -> Unit>()
    private var asked: ((Boolean) -> Unit)? = null

    private val told =
        object : NSObject(), CLLocationManagerDelegateProtocol {
            override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
                val at = didUpdateLocations.lastOrNull() as? CLLocation ?: return
                heard.values.toList().forEach { it(at) }
            }

            override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {}

            override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
                if (state() == kCLAuthorizationStatusNotDetermined) return
                asked?.invoke(allowed)
                asked = null
            }
        }

    private val manager: CLLocationManager by lazy {
        CLLocationManager().apply {
            delegate = told
            desiredAccuracy = kCLLocationAccuracyBest
        }
    }

    private fun state() = CLLocationManager().authorizationStatus

    val allowed: Boolean
        get() =
            state().let {
                it == kCLAuthorizationStatusAuthorizedWhenInUse || it == kCLAuthorizationStatusAuthorizedAlways
            }

    val refused: Boolean
        get() = state().let { it == kCLAuthorizationStatusDenied || it == kCLAuthorizationStatusRestricted }

    fun ask(done: (Boolean) -> Unit) = Phone.onMain {
        if (state() != kCLAuthorizationStatusNotDetermined) return@onMain done(allowed)
        asked = done
        manager.requestWhenInUseAuthorization()
    }

    /** Whether to go on finding it with the app out of sight. Only an app that says so to the phone beforehand may. */
    fun stay(on: Boolean) = Phone.onMain {
        val ways = NSBundle.mainBundle.objectForInfoDictionaryKey("UIBackgroundModes") as? List<*>
        if (ways?.contains("location") != true) return@onMain
        manager.allowsBackgroundLocationUpdates = on
        manager.pausesLocationUpdatesAutomatically = !on
        manager.showsBackgroundLocationIndicator = on
    }

    fun last(): CLLocation? = if (allowed) CLLocationManager().location else null

    fun listen(who: Any, to: (CLLocation) -> Unit) = Phone.onMain {
        heard[who] = to
        manager.startUpdatingLocation()
    }

    fun hush(who: Any) = Phone.onMain {
        heard.remove(who)
        if (heard.isEmpty()) manager.stopUpdatingLocation()
    }
}

fun place() {
    val way = Permissions.Way({ PlaceDoor.allowed }, { PlaceDoor.refused }, { PlaceDoor.ask(it) })
    Permissions.ways["android.permission.ACCESS_FINE_LOCATION"] = way
    Permissions.ways["android.permission.ACCESS_COARSE_LOCATION"] = way
    Services.makers[LocationManager::class] = { LocationManager() }
    Services.names[Context.LOCATION_SERVICE] = LocationManager::class
    Services.stays[ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION] = { PlaceDoor.stay(it) }
}
