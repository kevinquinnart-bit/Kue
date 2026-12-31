// v2026.12.31
package art.kquinn.kuecar

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuecar.KueSettings.field
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Shared pieces of KueCar's pages. */
object Bits {
    val Late: Color
        get() = KueSettings.Bad

    /** The colour for something due in [days]: red once due or past, yellow within a month, soft otherwise. */
    fun dueColour(days: Long?): Color =
        when {
            days == null -> K.Soft
            days <= 0 -> Late
            days <= 30 -> K.Accent
            else -> K.Soft
        }

    /** A number plate, drawn as the yellow rear plate. It's a picture of the plate, not a button. */
    @Composable
    fun Plate(plate: String, small: Boolean = false) {
        Box(
            Modifier.clip(RoundedCornerShape(6.dp))
                .background(Color(0xFFF7D117))
                .border(1.5.dp, Color(0xFF222222), RoundedCornerShape(6.dp))
                .padding(horizontal = if (small) 8.dp else 12.dp, vertical = if (small) 2.dp else 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                Mot.shown(plate),
                color = Color(0xFF111111),
                fontSize = if (small) 15.sp else 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = K.Poppins,
                maxLines = 1,
            )
        }
    }

    /** A typed field with its name above, an edge round the box (fields keep their edge). */
    @Composable
    fun Field(
        label: String,
        value: String,
        example: String = "",
        number: Boolean = false,
        caps: Boolean = false,
        onChange: (String) -> Unit,
    ) {
        val focus = LocalFocusManager.current
        Column {
            Words(label, 13, K.Soft)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.field(K.look)) {
                if (value.isEmpty() && example.isNotEmpty()) Words(example, 15, K.Soft.copy(alpha = 0.55f))
                KueUpdate.Typing(value)
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions =
                        KeyboardOptions(
                            imeAction = ImeAction.Done,
                            keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
                            capitalization =
                                if (caps) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences,
                        ),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    /** Android's own date picker, starting on [day] (or today). */
    fun pickDate(context: Context, day: String?, onPick: (String) -> Unit) {
        val d =
            day?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        @Suppress("DEPRECATION")
        DatePickerDialog(
                context,
                KueSettings.dialogs,
                { _, y, m, dd -> onPick(LocalDate.of(y, m + 1, dd).toString()) },
                d.year,
                d.monthValue - 1,
                d.dayOfMonth,
            )
            .show()
    }
}

/** The front page: every car and what is coming up. */
object GaragePage {
    @Composable
    fun Show(onSettings: () -> Unit, onAdd: () -> Unit, onOpen: (String) -> Unit, onFuel: () -> Unit, onGo: (Screen) -> Unit = {}) {
        LaunchedEffect(Unit) { Garage.refreshAll() }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            // A newer KueCar: under the title, as KueSounds shows it.
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            if (Garage.cars.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    KueSettings.Icon(CarIcons.CAR, 72.dp, K.KueBlue, 1.6f)
                    Spacer(Modifier.height(16.dp))
                    Words("No cars yet", 20, bold = true, centre = true)
                    Spacer(Modifier.height(8.dp))
                    Words("Add one by its number plate.", 15, K.Soft, centre = true)
                    Spacer(Modifier.height(20.dp))
                    Button("Add a car", main = true, icon = KueSettings.Icons.PLUS, onClick = onAdd)
                    Button("Cheapest fuel", icon = CarIcons.FUEL, onClick = onFuel)
                    Button("Where I parked", icon = CarIcons.PIN) { onGo(Screen.Parked()) }
                    Button("What's that light?", icon = CarIcons.BULB) { onGo(Screen.Lights) }
                    Button("After a crash", icon = CarIcons.WARN) { onGo(Screen.Crash) }
                }
                return@Column
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                for (c in Garage.cars) CarRow(c) { onOpen(c.id) }
                Button("Add a car", icon = KueSettings.Icons.PLUS, onClick = onAdd)
                val left = Kit.parked
                Line(
                    CarIcons.PIN,
                    "Where I parked",
                    when {
                        left == null -> "Keep the place, and an arrow walks you back"
                        left.note.isNotEmpty() -> left.note
                        else -> "Kept. Tap for the way back"
                    },
                    colour = if (left == null) K.KueBlue else K.Accent,
                ) {
                    onGo(Screen.Parked())
                }
                FuelRow(onFuel)
                Line(CarIcons.CASE, "Work miles", "Kept by journey, added up at HMRC's rate") { onGo(Screen.Trips) }
                Line(CarIcons.BULB, "What's that light?", "On the dashboard, and whether to stop") { onGo(Screen.Lights) }
                Line(CarIcons.WARN, "After a crash", "What to do, and what to write down") { onGo(Screen.Crash) }
                val dues = Sums.dues(Garage.cars).filter { (Mot.daysTo(it.day) ?: 0) > -60 }.take(8)
                if (dues.isNotEmpty()) {
                    KueSettings.GroupLabel("Coming up", K.look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                    for (d in dues) {
                        val car = Garage.car(d.carId) ?: continue
                        val days = Mot.daysTo(d.day)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                onOpen(car.id)
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KueSettings.Icon(CarIcons.CAL, 20.dp, Bits.dueColour(days))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Words(d.what + " · " + car.title, 15)
                                Words(Mot.nice(d.day) + " · " + Mot.inWords(days), 13, Bits.dueColour(days))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun CarRow(c: Car, onClick: () -> Unit) {
        val next = Sums.dues(listOf(c)).firstOrNull()
        val days = next?.let { Mot.daysTo(it.day) }
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 76.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = c.title, onClick = onClick)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Bits.Plate(c.plate, small = true)
                    Spacer(Modifier.width(10.dp))
                    Words(c.title, 15, bold = true)
                }
                if (next != null)
                    Words(next.what + " " + Mot.inWords(days) + " · " + Mot.nice(next.day), 13, Bits.dueColour(days))
                else Words("Nothing due set yet", 13, K.Soft)
                if (c.recall) Words("Open safety recall", 13, Bits.Late)
            }
        }
    }
}

/** Adding a car: its plate, looked up at DVSA when the keys are in. */
object AddCarPage {
    @Composable
    fun Show(onBack: () -> Unit, onAdded: (String) -> Unit) {
        val scope = rememberCoroutineScope()
        var plate by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var found by remember { mutableStateOf<Vehicle?>(null) }
        var said by remember { mutableStateOf("") }
        val keys = Garage.hasKeys()
        Column(Modifier.fillMaxSize()) {
            Title("Add a car", onBack, form = true)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Bits.Field("Number plate", plate, "AB12 CDE", caps = true) {
                    plate = it.take(10)
                    found = null
                    said = ""
                }
                Bits.Field("Name (if you like)", name, "The blue one") { name = it.take(30) }
                val v = found
                if (v != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Bits.Plate(v.plate)
                        Words(listOf(v.make, v.model).filter { it.isNotBlank() }.joinToString(" "), 17, bold = true)
                        Words(
                            listOf(v.colour, v.fuel, v.engine.takeIf { it.isNotBlank() }?.let { "$it cc" })
                                .filterNotNull()
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            13,
                            K.Soft,
                        )
                        Mot.due(v)?.let { d ->
                            Words(
                                "MOT due " + Mot.nice(d) + " · " + Mot.inWords(Mot.daysTo(d)),
                                15,
                                Bits.dueColour(Mot.daysTo(d)),
                            )
                        }
                        Words(
                            v.tests.size.toString() +
                                if (v.tests.size == 1) " MOT test on record" else " MOT tests on record",
                            13,
                            K.Soft,
                        )
                    }
                    Button("Add this car", main = true, icon = KueSettings.Icons.PLUS) {
                        val c = Garage.withVehicle(Car(Garage.newId(), Mot.plate(plate), name = name.trim()), v)
                        Garage.add(c)
                        Garage.told = c.title + " added."
                        onAdded(c.id)
                    }
                } else if (busy) Working("Asking DVSA")
                else if (keys)
                    Button("Look up", main = true, icon = KueSettings.Icons.SEARCH) {
                        if (Mot.plate(plate).length < 2) {
                            said = "Type the number plate."
                            return@Button
                        }
                        busy = true
                        scope.launch {
                            try {
                                found = Garage.lookUp(plate)
                                if (found == null) said = "DVSA has no vehicle with that plate."
                            } catch (e: Exception) {
                                said = e.message ?: "DVSA couldn't be reached."
                            }
                            busy = false
                        }
                    }
                if (said.isNotEmpty()) Words(said, 13, K.Soft)
                if (found == null && !busy) {
                    if (!keys)
                        Words(
                            "With DVSA's free keys, KueCar fills in the car and its MOT history. Add them in Settings › Account.",
                            13,
                            K.Soft,
                        )
                    Button(
                        if (keys) "Add without looking up" else "Add this car",
                        main = !keys,
                        icon = if (keys) null else KueSettings.Icons.PLUS,
                    ) {
                        if (Mot.plate(plate).length < 2) {
                            said = "Type the number plate."
                            return@Button
                        }
                        val c = Car(Garage.newId(), Mot.plate(plate), name = name.trim())
                        Garage.add(c)
                        Garage.told = c.title + " added. Set its dates on its page."
                        onAdded(c.id)
                    }
                }
            }
        }
    }
}

