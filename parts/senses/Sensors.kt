// v2026.12.31
package android.hardware

import android.os.Handler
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
import platform.CoreMotion.CMAttitudeReferenceFrameXArbitraryCorrectedZVertical
import platform.CoreMotion.CMAttitudeReferenceFrameXArbitraryZVertical
import platform.CoreMotion.CMDeviceMotion
import platform.CoreMotion.CMMagneticFieldCalibrationAccuracyUncalibrated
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
        const val TYPE_LINEAR_ACCELERATION = 10
        const val TYPE_ROTATION_VECTOR = 11
        const val TYPE_STEP_COUNTER = 19
    }
}

/** What a sensor felt at [timestamp], in billionths of a second since the phone was turned on. */
class SensorEvent
internal constructor(val sensor: Sensor, val values: FloatArray, val accuracy: Int, val timestamp: Long)

interface SensorEventListener {
    fun onSensorChanged(e: SensorEvent)

    fun onAccuracyChanged(s: Sensor?, a: Int)
}

/** What the iPhone feels: which way is down and north, how it moves, turns and is pulled, in the figures an Android phone gives. */
class SensorManager internal constructor() {
    private class One(val to: SensorEventListener, val sensor: Sensor, val gap: Double)

    private val motion = CMMotionManager()
    private val north = CLLocationManager()
    private val needle = Needle()
    private val told = CopyOnWriteArrayList<One>()

    fun getDefaultSensor(type: Int): Sensor? =
        when (type) {
            Sensor.TYPE_ACCELEROMETER -> motion.accelerometerAvailable
            Sensor.TYPE_GYROSCOPE -> motion.gyroAvailable
            Sensor.TYPE_GRAVITY,
            Sensor.TYPE_LINEAR_ACCELERATION -> motion.deviceMotionAvailable
            Sensor.TYPE_MAGNETIC_FIELD -> motion.deviceMotionAvailable && motion.magnetometerAvailable
            Sensor.TYPE_ROTATION_VECTOR -> motion.deviceMotionAvailable && CLLocationManager.headingAvailable()
            else -> false
        }.let { if (it) Sensor(type) else null }

    /** [rate] is one of the four speeds with a name, or the millionths of a second between one reading and the next. */
    fun registerListener(to: SensorEventListener, sensor: Sensor?, rate: Int, handler: Handler? = null): Boolean {
        if (sensor == null) return false
        val gap =
            when (rate) {
                SENSOR_DELAY_FASTEST -> LEAST
                SENSOR_DELAY_GAME -> 0.02
                SENSOR_DELAY_UI -> 0.06
                SENSOR_DELAY_NORMAL -> 0.2
                else -> maxOf(rate / 1e6, LEAST)
            }
        told.removeAll { it.to === to && it.sensor.type == sensor.type }
        told += One(to, sensor, gap)
        settle()
        return true
    }

    fun unregisterListener(to: SensorEventListener, sensor: Sensor? = null) {
        told.removeAll { it.to === to && (sensor == null || it.sensor.type == sensor.type) }
        settle()
    }

    /** Starts what is listened for, as often as whoever is in the most of a hurry asks, and stops the rest. */
    private fun settle() {
        fun gap(vararg types: Int): Double? = told.filter { it.sensor.type in types }.minOfOrNull { it.gap }
        val here = NSOperationQueue.mainQueue
        val pull = gap(Sensor.TYPE_ACCELEROMETER)
        if (pull == null) motion.stopAccelerometerUpdates()
        else {
            motion.accelerometerUpdateInterval = pull
            if (!motion.accelerometerActive)
                motion.startAccelerometerUpdatesToQueue(here) { d, _ ->
                    // An iPhone counts in g and the other way about.
                    if (d != null)
                        tell(Sensor.TYPE_ACCELEROMETER, d.timestamp) {
                            d.acceleration.useContents { floats(-x * G, -y * G, -z * G) }
                        }
                }
        }
        val spin = gap(Sensor.TYPE_GYROSCOPE)
        if (spin == null) motion.stopGyroUpdates()
        else {
            motion.gyroUpdateInterval = spin
            if (!motion.gyroActive)
                motion.startGyroUpdatesToQueue(here) { d, _ ->
                    if (d != null) tell(Sensor.TYPE_GYROSCOPE, d.timestamp) { d.rotationRate.useContents { floats(x, y, z) } }
                }
        }
        val magnet = gap(Sensor.TYPE_MAGNETIC_FIELD)
        val turn = gap(Sensor.TYPE_ROTATION_VECTOR)
        val whole = listOfNotNull(magnet, turn, gap(Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION)).minOrNull()
        if (whole == null) motion.stopDeviceMotionUpdates()
        else {
            motion.deviceMotionUpdateInterval = whole
            // Only the one that minds the needle gives how strong the pull on it is.
            val how =
                if (magnet != null) CMAttitudeReferenceFrameXArbitraryCorrectedZVertical
                else CMAttitudeReferenceFrameXArbitraryZVertical
            if (!motion.deviceMotionActive || motion.attitudeReferenceFrame != how) {
                motion.stopDeviceMotionUpdates()
                motion.startDeviceMotionUpdatesUsingReferenceFrame(how, here) { d, _ -> if (d != null) moved(d) }
            }
        }
        if (turn == null) {
            north.stopUpdatingHeading()
            heading = null
        } else {
            north.delegate = needle
            north.headingFilter = 0.5
            north.startUpdatingHeading()
        }
    }

