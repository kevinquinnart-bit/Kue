// v2026.12.31
package android.hardware

import android.os.Handler
import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLHeading
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreMotion.CMMotionManager
import platform.Foundation.NSOperationQueue
import platform.darwin.NSObject

class Sensor internal constructor(val type: Int) {
    val name: String
        get() = "iPhone sensor $type"

    companion object {
        const val TYPE_ACCELEROMETER = 1
        const val TYPE_MAGNETIC_FIELD = 2
        const val TYPE_GYROSCOPE = 4
        const val TYPE_LIGHT = 5
        const val TYPE_PRESSURE = 6
        const val TYPE_PROXIMITY = 8
        const val TYPE_GRAVITY = 9
        const val TYPE_ROTATION_VECTOR = 11
        const val TYPE_STEP_COUNTER = 19
    }
}

class SensorEvent internal constructor(val sensor: Sensor, val values: FloatArray, val accuracy: Int) {
    val timestamp: Long = SystemClock.elapsedRealtimeNanos()
}

interface SensorEventListener {
    fun onSensorChanged(e: SensorEvent)

    fun onAccuracyChanged(s: Sensor?, a: Int)
}

/** The iPhone's feel for which way is down and which way is north, in the figures an Android phone gives. */
class SensorManager internal constructor() {
    private val motion = CMMotionManager()
    private val north = CLLocationManager()
    private val needle = Needle()
    private val told = CopyOnWriteArrayList<Pair<SensorEventListener, Sensor>>()

    fun getDefaultSensor(type: Int): Sensor? =
        when (type) {
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GRAVITY -> motion.accelerometerAvailable
            Sensor.TYPE_ROTATION_VECTOR -> CLLocationManager.headingAvailable()
            else -> false
        }.let { if (it) Sensor(type) else null }

    fun registerListener(to: SensorEventListener, sensor: Sensor?, rate: Int, handler: Handler? = null): Boolean {
        if (sensor == null) return false
        told += to to sensor
        if (sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
            north.delegate = needle
            north.headingFilter = 0.5
            north.startUpdatingHeading()
        } else if (!motion.accelerometerActive) {
            motion.accelerometerUpdateInterval = 1.0 / 30
            motion.startAccelerometerUpdatesToQueue(NSOperationQueue.mainQueue) { d, _ ->
                val a = d?.acceleration ?: return@startAccelerometerUpdatesToQueue
                // An iPhone counts in g and the other way about.
                val v = a.useContents { floatArrayOf((-x * G).toFloat(), (-y * G).toFloat(), (-z * G).toFloat()) }
                tell({ it.type != Sensor.TYPE_ROTATION_VECTOR }, v, SENSOR_STATUS_ACCURACY_HIGH)
            }
        }
        return true
    }

    fun unregisterListener(to: SensorEventListener) {
        told.removeAll { it.first === to }
        if (told.none { it.second.type == Sensor.TYPE_ROTATION_VECTOR }) north.stopUpdatingHeading()
        if (told.none { it.second.type != Sensor.TYPE_ROTATION_VECTOR }) motion.stopAccelerometerUpdates()
    }

    private fun tell(which: (Sensor) -> Boolean, values: FloatArray, accuracy: Int) {
        for ((l, s) in told) if (which(s)) l.onSensorChanged(SensorEvent(s, values, accuracy))
    }

    private var sure = -1

    private inner class Needle : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManager(manager: CLLocationManager, didUpdateHeading: CLHeading) {
            val off = didUpdateHeading.headingAccuracy
            // How far the needle's north is from the map's, where the iPhone knows where it is.
            val real = didUpdateHeading.trueHeading
            if (real >= 0) aside = (((real - didUpdateHeading.magneticHeading + 540) % 360) - 180).toFloat()
            val now = if (off < 0 || off > 40) SENSOR_STATUS_ACCURACY_LOW else SENSOR_STATUS_ACCURACY_HIGH
            if (now != sure) {
                sure = now
                for ((l, s) in told) if (s.type == Sensor.TYPE_ROTATION_VECTOR) l.onAccuracyChanged(s, now)
            }
            val half = -didUpdateHeading.magneticHeading * PI / 360
            val turn = floatArrayOf(0f, 0f, sin(half).toFloat(), cos(half).toFloat())
            tell({ it.type == Sensor.TYPE_ROTATION_VECTOR }, turn, now)
        }

        override fun locationManagerShouldDisplayHeadingCalibration(manager: CLLocationManager): Boolean = true
    }

    companion object {
        internal var aside = 0f
        private const val G = 9.80665
        const val GRAVITY_EARTH = 9.80665f
        const val SENSOR_DELAY_NORMAL = 3
        const val SENSOR_DELAY_UI = 2
        const val SENSOR_DELAY_GAME = 1
        const val SENSOR_DELAY_FASTEST = 0
        const val SENSOR_STATUS_UNRELIABLE = 0
        const val SENSOR_STATUS_ACCURACY_LOW = 1
        const val SENSOR_STATUS_ACCURACY_MEDIUM = 2
        const val SENSOR_STATUS_ACCURACY_HIGH = 3

        fun getRotationMatrixFromVector(into: FloatArray, turn: FloatArray) {
            val x = turn[0]
            val y = turn[1]
            val z = turn[2]
            val w = if (turn.size > 3) turn[3] else sqrt(maxOf(0f, 1 - x * x - y * y - z * z))
            into[0] = 1 - 2 * y * y - 2 * z * z
            into[1] = 2 * x * y - 2 * z * w
            into[2] = 2 * x * z + 2 * y * w
            into[3] = 2 * x * y + 2 * z * w
            into[4] = 1 - 2 * x * x - 2 * z * z
            into[5] = 2 * y * z - 2 * x * w
            into[6] = 2 * x * z - 2 * y * w
            into[7] = 2 * y * z + 2 * x * w
            into[8] = 1 - 2 * x * x - 2 * y * y
        }

        fun getOrientation(turn: FloatArray, into: FloatArray): FloatArray {
            into[0] = atan2(turn[1], turn[4])
            into[1] = asin((-turn[7]).coerceIn(-1f, 1f))
            into[2] = atan2(-turn[6], turn[8])
            return into
        }
    }
}

/** How far a compass points from true north, in degrees to the east: as the iPhone itself last found it. */
class GeomagneticField(lat: Float, lon: Float, height: Float, at: Long) {
    val declination: Float = SensorManager.aside
}
