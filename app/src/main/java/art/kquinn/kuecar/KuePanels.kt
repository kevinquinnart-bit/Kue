package art.kquinn.kuecar

// v1 (19 December 2026): KueCar's panel for KuePhone's home screen.

import android.content.Context

/**
 * What KueCar shows on KuePhone's home screen (see [KuePanelProvider]): "Due dates", the next MOT, tax, insurance and
 * service dates across the cars, soonest first, with how long to go. A tap opens KueCar.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("due" to "Due dates")

    fun rows(context: Context, id: String): List<PanelRow> {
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

    fun act(context: Context, action: String): String? = null
}
