// v2026.12.25
package art.kquinn.kuecar

import android.content.Context
import kotlinx.coroutines.runBlocking

/**
 * What KueCar shows on KuePhone's home screen (see [KuePanelProvider]): "Due dates", the next MOT, tax, insurance and
 * service dates across the cars, soonest first, with how long to go; and "Cheapest fuel", the lowest prices near where
 * fuel was last looked for. A tap opens KueCar.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("due" to "Due dates", "fuel" to "Cheapest fuel")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id == "fuel") return fuel(context)
        if (id != "due") return emptyList()
        val cars = Garage.load(context)
        if (cars.isEmpty()) return listOf(PanelRow("line", "No cars yet", "Add one", "open:"))
        val dues = Sums.dues(cars)
        if (dues.isEmpty()) return listOf(PanelRow("line", "No dates set yet", "", "open:"))
        val many = cars.size > 1
        return dues.take(4).map { d ->
            val car = cars.firstOrNull { it.id == d.carId }
            val days = Mot.daysTo(d.day)
            PanelRow(
                "line",
                d.what + if (many && car != null) " · " + car.title else "",
                Mot.nice(d.day) + (if (days != null) ", " + Mot.inWords(days) else ""),
                "open:",
            )
        }
    }

    private fun fuel(context: Context): List<PanelRow> {
        Report.init(context.applicationContext)
        if (!Garage.ready()) Garage.init(context)
        Fuel.init(context)
        runBlocking { Fuel.load() }
        val at = Fuel.spot ?: return listOf(PanelRow("line", "Look for fuel near you", "", "open:fuel"))
        val near = FuelMaths.near(Fuel.stations, at, Fuel.kind, Fuel.within)
        if (near.isEmpty())
            return listOf(PanelRow("line", "No " + Fuel.kind.word.lowercase() + " prices yet", "", "open:fuel"))
        return near.take(3).map {
            PanelRow(
                "line",
                FuelMaths.shown(it.price.tenths) + " · " + it.station.brand,
                FuelMaths.shownMiles(it.miles),
                "open:fuel",
            )
        }
    }

    fun act(context: Context, action: String): String? = null
}
