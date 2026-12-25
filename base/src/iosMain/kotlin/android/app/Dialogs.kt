// v2026.12.25
package android.app

import android.content.Context
import android.content.DialogInterface
import android.view.Window
import android.widget.DatePicker
import android.widget.TimePicker
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kue.base.Phone
import kue.base.PickSheet
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleCancel
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert

open class Dialog(protected val context: Context, theme: Int = 0) : DialogInterface {
    protected var gone: DialogInterface.OnDismissListener? = null
    protected var stopped: DialogInterface.OnCancelListener? = null

    var isShowing: Boolean = false
        protected set

    open fun show() {}

    override fun dismiss() {
        isShowing = false
        gone?.onDismiss(this)
    }

    override fun cancel() {
        stopped?.onCancel(this)
        dismiss()
    }

    fun setOnDismissListener(to: DialogInterface.OnDismissListener?) {
        gone = to
    }

    fun setOnCancelListener(to: DialogInterface.OnCancelListener?) {
        stopped = to
    }

    fun setCancelable(on: Boolean) {}

    fun setCanceledOnTouchOutside(on: Boolean) {}

    fun setTitle(text: CharSequence?) {
        title = text?.toString()
    }

    protected var title: String? = null
    val window: Window? = Window()
}

open class AlertDialog(context: Context, theme: Int = 0) : Dialog(context, theme) {
    internal var message: String? = null
    internal val buttons = ArrayList<Triple<Int, String, DialogInterface.OnClickListener?>>()
    internal var items: List<String> = emptyList()
    internal var picked: DialogInterface.OnClickListener? = null

    fun setMessage(text: CharSequence?) {
        message = text?.toString()
    }

    fun setButton(which: Int, text: CharSequence, then: DialogInterface.OnClickListener?) {
        buttons.removeAll { it.first == which }
        buttons += Triple(which, text.toString(), then)
    }

    internal fun title(text: CharSequence?) = setTitle(text)

    override fun show() {
        isShowing = true
        val sheet = UIAlertController.alertControllerWithTitle(title, message, UIAlertControllerStyleAlert)
        items.forEachIndexed { i, word ->
            sheet.addAction(
                UIAlertAction.actionWithTitle(word, UIAlertActionStyleDefault) {
                    picked?.onClick(this, i)
                    dismiss()
                }
            )
        }
        for ((which, word, then) in
            buttons.ifEmpty { if (items.isEmpty()) listOf(Triple(-1, "OK", null)) else emptyList() }) {
            sheet.addAction(
                UIAlertAction.actionWithTitle(
                    word,
                    if (which == BUTTON_NEGATIVE) UIAlertActionStyleCancel else UIAlertActionStyleDefault,
                ) {
                    then?.onClick(this, which)
                    dismiss()
                }
            )
        }
        Phone.present(sheet)
    }

    class Builder(private val context: Context, theme: Int = 0) {
        private val made = AlertDialog(context, theme)

        fun setTitle(text: CharSequence?): Builder = apply { made.title(text) }

        fun setMessage(text: CharSequence?): Builder = apply { made.setMessage(text) }

        fun setPositiveButton(text: CharSequence, then: DialogInterface.OnClickListener?): Builder = apply {
            made.setButton(BUTTON_POSITIVE, text, then)
        }

        fun setNegativeButton(text: CharSequence, then: DialogInterface.OnClickListener?): Builder = apply {
            made.setButton(BUTTON_NEGATIVE, text, then)
        }

        fun setNeutralButton(text: CharSequence, then: DialogInterface.OnClickListener?): Builder = apply {
            made.setButton(BUTTON_NEUTRAL, text, then)
        }

        fun setItems(words: Array<out CharSequence>, then: DialogInterface.OnClickListener?): Builder = apply {
            made.items = words.map { it.toString() }
            made.picked = then
        }

        fun setCancelable(on: Boolean): Builder = this