/** One car: what is due, its MOT history, services, fuel, costs and name. */
object CarPage {
    @Composable
    fun Show(id: String, pump: Pump?, onGo: (Screen) -> Unit = {}, onBack: () -> Unit) {
        val scope = rememberCoroutineScope()
        val c = Garage.car(id)
        if (c == null) {
            LaunchedEffect(Unit) { onBack() }
            return
        }
        var busy by remember { mutableStateOf(false) }
        var open by remember { mutableStateOf<String?>(null) }
        var adding by remember { mutableStateOf(if (pump != null) "pump" else "") }
        var removing by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Title(c.title, onBack) {
                if (Garage.hasKeys())
                    IconButton(CarIcons.REFRESH, "Ask DVSA again") {
                        busy = true
                        scope.launch {
                            try {
                                val v = Garage.lookUp(c.plate)
                                if (v != null) {
                                    Garage.change(c.id) { Garage.withVehicle(it, v) }
                                    Garage.told = "Up to date with DVSA."
                                } else Garage.told = "DVSA has no vehicle with that plate."
                            } catch (e: Exception) {
                                Garage.told = e.message ?: "DVSA couldn't be reached."
                            }
                            busy = false
                        }
                    }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (busy) Working("Asking DVSA")
                Column(
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Bits.Plate(c.plate)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Words(
                                listOf(c.make, c.model)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" ")
                                    .ifBlank { "Make and model not known" },
                                15,
                                bold = true,
                            )
                            Words(
                                listOfNotNull(
                                        c.colour,
                                        c.fuel,
                                        c.engine.takeIf { it.isNotBlank() }?.let { "$it cc" },
                                        c.firstUsed.takeIf { it.isNotBlank() }?.let { "first used " + Mot.nice(it) },
                                    )
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                13,
                                K.Soft,
                            )
                        }
                    }
                    if (c.recall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            KueSettings.Icon(CarIcons.WARN, 20.dp, Bits.Late)
                            Spacer(Modifier.width(10.dp))
                            Words("This car has an open safety recall. A main dealer fixes it free.", 15, Bits.Late)
                        }