    private fun moved(d: CMDeviceMotion) {
        val up = d.gravity.useContents { doubleArrayOf(-x, -y, -z) }
        tell(Sensor.TYPE_GRAVITY, d.timestamp) { floats(up[0] * G, up[1] * G, up[2] * G) }
        tell(Sensor.TYPE_LINEAR_ACCELERATION, d.timestamp) {
            d.userAcceleration.useContents { floats(-x * G, -y * G, -z * G) }
        }
        // Until the iPhone knows its own pull on the needle from everything else's, there is nothing to tell.
        tell(Sensor.TYPE_MAGNETIC_FIELD, d.timestamp) {
            d.magneticField.useContents {
                if (accuracy == CMMagneticFieldCalibrationAccuracyUncalibrated) null else floats(field.x, field.y, field.z)
            }
        }
        val way = heading ?: return
        tell(Sensor.TYPE_ROTATION_VECTOR, d.timestamp, sure) { turned(up, way) }
    }

    private fun floats(x: Double, y: Double, z: Double) = floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat())

    private fun tell(type: Int, at: Double, sure: Int = SENSOR_STATUS_ACCURACY_HIGH, values: () -> FloatArray?) {
        if (told.none { it.sensor.type == type }) return
        val v = values() ?: return
        for (l in told) if (l.sensor.type == type) l.to.onSensorChanged(SensorEvent(l.sensor, v, sure, (at * 1e9).toLong()))
    }

    /** Which way the top of the iPhone points, in degrees clockwise from the needle's north; null until it is known. */
    private var heading: Double? = null
    private var sure = -1

    private inner class Needle : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManager(manager: CLLocationManager, didUpdateHeading: CLHeading) {
            val off = didUpdateHeading.headingAccuracy
            // How far the needle's north is from the map's, where the iPhone knows where it is.
            val real = didUpdateHeading.trueHeading
            if (real >= 0) aside = (((real - didUpdateHeading.magneticHeading + 540) % 360) - 180).toFloat()
            heading = didUpdateHeading.magneticHeading
            val now = if (off < 0 || off > 40) SENSOR_STATUS_ACCURACY_LOW else SENSOR_STATUS_ACCURACY_HIGH
            if (now != sure) {
                sure = now
                for (l in told) if (l.sensor.type == Sensor.TYPE_ROTATION_VECTOR) l.to.onAccuracyChanged(l.sensor, now)
            }
        }

        override fun locationManagerShouldDisplayHeadingCalibration(manager: CLLocationManager): Boolean = true
    }

    companion object {
        internal var aside = 0f
        private const val G = 9.80665

        /** An iPhone gives an app a hundred readings a second at most. */
        private const val LEAST = 0.01
        const val GRAVITY_EARTH = 9.80665f
        const val SENSOR_DELAY_NORMAL = 3
        const val SENSOR_DELAY_UI = 2
        const val SENSOR_DELAY_GAME = 1
        const val SENSOR_DELAY_FASTEST = 0
        const val SENSOR_STATUS_UNRELIABLE = 0
        const val SENSOR_STATUS_ACCURACY_LOW = 1
        const val SENSOR_STATUS_ACCURACY_MEDIUM = 2
        const val SENSOR_STATUS_ACCURACY_HIGH = 3

        private fun across(a: DoubleArray, b: DoubleArray) =
            doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

        /** [side] of the phone laid flat on the ground, as the phone sees it. */
        private fun flat(side: DoubleArray, up: DoubleArray): DoubleArray {
            val k = side[0] * up[0] + side[1] * up[1] + side[2] * up[2]
            return DoubleArray(3) { side[it] - k * up[it] }
        }

        private fun long(v: DoubleArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])

        /**
         * How the iPhone is turned from lying flat with its top to the north, as four figures, from which way is [up]
         * and which way its top points: [way], in degrees clockwise from north.
         */
        internal fun turned(up: DoubleArray, way: Double): FloatArray {
            // Held upright its top points nowhere on the ground, and the way its back faces counts instead.
            val top = flat(doubleArrayOf(0.0, 1.0, 0.0), up).let { if (long(it) > 0.2) it else flat(doubleArrayOf(0.0, 0.0, -1.0), up) }
            val ahead = long(top).let { n -> DoubleArray(3) { top[it] / n } }
            val right = across(ahead, up)
            val a = way * PI / 180
            val n = DoubleArray(3) { ahead[it] * cos(a) - right[it] * sin(a) }
            val e = across(n, up)
            val m = e + n + up
            val all = m[0] + m[4] + m[8]
            val x: Double
            val y: Double
            val z: Double
            val w: Double
            if (all > 0) {
                val s = sqrt(all + 1) * 2
                w = s / 4
                x = (m[7] - m[5]) / s
                y = (m[2] - m[6]) / s
                z = (m[3] - m[1]) / s
            } else if (m[0] > m[4] && m[0] > m[8]) {
                val s = sqrt(1 + m[0] - m[4] - m[8]) * 2
                w = (m[7] - m[5]) / s
                x = s / 4
                y = (m[1] + m[3]) / s
                z = (m[2] + m[6]) / s
            } else if (m[4] > m[8]) {
                val s = sqrt(1 + m[4] - m[0] - m[8]) * 2
                w = (m[2] - m[6]) / s
                x = (m[1] + m[3]) / s
                y = s / 4
                z = (m[5] + m[7]) / s
            } else {
                val s = sqrt(1 + m[8] - m[0] - m[4]) * 2
                w = (m[3] - m[1]) / s
                x = (m[2] + m[6]) / s
                y = (m[5] + m[7]) / s
                z = s / 4
            }
            return floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat(), w.toFloat())
        }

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