        fun setOnDismissListener(to: DialogInterface.OnDismissListener): Builder = apply {
            made.setOnDismissListener(to)
        }

        fun setOnCancelListener(to: DialogInterface.OnCancelListener): Builder = apply { made.setOnCancelListener(to) }

        fun create(): AlertDialog = made

        fun show(): AlertDialog = made.also { it.show() }
    }

    companion object {
        const val BUTTON_POSITIVE = -1
        const val BUTTON_NEGATIVE = -2
        const val BUTTON_NEUTRAL = -3
        const val THEME_DEVICE_DEFAULT_DARK = 4
        const val THEME_DEVICE_DEFAULT_LIGHT = 5
    }
}

private fun LocalDateTime.moment(): NSDate =
    NSDate.dateWithTimeIntervalSince1970(atZone(ZoneId.systemDefault()).toInstant().epochSecond.toDouble())

private fun NSDate.local(): LocalDateTime =
    LocalDateTime.ofInstant(Instant.ofEpochSecond(timeIntervalSince1970.toLong()), ZoneId.systemDefault())

/** The iPhone's own calendar to pick a day from. */
class DatePickerDialog(
    context: Context,
    theme: Int,
    private val then: OnDateSetListener?,
    year: Int,
    month: Int,
    day: Int,
) : AlertDialog(context, theme) {
    constructor(
        context: Context,
        then: OnDateSetListener?,
        year: Int,
        month: Int,
        day: Int,
    ) : this(context, 0, then, year, month, day)

    val datePicker = DatePicker(year, month, day)

    fun updateDate(year: Int, month: Int, day: Int) {
        datePicker.year = year
        datePicker.month = month
        datePicker.dayOfMonth = day
    }

    override fun show() {
        isShowing = true
        val from = LocalDate.of(datePicker.year, datePicker.month + 1, datePicker.dayOfMonth).atTime(12, 0)
        val neutral = buttons.firstOrNull { it.first == BUTTON_NEUTRAL }
        PickSheet.show(
            title,
            day = true,
            at = from.moment(),
            least = datePicker.minDate.takeIf { it > 0 }?.let { NSDate.dateWithTimeIntervalSince1970(it / 1000.0) },
            most = datePicker.maxDate.takeIf { it > 0 }?.let { NSDate.dateWithTimeIntervalSince1970(it / 1000.0) },
            monday = datePicker.firstDayOfWeek != 1,
            other = neutral?.second,
            otherwise = { neutral?.third?.onClick(this, BUTTON_NEUTRAL) },
            gone = { dismiss() },
        ) {
            val d = it.local()
            updateDate(d.year, d.monthValue - 1, d.dayOfMonth)
            then?.onDateSet(datePicker, d.year, d.monthValue - 1, d.dayOfMonth)
        }
    }

    fun interface OnDateSetListener {
        fun onDateSet(picker: DatePicker, year: Int, month: Int, day: Int)
    }
}

/** The iPhone's own clock to pick a time from. */
class TimePickerDialog(
    context: Context,
    theme: Int,
    private val then: OnTimeSetListener?,
    private val hour: Int,
    private val minute: Int,
    is24: Boolean,
) : AlertDialog(context, theme) {
    constructor(
        context: Context,
        then: OnTimeSetListener?,
        hour: Int,
        minute: Int,
        is24: Boolean,
    ) : this(context, 0, then, hour, minute, is24)

    override fun show() {
        isShowing = true
        PickSheet.show(
            title,
            day = false,
            at = LocalDate.now().atTime(LocalTime.of(hour, minute)).moment(),
            gone = { dismiss() },
        ) {
            val t = it.local()
            then?.onTimeSet(TimePicker(t.hour, t.minute), t.hour, t.minute)
        }
    }

    fun interface OnTimeSetListener {
        fun onTimeSet(picker: TimePicker, hour: Int, minute: Int)
    }
}
