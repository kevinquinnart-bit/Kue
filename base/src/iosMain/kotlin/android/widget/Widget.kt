// v2026.12.25
package android.widget

import android.content.Context
import kue.base.Said

class DatePicker(var year: Int, var month: Int, var dayOfMonth: Int) {
    var minDate: Long = 0
    var maxDate: Long = 0
    var firstDayOfWeek: Int = 2
}

class TimePicker(val hour: Int, val minute: Int)

/** A short word at the foot of the screen. */
class Toast private constructor(private val text: String, private val long: Boolean) {
    fun show() = Said.show(text, if (long) 3500 else 2000)

    fun cancel() {}

    companion object {
        const val LENGTH_SHORT = 0
        const val LENGTH_LONG = 1

        fun makeText(context: Context, text: CharSequence, length: Int): Toast =
            Toast(text.toString(), length == LENGTH_LONG)

        fun makeText(context: Context, id: Int, length: Int): Toast = makeText(context, context.getString(id), length)
    }
}
