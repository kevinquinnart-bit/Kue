// v2026.12.25
package androidx.health.connect.client.units

class Length private constructor(val inMeters: Double) {
    companion object {
        fun meters(n: Double): Length = Length(n)
    }
}

class Energy private constructor(val inKilocalories: Double) {
    companion object {
        fun kilocalories(n: Double): Energy = Energy(n)
    }
}

class Percentage(val value: Double)

class Pressure(val inMillimetersOfMercury: Double)

class BloodGlucose(val inMillimolesPerLiter: Double)

class Volume(val inMilliliters: Double)

class Mass(val inKilograms: Double)