                    // Come from a station's price: the fill-up is first, to be typed at the pump.
                    if (pump != null && adding == "pump") {
                        KueSettings.GroupLabel("Fill-up", K.look, Modifier.padding(top = 10.dp))
                        FillForm(
                            onDone = { f ->
                                if (f != null) {
                                    Garage.change(c.id) { it.copy(fills = it.fills + f) }
                                    Garage.told = "Fill-up added."
                                }
                                adding = ""
                            },
                            pump,
                        )
                    }

                    val today = LocalDate.now()
                    val facts =
                        listOfNotNull(
                            KitMaths.clock(c, today)?.let { "About %,d on the clock now".format(it / 100 * 100) },
                            when (KitMaths.clean(c.fuel, c.firstUsed)) {
                                true -> "Most likely free in ULEZ and clean air zones, going by its age"
                                false -> "Most likely has to pay in ULEZ and clean air zones, going by its age"
                                null -> null
                            },
                        )
                    for (f in facts) Words(f, 13, K.Soft)
                    Line(CarIcons.PAPER, "Glovebox", "Breakdown and insurance numbers, tyres, papers") { onGo(Screen.Papers(c.id)) }

                    KueSettings.GroupLabel("Due", K.look, Modifier.padding(top = 10.dp))
                    DueRow("MOT", c.motDue, if (c.motDue.isNotEmpty() && !c.motTyped) "from DVSA" else "") { d ->
                        Garage.change(c.id) { it.copy(motDue = d, motTyped = d.isNotEmpty()) }
                    }
                    DueRow("Tax", c.taxDue, "") { d -> Garage.change(c.id) { it.copy(taxDue = d) } }
                    DueRow("Insurance", c.insuranceDue, "") { d -> Garage.change(c.id) { it.copy(insuranceDue = d) } }
                    DueRow("Service", c.serviceDue, "") { d -> Garage.change(c.id) { it.copy(serviceDue = d) } }

                    val watch = KitMaths.watch(c)
                    if (watch.isNotEmpty()) {
                        KueSettings.GroupLabel("Before the next MOT", K.look, Modifier.padding(top = 10.dp))
                        Words("What the last tester passed but warned about. These are the likeliest to fail next time.", 13, K.Soft)
                        for (w in watch) Row(Modifier.padding(vertical = 4.dp)) {
                            KueSettings.Icon(
                                if (w.done) CarIcons.TICK else CarIcons.WARN,
                                18.dp,
                                if (w.done) K.KueBlue else if (w.times > 1) Bits.Late else K.Accent,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Words(
                                    w.part +
                                        when {
                                            w.done -> ", seen to since"
                                            w.times > 1 -> ", warned of ${w.times} MOTs running"
                                            else -> ""
                                        },
                                    15,
                                    bold = true,
                                )
                                Words(w.text, 13, K.Soft)
                            }
                        }
                    }

                    KueSettings.GroupLabel("MOT history", K.look, Modifier.padding(top = 10.dp))
                    if (c.tests.isEmpty())
                        Words(
                            if (Garage.hasKeys()) "No MOT tests on record yet."
                            else "Add DVSA's keys in Settings › Account to see every MOT.",
                            13,
                            K.Soft,
                        )
                    else {
                        val drops = Mot.drops(c.tests)
                        if (drops.isNotEmpty())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                KueSettings.Icon(CarIcons.WARN, 20.dp, Bits.Late)
                                Spacer(Modifier.width(10.dp))
                                Words(
                                    "Mileage went down: " +
                                        drops.joinToString("; ") { (a, b) ->
                                            "%,d".format(a.miles) +
                                                " in " +
                                                a.date.take(4) +
                                                " to " +
                                                "%,d".format(b.miles) +
                                                " in " +
                                                b.date.take(4)
                                        },
                                    15,
                                    Bits.Late,
                                )
                            }
                        Mot.milesAYear(c.tests)?.let {
                            Words("About " + "%,d".format(it) + " miles a year", 13, K.Soft)
                        }
                        for (t in c.tests) {
                            val isOpen = open == t.number + t.date
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { open = if (isOpen) null else t.number + t.date }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    KueSettings.Icon(
                                        if (t.passed) CarIcons.TICK else CarIcons.CROSS_SMALL,
                                        18.dp,
                                        if (t.passed) K.KueBlue else Bits.Late,
                                        2.2f,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Words(Mot.nice(t.date), 15, bold = true, modifier = Modifier.weight(1f))
                                    Words(
                                        (if (t.passed) "Pass" else "Fail") +
                                            (t.miles?.let { " · " + "%,d".format(it) + " miles" } ?: ""),
                                        15,
                                        if (t.passed) K.Ink else Bits.Late,
                                    )
                                }
                                val notes = t.defects.size
                                Words(
                                    (t.expiry?.let { "Ran to " + Mot.nice(it) } ?: "") +
                                        (if (notes > 0)
                                            (if (t.expiry != null) " · " else "") +
                                                notes +
                                                (if (notes == 1) " note" else " notes")
                                        else ""),
                                    13,
                                    K.Soft,
                                    modifier = Modifier.padding(start = 28.dp),
                                )
                                if (isOpen)
                                    for (d in t.defects) Row(Modifier.padding(start = 28.dp, top = 4.dp)) {
                                        Words(
                                            kindOf(d),
                                            13,
                                            if (d.dangerous || d.type in setOf("FAIL", "MAJOR", "DANGEROUS", "PRS"))
                                                Bits.Late
                                            else K.Accent,
                                            bold = true,
                                            modifier = Modifier.width(92.dp),
                                        )
                                        Words(d.text, 13, modifier = Modifier.weight(1f))
                                    }
                            }
                        }
                    }

                    KueSettings.GroupLabel("Services", K.look, Modifier.padding(top = 10.dp))
                    for (s in c.services.sortedByDescending { it.date }) Column(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Row {
                            Words(Mot.nice(s.date), 15, bold = true, modifier = Modifier.weight(1f))
                            if (s.pence > 0) Words(Sums.money(s.pence), 15)
                        }
                        Words(
                            listOfNotNull(
                                    s.garage.takeIf { it.isNotBlank() },
                                    s.miles?.let { "%,d".format(it) + " miles" },
                                    s.jobs.takeIf { it.isNotBlank() },
                                )
                                .joinToString(" · "),
                            13,
                            K.Soft,
                        )
                    }
                    if (adding == "service")
                        ServiceForm(
                            onDone = { s ->
                                if (s != null) Garage.change(c.id) { it.copy(services = it.services + s) }
                                adding = ""
                            }
                        )
                    else Button("Add a service", icon = CarIcons.SPANNER) { adding = "service" }

                    KueSettings.GroupLabel("Fuel", K.look, Modifier.padding(top = 10.dp))
                    Sums.mpg(c.fills)?.let { Words("About " + "%.1f".format(it) + " miles per gallon", 13, K.Soft) }
                    for (f in c.fills.sortedByDescending { it.date }.take(12)) Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Words(Mot.nice(f.date), 15, modifier = Modifier.weight(1f))
                        Words(
                            listOfNotNull(
                                    "%.1f".format(f.litres) + " litres",
                                    f.pence.takeIf { it > 0 }?.let { Sums.money(it) },
                                    f.miles?.let { "%,d".format(it) + " miles" },
                                    f.where,
                                )
                                .joinToString(" · "),
                            13,
                            K.Soft,
                            modifier = Modifier.weight(2f),
                        )
                    }
                    if (adding == "fill")
                        FillForm(
                            onDone = { f ->
                                if (f != null) Garage.change(c.id) { it.copy(fills = it.fills + f) }
                                adding = ""
                            }
                        )
                    else Button("Add a fill-up", icon = CarIcons.FUEL) { adding = "fill" }

                    KueSettings.GroupLabel("Costs", K.look, Modifier.padding(top = 10.dp))
                    val year = LocalDate.now().year
                    Words(
                        "This year " +
                            Sums.money(Sums.spent(c, year)) +
                            " · last year " +
                            Sums.money(Sums.spent(c, year - 1)) +
                            " · in all " +
                            Sums.money(Sums.spent(c)),
                        15,
                    )
                    Line(CarIcons.COIN, "What it costs", "Every kind of cost, and pence a mile") { onGo(Screen.Costs(c.id)) }

                    KueSettings.GroupLabel("Selling it", K.look, Modifier.padding(top = 10.dp))
                    val context = LocalContext.current
                    Words("Its MOTs, services and mileage in one page a buyer can check.", 13, K.Soft)
                    Button("Send its history", icon = CarIcons.SHARE) {
                        Share.words(context, KitMaths.story(c, Kit.costs, LocalDate.now()))
                    }

                    KueSettings.GroupLabel("This car", K.look, Modifier.padding(top = 10.dp))
                    var name by remember(c.id) { mutableStateOf(c.name) }
                    Bits.Field("Name", name, c.make.ifBlank { "The blue one" }) {
                        name = it.take(30)
                        Garage.change(c.id) { car -> car.copy(name = name.trim()) }
                    }
                    if (!removing) Button("Remove this car", icon = KueSettings.Icons.BIN) { removing = true }
                    else {
                        Words("Remove " + c.title + " and everything kept for it?", 15)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button("Remove", main = true) {
                                Garage.remove(c.id)
                                Garage.told = c.title + " removed."
                                onBack()
                            }
                            Button("Not now") { removing = false }
                        }
                    }
                }
            }
        }
    }

    private fun kindOf(d: Defect): String =
        when (d.type) {
            "ADVISORY" -> "Advisory"
            "FAIL" -> "Fail"
            "MAJOR" -> "Major"
            "MINOR" -> "Minor"
            "DANGEROUS" -> "Dangerous"
            "PRS" -> "Fixed then"
            else ->
                if (d.dangerous) "Dangerous"
                else d.type.lowercase().replaceFirstChar(Char::uppercase).ifEmpty { "Note" }
        }

    /** One due date: its name, the date and how far off, tap to change, a cross to clear. */
    @Composable
    private fun DueRow(what: String, day: String, note: String, onSet: (String) -> Unit) {
        val context = LocalContext.current
        val days = Mot.daysTo(day.ifEmpty { null })
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(
                role = Role.Button,
                onClickLabel = "Set $what date",
            ) {
                Bits.pickDate(context, day, onSet)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(CarIcons.CAL, 20.dp, if (day.isEmpty()) K.Soft else Bits.dueColour(days))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(what, 15)
                if (note.isNotEmpty()) Words(note, 12, K.Soft)
            }
            Column(horizontalAlignment = Alignment.End) {
                Words(
                    if (day.isEmpty()) "Not set" else Mot.nice(day),
                    15,
                    if (day.isEmpty()) K.Soft else K.Ink,
                    bold = day.isNotEmpty(),
                )
                if (day.isNotEmpty()) Words(Mot.inWords(days), 12, Bits.dueColour(days))
            }
            if (day.isNotEmpty()) KueSettings.CloseButton(K.look, "Clear $what date", 40.dp) { onSet("") }
        }
    }

    /** A service, typed in place: no pop-up. */
    @Composable
    private fun ServiceForm(onDone: (Service?) -> Unit) {
        val context = LocalContext.current
        var date by remember { mutableStateOf(LocalDate.now().toString()) }
        var garage by remember { mutableStateOf("") }
        var miles by remember { mutableStateOf("") }
        var cost by remember { mutableStateOf("") }
        var jobs by remember { mutableStateOf("") }
        var said by remember { mutableStateOf("") }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable { Bits.pickDate(context, date) { date = it } }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(CarIcons.CAL, 18.dp, K.KueBlue)
                Spacer(Modifier.width(8.dp))
                Words(Mot.nice(date), 15, K.KueBlue)
            }
            Bits.Field("Garage", garage, "Kwik Fit York") { garage = it.take(60) }
            Bits.Field("Mileage", miles, "54,000", number = true) {
                miles = it.filter { ch -> ch.isDigit() || ch == ',' }.take(9)
            }
            Bits.Field("Cost", cost, "£189.00", number = true) { cost = it.take(12) }
            Bits.Field("What was done", jobs, "Full service, two front tyres") { jobs = it.take(200) }
            if (said.isNotEmpty()) Words(said, 15, Bits.Late)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Save", main = true) {
                    val p = Sums.pence(cost)
                    if (p == null) {
                        said = "The cost isn't a number."
                        return@Button
                    }
                    onDone(
                        Service(
                            Garage.newId(),
                            date,
                            garage.trim(),
                            miles.filter { it.isDigit() }.toIntOrNull(),
                            p,
                            jobs.trim(),
                        )
                    )
                }
                Button("Not now") { onDone(null) }
            }
        }
    }

    /** A fill-up, typed in place: no pop-up. At a [pump], the cost works itself out from the litres until typed. */
    @Composable
    private fun FillForm(onDone: (Fill?) -> Unit, pump: Pump? = null) {
        val context = LocalContext.current
        var date by remember { mutableStateOf(LocalDate.now().toString()) }
        var litres by remember { mutableStateOf("") }
        var cost by remember { mutableStateOf("") }
        var miles by remember { mutableStateOf("") }
        var full by remember { mutableStateOf(true) }
        var costTyped by remember { mutableStateOf(false) }
        var said by remember { mutableStateOf("") }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable { Bits.pickDate(context, date) { date = it } }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(CarIcons.CAL, 18.dp, K.KueBlue)
                Spacer(Modifier.width(8.dp))
                Words(Mot.nice(date), 15, K.KueBlue)
            }
            if (pump != null) Words(pump.where + " · " + FuelMaths.shown(pump.tenths) + " a litre", 15)
            Bits.Field("Litres", litres, "42.5", number = true) {
                litres = it.take(7)
                if (pump != null && !costTyped) {
                    val l = litres.replace(",", ".").toDoubleOrNull()
                    cost = if (l == null) "" else Sums.money(FuelMaths.cost(pump.tenths, l))
                }
            }
            Bits.Field("Cost", cost, "£63.20", number = true) {
                cost = it.take(12)
                costTyped = cost.isNotEmpty()
            }
            Bits.Field("Mileage on the clock", miles, "54,210", number = true) {
                miles = it.filter { ch -> ch.isDigit() || ch == ',' }.take(9)
            }
            KueSettings.Toggle("Filled to the top", "Needed to work out miles per gallon.", full, K.look) { full = it }
            if (said.isNotEmpty()) Words(said, 15, Bits.Late)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Save", main = true) {
                    val l = litres.replace(",", ".").toDoubleOrNull()
                    val p = Sums.pence(cost)
                    if (l == null || l <= 0) {
                        said = "Type the litres."
                        return@Button
                    }
                    if (p == null) {
                        said = "The cost isn't a number."
                        return@Button
                    }
                    val m = miles.filter { it.isDigit() }.toIntOrNull()
                    onDone(Fill(Garage.newId(), date, l, p, m, full, pump?.where))
                }
                Button("Not now") { onDone(null) }
            }
        }
    }
}
